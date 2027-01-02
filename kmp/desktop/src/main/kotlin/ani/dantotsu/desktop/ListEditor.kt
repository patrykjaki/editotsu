package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.ScoreFormats
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.anilist.api.ScoreFormat
import ani.dantotsu.connections.anilist.userScoreFormat
import ani.dantotsu.media.DEFAULT_PROGRESS_MAX
import ani.dantotsu.media.ListEdit
import ani.dantotsu.media.Media
import ani.dantotsu.media.canDecrementProgress
import ani.dantotsu.media.canIncrementProgress
import ani.dantotsu.media.formatListEditorDate
import ani.dantotsu.media.stepProgressValue
import ani.dantotsu.media.totalProgress
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateStyle
import java.time.temporal.WeekFields
import java.util.Locale

private const val PLANNING = 0
private const val CURRENT = 1
private const val COMPLETED = 2

/** "Watching", "Reading": what AniList's [status] is called for this kind of title. */
fun statusName(status: String, media: Media): String {
    val index = texts(R.array.status).indexOf(status)
    return texts(if (media.manga != null) R.array.status_manga else R.array.status_anime).getOrNull(index) ?: words(status)
}

private val EDITOR_WIDTH = 460.dp

/** The Android app's editor with all it has. Nothing is sent before "Save". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListEditor(media: Media, mine: Mine, state: AppState, close: () -> Unit) {
    val statuses = remember { texts(R.array.status) }
    val all = media.totalProgress()
    val allVolumes = media.manga?.totalVolumes
    var status by remember { mutableIntStateOf(statuses.indexOf(mine.status).coerceAtLeast(PLANNING)) }
    var progress by remember { mutableStateOf(if (mine.status == null) "" else mine.progress.toString()) }
    var volumes by remember { mutableStateOf(media.userProgressVolumes?.toString().orEmpty()) }
    val format = remember { userScoreFormat() }
    var score by remember { mutableStateOf(ScoreFormats.display(mine.score, format)) }
    var started by remember { mutableStateOf(media.userStartedAt) }
    var finished by remember { mutableStateOf(media.userCompletedAt) }
    var repeats by remember { mutableStateOf(media.userRepeat.toString()) }
    var notes by remember { mutableStateOf(media.notes.orEmpty()) }
    var lists by remember { mutableStateOf(media.inCustomListsOf?.toMap().orEmpty()) }
    var private by remember { mutableStateOf(mine.private) }
    var hidden by remember { mutableStateOf(state.isHidden(media)) }
    // What is set in there isn't hidden.
    var more by remember { mutableStateOf(private || hidden || notes.isNotEmpty() || media.userRepeat > 0 || lists.any { it.value }) }
    var working by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val sheet = rememberSheet(close)
    val colors = MaterialTheme.colorScheme
    fun done(ok: Boolean) {
        working = false
        if (ok) sheet.leave()
    }

    // "Completed" fills in the rest, and another status brings back what was there before.
    var before by remember { mutableStateOf<Before?>(null) }
    fun choose(new: Int) {
        if (new == status) return
        status = new
        if (new == COMPLETED && all != null) {
            before = Before(progress, started, finished)
            progress = all.toString()
            allVolumes?.let { volumes = it.toString() }
            if (started.year == null) started = FuzzyDate().getToday()
            if (finished.year == null) finished = FuzzyDate().getToday()
        } else {
            before?.let { progress = it.progress; started = it.started; finished = it.finished }
            before = null
        }
    }

    Sheet(sheet, { EditorHeader(media, sheet::leave) }, EDITOR_WIDTH) {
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
            // Three beside each other, and two where three long words don't fit.
            val across = if (maxWidth >= 360.dp) 3 else 2
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                statuses.indices.chunked(across).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { StatusChip(statusName(statuses[it], media), it == status, Modifier.weight(1f)) { choose(it) } }
                        repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        fun reach(number: Int?) {
            progress = number?.toString().orEmpty()
            if (all != null && number == all) choose(COMPLETED)
        }
        val progressSet: @Composable (Modifier) -> Unit = { place ->
            Amount(text(R.string.progress), progress, all?.toString() ?: "?", place, canDecrementProgress(progress.toIntOrNull()), canIncrementProgress(progress.toIntOrNull(), all),
                { typed -> if (isNumber(typed)) reach(typed.toIntOrNull()?.coerceAtMost(all ?: DEFAULT_PROGRESS_MAX)) }) { by ->
                val next = stepProgressValue(progress.toIntOrNull(), by, all)
                if (by > 0 && status == PLANNING) choose(CURRENT)
                reach(next)
            }
        }
        val scoreSet: @Composable (Modifier) -> Unit = { place ->
            if (format == ScoreFormat.POINT_3) Named(text(R.string.score), place) {
                val faces = ScoreFormats.SMILEYS
                Pills(faces.map { it.ifEmpty { text(R.string.none) } to null }, faces.indexOf(score).coerceAtLeast(0)) { score = faces[it] }
            } else {
                val most = ScoreFormats.max(format)
                val value = ScoreFormats.parseInput(score, format) ?: 0.0
                val step = if (ScoreFormats.allowsDecimal(format)) 0.5 else 1.0
                Amount(text(R.string.score), score, "${most.toInt()}", place, value > 0, value < most, { typed ->
                    val fits = typed.length <= ScoreFormats.inputLength(format) && (ScoreFormats.allowsDecimal(format) || typed.all(Char::isDigit)) &&
                        ScoreFormats.parseInput(typed, format)?.let { it <= most } == true
                    if (fits) score = typed
                }, Icons.Star) { by -> score = ScoreFormats.display(ScoreFormats.toRaw((value + by * step).coerceIn(0.0, most), format), format) }
            }
        }
        val volumeSet: @Composable (Modifier) -> Unit = { place ->
            Amount(text(R.string.volume_progress), volumes, allVolumes?.toString() ?: "?", place, canDecrementProgress(volumes.toIntOrNull()), canIncrementProgress(volumes.toIntOrNull(), allVolumes),
                { typed -> if (isNumber(typed)) volumes = typed.toIntOrNull()?.coerceAtMost(allVolumes ?: DEFAULT_PROGRESS_MAX)?.toString().orEmpty() }) { volumes = stepProgressValue(volumes.toIntOrNull(), it, allVolumes).toString() }
        }
        BoxWithConstraints {
            val side = maxWidth >= 400.dp
            val sets = if (media.manga == null) listOf(progressSet, scoreSet) else listOf(progressSet, volumeSet, scoreSet)
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // The last of three has the whole width, like all of them in a narrow window.
                sets.chunked(if (side) 2 else 1).forEach { line -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { line.forEach { it(Modifier.weight(1f)) } } }
            }
        }

        var picking by remember { mutableStateOf<Int?>(null) }
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnFilled(picking == 0) { DateCard(R.string.list_sync_field_start, R.string.list_editor_clear_start, started, picking == 0, Modifier.weight(1f), { started = FuzzyDate() }) { picking = if (picking == 0) null else 0 } }
                OnFilled(picking == 1) { DateCard(R.string.list_sync_field_end, R.string.list_editor_clear_finish, finished, picking == 1, Modifier.weight(1f), { finished = FuzzyDate() }) { picking = if (picking == 1) null else 1 } }
            }
            picking?.let { which ->
                key(which) {
                    DayPicker(if (which == 0) started else finished, Modifier.padding(top = 12.dp)) {
                        if (which == 0) started = it else finished = it
                        picking = null
                    }
                }
            }
        }

        Column {
            val turned by animateFloatAsState(if (more) 180f else 0f, moving())
            Row(Modifier.clip(controlShape).clickable(role = Role.Button) { more = !more }.padding(end = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Text(text(R.string.list_editor_more), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Down, contentDescription = null, Modifier.size(20.dp).rotate(turned), tint = colors.primary)
            }
            if (more) Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                Notes(notes) { notes = it }
                Amount(text(R.string.total_repeats), repeats, null, Modifier.fillMaxWidth(0.48f), canDecrementProgress(repeats.toIntOrNull()), true,
                    { typed -> if (isNumber(typed)) repeats = typed }) { repeats = stepProgressValue(repeats.toIntOrNull(), it, null).toString() }
                if (lists.isNotEmpty()) Named(text(R.string.custom_lists)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        lists.forEach { (name, on) -> Mark(name, on, unwanted = false) { lists = lists + (name to !on) } }
                    }
                }
                Column {
                    Setting(text(R.string.list_private)) { Toggle(private) { private = it } }
                    Setting(text(R.string.hide_in_home_screen)) { Toggle(hidden) { hidden = it } }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (mine.status != null) SquishyButton(Icons.Delete, text(R.string.remove), !working, colors.surfaceContainerHighest, colors.error, 44.dp) { removing = true }
            val mouse = remember { MutableInteractionSource() }
            Box(
                Modifier.lifts(mouse).weight(1f).height(44.dp).clip(controlShape).background(colors.primary).clickable(mouse, LocalIndication.current, !working, role = Role.Button) {
                    working = true
                    state.save(
                        media, ListEdit(
                            statuses[status], progress.toIntOrNull(), volumes.toIntOrNull(), null, null, repeats.toIntOrNull(), notes, private, started, finished,
                            lists.filterValues { it }.keys.toList().takeIf { media.inCustomListsOf != null },
                        ), score, hidden, ::done,
                    )
                }, Alignment.Center,
            ) { Text(text(R.string.save), color = colors.onPrimary, style = MaterialTheme.typography.titleSmall) }
        }
    }
}

private class Before(val progress: String, val started: FuzzyDate, val finished: FuzzyDate)

private fun isNumber(typed: String) = typed.all(Char::isDigit) && typed.length < 6

/** Its artwork, with the cover and the name on it. */
@Composable
private fun EditorHeader(media: Media, close: () -> Unit) = Box(Modifier.fillMaxWidth().height(136.dp)) {
    AsyncImage(picture(media.banner ?: media.cover, 920, 340), null, Modifier.fillMaxWidth().height(124.dp).fadesDown(0f to 0.9f, 0.45f to 0.6f, 1f to 0f), contentScale = ContentScale.Crop)
    Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp), Alignment.Bottom) {
        AsyncImage(
            picture(media.cover, 460, 657), null,
            Modifier.width(72.dp).aspectRatio(COVER_RATIO).clip(cardShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentScale = ContentScale.Crop,
        )
        Text(media.userPreferredName, Modifier.weight(1f).padding(bottom = 4.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(32.dp).clip(controlShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)).clickable(role = Role.Button, onClick = close), Alignment.Center) {
        Icon(Icons.Close, text(R.string.close), Modifier.size(16.dp))
    }
}

/** A name over what it is about, as in the whole sheet. */
@Composable
private fun Named(name: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    content()
}

@Composable
private fun Setting(name: String, content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().height(40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    content()
}

@Composable
private fun StatusChip(name: String, chosen: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (chosen) colors.primary else colors.surfaceContainerHighest, fading())
    val front by animateColorAsState(if (chosen) colors.onPrimary else colors.onSurface, fading())
    val corner by animateDpAsState(if (chosen) 18.dp else 10.dp, moving())
    Box(
        modifier.pops(chosen, 0.08f).height(36.dp).clip(if (LocalFluent.current) controlShape else RoundedCornerShape(corner)).background(back)
            .selectable(chosen, role = Role.RadioButton, onClick = choose).padding(horizontal = 8.dp), Alignment.Center,
    ) { Text(name, color = front, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

/** The phone's stepper: two round buttons and between them a number that can be typed. With Shift held it goes by ten. */
@Composable
private fun Amount(
    name: String, value: String, of: String?, modifier: Modifier, less: Boolean, more: Boolean, type: (String) -> Unit, icon: ImageVector? = null, step: (Int) -> Unit,
) = Named(name, modifier) {
    val colors = MaterialTheme.colorScheme
    val by = if (LocalWindowInfo.current.keyboardModifiers.isShiftPressed) 10 else 1
    var turns by remember { mutableIntStateOf(0) }
    val field = remember { FocusRequester() }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        SquishyButton(Icons.Minus, text(R.string.decrease), less) { turns--; step(-by) }
        Row(
            Modifier.weight(1f).height(40.dp).clip(cardShape(14.dp)).background(colors.surfaceContainerHighest)
                .clickable(remember { MutableInteractionSource() }, indication = null) { field.requestFocus() },
            Arrangement.Center, Alignment.CenterVertically,
        ) {
            icon?.let { Icon(it, contentDescription = null, Modifier.padding(end = 6.dp).size(16.dp), tint = colors.primary) }
            val style = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
            BasicTextField(value, type, Modifier.focusRequester(field).rolls(turns).width(IntrinsicSize.Min).widthIn(min = 12.dp), singleLine = true, textStyle = style, cursorBrush = SolidColor(colors.primary)) { inner ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) Text("0", color = colors.onSurfaceVariant, style = style)
                    inner()
                }
            }
            of?.let { Text(" / $it", color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall, maxLines = 1) }
        }
        SquishyButton(Icons.Plus, text(R.string.increase), more) { turns++; step(by) }
    }
}

/** A round one that gives way as on the phone. */
@Composable
fun SquishyButton(
    icon: ImageVector, name: String, possible: Boolean, back: Color = MaterialTheme.colorScheme.secondaryContainer, front: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    size: Dp = 40.dp, press: () -> Unit,
) {
    val mouse = remember { MutableInteractionSource() }
    Box(Modifier.lifts(mouse).size(size).alpha(if (possible) 1f else 0.4f).clip(controlShape).background(back).clickable(mouse, LocalIndication.current, possible, role = Role.Button, onClick = press), Alignment.Center) {
        Icon(icon, name, Modifier.size(20.dp), tint = front)
    }
}

@Composable
private fun DateCard(name: Int, clearing: Int, date: FuzzyDate, open: Boolean, modifier: Modifier, clear: () -> Unit, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (open) colors.secondaryContainer else colors.surfaceContainerHighest, fading())
    Row(modifier.height(56.dp).clip(cardShape(16.dp)).background(back).clickable(role = Role.Button, onClick = press).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val set = !date.isEmpty()
        Column(Modifier.weight(1f)) {
            Text(text(name), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(if (set) formatListEditorDate(date) else text(R.string.list_editor_date_placeholder), color = if (set) colors.onSurface else colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
        if (set) Box(Modifier.size(32.dp).clip(controlShape).clickable(role = Role.Button, onClick = clear), Alignment.Center) { Icon(Icons.Close, text(clearing), Modifier.size(16.dp), tint = colors.onSurfaceVariant) }
    }
}

/** A month to pick a day from. */
@Composable
private fun DayPicker(date: FuzzyDate, modifier: Modifier, pick: (FuzzyDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val today = remember { LocalDate.now() }
    val chosen = remember(date) { runCatching { LocalDate.of(date.year!!, date.month!!, date.day!!) }.getOrNull() }
    var month by remember { mutableStateOf(chosen?.let(YearMonth::from) ?: runCatching { YearMonth.of(date.year!!, date.month!!) }.getOrNull() ?: YearMonth.from(today)) }
    val first = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    Column(modifier.fillMaxWidth().clip(cardShape(16.dp)).background(colors.surfaceContainerHigh).padding(12.dp), Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy")), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
            listOf(-1L to 90f, 1L to -90f).forEach { (way, turn) ->
                Box(Modifier.size(32.dp).clip(controlShape).clickable(role = Role.Button) { month = month.plusMonths(way) }, Alignment.Center) {
                    Icon(Icons.Down, month.plusMonths(way).format(DateTimeFormatter.ofPattern("LLLL")), Modifier.size(20.dp).rotate(turn), tint = colors.onSurfaceVariant)
                }
            }
        }
        Row {
            repeat(7) { Text(first.plus(it.toLong()).getDisplayName(DateStyle.NARROW_STANDALONE, Locale.getDefault()), Modifier.weight(1f), color = colors.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) }
        }
        val before = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
        (0 until before + month.lengthOfMonth()).chunked(7).forEach { week ->
            Row {
                repeat(7) { at ->
                    val day = week.getOrNull(at)?.let { it - before + 1 }?.takeIf { it > 0 }?.let(month::atDay)
                    Box(Modifier.weight(1f), Alignment.Center) {
                        if (day == null) return@Box Box(Modifier.size(32.dp))
                        val on = day == chosen
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(if (on) colors.primary else Color.Transparent).then(if (day == today && !on) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier)
                                .clickable(role = Role.Button) { pick(FuzzyDate(day.year, day.monthValue, day.dayOfMonth)) }, Alignment.Center,
                        ) { Text("${day.dayOfMonth}", color = if (on) colors.onPrimary else colors.onSurface, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Notes(value: String, type: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface)
    BasicTextField(value, type, Modifier.fillMaxWidth(), textStyle = style, cursorBrush = SolidColor(colors.primary), minLines = 2, maxLines = 6) { field ->
        Box(Modifier.clip(cardShape(16.dp)).background(colors.surfaceContainerHighest).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (value.isEmpty()) Text(text(R.string.list_editor_notes), color = colors.onSurfaceVariant, style = style)
            field()
        }
    }
}

/** One line of a box: what it is and, at the end, how it is set. */
@Composable
fun Line(name: String, icon: ImageVector? = null, content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    icon?.let { SystemIcon(it, Modifier.padding(end = 4.dp), MaterialTheme.colorScheme.primary) }
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    content()
}

@Composable
fun Capsule(
    words: String, enabled: Boolean, back: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
    front: Color = MaterialTheme.colorScheme.onSurface, icon: ImageVector? = null, onClick: () -> Unit,
) = Row(
    Modifier.height(if (LocalFluent.current) 32.dp else 36.dp).clip(controlShape).background(back).then(if (LocalFluent.current) Modifier.border(1.dp, rim(front.copy(alpha = 0.08f)), controlShape) else Modifier).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = if (icon == null) 20.dp else 12.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    icon?.let { Icon(it, contentDescription = null, Modifier.size(16.dp), tint = front) }
    Text(words, color = front, style = MaterialTheme.typography.labelLarge)
}

/**
 * A small page over the others, with a [header] from edge to edge. It lies in the middle of what the sidebar leaves free.
 * With [back] a press beside it does nothing and Escape calls [back], for what nobody should lose by accident.
 */
@Composable
fun Sheet(motion: SheetMotion, header: @Composable () -> Unit, widest: Dp = 460.dp, back: (() -> Unit)? = null, content: @Composable () -> Unit) = Dialog(back ?: motion::leave, DialogProperties(usePlatformDefaultWidth = false, scrimColor = Color.Transparent)) {
    LaunchedEffect(motion) { motion.come() }
    val calm = LocalCalm.current
    val colors = MaterialTheme.colorScheme
    val shape = cardShape(24.dp)
    val level = remember { ++openSheets }
    DisposableEffect(Unit) { onDispose { openSheets-- } }
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.5f * motion.shown.value.coerceIn(0f, 1f)) }
            .clickable(remember { MutableInteractionSource() }, indication = null) { if (back == null) motion.leave() }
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
                }.widthIn(max = widest).fillMaxWidth().clip(shape).systemGlass(24.dp, Modifier.background(colors.surfaceContainer)).border(1.dp, rim(Color.White.copy(alpha = 0.1f)), shape)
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
