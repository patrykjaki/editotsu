package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.okHttpClient
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.screens.PlayerScreen
import ani.dantotsu.settings.screens.ReaderScreen
import ani.dantotsu.snackString
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.roundToInt

internal const val SYSTEM_NOTIFICATIONS_KEY = "desktop_system_notifications"

/** Only what already does something here. */
enum class Part(val label: Int, val icon: ImageVector) {
    APPEARANCE(R.string.settings_appearance, Icons.Palette),
    HOME(R.string.home, Icons.Home),
    PLAYER(R.string.settings_player, Icons.Play),
    READER(R.string.settings_reading, Icons.TwoPages),
    EXTENSIONS(R.string.extensions, Icons.Extension),
    SOURCES(R.string.settings_sources, Icons.Source),
    ACCOUNT(R.string.settings_section_account, Icons.Person),
    NOTIFICATIONS(R.string.settings_section_notifications, Icons.Alerts),
    PRIVACY(R.string.settings_section_privacy, Icons.Lock),
    COMMENTS(R.string.comments, Icons.Feed),
    DOWNLOADS(R.string.downloads, Icons.Download),
    DATA(R.string.label_data_storage, Icons.Folder),
    FAQ(R.string.faq, Icons.Help),
    CONTRIBUTORS(R.string.devs, Icons.Person),
    ABOUT(R.string.about, Icons.Info),
}

private val BOX @Composable get() = cardShape(14.dp)

/** Wide: the parts on the left, the chosen one beside them. Narrow, as on a phone: the parts, and each one opens over them. */
@Composable
fun SettingsPage(state: AppState) {
    LaunchedEffect(Unit) { state.artwork = null }
    SourceQuestions()
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = pageStart, end = pageEnd)) {
        var chosen by state::settingsPart
        var words by remember { mutableStateOf("") }
        val calm = LocalCalm.current
        val density = LocalDensity.current
        if (maxWidth >= 640.dp) Row {
            Column(
                Modifier.width(210.dp).padding(top = PAGE_TOP), Arrangement.spacedBy(2.dp),
            ) { Text(text(R.string.settings), Modifier.padding(start = 10.dp, bottom = 16.dp), style = MaterialTheme.typography.headlineMedium)
                SmallField(words, text(R.string.search_settings), Modifier.padding(bottom = 10.dp)) { words = it }
                PartList(38.dp, (chosen ?: Part.APPEARANCE).takeIf { words.isBlank() }) { words = ""; chosen = it }
            }
            AnimatedContent((chosen ?: Part.APPEARANCE).takeIf { words.isBlank() }, Modifier.weight(1f), transitionSpec = { swap(calm, density) }) { part ->
                CompositionLocalProvider(LocalPart provides this) { if (part != null) Details(part, state, back = null) else Found(words, Modifier.padding(start = 32.dp)) }
            }
        } else AnimatedContent(chosen, transitionSpec = { pageChange(if (targetState != null) 1 else -1, calm) }) { part ->
            if (part != null) CompositionLocalProvider(LocalPart provides this) { Details(part, state) { chosen = null } }
            else Column(Modifier.fillMaxSize().padding(top = PAGE_TOP), Arrangement.spacedBy(4.dp)) {
                Text(text(R.string.settings), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.headlineMedium)
                SmallField(words, text(R.string.search_settings), Modifier.padding(bottom = 8.dp)) { words = it }
                if (words.isBlank()) PartList(52.dp, null) { chosen = it } else Found(words, Modifier, top = 0.dp)
            }
        }
    }
}

@Composable
private fun Found(words: String, place: Modifier, top: Dp = PAGE_TOP) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(place).widthIn(max = 720.dp).padding(top = top, bottom = 24.dp)) { FoundSettings(words) }

@Composable
private fun PartList(height: Dp, selected: Part?, choose: (Part) -> Unit) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(selected) {
        val index = selected?.ordinal ?: return@LaunchedEffect
        val layout = list.layoutInfo
        val item = layout.visibleItemsInfo.find { it.index == index }
        if (item == null || item.offset < 0 || item.offset + item.size > layout.viewportEndOffset) list.scrollToItem(index)
    }
    androidx.compose.foundation.lazy.LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(Part.entries.size) { i ->
            val part = Part.entries[i]
            PartRow(part, selected == part, height) { choose(part) }
        }
    }
}

@Composable
private fun PartRow(part: Part, chosen: Boolean, height: Dp, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fluent = LocalFluent.current
    val back by animateColorAsState(if (fluent) colors.onSurface.copy(alpha = if (chosen) 0.07f else 0f) else colors.primary.copy(alpha = if (chosen) 0.24f else 0f), fading())
    Row(
        Modifier.fillMaxWidth().height(height).clip(if (fluent) controlShape else RoundedCornerShape(10.dp)).background(back).then(if (fluent) Modifier.chosenLine(chosen) else Modifier).selectable(chosen, role = Role.Tab, onClick = choose).padding(horizontal = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        SystemIcon(part.icon, Modifier.pops(chosen), if (fluent && !chosen) colors.onSurface else colors.primary)
        Text(text(part.label), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Details(part: Part, state: AppState, back: (() -> Unit)?) {
    val place = Modifier.fillMaxSize().padding(start = if (back == null) 32.dp else 0.dp).widthIn(max = 720.dp)
    // Can be hundreds of lines, so it scrolls by itself.
    if (part == Part.DOWNLOADS) return DownloadsPart(state, place) { PartHeading(part, back) }
    if (part == Part.EXTENSIONS) return ExtensionsPart(state, place) { PartHeading(part, back) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(place).padding(top = PAGE_TOP, bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
        PartHeading(part, back)
        when (part) {
            Part.APPEARANCE -> Appearance(state)
            Part.HOME -> ArrangePart(state)
            Part.PLAYER -> SettingRows(PlayerScreen)
            Part.READER -> SettingRows(ReaderScreen)
            Part.EXTENSIONS, Part.DOWNLOADS -> Unit
            Part.SOURCES -> SettingRows(SourcesHere)
            Part.ACCOUNT -> AccountPart(state)
            Part.NOTIFICATIONS -> NotificationChoice(state)
            Part.PRIVACY -> PrivacyPart(state)
            Part.COMMENTS -> CommentsPart()
            Part.DATA -> SettingRows(DataHere)
            Part.FAQ -> DesktopFaq()
            Part.CONTRIBUTORS -> ContributorList()
            Part.ABOUT -> About()
        }
    }
}

@Composable
private fun PartHeading(part: Part, back: (() -> Unit)?) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    back?.let { Box(Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClick = it), Alignment.Center) { Icon(Icons.Back, text(R.string.back), Modifier.size(18.dp)) } }
    Text(text(part.label), style = MaterialTheme.typography.headlineMedium)
}

@Composable
fun Group(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().then(if (separateRows) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier).card(BOX)) { content() }

/** As on the phone, and in the settings of Windows, each row is a card of its own. GNOME has lines between them. */
val separateRows @Composable get() = LocalMac.current || LocalFluent.current
val ROW_GAP = 2.dp
val ROW_CORNER = 4.dp

/** Between two rows of a [Group]: what is behind the group shows through, also at the small round corners of the two. */
@Composable
fun Divider() {
    if (!separateRows) return HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
    Spacer(Modifier.fillMaxWidth().height(ROW_GAP).drawBehind {
        val round = CornerRadius(ROW_CORNER.toPx())
        val far = 100.dp.toPx()
        val above = Path().apply { addRoundRect(RoundRect(0f, -far, size.width, 0f, bottomLeftCornerRadius = round, bottomRightCornerRadius = round)) }
        val below = Path().apply { addRoundRect(RoundRect(0f, size.height, size.width, size.height + far, topLeftCornerRadius = round, topRightCornerRadius = round)) }
        val gap = Path().apply { addRect(Rect(0f, -round.y, size.width, size.height + round.y)) }
        drawPath(Path.combine(PathOperation.Difference, Path.combine(PathOperation.Difference, gap, above), below), Color.Black, blendMode = BlendMode.Clear)
    })
}

@Composable
internal fun ThemeChoices(state: AppState) {
    val look = state.look
    val names = listOf(R.string.theme_mode_auto, R.string.theme_mode_light, R.string.theme_mode_dark)
    Group {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(16.dp), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
            names.forEachIndexed { mode, name -> ModeTile(text(name), mode, look, Modifier.weight(1f, fill = false)) { state.change(look.copy(mode = mode)) } }
        }
        Divider()
        Themes(look) { state.change(look.copy(theme = it)) }
        if (look.isDark()) {
            Divider()
            Line(text(R.string.oled_theme_variant)) { Toggle(look.black) { state.change(look.copy(black = it)) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Appearance(state: AppState) {
    ThemeChoices(state)
    Group {
        Line(text(R.string.player_scale_zoom), Icons.Search) {
            Steps("${(state.zoom * 100).roundToInt()} %", state.zoom > 0.71f, state.zoom < 1.79f) { state.zoomBy(if (it > 0) 1.1f else 1 / 1.1f) }
        }
        Divider()
        Line(text(R.string.use_system_font), Icons.Font) { Toggle(state.taste.systemFont) { PrefManager.setVal(PrefName.UseSystemFont, it); state.readTaste() } }
    }
    SettingRows(LooksScreen)
    Group {
        var edits by remember { mutableStateOf(false) }
        Line(text(R.string.info_sections), Icons.Info) { Capsule(text(R.string.edit), true) { edits = true } }
        if (edits) TitlePartsSheet(state) { edits = false }
    }
}

/** A theme out of any colour. Until there is one it shows that it could be all of them. */
@Composable
private fun OwnColour(look: Look, dark: Boolean, choose: (Int) -> Unit) {
    val now = Look.ownColour(look.theme)
    var opens by remember { mutableStateOf(false) }
    val color = now?.let { remember(it, dark) { colours(look.theme, dark, look.black, systemColour) } }
    val name = text(R.string.use_custom_theme)
    val wheel = remember { Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, 0.55f, 0.95f) }) }
    Box(
        Modifier.size(36.dp).pops(now != null).border(2.5.dp, color?.primary ?: Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).then(if (color != null) Modifier.background(color.primary) else Modifier.background(wheel))
            .semantics { contentDescription = name }.selectable(now != null, role = Role.RadioButton) { opens = true },
        Alignment.Center,
    ) { Icon(Icons.Palette, contentDescription = null, Modifier.size(16.dp), tint = color?.onPrimary ?: Color.Black.copy(alpha = 0.7f)) }
    if (opens) ColourSheet(name, Color(now ?: PrefManager.getVal(PrefName.CustomThemeInt)), clear = false, { opens = false }) { choose(it.toArgb()) }
}

/** One dot for each theme, in its main colour. The name of the chosen one, or of the one under the mouse, stands beside them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Themes(look: Look, choose: (String) -> Unit) {
    val dark = look.isDark()
    var pointed by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(text(R.string.theme), style = MaterialTheme.typography.titleSmall)
            Text(themeName(pointed ?: look.theme), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        }
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Look.themes.forEach { theme ->
                val chosen = theme == look.theme
                val color = remember(theme, dark, look.black, systemColour) { colours(theme, dark, look.black, systemColour) }
                val mouse = remember { MutableInteractionSource() }
                val over by mouse.collectIsHoveredAsState()
                LaunchedEffect(over) { if (over) pointed = theme else if (pointed == theme) pointed = null }
                val ring by animateColorAsState(if (chosen) color.primary else Color.Transparent, fading())
                Box(
                    Modifier.size(36.dp).pops(chosen).border(2.5.dp, ring, CircleShape).padding(5.dp).clip(CircleShape).background(color.primary).border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), CircleShape)
                        .semantics { contentDescription = themeName(theme) }
                        .selectable(chosen, mouse, LocalIndication.current, role = Role.RadioButton) { choose(theme) },
                    Alignment.Center,
                ) { if (theme == Look.SYSTEM) Icon(Icons.Settings, contentDescription = null, Modifier.size(16.dp), tint = color.onPrimary) }
            }
            OwnColour(look, dark) { choose(Look.own(it)) }
        }
    }
}

/** A small window of the app in the chosen theme. The one that follows the system is half light and half dark. */
@Composable
private fun ModeTile(name: String, mode: Int, look: Look, modifier: Modifier, choose: () -> Unit) {
    val chosen = mode == look.mode
    val light = remember(look.theme, systemColour) { colours(look.theme, dark = false, black = false, systemColour) }
    val dark = remember(look.theme, look.black, systemColour) { colours(look.theme, dark = true, black = look.black, systemColour) }
    val primary = MaterialTheme.colorScheme.primary
    val ring by animateColorAsState(if (chosen) primary else Color.Transparent, fading())
    Column(modifier.widthIn(max = 156.dp).selectable(chosen, remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton, onClick = choose), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        val outer = RoundedCornerShape(13.dp)
        val inner = RoundedCornerShape(9.dp)
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(1.55f).pops(chosen, 0.04f).border(2.5.dp, ring, outer).padding(4.5.dp).clip(inner)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), inner),
        ) {
            if (mode != Look.DARK) smallWindow(light)
            if (mode == Look.DARK) smallWindow(dark)
            if (mode == Look.AUTO) clipRect(left = size.width / 2) { smallWindow(dark) }
        }
        Text(name, color = if (chosen) primary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** The sidebar, a banner that fades into the page, and a row of covers. */
private fun DrawScope.smallWindow(colors: ColorScheme) {
    val one = size.width / 100
    fun box(color: Color, x: Float, y: Float, wide: Float, high: Float, round: Float) =
        drawRoundRect(color, Offset(x * one, y * one), Size(wide * one, high * one), CornerRadius(round * one))
    drawRect(colors.surface)
    drawRect(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.55f), Color.Transparent), endY = 38 * one))
    box(colors.surfaceContainerHigh, 4f, 4f, 24f, size.height / one - 8, 4f)
    box(colors.primary.copy(alpha = 0.5f), 7f, 12f, 18f, 5f, 2f)
    repeat(3) { box(colors.onSurface.copy(alpha = 0.22f), 9f, 21f + it * 6, 13f - it * 2, 2.5f, 1.2f) }
    box(colors.onSurface.copy(alpha = 0.85f), 34f, 24f, 26f, 3.5f, 1.7f)
    listOf(colors.primary, colors.tertiary, colors.secondary, colors.primaryContainer).forEachIndexed { at, color -> box(color, 34f + at * 17, 33f, 14f, 20f, 2.5f) }
}

@Composable
internal fun NotificationChoice(state: AppState) {
    Group {
        Line(text(R.string.anilist), Icons.Alerts) {
            if (state.askingAlerts) Working(24.dp) else Toggle(state.systemAlerts, state::changeSystemAlerts)
        }
    }
}

@Composable
private fun AccountPart(state: AppState) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Group {
        val account = state.account
        if (account == null) Line("AniList") { Capsule(text(R.string.login_with_anilist), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { state.signIn() } }
        else Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            AsyncImage(picture(account.picture, 128, 128), null, Modifier.size(56.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.titleMedium)
                Text("AniList", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Capsule(text(R.string.logout), true, front = MaterialTheme.colorScheme.error) { state.signOut() }
        }
    }
}

@Composable
internal fun HidePrivateRow(state: AppState) {
    var hidePrivate by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.HidePrivate)) }
    Line(text(R.string.hide_private), Icons.Unseen) {
        Toggle(hidePrivate) { on ->
            hidePrivate = on
            PrefManager.setVal(PrefName.HidePrivate, on)
            state.reloadHome()
        }
    }
}

@Composable
internal fun PrivacyPart(state: AppState) {
    var incognito by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.Incognito)) }
    var offlineMode by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.OfflineMode)) }
    var adultOnly by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.AdultOnly)) }
    Group {
        Line(text(R.string.incognito_mode), Icons.Unseen) {
            Toggle(incognito) { on ->
                incognito = on
                PrefManager.setVal(PrefName.Incognito, on)
            }
        }
        Divider()
        Line(text(R.string.offline_mode), Icons.Download) {
            Toggle(offlineMode) { on ->
                offlineMode = on
                state.changeOffline(on)
            }
        }
        Divider()
        HidePrivateRow(state)
        if (Anilist.adult) {
            Divider()
            Line(text(R.string.adult_only_content), Icons.Nsfw) {
                Toggle(adultOnly) { on ->
                    adultOnly = on
                    PrefManager.setVal(PrefName.AdultOnly, on)
                    state.loadRows(Kind.ANIME)
                    state.loadRows(Kind.MANGA)
                    state.reloadHome()
                }
            }
        }
    }
}

@Composable
internal fun CommentsPart() {
    var commentsOn by remember { mutableStateOf(CommentsOptIn.isEnabled()) }
    if (commentsOn) Group {
        Line(text(R.string.comments)) {
            Toggle(commentsOn) { on ->
                CommentsOptIn.setEnabled(on)
                commentsOn = CommentsOptIn.isEnabled()
            }
        }
        Text(text(R.string.comments_button_desc), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    } else CommentsConsent {
        CommentsOptIn.setEnabled(true)
        commentsOn = CommentsOptIn.isEnabled()
    }
}

private val disclaimer = listOf(
    R.string.disclaimer_app_title to R.string.disclaimer_app, R.string.disclaimer_content_title to R.string.disclaimer_content,
    R.string.disclaimer_links_title to R.string.disclaimer_links, R.string.disclaimer_stores_title to R.string.disclaimer_stores,
    R.string.disclaimer_liability_title to R.string.disclaimer_liability, R.string.disclaimer_use_title to R.string.disclaimer_use,
    R.string.disclaimer_contact_title to R.string.disclaimer_contact,
)

@Composable
private fun About() {
    val browser = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<Pair<String, String>?>(null) }
    val currentVersion = System.getProperty("jpackage.app-version") ?: "2.0.0"
    Group {
        Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Text("Editotsu", style = MaterialTheme.typography.headlineMedium)
            Text(text(R.string.version_current, currentVersion), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Divider()
        Line(text(R.string.check_app_updates_desc)) {
            val found = updateInfo
            if (found != null) {
                Capsule(found.first, true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { browser.openUri(found.second) }
            } else {
                Capsule(text(if (checking) R.string.checking_for_update else R.string.extensions_menu_refresh), !checking) {
                    checking = true
                    scope.launch {
                        val latest = withContext(Dispatchers.IO) {
                            runCatching {
                                val body = okHttpClient.newCall(GET("https://api.github.com/repos/patrykjaki/editotsu/releases?per_page=100")).awaitSuccess().use { it.body.string() }
                                desktopUpdate(currentVersion, body)
                            }
                        }
                        checking = false
                        latest.fold(
                            onSuccess = { update ->
                                updateInfo = update
                                if (update == null) snackString(text(R.string.no_update_found))
                            },
                            onFailure = { snackString(text(R.string.failed_to_load)) },
                        )
                    }
                }
            }
        }
        Divider()
        Link("GitHub") { browser.openUri("https://github.com/patrykjaki/editotsu") }
        Divider()
        Link("Discord") { browser.openUri("https://discord.gg/eSbwDzfHSH") }
        Divider()
        Box(Modifier.clickable(role = Role.Button) { reading = true }) { Line(text(R.string.disclaimer)) {} }
    }
    if (reading) Sheet(rememberSheet { reading = false }, {}) {
        Text(text(R.string.disclaimer), style = MaterialTheme.typography.titleLarge)
        disclaimer.forEach { (title, words) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text(title), style = MaterialTheme.typography.titleSmall)
                Text(text(words), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Link(name: String, open: () -> Unit) = Box(Modifier.clickable(role = Role.Button, onClick = open)) {
    Line(name) { Icon(Icons.Browser, contentDescription = null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}
