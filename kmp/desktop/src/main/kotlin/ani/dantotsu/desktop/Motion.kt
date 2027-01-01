package ani.dantotsu.desktop

import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.PrefManager
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The person asked the system for less movement: things fade, nothing travels or grows. */
val LocalCalm = staticCompositionLocalOf { false }

/** How long things move, as chosen in the settings; 1 is as made. */
@Volatile
var pace: Float = PrefManager.getVal<Float>(PrefName.AnimationSpeed)

/** A spring takes half as long when it is four times as stiff. */
private fun stiff(made: Float) = made / (pace * pace).coerceAtLeast(0.01f)
private fun lasts(made: Int) = (made * pace).toInt()

/** For what moves or grows: goes a little past its goal and swings back. */
fun <T> moving(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.68f, stiffness = stiff(320f))

/** For a thing let go of: a clear wobble. */
fun <T> wobbling(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.5f, stiffness = stiff(560f))

/** For colours and fading, which never go past their goal. */
fun <T> fading(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, stiffness = stiff(700f))

/** Pages have no back of their own. So the old one is gone before the new one can be read, or their words lie over each other. */
private const val GONE_MS = 60
private fun leaving() = fadeOut(tween(lasts(GONE_MS), easing = LinearEasing))
private fun arriving() = fadeIn(tween(lasts(150), lasts(GONE_MS)))

/** [forward] is 1 into something, -1 back out of it and 0 to something beside it. */
fun pageChange(forward: Int, calm: Boolean): ContentTransform = when {
    calm -> fadeIn(fading()) togetherWith fadeOut(fading())
    forward == 0 -> (arriving() + scaleIn(moving(), 0.95f) + slideInVertically(moving()) { it / 24 }) togetherWith leaving()
    // Into something: it comes closer from the front, what was there steps back; out of it the other way round.
    else -> (fadeIn(fading()) + scaleIn(moving(), 1f - 0.07f * forward)) togetherWith
        (fadeOut(fading()) + scaleOut(moving(), 1f + 0.05f * forward))
}

/** Under two fingers a page slides off to the right, and the one below comes along from a little to the left. Even steps, as the fingers set the pace. */
fun swipedAway(): ContentTransform = ContentTransform(
    fadeIn(tween(SWIPE_MS * 2 / 3, SWIPE_MS / 3, LinearEasing)) + slideInHorizontally(tween(SWIPE_MS, easing = LinearEasing)) { -it / 8 },
    // Pages have no back of their own, so one is nearly gone before the other can be read.
    fadeOut(tween(SWIPE_MS * 2 / 3, easing = LinearEasing)) + slideOutHorizontally(tween(SWIPE_MS, easing = LinearEasing)) { it / 2 },
    targetContentZIndex = -1f, sizeTransform = null,
)

const val SWIPE_MS = 300

/** To what lies on the [right] of it, or left: a short way, as this is pressed often. */
fun AnimatedContentTransitionScope<*>.beside(right: Boolean, calm: Boolean, density: Density): ContentTransform {
    if (calm) return fadeIn(tween(150)) togetherWith fadeOut(tween(150))
    fun way(far: Dp) = with(density) { far.roundToPx() } * if (right) 1 else -1
    return (arriving() + slideInHorizontally(spring(0.88f, stiff(480f))) { way(18.dp) }) togetherWith (leaving() + slideOutHorizontally(tween(lasts(GONE_MS))) { -way(12.dp) })
}

/** One part of a page for another, under a heading that stays where it is. */
fun swap(calm: Boolean, density: Density): ContentTransform {
    val comes = if (calm) arriving() else arriving() + slideInVertically(spring(0.88f, stiff(480f))) { with(density) { 8.dp.roundToPx() } }
    return comes togetherWith leaving()
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalShared = compositionLocalOf<SharedTransitionScope?> { null }
val LocalPage = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** The same for a part of a page that changes by itself. */
val LocalPart = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** The way of something with this [key] from one page to the next. Null where pages change without it. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun rememberJourney(key: String): SharedTransitionScope.SharedContentState? {
    val shared = LocalShared.current ?: return null
    return if (LocalPage.current == null || LocalCalm.current) null else with(shared) { rememberSharedContentState(key) }
}

/** The same cover on two pages: it travels and grows from one to the other. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.travels(key: String, journey: SharedTransitionScope.SharedContentState? = rememberJourney(key)): Modifier {
    val shared = LocalShared.current
    val page = LocalPage.current
    if (shared == null || page == null || journey == null || LocalCalm.current) return this
    return with(shared) {
        this@travels.sharedElement(journey, page, boundsTransform = { _, _ -> moving() })
    }
}

/**
 * How far something is pressed, 0 to 1. A quick click still goes all the way down before it springs back, and it goes
 * past 0 on the way.
 */
@Composable
fun pressed(mouse: InteractionSource): () -> Float {
    val amount = remember { Animatable(0f) }
    LaunchedEffect(mouse) {
        var down: Job? = null
        mouse.interactions.collect { action ->
            when (action) {
                is PressInteraction.Press -> down = launch { amount.animateTo(1f, tween(80)) }
                is PressInteraction.Release, is PressInteraction.Cancel -> launch {
                    down?.join()
                    amount.animateTo(0f, wobbling())
                }
            }
        }
    }
    return { amount.value }
}

/** Comes a little closer under the mouse; pressed, a cover [gives] way and glass, like Apple's, swells instead. */
@Composable
fun Modifier.lifts(mouse: InteractionSource, press: () -> Float = pressed(mouse), gives: Float = 0.08f): Modifier {
    val hovered by mouse.collectIsHoveredAsState()
    val calm = LocalCalm.current
    val closer by animateFloatAsState(if (hovered && !calm) 1.03f else 1f, moving())
    return graphicsLayer {
        val scale = if (calm) 1f else closer - gives * press()
        scaleX = scale
        scaleY = scale
    }
}

/** Where the mouse is on something, from -1 to 1 in both directions; it swings back to the middle when the mouse leaves. */
class Lean(private val scope: CoroutineScope) {
    val at = Animatable(Offset.Zero, Offset.VectorConverter)
    val amount = Animatable(0f)

    fun over(position: Offset, size: IntSize) {
        val goal = Offset(position.x / size.width * 2 - 1, position.y / size.height * 2 - 1)
        scope.launch { at.animateTo(goal, spring(dampingRatio = 0.8f, stiffness = 500f)) }
        if (amount.targetValue != 1f) scope.launch { amount.animateTo(1f, fading()) }
    }

    fun gone() {
        scope.launch { at.animateTo(Offset.Zero, moving()) }
        scope.launch { amount.animateTo(0f, fading()) }
    }
}

@Composable
fun rememberLean(): Lean {
    val scope = rememberCoroutineScope()
    return remember { Lean(scope) }
}

fun Modifier.leansTo(lean: Lean): Modifier = pointerInput(lean) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            when (event.type) {
                PointerEventType.Enter, PointerEventType.Move -> lean.over(event.changes.first().position, size)
                PointerEventType.Exit -> lean.gone()
            }
        }
    }
}

/** Pops in the first time it is shown, [order] places after the first one; scrolling back to it doesn't repeat that. */
@Composable
fun Modifier.arrives(order: Int = 0): Modifier {
    var here by rememberSaveable { mutableStateOf(false) }
    if (LocalCalm.current) return this
    val amount = remember { Animatable(if (here) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (here) return@LaunchedEffect
        here = true
        delay(order.coerceAtMost(10) * 20L)
        amount.animateTo(1f, moving())
    }
    return graphicsLayer {
        alpha = amount.value.coerceIn(0f, 1f)
        val scale = 0.92f + 0.08f * amount.value
        scaleX = scale
        scaleY = scale
        translationY = (1f - amount.value) * 18.dp.toPx()
    }
}

/** From 0 to 1 the first time it is shown, for bars that grow and numbers that count up. Never past its goal. */
@Composable
fun growing(order: Int = 0): Float {
    var here by rememberSaveable { mutableStateOf(false) }
    if (LocalCalm.current) return 1f
    val amount = remember { Animatable(if (here) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (here) return@LaunchedEffect
        here = true
        delay(order.coerceAtMost(12) * 25L)
        amount.animateTo(1f, spring(Spring.DampingRatioNoBouncy, stiffness = 140f))
    }
    return amount.value
}

/** Swells for a moment when [value] changes, by [much]. */
@Composable
fun Modifier.pops(value: Any?, much: Float = 0.15f): Modifier {
    val calm = LocalCalm.current
    val amount = remember { Animatable(0f) }
    var known by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (known == value) return@LaunchedEffect
        known = value
        amount.animateTo(1f, tween(70))
        amount.animateTo(0f, wobbling())
    }
    return graphicsLayer {
        val scale = if (calm) 1f else 1f + much * amount.value
        scaleX = scale
        scaleY = scale
    }
}

/** Rolls in from below when [turns] goes up and from above when it goes down, like a counter. */
@Composable
fun Modifier.rolls(turns: Int): Modifier {
    val calm = LocalCalm.current
    val away = remember { Animatable(0f) }
    var known by remember { mutableStateOf(turns) }
    LaunchedEffect(turns) {
        if (known == turns) return@LaunchedEffect
        away.snapTo(if (turns > known) 1f else -1f)
        known = turns
        away.animateTo(0f, moving())
    }
    return graphicsLayer {
        if (!calm) translationY = away.value * 8.dp.toPx()
        alpha = 1f - 0.6f * abs(away.value).coerceAtMost(1f)
    }
}

/** A ring of [color] that spreads and is gone, whenever [on] becomes true. */
@Composable
fun Modifier.glowsOnce(on: Boolean, color: Color): Modifier {
    val calm = LocalCalm.current
    val spread = remember { Animatable(1f) }
    var known by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        val turnedOn = on && !known
        known = on
        if (!turnedOn || calm) return@LaunchedEffect
        spread.snapTo(0f)
        spread.animateTo(1f, tween(420))
    }
    return drawBehind {
        if (spread.value < 1f) drawCircle(color, size.minDimension * (0.5f + 0.5f * spread.value), alpha = 0.45f * (1f - spread.value))
    }
}

/** A sheet that comes up from a little below and goes the same way; [close] is called once it is gone. */
class SheetMotion(private val scope: CoroutineScope, private val calm: Boolean, private val close: () -> Unit) {
    val shown = Animatable(0f)
    private var leaving = false

    suspend fun come() = shown.animateTo(1f, if (calm) fading() else moving())

    fun leave() {
        if (leaving) return
        leaving = true
        scope.launch {
            shown.animateTo(0f, fading())
            close()
        }
    }
}

@Composable
fun rememberSheet(close: () -> Unit): SheetMotion {
    val scope = rememberCoroutineScope()
    val calm = LocalCalm.current
    val latest by rememberUpdatedState(close)
    return remember { SheetMotion(scope, calm) { latest() } }
}

/** Fades when the kind of answer changes, not with every new part of one. */
@Composable
fun <T> Fading(target: T, kind: (T) -> Any?, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) =
    updateTransition(target, label = "answer").Crossfade(modifier, animationSpec = fading(), contentKey = kind, content = content)
