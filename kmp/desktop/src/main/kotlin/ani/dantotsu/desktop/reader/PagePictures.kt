package ani.dantotsu.desktop.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.unit.IntSize
import ani.dantotsu.media.manga.mangareader.PageBorders
import ani.dantotsu.media.manga.mangareader.cappedPageSize
import ani.dantotsu.parsers.MangaImage
import java.util.IdentityHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Codec
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

/** The longest side that graphics cards of computers can draw at once. */
private const val LONGEST = 16_384
private const val SMALL_WIDTH = 180
private const val AT_ONCE = 3
private const val AGAIN_MS = 350L

/** One page's picture. Its [size] stays known when the picture is let go, so nothing on screen moves. */
class PagePicture {
    var size by mutableStateOf<IntSize?>(null)
        internal set
    var picture by mutableStateOf<ImageBitmap?>(null)
        internal set
    var small by mutableStateOf<ImageBitmap?>(null)
        internal set
    var failed by mutableStateOf(false)
        internal set

    /** As the source sent it. */
    var file: ByteArray? = null
        internal set
    internal var shown = 0
    internal var loads: Job? = null
}

/** The pictures of the pages around the one that is read. What is further away is let go, but not its file. */
class PagePictures(private val scope: CoroutineScope, private val load: suspend (MangaImage) -> ByteArray?) {
    private val all = IdentityHashMap<MangaImage, PagePicture>()
    private val few = Semaphore(AT_ONCE)
    private var near: List<MangaImage> = emptyList()

    /** How much of plain paper around a page may differ from white and still go; null keeps it. */
    private var crops: Int? = null

    fun of(image: MangaImage): PagePicture = synchronized(all) { all.getOrPut(image) { PagePicture() } }

    /** These are needed soon, the first one first. */
    fun want(images: List<MangaImage>) {
        near = images
        images.forEach(::bring)
        synchronized(all) { all.filter { (image, page) -> page.shown == 0 && images.none { it === image } }.values }.forEach { it.picture = null }
    }

    /** It is on screen until [leaves]. */
    fun appears(image: MangaImage) {
        of(image).shown++
        bring(image)
    }

    fun leaves(image: MangaImage) {
        val page = of(image)
        if (--page.shown == 0 && near.none { it === image }) page.picture = null
    }

    /** Only the small picture is needed. */
    fun preview(image: MangaImage) = bring(image, small = true)

    fun retry(image: MangaImage) {
        of(image).failed = false
        bring(image)
    }

    fun crop(threshold: Int?) {
        if (crops == threshold) return
        crops = threshold
        val old = synchronized(all) { all.toList() }
        old.forEach { (_, page) -> page.loads?.cancel(); page.loads = null; page.picture = null; page.small = null }
        old.forEach { (image, page) -> if (page.shown > 0) bring(image) }
        want(near)
    }

    /** The chapters of [kept] stay. */
    fun keepOnly(kept: List<MangaImage>) {
        val stays = IdentityHashMap<MangaImage, Unit>().apply { kept.forEach { put(it, Unit) } }
        synchronized(all) { all.keys.filter { it !in stays && all[it]?.shown == 0 }.forEach { all.remove(it)?.loads?.cancel() } }
    }

    fun close() = synchronized(all) {
        all.values.forEach { it.loads?.cancel() }
        all.clear()
    }

    private fun bring(image: MangaImage, small: Boolean = false) {
        val page = of(image)
        synchronized(page) {
            if (page.failed || (if (small) page.small else page.picture) != null || page.loads?.isActive == true) return
            page.loads = scope.launch(Dispatchers.IO) {
                few.withPermit {
                    val file = page.file ?: load(image) ?: run { delay(AGAIN_MS); load(image) }
                    val made = file?.let { decode(it, crops) }
                    if (made == null) { page.failed = true; return@withPermit }
                    page.file = file
                    page.size = IntSize(made.width, made.height)
                    if (page.small == null) page.small = made.scaled(SMALL_WIDTH, SMALL_WIDTH * made.height / made.width, sharp = false).asComposeImageBitmap()
                    if (page.shown > 0 || near.any { it === image }) page.picture = made.asComposeImageBitmap()
                }
            }
        }
    }
}

internal fun isPicture(file: ByteArray) = runCatching { Data.makeFromBytes(file).use { Codec.makeFromData(it).close() } }.isSuccess

/** Nothing when it is no picture. */
internal fun decode(file: ByteArray, crops: Int?): Bitmap? = runCatching {
    Image.makeFromEncoded(file).use { image ->
        val (wide, high) = cappedPageSize(image.width, image.height, LONGEST) ?: (image.width to image.height)
        val whole = Bitmap().apply { allocN32Pixels(wide, high) }
        // Drawn now, as it would otherwise only be unpacked while the window waits for it.
        Canvas(whole).drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeWH(wide.toFloat(), high.toFloat()), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
        whole.setImmutable()
        if (crops == null) whole else whole.withoutBorder(white = true, crops).withoutBorder(white = false, crops)
    }
}.getOrNull()

private fun Bitmap.withoutBorder(white: Boolean, threshold: Int): Bitmap {
    val pixels = checkNotNull(readPixels())
    // Blue, green, red, or the other way round: the borders are found by the sum of them.
    val edges = PageBorders.find(width, height, white, threshold) { x, y ->
        val at = y * rowBytes + x * 4
        (pixels[at].toInt() and 0xFF) or (pixels[at + 1].toInt() and 0xFF shl 8) or (pixels[at + 2].toInt() and 0xFF shl 16)
    }
    if (edges.width == width && edges.height == height) return this
    return Bitmap().also { part ->
        part.allocN32Pixels(edges.width, edges.height)
        Image.makeFromBitmap(this).use { Canvas(part).drawImage(it, -edges.left.toFloat(), -edges.top.toFloat()) }
        part.setImmutable()
    }
}

/** Made smaller step by step, so that no line of a drawing is skipped. [sharp] keeps the edges of the lines harder. */
internal fun Bitmap.scaled(wide: Int, high: Int, sharp: Boolean): Bitmap {
    var now = this
    while (now.width >= wide * 2 && now.height >= 2) now = now.drawn(now.width / 2, now.height / 2, FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE))
    return if (now.width == wide && now.height == high) now else now.drawn(wide, high.coerceAtLeast(1), if (sharp) CubicResampler(0f, 0.5f) else FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE))
}

internal fun ImageBitmap.scaled(wide: Int, high: Int, sharp: Boolean): ImageBitmap = asSkiaBitmap().scaled(wide, high, sharp).asComposeImageBitmap()

private fun Bitmap.drawn(wide: Int, high: Int, how: SamplingMode) = Bitmap().also { new ->
    new.allocN32Pixels(wide, high)
    Image.makeFromBitmap(this).use { Canvas(new).drawImageRect(it, Rect.makeWH(width.toFloat(), height.toFloat()), Rect.makeWH(wide.toFloat(), high.toFloat()), how, null, true) }
    new.setImmutable()
}
