package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The person asked the system for less movement: things fade, nothing travels or grows. */
val LocalCalm = staticCompositionLocalOf { false }

/** For what moves or grows: goes a little past its goal and swings back. */
fun <T> moving(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.68f, stiffness = 320f)

/** For a thing let go of: a clear wobble. */
fun <T> wobbling(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.5f, stiffness = 560f)

/** For colours and fading, which never go past their goal. */
fun <T> fading(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, stiffness = 700f)

/** [forward] is 1 into something, -1 back out of it and 0 to something beside it. */
fun pageChange(forward: Int, calm: Boolean): ContentTransform = when {
    calm -> fadeIn(fading()) togetherWith fadeOut(fading())
    forward == 0 -> (fadeIn(fading()) + scaleIn(moving(), 0.95f) + slideInVertically(moving()) { it / 24 }) togetherWith
        fadeOut(spring(stiffness = 2000f))
    // Into something: it comes closer from the front, what was there steps back; out of it the other way round.
    else -> (fadeIn(fading()) + scaleIn(moving(), 1f - 0.07f * forward)) togetherWith
        (fadeOut(fading()) + scaleOut(moving(), 1f + 0.05f * forward))
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalShared = compositionLocalOf<SharedTransitionScope?> { null }
val LocalPage = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** The same cover on two pages: it travels and grows from one to the other. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.travels(key: String): Modifier {
    val shared = LocalShared.current
    val page = LocalPage.current
    if (shared == null || page == null || LocalCalm.current) return this
    return with(shared) {
        this@travels.sharedElement(rememberSharedContentState(key), page, boundsTransform = { _, _ -> moving() })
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

/** Fades when the kind of answer changes, not with every new part of one. */
@Composable
fun <T> Fading(target: T, kind: (T) -> Any?, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) =
    updateTransition(target, label = "answer").Crossfade(modifier, animationSpec = fading(), contentKey = kind, content = content)
