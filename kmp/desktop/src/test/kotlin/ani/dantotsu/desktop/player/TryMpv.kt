package ani.dantotsu.desktop.player

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess
import org.jetbrains.skia.Image

internal val SUBTITLES = """
    [Script Info]
    PlayResX: 1920
    PlayResY: 1080
    [V4+ Styles]
    Format: Name, Fontname, Fontsize, PrimaryColour, OutlineColour, BackColour, Bold, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV
    Style: Sign,Helvetica,90,&H0000A5FF,&H00FFFFFF,&H00000000,1,1,6,3,8,10,10,60
    Style: Talk,Helvetica,70,&H00FFFFFF,&H00000000,&H00000000,0,1,4,2,2,10,10,50
    [Events]
    Format: Layer, Start, End, Style, Text
    Dialogue: 0,0:00:00.00,0:01:00.00,Sign,{\frz8}A turned sign
    Dialogue: 0,0:00:00.00,0:01:00.00,Talk,Spoken words
""".trimIndent()

fun main(args: Array<String>) {
    check(Mpv.isThere) { "no libmpv here" }
    val subtitles = File.createTempFile("try", ".ass").apply { writeText(SUBTITLES); deleteOnExit() }
    for ((wide, high) in listOf(2360 to 1328)) {
        val pictures = AtomicInteger()
        val last = AtomicReference<Image>()
        val changes = AtomicInteger()
        val mpv = Mpv(
            mapOf("ao" to "null"), onPicture = { pictures.incrementAndGet(); last.set(it) }, onChange = { _, _ -> changes.incrementAndGet() },
            onLoaded = { println("loaded") }, onEnd = { println("ended: $it") },
        )
        mpv.resize(wide, high)
        mpv.watchNumber("time-pos")
        mpv.command("loadfile", "av://lavfi:testsrc2=size=1920x1080:rate=60", "replace", "-1", "sub-files=${subtitles.path}")
        Thread.sleep(4000)
        val from = pictures.get()
        val dropped = mpv["frame-drop-count"]
        Thread.sleep(4000)
        println("$wide x $high: ${(pictures.get() - from) / 4.0} pictures a second of 60, dropped $dropped then ${mpv["frame-drop-count"]}, at ${mpv["time-pos"]}, $changes changes")
        println("tracks ${mpv["track-list/count"]}, subtitle ${mpv["sid"]}: ${mpv["sub-text"]}")
        File(args[0], "mpv-$wide.png").writeBytes(checkNotNull(last.get().encodeToData()).bytes)
        mpv.command("loadfile", "/no/such/file")
        Thread.sleep(300)
        mpv.close()
        mpv["pause"] = "yes" // must do nothing now
    }
    exitProcess(0)
}
