package ani.dantotsu.media.anime.player

import android.content.Context
import ani.dantotsu.R
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

fun PlayerLook.Companion.pick(context: Context, onChosen: () -> Unit) = ChoiceSheet.single(
    context, context.getString(R.string.player_look), PlayerLook.entries.map { ChoiceOption(context.getString(it.label)) }, chosen().ordinal,
) { index ->
    PrefManager.setVal(PrefName.PlayerLook, index)
    onChosen()
}

fun PlayerSwipes.Companion.pick(context: Context, onChosen: () -> Unit) = ChoiceSheet.single(
    context, context.getString(R.string.player_swipes), PlayerSwipes.entries.map { ChoiceOption(context.getString(it.label)) }, chosen().ordinal,
) { index ->
    PrefManager.setVal(PrefName.PlayerSwipes, index)
    onChosen()
}
