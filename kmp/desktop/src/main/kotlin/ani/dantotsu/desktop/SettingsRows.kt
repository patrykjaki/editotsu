package ani.dantotsu.desktop

import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.appcompat.app.AppCompatActivity
import android.view.ViewGroup
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.desktop.player.Bar
import ani.dantotsu.desktop.player.FONTS
import ani.dantotsu.media.anime.player.MpvSubtitleFonts
import ani.dantotsu.media.anime.player.MpvSubtitleStyleMapper
import ani.dantotsu.media.anime.player.SubtitleStylingStore
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.RowView
import ani.dantotsu.settings.rows.ScreenItem
import ani.dantotsu.settings.rows.ScreenItems
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsIndex
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.titleText
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlin.math.roundToInt
import ani.dantotsu.settings.rows.Row as Setting

// The settings of the Android app, from its own lists, drawn for a window: what it is on the left, what it is set to on the right.

/** What a list of settings asks for. After each change everything on the page is read again. */
class RowsHost(private val changed: () -> Unit = {}) : SettingsHost {
    override val activity = AppCompatActivity(checkNotNull(currContext()))
    var turn by mutableIntStateOf(0)
        private set

    override fun refresh() {
        turn++
        changed()
    }
}

@Composable
private fun rememberHost(): RowsHost {
    val state = LocalApp.current
    return remember { RowsHost { state?.readTaste() } }
}

/** All of [screen] that works on a computer. */
@Composable
fun SettingRows(screen: SettingsScreen) = SettingRows(screen, screen::sections, Setting::isHere)

/** What [sections] has now, as far as it [fits]. [of] tells one list from another. */
@Composable
fun SettingRows(of: Any, sections: () -> List<Section>, fits: (Setting) -> Boolean = { true }) {
    val host = rememberHost()
    var expanded by remember(of) { mutableStateOf(emptySet<Int>()) }
    val items = host.turn.let { ScreenItems.build(sections(), expanded) { fits(it) && it.visible() } }
    // A heading and what belongs to it.
    val groups = buildList<Pair<ScreenItem.Header?, MutableList<ScreenItem>>> {
        items.forEach { if (it is ScreenItem.Header) add(it to mutableListOf()) else (lastOrNull() ?: (null to mutableListOf<ScreenItem>()).also(::add)).second += it }
    }
    groups.forEach { (heading, rows) ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            heading?.let { RowsHeading(it.label?.toString() ?: text(it.title)) }
            Group {
                Column(Modifier.animateContentSize(fading())) {
                    rows.forEachIndexed { index, item ->
                        if (index > 0) Divider()
                        when (item) {
                            is ScreenItem.RowItem -> SettingRow(item.row, host)
                            is ScreenItem.More -> More(item) { expanded = if (item.expanded) expanded - item.section else expanded + item.section }
                            is ScreenItem.Header -> Unit
                        }
                    }
                }
            }
        }
    }
}

/** What fits [words], from everywhere in the settings. Each one can be changed right where it is found. */
@Composable
fun FoundSettings(words: String) {
    val host = rememberHost()
    val hits = remember(words) { SettingsIndex.search(host.activity, words).filter { it.entry.row.isHere && it.entry.row.kind !is Kind.Custom } }
    val state = LocalApp.current
    if (state != null) {
        fun matches(vararg labels: Int) = labels.any { text(it).contains(words.trim(), ignoreCase = true) }
        val notifications = matches(
            R.string.settings_section_notifications,
            R.string.subscriptions,
            R.string.subscriptions_checking_time,
            R.string.view_subscriptions,
            R.string.import_anilist_lists_to_subscriptions,
            R.string.import_anilist_statuses_to_subscriptions,
            R.string.anilist_notification_filters,
            R.string.hide_notification_dot,
            R.string.anilist_notifications_interval,
            R.string.comment_notifications_interval,
        )
        val discord = matches(R.string.discord_rich_presence, R.string.discord_rich_presence_desc, R.string.desktop_discord_hide_adult)
        val privacy = matches(R.string.settings_section_privacy, R.string.offline_mode, R.string.incognito_mode, R.string.rescue_mode, R.string.hide_private, R.string.adult_only_content, R.string.app_lock)
        val comments = matches(R.string.comments)
        if (notifications) { RowsHeading(text(R.string.settings_section_notifications)); NotificationsPart(state) }
        if (discord) { RowsHeading(text(R.string.discord_rich_presence)); DiscordPresenceSettings() }
        if (privacy) { RowsHeading(text(R.string.settings_section_privacy)); PrivacyPart(state) }
        if (comments) CommentsPart()
        if (hits.isEmpty() && (notifications || discord || privacy || comments)) return
    }
    if (hits.isEmpty()) return Text(text(R.string.no_settings_found), Modifier.padding(start = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    Group {
        hits.forEachIndexed { index, hit ->
            if (index > 0) Divider()
            // Everything here is from the settings, so the way begins after that.
            key(hit.entry.row.id) { SettingRow(hit.entry.row, host, hit.breadcrumbs.substringAfter(" > ")) }
        }
    }
}

@Composable
fun RowsHeading(words: String) = Text(words, Modifier.padding(start = 4.dp, top = 8.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)

@Composable
private fun More(item: ScreenItem.More, press: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button, onClick = press).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    val color = MaterialTheme.colorScheme.primary
    Icon(Icons.Down, contentDescription = null, Modifier.size(22.dp).rotate(if (item.expanded) 180f else 0f), tint = color)
    Text(if (item.expanded) text(R.string.settings_fewer) else count(R.plurals.settings_more, item.count), color = color, style = MaterialTheme.typography.labelLarge)
}

/** One setting with its icon, as on the phone. [place] says where it is from when it stands among others. */
@Composable
fun SettingRow(row: Setting, host: RowsHost, place: String? = null) {
    host.turn
    val enabled = row.enabled()
    val kind = row.kind
    if (kind is Kind.Custom) return Custom(row)
    val context = host.activity
    val color = COLOURS[row.id]
    var asked by remember { mutableStateOf<ChoiceSheet.Question?>(null) }
    val second = place ?: row.summaryText?.invoke()?.toString() ?: (kind as? Kind.Choice)?.details?.invoke(context)?.getOrNull(kind.get()) ?: row.summary?.let { text(it) }
    BoxWithConstraints(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f)) {
        // Several buttons beside each other need a line of their own where it is narrow.
        val under = maxWidth < 560.dp && (kind is Kind.Segmented || kind is Kind.Slider)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Box(Modifier.size(22.dp)) { row.icon?.let(Icons::of)?.let { Icon(it, contentDescription = null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary) } }
                Column(Modifier.weight(1f)) {
                    Text(row.titleText(context).toString(), style = MaterialTheme.typography.bodyLarge)
                    second?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                }
                if (!under) Control(row, host, enabled, tight = false) { asked = it }
            }
            if (under) Box(Modifier.padding(start = 38.dp)) { Control(row, host, enabled, this@BoxWithConstraints.maxWidth < 400.dp) { asked = it } }
        }
    }
    if (color != null) return
    asked?.let { question -> Several(question) { asked = null; host.refresh() } }
}

@Composable
private fun Control(row: Setting, host: RowsHost, enabled: Boolean, tight: Boolean, ask: (ChoiceSheet.Question) -> Unit) {
    val context = host.activity
    when (val kind = row.kind) {
        is Kind.Switch -> Toggle(kind.get()) { if (enabled) { kind.set(host, it); host.refresh() } }
        is Kind.Choice -> {
            val names = kind.labels(context)
            if (enabled) Picker(names, kind.get()) { kind.set(host, it); host.refresh() } else Shown(names.getOrElse(kind.get()) { "" })
        }
        is Kind.Segmented -> {
            val names = kind.options.map { it.text(context) }
            fun set(at: Int) { if (enabled && !kind.options[at].locked) { kind.set(host, at); host.refresh() } }
            val icons = kind.options.map { one -> one.icon?.let(Icons::of) }
            val long = names.sumOf { it.length + if (tight) 4 else 0 } > if (tight) 30 else 42
            if (long && tight && null !in icons) Unfolded(names, icons.filterNotNull(), kind.get(), ::set)
            // Long words belong in a menu.
            else if (long) Picker(names, kind.get(), choose = ::set) else {
                Box(Modifier.clip(controlShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(2.dp)) { Pills(names.map { it to null }, kind.get().coerceAtMost(names.lastIndex), choose = ::set) }
            }
        }
        is Kind.Slider -> Row(verticalAlignment = Alignment.CenterVertically) {
            val value = kind.get()
            Text(kind.format(context, value), Modifier.width(64.dp).padding(end = 12.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Bar((value - kind.from) / (kind.to - kind.from), Modifier.width(180.dp), color = MaterialTheme.colorScheme.primary, track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), handle = true) { part ->
                val new = (kind.from + (part * (kind.to - kind.from) / kind.step).roundToInt() * kind.step).coerceIn(kind.from, kind.to)
                if (enabled && new != kind.get()) { kind.set(host, new); host.refresh() }
            }
        }
        is Kind.Stepper -> Steps(kind.format(context, kind.get()), enabled && kind.get() > kind.from, enabled && kind.get() < kind.to) { way ->
            // From a whole number of steps again, as adding up small parts drifts away.
            val at = ((kind.get() - kind.from) / kind.step).roundToInt() + way
            kind.set(host, (kind.from + at * kind.step).coerceIn(kind.from, kind.to))
            host.refresh()
        }
        is Kind.Action -> COLOURS[row.id]?.let { key -> ColourDot(key, row, host) } ?: DOES[row.id]?.let { Does(row.id, it) } ?: number(row, kind, host)?.let { NumberField(it) { host.refresh() } } ?: Asks(row, kind, host, enabled, ask)
        is Kind.Custom -> Unit
    }
}

private fun number(row: Setting, kind: Kind.Action, host: RowsHost) = if (row.id in TYPED) SourcesHere.numberOf { kind.onClick?.invoke(host, NoView) } else null

/** What is chosen, with a click opening the rest: as a menu, or as a small page where several can be on. */
@Composable
private fun Asks(row: Setting, kind: Kind.Action, host: RowsHost, enabled: Boolean, ask: (ChoiceSheet.Question) -> Unit) {
    val now = kind.value(host.activity).orEmpty()
    fun question(): ChoiceSheet.Question? {
        kind.onClick?.invoke(host, NoView)
        return ChoiceSheet.question.value.also { ChoiceSheet.question.value = null }
    }
    if (!enabled) return Shown(now)
    // Asked before it is opened, as a menu has to know what is in it.
    val one = remember(host.turn, row.id) { question() }
    if (one == null || one.several) return Shown(now) { question()?.let(ask) }
    Picker(one.options.map { it.label.toString() }, one.chosen.first()) { one.choose(setOf(it)); host.refresh() }
}

@Composable
private fun Shown(words: String, press: (() -> Unit)? = null) = Row(
    Modifier.heightIn(min = 36.dp).clip(controlShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).then(if (press != null) Modifier.clickable(role = Role.Button, onClick = press) else Modifier).padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    Text(words, Modifier.widthIn(max = 240.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (press != null) Icon(Icons.Down, contentDescription = null, Modifier.size(20.dp).rotate(-90f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Less and more, with what it is now between them. */
@Composable
fun Steps(value: String, less: Boolean, more: Boolean, step: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    SquishyButton(Icons.Minus, text(R.string.decrease), less, size = 32.dp) { step(-1) }
    Text(value, Modifier.widthIn(min = 72.dp).padding(horizontal = 8.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    SquishyButton(Icons.Plus, text(R.string.increase), more, size = 32.dp) { step(1) }
}

private object NoView : RowView {
    override fun setValue(text: CharSequence?) = Unit
    override val extra: ViewGroup get() = error("no views here")
}

/** Several of many, each one on or off at once. */
@Composable
private fun Several(question: ChoiceSheet.Question, close: () -> Unit) = Sheet(rememberSheet(close), {}) {
    var on by remember { mutableStateOf(question.chosen) }
    Text(question.title.toString(), style = MaterialTheme.typography.titleLarge)
    Options(question.options.indices.toList(), { it in on }, first = question.options.size) { index ->
        Mark(question.options[index].label.toString(), index in on, unwanted = false) {
            on = if (index in on) on - index else on + index
            question.choose(on)
        }
    }
}

/** Colours are chosen in a window of their own; here is what is chosen now. */
private val COLOURS = listOf(PrefName.PrimaryColor, PrefName.SecondaryColor, PrefName.SubBackground).associateBy { it.name }

@Composable
private fun ColourDot(key: PrefName, row: Setting, host: RowsHost) {
    var opens by remember { mutableStateOf(false) }
    val color = Color(PrefManager.getVal<Int>(key))
    Dot(color, row.titleText(host.activity).toString()) { opens = true }
    if (opens) ColourSheet(row.titleText(host.activity).toString(), color, clear = true, { opens = false }) { PrefManager.setVal(key, it.value.shr(32).toInt()); host.refresh() }
}

/** A see-through colour lies on squares, so one can see that it is one. */
@Composable
fun Dot(color: Color, name: String, press: () -> Unit) = Box(
    Modifier.size(34.dp).clip(CircleShape).then(if (color.alpha < 1f) Modifier.squares() else Modifier).background(color).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).clickable(role = Role.Button, onClick = press).semantics { contentDescription = name },
)

@Composable
private fun Custom(row: Setting) { if (row.id == "sub_preview") SubtitlePreview() }

/** The lower part of a video with a line in it, drawn with the same numbers that mpv gets. */
@Composable
private fun SubtitlePreview() = BoxWithConstraints(
    Modifier.fillMaxWidth().padding(12.dp).height(150.dp).clip(cardShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF33415C), Color(0xFF7D6B7D), Color(0xFFD9A98C)))), Alignment.BottomCenter,
) {
    val style = SubtitleStylingStore.custom()
    val font = MpvSubtitleFonts.forIndex(PrefManager.getVal(PrefName.Font))
    val family = remember(font) { FontFamily(Font("font/${FONTS.getValue(font.fileName)}")) }
    // mpv counts as if the video were 720 high.
    val one = maxWidth * 9 / 16 / 720
    fun size(points: Float) = (one.value * points)
    val letters = TextStyle(fontFamily = family, fontSize = size(MpvSubtitleStyleMapper.spToMpvScaledSize(style.fontSizeSp) * 0.72f).sp, textAlign = TextAlign.Center)
    val words = text(R.string.sub_text_example)
    Box(Modifier.padding(bottom = size(MpvSubtitleStyleMapper.dpToMpvScaledMargin(style.bottomMarginDp).toFloat()).dp).background(Color(style.backgroundColor)).padding(horizontal = 4.dp)) {
        val edge = size(MpvSubtitleStyleMapper.strokeToMpvBorder(style.borderWidth).toFloat() * 2)
        if (edge > 0) Text(words, color = Color(style.borderColor), style = letters.copy(drawStyle = Stroke(with(androidx.compose.ui.platform.LocalDensity.current) { edge.dp.toPx() }, join = StrokeJoin.Round)))
        Text(words, color = Color(style.textColor), style = letters)
    }
}

/** As in the phone's navigation bar: all are icons, and the chosen one has its name beside it. */
@Composable
private fun Unfolded(names: List<String>, icons: List<ImageVector>, chosen: Int, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.clip(controlShape).background(colors.onSurface.copy(alpha = 0.06f)).padding(2.dp)) {
        icons.forEachIndexed { index, icon ->
            val on = index == chosen
            val back by animateColorAsState(if (on) colors.secondaryContainer else Color.Transparent, fading())
            val front = if (on) colors.onSecondaryContainer else colors.onSurfaceVariant
            Row(
                Modifier.height(34.dp).clip(controlShape).background(back).semantics { selected = on }.clickable(role = Role.RadioButton) { choose(index) }.padding(horizontal = 8.dp),
                Arrangement.Center, Alignment.CenterVertically,
            ) {
                Icon(icon, names[index].takeIf { !on }, Modifier.size(20.dp), tint = front)
                AnimatedVisibility(on, enter = expandHorizontally(moving()) + fadeIn(fading()), exit = shrinkHorizontally(fading()) + fadeOut(fading())) {
                    Text(names[index], Modifier.padding(start = 7.dp), color = front, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}
