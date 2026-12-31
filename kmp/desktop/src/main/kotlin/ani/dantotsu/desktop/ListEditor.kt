package ani.dantotsu.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.ScoreFormats
import ani.dantotsu.connections.anilist.api.ScoreFormat
import ani.dantotsu.connections.anilist.userScoreFormat
import ani.dantotsu.media.DEFAULT_PROGRESS_MAX
import ani.dantotsu.media.Media
import ani.dantotsu.media.canDecrementProgress
import ani.dantotsu.media.canIncrementProgress
import ani.dantotsu.media.stepProgressValue
import ani.dantotsu.media.totalProgress
import coil3.compose.AsyncImage
import kotlin.math.roundToInt

private const val PLANNING = 0
private const val CURRENT = 1
private const val COMPLETED = 2

/** "Watching", "Reading": what AniList's [status] is called for this kind of title. */
fun statusName(status: String, media: Media): String {
    val index = texts(R.array.status).indexOf(status)
    return texts(if (media.manga != null) R.array.status_manga else R.array.status_anime).getOrNull(index) ?: words(status)
}

private val STATUS_ICONS = listOf(Icons.Calendar, Icons.PlayArrow, Icons.Check, Icons.Again, Icons.Pause, Icons.Close)
private val BOX = RoundedCornerShape(14.dp)

/** The short editor of the Android app. Nothing is sent before "Save". */
@Composable
fun ListEditor(media: Media, mine: Mine, state: AppState, close: () -> Unit) {
    val statuses = remember { texts(R.array.status) }
    val all = media.totalProgress()
    var status by remember { mutableIntStateOf(statuses.indexOf(mine.status).coerceAtLeast(PLANNING)) }
    var progress by remember { mutableStateOf(if (mine.status == null) "" else mine.progress.toString()) }
    val format = remember { userScoreFormat() }
    var score by remember { mutableStateOf(ScoreFormats.display(mine.score, format)) }
    var private by remember { mutableStateOf(mine.private) }
    var hidden by remember { mutableStateOf(state.isHidden(media)) }
    var working by remember { mutableStateOf(false) }
    val sheet = rememberSheet(close)
    var removing by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    fun done(ok: Boolean) {
        working = false
        if (ok) sheet.leave()
    }

    Sheet(sheet, { SheetHeader(media) }) {
        if (removing) {
            Text(text(R.string.list_remove_title), style = MaterialTheme.typography.titleLarge)
            Text(text(R.string.list_remove_message, media.userPreferredName), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
                Capsule(text(R.string.cancel), !working) { removing = false }
                Capsule(text(R.string.remove), !working, colors.error, colors.onError) { working = true; state.remove(media, ::done) }
            }
            return@Sheet
        }
        BoxWithConstraints {
            val across = if (maxWidth >= 380.dp) 3 else 2
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            statuses.indices.chunked(across).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { StatusTile(STATUS_ICONS[it], statusName(statuses[it], media), it == status, Modifier.weight(1f)) { status = it } }
                }
            }
        } }

        fun reach(number: Int?) {
            progress = number?.toString().orEmpty()
            if (all != null && number == all) status = COMPLETED
        }
        Column(Modifier.clip(BOX).background(colors.onSurface.copy(alpha = 0.05f))) {
            val now = progress.toIntOrNull()
            Line(text(R.string.progress)) {
                Stepper(
                    progress, "/ ${all ?: "?"}", canDecrementProgress(now), canIncrementProgress(now, all),
                    type = { typed -> if (typed.all(Char::isDigit) && typed.length < 6) reach(typed.toIntOrNull()?.coerceAtMost(all ?: DEFAULT_PROGRESS_MAX)) },
                ) { by ->
                    if (by > 0 && status == PLANNING) status = CURRENT
                    reach(stepProgressValue(now, by, all))
                }
            }
            if (all != null && all > 0) {
                val part by animateFloatAsState(((now ?: 0).toFloat() / all).coerceIn(0f, 1f), moving())
                Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().height(3.dp).clip(CAPSULE).background(colors.onSurface.copy(alpha = 0.1f))) {
                    Box(Modifier.fillMaxWidth(part).height(3.dp).background(colors.primary))
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.onSurface.copy(alpha = 0.08f))
            Line(text(R.string.score)) {
                if (format == ScoreFormat.POINT_3) {
                    val faces = ScoreFormats.SMILEYS
                    Pills(faces.map { it.ifEmpty { text(R.string.none) } to null }, faces.indexOf(score).coerceAtLeast(0)) { score = faces[it] }
                } else {
                    val most = ScoreFormats.max(format)
                    val value = ScoreFormats.parseInput(score, format) ?: 0.0
                    fun show(new: Double) {
                        score = ScoreFormats.display(ScoreFormats.toRaw(new.coerceIn(0.0, most), format), format)
                    }
                    Stepper(
                        score, "/ ${most.toInt()}", value > 0, value < most,
                        type = { typed ->
                            val fits = typed.length <= ScoreFormats.inputLength(format) && (ScoreFormats.allowsDecimal(format) || typed.all(Char::isDigit)) &&
                                ScoreFormats.parseInput(typed, format)?.let { it <= most } == true
                            if (fits) score = typed
                        },
                    ) { by -> show(value + by * if (ScoreFormats.allowsDecimal(format)) 0.5 else 1.0) }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.onSurface.copy(alpha = 0.08f))
            Line(text(R.string.list_private)) { Toggle(private) { private = it } }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.onSurface.copy(alpha = 0.08f))
            Line(text(R.string.hide_in_home_screen)) { Toggle(hidden) { hidden = it } }
        }

        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (mine.status != null) Capsule(text(R.string.remove), !working, Color.Transparent, colors.error, Icons.Delete) { removing = true }
            Spacer(Modifier.weight(1f))
            Capsule(text(R.string.cancel), !working, onClick = sheet::leave)
            Capsule(text(R.string.save), !working, colors.primary, colors.onPrimary) {
                working = true
                state.save(media, statuses[status], progress.toIntOrNull(), score, private, hidden, ::done)
            }
        }
    }
}

/** The title's own picture, going over into the sheet. */
@Composable
private fun SheetHeader(media: Media) = Box(Modifier.fillMaxWidth().height(132.dp)) {
    AsyncImage(
        picture(media.banner ?: media.cover, 960, 400), null,
        Modifier.fillMaxSize().fadesDown(0f to 0.75f, 0.5f to 0.4f, 1f to 0f), contentScale = ContentScale.Crop,
    )
    Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp), Alignment.Bottom) {
        AsyncImage(
            picture(media.cover, 460, 657), null, Modifier.width(68.dp).aspectRatio(COVER_RATIO).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop,
        )
        Text(media.userPreferredName, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StatusTile(icon: ImageVector, name: String, chosen: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (chosen) colors.primary.copy(alpha = 0.24f) else colors.onSurface.copy(alpha = 0.05f), fading())
    val rim by animateColorAsState(colors.primary.copy(alpha = if (chosen) 0.7f else 0f), fading())
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(10.dp)).background(back).border(1.dp, rim, RoundedCornerShape(10.dp))
            .selectable(chosen, role = Role.RadioButton, onClick = choose).padding(horizontal = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.pops(chosen, 0.3f).size(16.dp), tint = if (chosen) colors.primary else colors.onSurfaceVariant)
        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** One line of a box: what it is and, at the end, how it is set. */
@Composable
fun Line(name: String, content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    content()
}

/** On a Mac shaped like the system's own, but on in the theme's colour. */
@Composable
fun Toggle(on: Boolean, set: (Boolean) -> Unit) {
    if (!LocalMac.current) return Switch(on, set, Modifier.scale(0.8f))
    val colors = MaterialTheme.colorScheme
    val mouse = remember { MutableInteractionSource() }
    val held by mouse.collectIsPressedAsState()
    val place by animateFloatAsState(if (on) 1f else 0f, if (LocalCalm.current) fading() else moving())
    val back by animateColorAsState(if (on) colors.primary else colors.onSurface.copy(alpha = 0.18f), fading())
    // Wider while held, towards the side it will go to.
    val width by animateDpAsState(if (held) 29.dp else 25.dp, fading())
    Box(
        Modifier.size(42.dp, 22.dp).clip(CAPSULE).background(back).toggleable(on, mouse, indication = null, role = Role.Switch, onValueChange = set).padding(2.dp),
    ) {
        Box(Modifier.offset { IntOffset(((38.dp - width).toPx() * place).roundToInt(), 0) }.size(width, 18.dp).shadow(1.5.dp, CAPSULE).background(Color.White, CAPSULE))
    }
}

/** Minus, a number that can also be typed, and plus on one piece. With Shift held it goes by ten. */
@Composable
private fun Stepper(value: String, of: String, less: Boolean, more: Boolean, type: (String) -> Unit, step: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val keys = LocalWindowInfo.current.keyboardModifiers
    val by = if (keys.isShiftPressed) 10 else 1
    var turns by remember { mutableIntStateOf(0) }
    Row(Modifier.height(34.dp).clip(CAPSULE).background(colors.onSurface.copy(alpha = 0.08f)), verticalAlignment = Alignment.CenterVertically) {
        Sign("−", less) { turns--; step(-by) }
        val style = MaterialTheme.typography.titleSmall.copy(color = colors.onSurface, textAlign = TextAlign.End)
        BasicTextField(value, type, Modifier.rolls(turns).width(36.dp), singleLine = true, textStyle = style, cursorBrush = SolidColor(colors.primary)) { field ->
            Box(contentAlignment = Alignment.CenterEnd) {
                if (value.isEmpty()) Text("–", color = colors.onSurfaceVariant, style = style)
                field()
            }
        }
        Text(" $of", Modifier.widthIn(min = 40.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        Sign("+", more) { turns++; step(by) }
    }
}

@Composable
fun Sign(sign: String, possible: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(38.dp, 34.dp).clickable(possible, role = Role.Button, onClick = onClick), Alignment.Center,
) { Text(sign, color = MaterialTheme.colorScheme.primary.copy(alpha = if (possible) 1f else 0.3f), style = MaterialTheme.typography.titleMedium) }

@Composable
fun Capsule(
    words: String, enabled: Boolean, back: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
    front: Color = MaterialTheme.colorScheme.onSurface, icon: ImageVector? = null, onClick: () -> Unit,
) = Row(
    Modifier.height(36.dp).clip(CAPSULE).background(back).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = if (icon == null) 20.dp else 12.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    icon?.let { Icon(it, contentDescription = null, Modifier.size(16.dp), tint = front) }
    Text(words, color = front, style = MaterialTheme.typography.labelLarge)
}

/** A small page over the others, with a [header] from edge to edge. It lies in the middle of what the sidebar leaves free. */
@Composable
fun Sheet(motion: SheetMotion, header: @Composable () -> Unit, content: @Composable () -> Unit) = Dialog(motion::leave, DialogProperties(usePlatformDefaultWidth = false, scrimColor = Color.Transparent)) {
    LaunchedEffect(motion) { motion.come() }
    val calm = LocalCalm.current
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.5f * motion.shown.value.coerceIn(0f, 1f)) }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = motion::leave)
            .padding(start = (pageStart - 16.dp).coerceAtLeast(16.dp), end = 16.dp, top = 40.dp, bottom = 16.dp),
        Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            Column(
                Modifier.graphicsLayer {
                    alpha = motion.shown.value.coerceIn(0f, 1f)
                    if (!calm) {
                        val scale = 0.92f + 0.08f * motion.shown.value
                        scaleX = scale
                        scaleY = scale
                        translationY = (1f - motion.shown.value) * 32.dp.toPx()
                    }
                }.widthIn(max = 460.dp).fillMaxWidth().clip(shape).background(colors.surfaceContainer).border(1.dp, Color.White.copy(alpha = 0.1f), shape)
                    // A press beside a field isn't one beside the sheet.
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .verticalScroll(rememberScrollState()).animateContentSize(),
            ) {
                header()
                Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) { content() }
            }
        }
    }
}
