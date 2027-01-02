package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.settings.AppMode
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.io.File

internal fun accountPanelPreview(to: File, work: File, state: AppState) {
    // Verify shared phone mode rules (nextModeState) and live sync on AppState.
    if (state.incognito) state.toggleMode(AppMode.INCOGNITO)
    if (state.offlineMode) state.toggleMode(AppMode.OFFLINE)
    state.toggleMode(AppMode.INCOGNITO)
    check(state.incognito && !state.offlineMode) { "incognito should be on and offline off" }
    state.toggleMode(AppMode.OFFLINE)
    check(!state.incognito && state.offlineMode) { "offline must turn incognito off" }
    state.toggleMode(AppMode.INCOGNITO)
    check(state.incognito && !state.offlineMode) { "incognito must turn offline off" }

    val avatar = File(work, "avatar-tray.png").apply { writeBytes(testCover(31)) }.absolutePath
    val account = Account("Reader", avatar, null, 240, 120)
    state.put("account", account)
    val titles = (1..4).map { id ->
        val cover = File(work, "tray-poster-$id.png").apply { writeBytes(testCover(31 + id % 3)) }.absolutePath
        Media(anime = Anime(totalEpisodes = 12), id = 800 + id, name = "Flowers After Rain", nameRomaji = "Flowers After Rain", userPreferredName = "Flowers After Rain",
            isAdult = false, status = text(R.string.status_releasing), cover = cover, meanScore = 84)
    }
    state.put("home", Load.Done(listOf(HomeRow("Continue watching", HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING).orEmpty(), titles))))
    state.accountTrayOpen = true

    fun render(name: String, look: Look, system: String, width: Int, height: Int, content: @Composable () -> Unit) {
        val scene = androidx.compose.ui.ImageComposeScene((width * 1.5f).toInt(), (height * 1.5f).toInt(), Density(1.5f)) {
            EditotsuTheme(look, mac = system == "mac", fluent = system == "windows", gtkFont = FontFamily.Default.takeIf { system == "linux" }) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, content = content)
            }
        }
        repeat(20) { scene.render(it * 150_000_000L).close() }
        to.resolve("$name.png").writeBytes(checkNotNull(scene.render(3_000_000_000L).encodeToData()).bytes)
        scene.close()
        println("drew $name")
    }

    val dark = Look("OCEAN", Look.DARK, black = false)
    val light = dark.copy(mode = Look.LIGHT)

    for ((tag, modeLook) in listOf("dark" to dark, "light" to light)) {
        state.change(modeLook)
        // Normal window, Mac and Linux
        render("tray-mac-$tag", modeLook, "mac", 960, 740) {
            val behind = rememberHazeState()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().hazeSource(behind)) { HomePage(state) }
                Sidebar(state, behind)
            }
        }
        render("tray-linux-$tag", modeLook, "linux", 960, 740) {
            val behind = rememberHazeState()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().hazeSource(behind)) { HomePage(state) }
                Sidebar(state, behind)
            }
        }
        // Windows, where the app draws its sidebar itself: over the row, and beside the folded sidebar
        for (size in listOf(1180, 760)) render("tray-windows-$size-$tag", modeLook, "windows", size, 740) {
            CompositionLocalProvider(LocalTitleBar provides TitleBar(ours = true)) { App(state, systemSidebar = false) }
        }
        // Smallest window (640x480) with all sidebar rows shown + tray open: rows must scroll, never overlap or clip tray
        render("tray-small-$tag", modeLook, "mac", 640, 480) {
            val behind = rememberHazeState()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().hazeSource(behind)) { HomePage(state) }
                Sidebar(state, behind)
            }
        }
        // Privacy settings check (with Anilist.adult = true, verifying Incognito + Offline icons match tiles)
        val prevAdult = Anilist.adult
        Anilist.adult = true
        render("privacy-$tag", modeLook, "mac", 760, 420) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text(R.string.settings_section_privacy), style = MaterialTheme.typography.headlineMedium)
                PrivacyPart(state)
            }
        }
        Anilist.adult = prevAdult
    }
    // Sign-out confirm sheet check
    state.confirmingSignOut = true
    state.change(dark)
    render("signout-confirm-dark", dark, "mac", 720, 480) { SignOutConfirmSheet(state) }
    state.change(light)
    render("signout-confirm-light", light, "mac", 720, 480) { SignOutConfirmSheet(state) }
    state.confirmingSignOut = false
    state.accountTrayOpen = false
    // Leave mode prefs clean
    if (state.incognito) state.toggleMode(AppMode.INCOGNITO)
}
