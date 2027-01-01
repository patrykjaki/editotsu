package ani.dantotsu.desktop.player

import ani.dantotsu.media.anime.player.MpvSubtitleFonts
import ani.dantotsu.media.anime.player.VideoPipelineConfig
import ani.dantotsu.media.anime.player.VideoPipelineResolver
import java.io.File
import kotlin.math.abs

// The settings of the player, in mpv's words. What they mean comes from the Android app's own files.

private const val COLOURS = "@editotsu_colours"

/** Whole numbers are written without a point: where mpv wants one of those it takes nothing else. */
internal fun Mpv.set(all: Map<String, Any>) = all.forEach { (name, value) -> set(name, "$value".removeSuffix(".0")) }

/** Live: the picture and the sound change while they play. */
internal fun Mpv.wear(config: VideoPipelineConfig) {
    val all = VideoPipelineResolver.resolve(config)
    set(all.syncProperties)
    filter("vf", VideoPipelineResolver.DEBAND_FILTER_NAME, all.debandVfCommand?.takeIf { it.first == "add" }?.second)
    filter("vf", COLOURS, colours(config))
    filter("af", VideoPipelineResolver.NIGHT_MODE_FILTER_NAME, all.nightModeAudioFilter)
}

/** Takes the filter called [name] out and puts [with] in. */
private fun Mpv.filter(kind: String, name: String, with: String?) {
    if (get(kind)?.contains(name.drop(1)) == true) command(kind, "remove", name)
    if (with != null) command(kind, "add", with)
}

/**
 * mpv's own brightness, contrast and so on are work for a graphics card, and here the picture is drawn without one. These
 * filters do the same sums, in the same range.
 */
internal fun colours(config: VideoPipelineConfig): String? = with(config.colorFilter) {
    val eq = listOfNotNull(
        "brightness=${brightness / 100f}".takeIf { brightness != 0 }, "contrast=${(contrast + 100) / 100f}".takeIf { contrast != 0 },
        "saturation=${(saturation + 100) / 100f}".takeIf { saturation != 0 }, "gamma=${Math.exp(Math.log(8.0) * gamma / 100)}".takeIf { gamma != 0 },
    )
    val all = listOfNotNull(
        eq.takeIf { it.isNotEmpty() }?.joinToString(":", "eq="), "hue=h=${hue * 1.8f}".takeIf { hue != 0 }, "unsharp=la=$sharpen".takeIf { abs(sharpen) > 0.001f },
    )
    if (all.isEmpty()) null else "$COLOURS:lavfi=[${all.joinToString(",")}]"
}

/** The Android app's letters for subtitles, where mpv can read them. */
internal fun subtitleFonts(folder: File): File = folder.resolve("fonts").also { fonts ->
    fonts.mkdirs()
    for ((name, file) in FONTS) {
        val to = fonts.resolve(name)
        if (to.length() == 0L) Mpv::class.java.getResourceAsStream("/font/$file")?.use { from -> to.outputStream().use(from::copyTo) }
    }
}

/** What [MpvSubtitleFonts] calls them, and what they are called among the app's own files. */
internal val FONTS = mapOf(
    "Poppins-SemiBold.ttf" to "poppins_semi_bold.ttf", "Poppins-Bold.ttf" to "poppins_bold.ttf", "Poppins.ttf" to "poppins.ttf", "Poppins-Thin.ttf" to "poppins_thin.ttf",
    "Century-Gothic.ttf" to "century_gothic_regular.TTF", "Levenim-MT.ttf" to "levenim_mt_bold.ttf", "Blocky.ttf" to "blocky.ttf",
)
