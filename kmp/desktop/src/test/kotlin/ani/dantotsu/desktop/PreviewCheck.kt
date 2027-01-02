package ani.dantotsu.desktop

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.input.key.*
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import java.io.File

@OptIn(InternalComposeUiApi::class)
internal fun previewCheck(to: File, state: AppState) {
    val title = "The Last Train to the Coast"
    val poster = to.resolve("poster.png").apply { writeBytes(testCover(32)) }
    val media = Media(id = 1234567, anime = Anime(totalEpisodes = 12), name = title, nameRomaji = title,
        userPreferredName = title, isAdult = false, meanScore = 86, cover = poster.toURI().toString(),
        description = "When the last train stops in a town missing from every timetable, two friends set out to find their way home before sunrise.")
    var opened = 0
    val space = KeyEvent(Key.Spacebar, KeyEventType.KeyDown)
    check(!state.previewKey(space))
    val mouse = MutableInteractionSource()
    val scene = ImageComposeScene(320, 420, Density(1f), coroutineContext = Turns) {
        CompositionLocalProvider(LocalApp provides state) {
            Box(Modifier.fillMaxSize().previewCover(media, mouse) { opened++ }.hoverable(mouse))
        }
    }
    fun frames(start: Int) = repeat(8) {
        Turns.take()
        scene.render((it + start) * 16_666_667L).close()
    }
    frames(0)
    scene.sendPointerEvent(PointerEventType.Move, Offset(140f, 160f))
    frames(8)
    check(!state.previewKey(KeyEvent(Key.Spacebar, KeyEventType.KeyUp)))
    check(!state.previewKey(KeyEvent(Key.Spacebar, KeyEventType.KeyDown, isCtrlPressed = true)))
    check(state.previewKey(space) && opened == 0 && !state.previewKey(space))
    val target = checkNotNull(state.preview)
    check(target.media == media)
    scene.close()
    check(state.pointedCover == null)
    target.open()
    check(opened == 1)
    println("ok: quick preview, space and open")
}
