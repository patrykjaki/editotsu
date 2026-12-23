package ani.dantotsu.media

import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** What holding a cover does. [PrefName.CoverHold] stores the position. */
enum class CoverHold(@param:StringRes val label: Int) {
    EDIT(R.string.cover_hold_edit),
    OPEN(R.string.cover_hold_open),
    COPY(R.string.cover_hold_copy),
    NOTHING(R.string.cover_hold_nothing);

    companion object {
        fun chosen(): CoverHold = entries.getOrElse(PrefManager.getVal(PrefName.CoverHold)) { EDIT }
    }
}
