package ani.dantotsu.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ani.dantotsu.R
import ani.dantotsu.desktop.player.Bar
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
private val EDITOR_WIDTH = 380.dp
private val STEPPER_WIDTH = 176.dp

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
    // What is set in there isn't hidden.
    var more by remember { mutableStateOf(private || hidden) }
    var working by remember { mutableStateOf(false) }
    val sheet = rememberSheet(close)
    var removing by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    fun done(ok: Boolean) {
        working = false
        if (ok) sheet.leave()
    }

    Sheet(sheet, { SheetHeader(media) }, EDITOR_WIDTH) {
        if (removing) {
            Text(text(R.string.list_remove_title), style = MaterialTheme.typography.titleLarge)
            Text(text(R.string.list_remove_message, media.userPreferredName), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
                Capsule(text(R.string.cancel), !working) { removing = false }
                Capsule(text(R.string.remove), !working, colors.error, colors.onError) { working = true; state.remove(media, ::done) }
            }
            return@Sheet
        }
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(6.dp)) {
            statuses.indices.chunked(3).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    line.forEach { StatusTile(STATUS_ICONS[it], statusName(statuses[it], media), it == status, Modifier.weight(1f)) { status = it } }
                }
            }
        }

        fun reach(number: Int?) {
            progress = number?.toString().orEmpty()
            if (all != null && number == all) status = COMPLETED
        }
        val now = progress.toIntOrNull()
        Amount(text(R.string.progress), (now ?: 0).toFloat() / (all ?: 0).coerceAtLeast(1), all != null && all > 0, { reach((it * (all ?: 0)).roundToInt()) }) {
            Stepper(
                progress, "/ ${all ?: "?"}", canDecrementProgress(now), canIncrementProgress(now, all),
                type = { typed -> if (typed.all(Char::isDigit) && typed.length < 6) reach(typed.toIntOrNull()?.coerceAtMost(all ?: DEFAULT_PROGRESS_MAX)) },
            ) { by ->
                if (by > 0 && status == PLANNING) status = CURRENT
                reach(stepProgressValue(now, by, all))
            }
        }
        if (format == ScoreFormat.POINT_3) Amount(text(R.string.score)) {
            val faces = ScoreFormats.SMILEYS
            Pills(faces.map { it.ifEmpty { text(R.string.none) } to null }, faces.indexOf(score).coerceAtLeast(0)) { score = faces[it] }
        } else {
            val most = ScoreFormats.max(format)
            val value = ScoreFormats.parseInput(score, format) ?: 0.0
            val step = if (ScoreFormats.allowsDecimal(format)) 0.5 else 1.0
            fun show(new: Double) {
                score = ScoreFormats.display(ScoreFormats.toRaw(new.coerceIn(0.0, most), format), format)
            }
            Amount(text(R.string.score), (value / most).toFloat(), true, { show((it * most / step).roundToInt() * step) }) {
                Stepper(
                    score, "/ ${most.toInt()}", value > 0, value < most,
                    type = { typed ->
                        val fits = typed.length <= ScoreFormats.inputLength(format) && (ScoreFormats.allowsDecimal(format) || typed.all(Char::isDigit)) &&
                            ScoreFormats.parseInput(typed, format)?.let { it <= most } == true
                        if (fits) score = typed
                    },
                ) { by -> show(value + by * step) }
            }
        }
        Column {
            val turned by animateFloatAsState(if (more) 180f else 0f, moving())
            Setting(text(R.string.list_editor_more), Modifier.clip(cardShape(8.dp)).clickable(role = Role.Button) { more = !more }) {
                Icon(Icons.Down, contentDescription = null, Modifier.offset(x = 6.dp).size(20.dp).rotate(turned), tint = colors.onSurfaceVariant)
            }
            if (more) {
                Setting(text(R.string.list_private)) { Toggle(private) { private = it } }
                Setting(text(R.string.hide_in_home_screen)) { Toggle(hidden) { hidden = it } }
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            // No edge of its own, so its icon stands where the lines above begin.
            if (mine.status != null) Row(Modifier.height(36.dp).clip(controlShape).clickable(!working, role = Role.Button) { removing = true }.padding(end = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Icon(Icons.Delete, contentDescription = null, Modifier.offset(x = (-3).dp).size(18.dp), tint = colors.error)
                Text(text(R.string.remove), color = colors.error, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.weight(1f))
            Capsule(text(R.string.cancel), !working, onClick = sheet::leave)
            Capsule(text(R.string.save), !working, colors.primary, colors.onPrimary) {
                working = true
                state.save(media, statuses[status], progress.toIntOrNull(), score, private, hidden, ::done)
            }
        }
    }
}

@Composable
private fun SheetHeader(media: Media) = Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    AsyncImage(picture(media.cover, 460, 657), null, Modifier.width(44.dp).aspectRatio(COVER_RATIO).clip(cardShape(8.dp)), contentScale = ContentScale.Crop)
    Text(media.userPreferredName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What it is, how it is set at the end, and below the same as a line to pull, from edge to edge. */
@Composable
private fun Amount(name: String, part: Float = 0f, pulls: Boolean = false, pull: (Float) -> Unit = {}, set: @Composable () -> Unit) = Column {
    Setting(name, content = set)
    val shown by animateFloatAsState(part.coerceIn(0f, 1f), fading())
    if (pulls) Bar(shown, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary, track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), set = pull)
}

@Composable
private fun Setting(name: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Row(modifier.fillMaxWidth().height(40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    content()
}

@Composable
private fun StatusTile(icon: ImageVector, name: String, chosen: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (chosen) colors.primary.copy(alpha = 0.24f) else colors.onSurface.copy(alpha = 0.05f), fading())
    val rim by animateColorAsState(colors.primary.copy(alpha = if (chosen) 0.7f else 0f), fading())
    Column(
        modifier.height(56.dp).clip(cardShape(10.dp)).background(back).border(1.dp, rim, cardShape(10.dp)).selectable(chosen, role = Role.RadioButton, onClick = choose),
        Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, Modifier.pops(chosen, 0.3f).size(18.dp), tint = if (chosen) colors.primary else colors.onSurfaceVariant)
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One line of a box: what it is and, at the end, how it is set. */
@Composable
fun Line(name: String, content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    content()
}

/** Minus, a number that can also be typed, and plus on one piece. With Shift held it goes by ten. */
@Composable
private fun Stepper(value: String, of: String, less: Boolean, more: Boolean, type: (String) -> Unit, step: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val keys = LocalWindowInfo.current.keyboardModifiers
    val by = if (keys.isShiftPressed) 10 else 1
    var turns by remember { mutableIntStateOf(0) }
    Row(Modifier.size(STEPPER_WIDTH, 34.dp).clip(controlShape).background(colors.onSurface.copy(alpha = 0.08f)), verticalAlignment = Alignment.CenterVertically) {
        Sign("−", less) { turns--; step(-by) }
        val style = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface, textAlign = TextAlign.End)
        BasicTextField(value, type, Modifier.rolls(turns).weight(1f), singleLine = true, textStyle = style, cursorBrush = SolidColor(colors.primary)) { field ->
            Box(contentAlignment = Alignment.CenterEnd) {
                if (value.isEmpty()) Text("–", color = colors.onSurfaceVariant, style = style)
                field()
            }
        }
        Text(" $of", Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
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
    Modifier.height(if (LocalFluent.current) 32.dp else 36.dp).clip(controlShape).background(back).then(if (LocalFluent.current) Modifier.border(1.dp, front.copy(alpha = 0.08f), controlShape) else Modifier).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = if (icon == null) 20.dp else 12.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    icon?.let { Icon(it, contentDescription = null, Modifier.size(16.dp), tint = front) }
    Text(words, color = front, style = MaterialTheme.typography.labelLarge)
}

/** A small page over the others, with a [header] from edge to edge. It lies in the middle of what the sidebar leaves free. */
@Composable
fun Sheet(motion: SheetMotion, header: @Composable () -> Unit, widest: Dp = 460.dp, content: @Composable () -> Unit) = Dialog(motion::leave, DialogProperties(usePlatformDefaultWidth = false, scrimColor = Color.Transparent)) {
    LaunchedEffect(motion) { motion.come() }
    val calm = LocalCalm.current
    val colors = MaterialTheme.colorScheme
    val shape = cardShape(24.dp)
    val level = remember { ++openSheets }
    DisposableEffect(Unit) { onDispose { openSheets-- } }
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.5f * motion.shown.value.coerceIn(0f, 1f)) }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = motion::leave)
            .padding(start = (pageStart - 16.dp).coerceAtLeast(16.dp), end = 16.dp, top = 40.dp, bottom = 16.dp),
        Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, LocalSheet provides OpenSheet(level, motion)) {
            Column(
                Modifier.graphicsLayer {
                    alpha = motion.shown.value.coerceIn(0f, 1f)
                    if (!calm) {
                        val scale = 0.92f + 0.08f * motion.shown.value
                        scaleX = scale
                        scaleY = scale
                        translationY = (1f - motion.shown.value) * 32.dp.toPx()
                    }
                }.widthIn(max = widest).fillMaxWidth().clip(shape).background(colors.surfaceContainer).border(1.dp, Color.White.copy(alpha = 0.1f), shape)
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
