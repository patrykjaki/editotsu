package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
import kotlin.math.roundToInt

/** Only what already does something here. */
private enum class Part(val label: Int, val icon: ImageVector) {
    APPEARANCE(R.string.settings_appearance, Icons.Palette),
    HOME(R.string.home_layout_show, Icons.Home),
    ACCOUNT(R.string.settings_section_account, Icons.Person),
}

private val BOX = RoundedCornerShape(14.dp)

/** Wide: the parts on the left, the chosen one beside them. Narrow, as on a phone: the parts, and each one opens over them. */
@Composable
fun SettingsPage(state: AppState, top: Dp) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    BoxWithConstraints {
        var chosen by remember { mutableStateOf<Part?>(null) }
        val calm = LocalCalm.current
        if (maxWidth >= 640.dp) Row {
            Column(
                Modifier.width(210.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(start = 10.dp, end = 10.dp, top = top + 12.dp),
                Arrangement.spacedBy(2.dp),
            ) { Part.entries.forEach { PartRow(it, it == (chosen ?: Part.APPEARANCE), 38.dp) { chosen = it } } }
            AnimatedContent(chosen ?: Part.APPEARANCE, Modifier.weight(1f), transitionSpec = { pageChange(0, calm) }) { Details(it, state, top, back = null) }
        } else AnimatedContent(chosen, transitionSpec = { pageChange(if (targetState != null) 1 else -1, calm) }) { part ->
            if (part != null) Details(part, state, top) { chosen = null }
            else Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = top + 16.dp), Arrangement.spacedBy(4.dp)) {
                Text(text(R.string.settings), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.headlineMedium)
                Part.entries.forEach { PartRow(it, false, 52.dp) { chosen = it } }
            }
        }
    }
}

@Composable
private fun PartRow(part: Part, chosen: Boolean, height: Dp, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(colors.primary.copy(alpha = if (chosen) 0.24f else 0f), fading())
    Row(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp)).background(back).selectable(chosen, role = Role.Tab, onClick = choose).padding(horizontal = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(part.icon, contentDescription = null, Modifier.pops(chosen).size(20.dp), tint = colors.primary)
        Text(text(part.label), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Details(part: Part, state: AppState, top: Dp, back: (() -> Unit)?) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = top + 12.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        back?.let { Box(Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClick = it), Alignment.Center) { Icon(Icons.Back, text(R.string.back), Modifier.size(18.dp)) } }
        Text(text(part.label), style = MaterialTheme.typography.headlineMedium)
    }
    when (part) {
        Part.APPEARANCE -> Appearance(state)
        Part.HOME -> HomeRows(state)
        Part.ACCOUNT -> AccountPart(state)
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().clip(BOX).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))) { content() }

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Appearance(state: AppState) {
    val look = state.look
    Group {
        Line(text(R.string.theme_mode)) {
            Pills(listOf(R.string.theme_mode_auto, R.string.theme_mode_light, R.string.theme_mode_dark).map { text(it) to null }, look.mode) { state.change(look.copy(mode = it)) }
        }
        if (look.isDark()) {
            Divider()
            Line(text(R.string.oled_theme_variant)) { Toggle(look.black) { state.change(look.copy(black = it)) } }
        }
        Divider()
        Line(text(R.string.settings_section_covers)) {
            Row(Modifier.height(34.dp).clip(CAPSULE).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)), verticalAlignment = Alignment.CenterVertically) {
                Sign("−", state.coverSize > 0.71f) { state.resizeCovers(1 / 1.1f) }
                Text("${(state.coverSize * 100).roundToInt()} %", style = MaterialTheme.typography.titleSmall)
                Sign("+", state.coverSize < 1.79f) { state.resizeCovers(1.1f) }
            }
        }
    }
    Text(text(R.string.theme), style = MaterialTheme.typography.titleLarge)
    BoxWithConstraints {
        val gap = 12.dp
        // Ten themes: full rows either way.
        val columns = if (maxWidth >= 540.dp) 5 else 2
        val width = (maxWidth - gap * (columns - 1)) / columns
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), maxItemsInEachRow = columns) {
            Look.themes.forEach { Swatch(it, it == look.theme, look, Modifier.width(width - 0.5.dp)) { state.change(look.copy(theme = it)) } }
        }
    }
}

/** A small page in the theme's own colours. */
@Composable
private fun Swatch(theme: String, chosen: Boolean, look: Look, modifier: Modifier, choose: () -> Unit) {
    val dark = look.isDark()
    val colors = remember(theme, dark, look.black) { colours(theme, dark, look.black) }
    val rim by animateColorAsState(if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), fading())
    Column(modifier.pops(chosen, 0.05f).selectable(chosen, role = Role.RadioButton, onClick = choose), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().height(84.dp).clip(BOX).background(colors.surface).border(if (chosen) 2.dp else 1.dp, rim, BOX).padding(10.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.width(34.dp).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(colors.primaryContainer))
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(10.dp).background(colors.primary, CAPSULE))
                Box(Modifier.fillMaxWidth(0.7f).height(8.dp).background(colors.onSurfaceVariant.copy(alpha = 0.6f), CAPSULE))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(colors.secondaryContainer, colors.tertiary, colors.surfaceContainerHighest).forEach { Box(Modifier.size(12.dp).background(it, CircleShape)) }
                }
            }
        }
        Text(themeName(theme), color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun HomeRows(state: AppState) {
    val names = remember { texts(R.array.home_layouts) }
    var shown by remember { mutableStateOf(HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))) }
    var order by remember { mutableStateOf(HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder))) }
    val rows = order.filter { it in names.indices && it != HomeLayoutDefaults.FIXED_INDEX }
    fun reload() {
        if (state.account != null) state.loadHome(quietly = true)
    }
    fun swap(row: Int, other: Int) {
        order = order.map { if (it == row) other else if (it == other) row else it }
        PrefManager.setVal(PrefName.HomeLayoutOrder, order)
        reload()
    }
    Group {
        rows.forEachIndexed { index, row ->
            if (index > 0) Divider()
            Line(names[row]) {
                Way(up = true, rows.getOrNull(index - 1)) { swap(row, it) }
                Way(up = false, rows.getOrNull(index + 1)) { swap(row, it) }
                Toggle(shown[row]) { on ->
                    shown = shown.mapIndexed { place, was -> if (place == row) on else was }
                    PrefManager.setVal(PrefName.HomeLayout, shown)
                    reload()
                }
            }
        }
    }
    Group {
        var private by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.HidePrivate)) }
        Line(text(R.string.hide_private)) {
            Toggle(private) {
                private = it
                PrefManager.setVal(PrefName.HidePrivate, it)
                reload()
            }
        }
    }
}

@Composable
private fun Way(up: Boolean, other: Int?, go: (Int) -> Unit) = Box(
    Modifier.size(32.dp).clip(CircleShape).clickable(other != null, role = Role.Button) { other?.let(go) }, Alignment.Center,
) {
    Icon(
        Icons.Back, if (up) "Move Up" else "Move Down", Modifier.size(14.dp).rotate(if (up) 90f else -90f),
        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (other != null) 0.8f else 0.2f),
    )
}

@Composable
private fun AccountPart(state: AppState) = Group {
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
