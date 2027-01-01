package ani.dantotsu.settings.screens

import android.content.Context
import ani.dantotsu.R
import ani.dantotsu.media.anime.player.upscaler.UpscalerProvider
import ani.dantotsu.settings.rows.SettingsHost

@Suppress("UNUSED_PARAMETER")
internal object UpscalerMenu {
    fun currentLabel(context: Context, provider: UpscalerProvider?): String = context.getString(R.string.deband_off)

    fun show(host: SettingsHost, provider: UpscalerProvider?) = Unit
}
