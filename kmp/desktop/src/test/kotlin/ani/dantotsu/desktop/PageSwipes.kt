package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import java.io.File
import java.time.ZonedDateTime

internal fun pageSwipes(to: File, state: AppState) {
    val numbers = Query.NNUserStatistics(12, 72f, 4f, 120, 6, 8, 1)
    val profile = Query.UserProfile(42, "Reader", "Currently reading", null, null, false,
        isFollower = false, isBlocked = false, favourites = null, statistics = Query.NNUserStatisticTypes(numbers, numbers), siteUrl = "")
    state.profiles[42] = Load.Done(Profile(profile, 3, 5, emptyList(), emptyList()))
    state.stats[42] = Load.Failed("offline")
    var showProfile by mutableStateOf(false)
    var selected by mutableIntStateOf(1)
    val today = ZonedDateTime.now()
    val days = (0..1).associate { i ->
        val at = today.plusDays(i.toLong())
        val title = "Day ${i + 1}"
        val media = Media(anime = Anime(), id = i + 1, name = title, nameRomaji = title,
            userPreferredName = title, isAdult = false, banner = title)
        at.toLocalDate() to listOf(Airing(media, "1", at))
    }
    val scene = ImageComposeScene(840, 620, Density(1f), coroutineContext = Turns) {
        EditotsuTheme(state.look, mac = true) {
            Surface {
                if (showProfile) Column { ProfilePage(state, Opened.Profile(42, "Reader")) } else Column(Modifier.fillMaxSize()) {
                    Pills(listOf("First", "Second", "Third").map { it to null }, selected, Modifier.height(54.dp)) { selected = it }
                    Week(days, state, 0)
                }
            }
        }
    }
    var now = 0L
    fun frames(n: Int) = repeat(n) { Turns.take(); now += 32_000_000; scene.render(now).close(); Thread.sleep(8) }
    fun scroll(y: Float, x: Float, vertical: Float = 0f) {
        scene.sendPointerEvent(PointerEventType.Scroll, Offset(if (y < 54f) 105f else 420f, y), scrollDelta = Offset(x, vertical), timeMillis = now / 1_000_000)
        frames(2)
    }
    fun checkDay(day: Int) {
        frames(36)
        scene.render(now).use { to.resolve("day-$day.png").writeBytes(checkNotNull(it.encodeToData()).bytes) }
        check(state.artwork == "Day $day") { "Expected $day, found ${state.artwork}" }
    }
    try {
        checkDay(1)
        scroll(25f, 0.1f, 2f)
        check(selected == 1)
        repeat(3) { scroll(25f, 1.1f) }
        check(selected == 2)
        frames(9)
        repeat(3) { scroll(25f, -1.1f) }
        check(selected == 1)
        repeat(15) { scroll(350f, 6f) }
        checkDay(2)
        repeat(15) { scroll(350f, -6f) }
        checkDay(1)
        showProfile = true
        frames(30)
        scene.render(now).use { to.resolve("profile.png").writeBytes(checkNotNull(it.encodeToData()).bytes) }
        println("ok: section selector, vertical rejection, calendar next and previous")
    } finally { scene.close() }
}
