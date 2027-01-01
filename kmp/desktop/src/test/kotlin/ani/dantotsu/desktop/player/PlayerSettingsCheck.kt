package ani.dantotsu.desktop.player

import ani.dantotsu.media.anime.player.AudioSubtitleSyncConfig
import ani.dantotsu.media.anime.player.ColorFilterConfig
import ani.dantotsu.media.anime.player.DebandConfig
import ani.dantotsu.media.anime.player.DebandMode
import ani.dantotsu.media.anime.player.MpvSubtitleFonts
import ani.dantotsu.media.anime.player.MpvSubtitleStyleMapper
import ani.dantotsu.media.anime.player.ResizeMode
import ani.dantotsu.media.anime.player.SubtitleStyle
import ani.dantotsu.media.anime.player.SubtitleStyleMode
import ani.dantotsu.media.anime.player.VideoPipelineConfig
import ani.dantotsu.media.anime.player.mpvProperties
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image

/** Plays a still picture without sound and measures what each setting does to it. `PlayerSettingsCheckKt <folder>` */
fun main(args: Array<String>) {
    val folder = File(args[0]).apply { mkdirs() }
    val subtitles = folder.resolve("words.srt").apply { writeText("1\n00:00:00,000 --> 00:10:00,000\nSpoken words\n") }
    val last = AtomicReference<Image>()
    val mpv = Mpv(
        mapOf("ao" to "null", "sub-auto" to "no", "sub-fonts-dir" to subtitleFonts(folder).path), onPicture = { last.set(it) }, onChange = { _, _ -> },
        onLoaded = {}, onEnd = { println("ended: $it") },
    )
    mpv.resize(1000, 1000)
    mpv.command("loadfile", "av://lavfi:color=0x805040:size=640x360:rate=30[out0];sine=frequency=300[out1]", "replace", "-1", "sub-files=${subtitles.path}")
    fun picture(name: String): Bitmap {
        Thread.sleep(700)
        val image = last.get()
        folder.resolve("$name.png").writeBytes(checkNotNull(image.encodeToData()).bytes)
        return Bitmap.makeFromImage(image)
    }
    fun Bitmap.at(x: Int, y: Int) = getColor(x, y).let { Triple(it shr 16 and 255, it shr 8 and 255, it and 255) }
    var bad = 0
    fun says(what: String, right: Boolean, seen: Any?) { if (!right) bad++; println("${if (right) "ok " else "BAD"} $what: $seen") }

    Thread.sleep(800)
    val plain = picture("plain").at(500, 400)
    says("nothing changed", mpv["vf"] == "[]" || mpv["vf"].isNullOrEmpty(), plain)
    mpv.set("brightness", "40")
    println("    mpv's own brightness: ${picture("own-brightness").at(500, 400)}")
    mpv.set("brightness", "0")
    fun colour(what: String, colour: ColorFilterConfig, right: (Triple<Int, Int, Int>) -> Boolean) {
        mpv.wear(VideoPipelineConfig(colorFilter = colour))
        picture(what).at(500, 400).let { says(what, right(it), it) }
    }
    colour("brighter", ColorFilterConfig(brightness = 30)) { it.first > plain.first + 30 && it.third > plain.third + 30 }
    colour("no colour", ColorFilterConfig(saturation = -100)) { maxOf(it.first, it.second, it.third) - minOf(it.first, it.second, it.third) < 6 }
    colour("other hue", ColorFilterConfig(hue = 60)) { it.first < plain.first - 15 }
    colour("more gamma", ColorFilterConfig(gamma = 40)) { it.first > plain.first + 15 }
    colour("as before", ColorFilterConfig()) { it == plain }
    mpv.wear(VideoPipelineConfig(deband = DebandConfig(mode = DebandMode.CPU), audioNightMode = true, sync = AudioSubtitleSyncConfig(250, -500, 1.25f, 50)))
    Thread.sleep(300)
    says("deband", "gradfun" in mpv["vf"].orEmpty(), mpv["vf"])
    says("night mode", "dynaudnorm" in mpv["af"].orEmpty(), mpv["af"])
    says("delays", mpv["audio-delay"] == "0.250000" && mpv["sub-delay"] == "-0.500000" && mpv["volume-max"] == "150.000000", listOf(mpv["audio-delay"], mpv["sub-delay"], mpv["sub-speed"], mpv["volume-max"]))
    mpv.wear(VideoPipelineConfig())
    Thread.sleep(300)
    says("both gone", "gradfun" !in mpv["vf"].orEmpty() && "dynaudnorm" !in mpv["af"].orEmpty(), listOf(mpv["vf"], mpv["af"]))
    for ((mode, top) in listOf(ResizeMode.FIT to false, ResizeMode.ZOOM to true, ResizeMode.STRETCH to true, ResizeMode.FIT to false)) {
        mpv.set(mode.mpvProperties())
        picture("size-$mode").at(500, 20).let { says("$mode", (it.first > 20) == top, it) }
    }
    MpvSubtitleFonts.bundledFileNames.forEach { says(it, subtitleFonts(folder).resolve(it).length() > 1000, FONTS[it]) }
    for (index in 0..6) {
        val font = MpvSubtitleFonts.forIndex(index)
        mpv.set(MpvSubtitleStyleMapper.properties(SubtitleStyle(SubtitleStyleMode.CUSTOM, font.family, textColor = 0xFFFFE000.toInt(), fontSizeSp = 34f)))
        picture("font-$index")
    }
    says("margin", mpv["sub-margin-y"] == "${MpvSubtitleStyleMapper.dpToMpvScaledMargin(SubtitleStyle().bottomMarginDp)}", mpv["sub-margin-y"])
    println("$bad bad")
    mpv.close()
    exitProcess(if (bad == 0) 0 else 1)
}
