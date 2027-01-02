package ani.dantotsu.desktop.player

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.Round
import ani.dantotsu.desktop.Sheet
import ani.dantotsu.desktop.SheetButtons
import ani.dantotsu.desktop.SheetTitle
import ani.dantotsu.desktop.Windows
import ani.dantotsu.desktop.rememberSheet
import ani.dantotsu.desktop.text
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row as Setting
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen

internal const val PLAY_WITH = "desktop_play_with"
internal const val MPV_PLACE = "desktop_mpv_path"

/** Which program plays videos, for systems where there is a choice. */
internal object OutsideHere : SettingsScreen("outside", R.string.settings_player, R.drawable.ic_round_video_settings_24, R.string.settings_player_desc) {
    override val activity get() = Activity::class.java

    override fun sections() = listOf(
        Section(R.string.desktop_external_player, listOf(
            Setting(
                PLAY_WITH, R.string.desktop_play_videos_in, icon = R.drawable.ic_round_play_circle_24, visible = { Windows.here },
                kind = Kind.Choice({ listOf("Editotsu", "mpv") }, get = { if (InstalledMpv.isWanted) 1 else 0 }, set = { _, which -> InstalledMpv.isWanted = which == 1 }),
            ),
            Setting(
                MPV_PLACE, R.string.desktop_mpv_program, icon = R.drawable.ic_round_folder_24, visible = { Windows.here },
                kind = Kind.Action { _, _ -> }, summaryText = { InstalledMpv.program?.path ?: text(R.string.desktop_mpv_not_found) },
            ),
        )),
    )
}

/** While the video is in another window: what it is doing there, and the same buttons as over a video. */
@Composable
internal fun PlaysOutside(watching: Watching, program: String) = Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
    val colors = MaterialTheme.colorScheme
    val playing = watching.phase == Phase.Playing
    Text(text(R.string.desktop_playing_in, program), color = colors.primary, style = MaterialTheme.typography.titleSmall)
    var pulled by remember { mutableStateOf<Float?>(null) }
    val length = watching.duration.coerceAtLeast(1)
    Bar(pulled ?: (watching.position / length.toFloat()), Modifier.fillMaxWidth(), { on -> if (!on) pulled?.let { watching.seekTo((it * length).toLong()); pulled = null } }, colors.primary, colors.onSurface.copy(alpha = 0.14f), handle = true) { pulled = it }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text("${clock(watching.position)} / ${clock(watching.duration)}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.weight(1f))
        if (watching.neighbour(-1) != null) Round(Icons.Previous, text(R.string.previous), press = watching::previous)
        Round(if (watching.paused) Icons.PlayArrow else Icons.Pause, text(if (watching.paused) R.string.theme_play else R.string.theme_pause), press = watching::togglePause)
        if (watching.neighbour(1) != null) Round(Icons.Next, text(R.string.player_cd_next)) { watching.next() }
        Round(Icons.Close, text(R.string.close), press = watching::leaveOutside)
    }
    if (playing) watching.part?.let { part -> Capsule("${text(R.string.skip)} ${part.name}", true, colors.primary, colors.onPrimary, Icons.Forward) { watching.skip(part) } }
    if (watching.asksToTrack) {
        Text(text(R.string.auto_update), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Capsule(text(R.string.yes), true, colors.primary, colors.onPrimary) { watching.answerTracking(true) }
            Capsule(text(R.string.no), true) { watching.answerTracking(false) }
        }
    }
}

/** Editotsu was told to close while a video still plays in another program. */
@Composable
internal fun LeaveSheet(state: AppState, go: () -> Unit) {
    val sheet = rememberSheet { state.asksToLeave = null }
    val goesOn = state.watching?.goesOnOutside == true
    // It was closed meanwhile.
    LaunchedEffect(goesOn) { if (!goesOn) sheet.leave() }
    val program = state.watching?.outside ?: "mpv"
    Sheet(sheet, {}) {
        SheetTitle(text(R.string.desktop_leave_player_title, program), text(R.string.desktop_leave_player, program))
        SheetButtons(R.string.close, true, sheet::leave) { state.closeAll(); go() }
    }
}
