package ani.dantotsu.media.anime.player

import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** How the player looks. [PrefName.PlayerLook] stores the position. */
enum class PlayerLook(
    @param:StringRes val label: Int,
    /** A wavy seekbar, a play button on a changing shape, pills behind the icons and springs ([LivelyControls]). */
    val lively: Boolean,
) {
    MODERN(R.string.player_look_modern, lively = true),
    ORIGINAL(R.string.player_look_original, lively = false);

    companion object {
        fun chosen(): PlayerLook = entries.getOrElse(PrefManager.getVal(PrefName.PlayerLook)) { MODERN }

        /**
         * The look the open player is dressed in. Its buttons, seekbar and springs all go by this and
         * [PlayerDress] changes it, so a new choice never mixes the two.
         */
        var worn: PlayerLook = MODERN
            private set

        fun wearChosen() {
            worn = chosen()
        }
    }
}
