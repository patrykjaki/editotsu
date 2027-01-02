package ani.dantotsu.linux

import java.net.URI
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import org.gnome.gdk.Paintable
import org.gnome.gdk.Texture
import org.gnome.glib.GLib
import org.gnome.graphene.Rect as Place
import org.gnome.graphene.Size
import org.gnome.gtk.Align
import org.gnome.gtk.Box
import org.gnome.gtk.Image as Icon
import org.gnome.gtk.Orientation
import org.gnome.gtk.Picture
import org.gnome.gtk.Snapshot
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect

/** Covers the size of a list's row. Each is fetched once and kept for a while, as the same titles come back with every letter typed. */
class SmallCovers {
    private val ready = object : LinkedHashMap<String, Texture>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Texture>) = size > MOST
    }
    private val workers = Executors.newFixedThreadPool(4) { Thread(it, "linux-covers").apply { isDaemon = true } }

    /** Takes the same room with a cover and without one: until it is there, and where there is none, [icon] stands in its place. */
    fun widget(icon: String, cover: String?, scale: Double): Box {
        val stand = Icon.fromIconName(icon).apply { setHalign(Align.CENTER); setHexpand(true) }
        val box = Box(Orientation.HORIZONTAL, 0).apply {
            setSizeRequest(WIDE, if (cover == null) -1 else HIGH)
            append(stand)
            // Or the icon in it would push the words away.
            setHexpand(false)
        }
        if (cover == null) return box
        fun show(texture: Texture) {
            box.remove(stand)
            box.append(Picture.forPaintable(laid(texture)).apply { setValign(Align.CENTER) })
        }
        val key = "$scale $cover"
        ready[key]?.let { show(it); return box }
        workers.execute {
            val texture = runCatching { small(fetch(cover), scale.toFloat()) }.getOrNull() ?: return@execute
            GLib.idleAddOnce { ready[key] = texture; show(texture) }
        }
        return box
    }

    private fun fetch(url: String): ByteArray = URI(url).toURL().openConnection().apply { connectTimeout = WAIT_MS; readTimeout = WAIT_MS }.getInputStream().use { it.readBytes() }

    /** Made exactly as big as the screen shows it. GTK alone would leave out most of a large cover's pixels. */
    private fun small(file: ByteArray, scale: Float): Texture {
        val (wide, high) = (WIDE * scale).roundToInt() to (HIGH * scale).roundToInt()
        return Image.makeFromEncoded(file).use { cover ->
            val whole = maxOf(wide / cover.width.toFloat(), high / cover.height.toFloat())
            val from = Rect.makeXYWH((cover.width - wide / whole) / 2, (cover.height - high / whole) / 2, wide / whole, high / whole)
            val to = Rect.makeWH(wide.toFloat(), high.toFloat())
            PlainPainter("").paint(wide, high) {
                it.clipRRect(RRect.makeXYWH(0f, 0f, to.width, to.height, ROUND * scale), true)
                it.drawImageRect(cover, from, to, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
            }
        }
    }

    private fun laid(texture: Texture): Paintable? =
        Snapshot().apply { appendTexture(texture, Place().init(0f, 0f, WIDE.toFloat(), HIGH.toFloat())) }.toPaintable(Size(WIDE.toFloat(), HIGH.toFloat()))

    private companion object {
        const val WIDE = 32
        const val HIGH = 46
        const val ROUND = 5f
        const val MOST = 80
        const val WAIT_MS = 10_000
    }
}
