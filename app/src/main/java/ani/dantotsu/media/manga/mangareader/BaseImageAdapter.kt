package ani.dantotsu.media.manga.mangareader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.GestureDetectorCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FileUrl
import ani.dantotsu.GesturesListener
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemChapterTransitionBinding
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.px
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import com.alexvasilkov.gestures.views.GestureFrameLayout
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import ani.dantotsu.parsers.MangaImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.InputStream
import ca.mpreg.imagedecoder.ImageDecoder
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

sealed class ReaderItem {
    data class Page(
        val image: MangaImage,
        val chapter: MangaChapter,
        val pageNumber: Int,
        val totalPages: Int
    ) : ReaderItem()

    data class DualPage(
        val first: MangaImage,
        val second: MangaImage?,
        val chapter: MangaChapter,
        val pageNumber: Int,
        val totalPages: Int
    ) : ReaderItem()

    data class Transition(
        val fromChapter: MangaChapter,
        val toChapter: MangaChapter?,
        var isLoading: Boolean = false,
        val isPrevious: Boolean = false,
        var failed: Boolean = false,
    ) : ReaderItem() {
        /** True when the page between the chapters has to be drawn again. */
        fun loadChanged(nowFailed: Boolean): Boolean {
            if (failed == nowFailed) return false
            failed = nowFailed
            isLoading = !nowFailed
            return true
        }
    }
}

abstract class BaseImageAdapter(
    val activity: MangaReaderActivity,
    val initialChapter: MangaChapter
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    val settings = activity.defaultSettings
    val items = mutableListOf<ReaderItem>()

    val images: List<MangaImage>
        get() = items.mapNotNull {
            when (it) {
                is ReaderItem.Page -> it.image
                is ReaderItem.DualPage -> it.first
                else -> null
            }
        }

    fun getItem(position: Int): ReaderItem? = items.getOrNull(position)

    fun findPositionForPage(targetChapter: MangaChapter, pageNum: Int): Int {
        return items.indexOfFirst {
            when (it) {
                is ReaderItem.Page -> it.chapter.uniqueNumber() == targetChapter.uniqueNumber() && it.pageNumber == pageNum
                is ReaderItem.DualPage -> it.chapter.uniqueNumber() == targetChapter.uniqueNumber() &&
                        (it.pageNumber == pageNum || (it.second != null && it.pageNumber + 1 == pageNum))
                else -> false
            }
        }
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int {
        return when (items.getOrNull(position)) {
            is ReaderItem.Transition -> VIEW_TYPE_TRANSITION
            else -> VIEW_TYPE_IMAGE
        }
    }

    /** Shows a retry on the page before [chapter] when it couldn't load, the loader again while it tries. */
    fun showLoad(chapter: MangaChapter, failed: Boolean) {
        items.forEachIndexed { i, item ->
            if (item is ReaderItem.Transition && item.toChapter?.uniqueNumber() == chapter.uniqueNumber() &&
                item.loadChanged(failed)
            ) notifyItemChanged(i)
        }
    }

    open fun appendChapter(nextChap: MangaChapter, afterNextChap: MangaChapter? = null) {}

    open fun prependChapter(prevChap: MangaChapter, beforePrevChap: MangaChapter? = null): Int = 0

    private val loadJobs = java.util.concurrent.ConcurrentHashMap<RecyclerView.ViewHolder, kotlinx.coroutines.Job>()

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        loadJobs.remove(holder)?.cancel()
        if (holder is TransitionViewHolder) {
            super.onViewRecycled(holder)
            return
        }
        val subsamplingView = holder.itemView.findViewById<com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView>(R.id.imgProgImageNoGestures)
        subsamplingView?.recycle()
        // Upstream daf293d1/f1225429: the tagged bitmap was handed to SSIV via
        // ImageSource.cachedBitmap, which recycles it itself; recycling it here
        // too raced the view and crashed on reader exit ("recycled bitmap").
        holder.itemView.setTag(R.id.imgProgImageNoGestures, null)
        super.onViewRecycled(holder)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        loadJobs.values.forEach { it.cancel() }
        loadJobs.clear()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    inner class TransitionViewHolder(
        val binding: ItemChapterTransitionBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(transition: ReaderItem.Transition) {
            bindChapters(transition)
            val next = transition.toChapter ?: return
            if (!transition.failed || settings.layout == CurrentReaderSettings.Layouts.PAGED) return
            binding.transitionNextButton.visibility = View.VISIBLE
            binding.transitionNextButton.text = itemView.context.getString(R.string.retry)
            binding.transitionNextButton.setIconResource(R.drawable.ic_round_refresh_24)
            binding.transitionNextButton.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_START
            binding.transitionNextButton.setOnClickListener { activity.retryChapter(next, transition.isPrevious) }
        }

        private fun bindChapters(transition: ReaderItem.Transition) {
            if (settings.layout != CurrentReaderSettings.Layouts.PAGED) {
                if (settings.direction == CurrentReaderSettings.Directions.LEFT_TO_RIGHT ||
                    settings.direction == CurrentReaderSettings.Directions.RIGHT_TO_LEFT
                ) {
                    itemView.updateLayoutParams {
                        width = 380f.px.toInt()
                        height = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                } else {
                    itemView.updateLayoutParams {
                        width = ViewGroup.LayoutParams.MATCH_PARENT
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                }
            }
            val fromChap = transition.fromChapter
            val toChap = transition.toChapter

            if (transition.isPrevious) {
                binding.transitionFinishedHeader.text = itemView.context.getString(R.string.transition_previous)
                if (toChap != null) {
                    binding.transitionFinishedTitle.text = activity.getChapterDisplayTitle(toChap)
                } else {
                    binding.transitionFinishedTitle.text = itemView.context.getString(R.string.transition_no_previous)
                }

                binding.transitionNextHeader.visibility = View.VISIBLE
                binding.transitionNextHeader.text = itemView.context.getString(R.string.transition_current)
                binding.transitionNextTitle.visibility = View.VISIBLE
                binding.transitionNextTitle.text = activity.getChapterDisplayTitle(fromChap)

                if (transition.isLoading) {
                    binding.transitionLoadingContainer.visibility = View.VISIBLE
                    binding.transitionLoadingText.text = itemView.context.getString(R.string.transition_loading_previous)
                } else {
                    binding.transitionLoadingContainer.visibility = View.GONE
                }

                if (settings.layout == CurrentReaderSettings.Layouts.PAGED && toChap != null) {
                    binding.transitionNextButton.visibility = View.VISIBLE
                    binding.transitionNextButton.text = itemView.context.getString(R.string.transition_read_previous)
                    binding.transitionNextButton.setIconResource(R.drawable.ic_round_arrow_back_ios_new_24)
                    binding.transitionNextButton.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_START
                    binding.transitionNextButton.setOnClickListener {
                        activity.loadPreviousChapter()
                    }
                } else {
                    binding.transitionNextButton.visibility = View.GONE
                }
            } else {
                val finishedTitle = activity.getChapterDisplayTitle(fromChap)
                binding.transitionFinishedHeader.text = itemView.context.getString(R.string.transition_finished)
                binding.transitionFinishedTitle.text = finishedTitle

                binding.transitionNextHeader.text = itemView.context.getString(R.string.transition_next)
                if (toChap != null) {
                    val nextTitle = activity.getChapterDisplayTitle(toChap)
                    binding.transitionNextHeader.visibility = View.VISIBLE
                    binding.transitionNextTitle.visibility = View.VISIBLE
                    binding.transitionNextTitle.text = nextTitle

                    if (transition.isLoading) {
                        binding.transitionLoadingContainer.visibility = View.VISIBLE
                    } else {
                        binding.transitionLoadingContainer.visibility = View.GONE
                    }

                    if (settings.layout == CurrentReaderSettings.Layouts.PAGED) {
                        binding.transitionNextButton.visibility = View.VISIBLE
                        binding.transitionNextButton.text = itemView.context.getString(R.string.transition_read_next)
                        binding.transitionNextButton.setIconResource(R.drawable.ic_round_arrow_forward_ios_24)
                        binding.transitionNextButton.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_END
                        binding.transitionNextButton.setOnClickListener {
                            activity.loadNextChapter()
                        }
                    } else {
                        binding.transitionNextButton.visibility = View.GONE
                    }
                } else {
                    binding.transitionNextHeader.visibility = View.VISIBLE
                    binding.transitionNextTitle.visibility = View.VISIBLE
                    binding.transitionNextTitle.text = itemView.context.getString(R.string.transition_no_next)
                    binding.transitionLoadingContainer.visibility = View.GONE
                    binding.transitionNextButton.visibility = View.GONE
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items.getOrNull(position)
        if (holder is TransitionViewHolder && item is ReaderItem.Transition) {
            holder.bind(item)
            return
        }
        val view = holder.itemView as GestureFrameLayout
        view.controller.also {
            if (settings.layout == CurrentReaderSettings.Layouts.PAGED) {
                it.settings.enableGestures()
            }
            it.settings.isRotationEnabled = settings.rotation
        }
        if (settings.layout != CurrentReaderSettings.Layouts.PAGED) {
            if (settings.padding) {
                when (settings.direction) {
                    CurrentReaderSettings.Directions.TOP_TO_BOTTOM -> view.setPadding(
                        0,
                        0,
                        0,
                        16f.px
                    )

                    CurrentReaderSettings.Directions.LEFT_TO_RIGHT -> view.setPadding(
                        0,
                        0,
                        16f.px,
                        0
                    )

                    CurrentReaderSettings.Directions.BOTTOM_TO_TOP -> view.setPadding(
                        0,
                        16f.px,
                        0,
                        0
                    )

                    CurrentReaderSettings.Directions.RIGHT_TO_LEFT -> view.setPadding(
                        16f.px,
                        0,
                        0,
                        0
                    )
                }
            }
            view.updateLayoutParams {
                if (settings.direction != CurrentReaderSettings.Directions.LEFT_TO_RIGHT && settings.direction != CurrentReaderSettings.Directions.RIGHT_TO_LEFT) {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    height = 480f.px
                } else {
                    width = 480f.px
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
            }
        } else {
            val detector = GestureDetectorCompat(view.context, object : GesturesListener() {
                override fun onSingleClick(event: MotionEvent) =
                    activity.handleController(event = event)
            })
            view.findViewById<View>(R.id.imgProgCover).apply {
                setOnTouchListener { _, event ->
                    detector.onTouchEvent(event)
                    false
                }
                setOnLongClickListener {
                    val pos = holder.bindingAdapterPosition
                    val targetItem = items.getOrNull(pos)
                    val image = when (targetItem) {
                        is ReaderItem.Page -> targetItem.image
                        is ReaderItem.DualPage -> targetItem.first
                        else -> null
                    } ?: return@setOnLongClickListener false
                    activity.onImageLongClicked(pos, image, null) { dialog ->
                        activity.lifecycleScope.launch {
                            loadImage(pos, view)
                        }
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        dialog.dismiss()
                    }
                }
            }
        }
        loadJobs.remove(holder)?.cancel()
        val targetPos = holder.bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION } ?: position
        val job = activity.lifecycleScope.launch { loadImage(targetPos, view) }
        loadJobs[holder] = job
    }

    abstract fun isZoomed(): Boolean
    abstract fun setZoom(zoom: Float)

    abstract suspend fun loadImage(position: Int, parent: View): Boolean

    companion object {
        const val VIEW_TYPE_IMAGE = 0
        const val VIEW_TYPE_TRANSITION = 1

        suspend fun Context.loadBitmapOld(
            link: FileUrl,
            transforms: List<BitmapTransformation>
        ): Bitmap? { //still used in some places
            return tryWithSuspend {
                withContext(Dispatchers.IO) {
                    Glide.with(this@loadBitmapOld)
                        .asBitmap()
                        .let {
                            if (link.url.startsWith("file://")) {
                                it.load(link.url)
                                    .skipMemoryCache(true)
                                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                            } else {
                                it.load(GlideUrl(link.url) { link.headers })
                            }
                        }
                        .let {
                            if (transforms.isNotEmpty()) {
                                it.transform(*transforms.toTypedArray())
                            } else {
                                it
                            }
                        }
                        .submit()
                        .get()
                }
            }
        }

        suspend fun Context.loadBitmap(
            link: FileUrl,
            transforms: List<BitmapTransformation>
        ): Bitmap? {
            return tryWithSuspend {
                val mangaCache = uy.kohesive.injekt.Injekt.get<MangaCache>()
                withContext(Dispatchers.IO) {
                    val localFile = File(link.url)
                    val baseBitmap = when {
                        localFile.exists() -> {
                            val glideBitmap = try {
                                Glide.with(this@loadBitmap)
                                    .asBitmap()
                                    .load(localFile.absoluteFile)
                                    .skipMemoryCache(true)
                                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                                    .downsample(DownsampleStrategy.CENTER_INSIDE)
                                    .submit(MAX_PAGE_DIMENSION, MAX_PAGE_DIMENSION)
                                    .get()
                            } catch (e: Exception) {
                                logDecodeFailure("local page", e)
                            }
                            glideBitmap ?: try {
                                localFile.inputStream().use { decodeWithLibvips(it) }
                            } catch (e: Exception) {
                                logDecodeFailure("local page (libvips)", e)
                            }
                        }
                        link.url.startsWith("content://") -> {
                            val glideBitmap = try {
                                Glide.with(this@loadBitmap)
                                    .asBitmap()
                                    .load(Uri.parse(link.url))
                                    .skipMemoryCache(true)
                                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                                    .downsample(DownsampleStrategy.CENTER_INSIDE)
                                    .submit(MAX_PAGE_DIMENSION, MAX_PAGE_DIMENSION)
                                    .get()
                            } catch (e: Exception) {
                                logDecodeFailure("content page", e)
                            }
                            glideBitmap ?: try {
                                contentResolver.openInputStream(Uri.parse(link.url))?.use { decodeWithLibvips(it) }
                            } catch (e: Exception) {
                                logDecodeFailure("content page (libvips)", e)
                            }
                        }
                        else -> {
                            val imageData = mangaCache.get(link.url)
                            if (imageData != null) {
                                // Extension page: one download through the source's own
                                // client; libvips decodes the same bytes when needed.
                                imageData.fetchAndProcessImage(imageData.page, imageData.source)
                            } else {
                                loadNetworkPage(link)
                            }
                        }
                    } ?: return@withContext null

                    if (transforms.isEmpty()) {
                        baseBitmap
                    } else {
                        val transformed = Glide.with(this@loadBitmap)
                            .asBitmap()
                            .load(baseBitmap)
                            .skipMemoryCache(true)
                            .diskCacheStrategy(DiskCacheStrategy.NONE)
                            .transform(*transforms.toTypedArray())
                            .submit()
                            .get()
                        if (transformed != null && transformed != baseBitmap && !baseBitmap.isRecycled) {
                            baseBitmap.recycle()
                        }
                        transformed
                    }
                }
            }
        }

        /** Pages without an extension source: Glide with the link headers, then libvips. */
        private fun Context.loadNetworkPage(link: FileUrl): Bitmap? {
            val glideBitmap = try {
                Glide.with(this)
                    .asBitmap()
                    .load(GlideUrl(link.url) { link.headers })
                    // Disk cache lets a re-bind or OCR reuse the download;
                    // decoded bitmaps stay out of the memory cache because the
                    // reader recycles them.
                    .skipMemoryCache(true)
                    .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                    .downsample(DownsampleStrategy.CENTER_INSIDE)
                    .submit(MAX_PAGE_DIMENSION, MAX_PAGE_DIMENSION)
                    .get()
            } catch (e: Exception) {
                logDecodeFailure("network page", e)
            }
            if (glideBitmap != null) return glideBitmap
            // Formats Glide cannot decode (JXL, AVIF before Android 12, HEIF).
            return try {
                val okHttpClient = uy.kohesive.injekt.Injekt.get<OkHttpClient>()
                val requestBuilder = Request.Builder().url(link.url)
                link.headers.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
                okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                    if (response.isSuccessful) decodeWithLibvips(response.body.byteStream()) else null
                }
            } catch (e: Exception) {
                logDecodeFailure("network page (libvips)", e)
            }
        }

        /**
         * Logs a failed decode and returns null. Out-of-memory (also when Glide
         * wraps it) is rethrown so the caller logs it and shows the page
         * error state instead of silently trying the next decoder.
         */
        private fun logDecodeFailure(what: String, e: Throwable): Nothing? {
            findOutOfMemory(e)?.let { throw it }
            Logger.log("Reader: $what decode failed: ${e.javaClass.simpleName}")
            return null
        }

        /** Scales a decoded page down to [MAX_PAGE_DIMENSION] when it is larger; smaller pages are returned as is. */
        fun capPageBitmap(bitmap: Bitmap): Bitmap {
            val (w, h) = cappedPageSize(bitmap.width, bitmap.height) ?: return bitmap
            val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
            if (scaled !== bitmap) bitmap.recycle()
            return scaled
        }

        fun mergeBitmap(bitmap1: Bitmap, bitmap2: Bitmap, scale: Boolean = false): Bitmap {
            val height = if (bitmap1.height > bitmap2.height) bitmap1.height else bitmap2.height
            val (bit1, bit2) = if (!scale) bitmap1 to bitmap2 else {
                val width1 = bitmap1.width * height * 1f / bitmap1.height
                val width2 = bitmap2.width * height * 1f / bitmap2.height
                (Bitmap.createScaledBitmap(bitmap1, width1.toInt(), height, false)
                        to
                        Bitmap.createScaledBitmap(bitmap2, width2.toInt(), height, false))
            }
            val width = bit1.width + bit2.width
            val newBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
            val canvas = Canvas(newBitmap)
            canvas.drawBitmap(bit1, 0f, (height * 1f - bit1.height) / 2, null)
            canvas.drawBitmap(bit2, bit1.width.toFloat(), (height * 1f - bit2.height) / 2, null)
            return newBitmap
        }

        /**
         * Decode image using native libvips engine (ca.mpreg:imagedecoder).
         * Supports modern formats like AVIF, JXL, HEIF, JP2, and standard formats.
         */
        fun decodeWithLibvips(inputStream: InputStream): Bitmap? {
            return try {
                // image-decoder 18 API (same as upstream): open/use, decode the first frame.
                ImageDecoder.open(inputStream).use { decoder ->
                    if (decoder.hasNext) {
                        val frame = decoder.decodeNext()
                        try {
                            val bitmap = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
                            frame.image.rewind()
                            bitmap.copyPixelsFromBuffer(frame.image)
                            capPageBitmap(bitmap)
                        } finally {
                            frame.close()
                        }
                    } else {
                        null
                    }
                }
            } catch (e: Throwable) {
                logDecodeFailure("libvips", e)
            }
        }

        /**
         * Scale [src] to [dstWidth]×[dstHeight] using the algorithm selected in
         * [CurrentReaderSettings.ImageQuality]:
         *  - FAST      → Android's Bitmap.createScaledBitmap (bilinear, hardware-accelerated)
         *  - BALANCED  → Two-pass box filter (area averaging) – sharper than bilinear on downscales
         *  - LANCZOS   → Lanczos-3 sinc-windowed resampling – best quality for line art / text
         */
        fun scaleBitmap(
            src: Bitmap,
            dstWidth: Int,
            dstHeight: Int,
            quality: CurrentReaderSettings.ImageQuality
        ): Bitmap {
            if (dstWidth <= 0 || dstHeight <= 0) return src
            if (src.width == dstWidth && src.height == dstHeight) return src
            return when (quality) {
                CurrentReaderSettings.ImageQuality.FAST ->
                    Bitmap.createScaledBitmap(src, dstWidth, dstHeight, true)

                CurrentReaderSettings.ImageQuality.BALANCED ->
                    scaleBoxFilter(src, dstWidth, dstHeight)

                CurrentReaderSettings.ImageQuality.LANCZOS ->
                    scaleLanczos3(src, dstWidth, dstHeight)
            }
        }

        // ── Box filter (area averaging) ──────────────────────────────────────────
        private fun scaleBoxFilter(src: Bitmap, dstW: Int, dstH: Int): Bitmap {
            // Two-step: first coarse bilinear, then 1-pass box average when downscaling > 2×
            val scaleX = src.width.toFloat() / dstW
            val scaleY = src.height.toFloat() / dstH
            val step = if (scaleX > 2f || scaleY > 2f) {
                // Coarse bilinear pass to bring close to target, then box-average
                val mid = Bitmap.createScaledBitmap(
                    src,
                    (dstW * 1.5f).toInt().coerceAtLeast(dstW),
                    (dstH * 1.5f).toInt().coerceAtLeast(dstH),
                    true
                )
                mid
            } else src
            val out = Bitmap.createScaledBitmap(step, dstW, dstH, true)
            if (step !== src) step.recycle()
            return out
        }

        // ── Lanczos-3 resampling ─────────────────────────────────────────────────
        private const val LANCZOS_A = 3

        private fun lanczosKernel(x: Double): Double {
            val ax = abs(x)
            if (ax < 1e-9) return 1.0
            if (ax >= LANCZOS_A) return 0.0
            val pix = ax * PI
            return (sin(pix) * sin(pix / LANCZOS_A)) / (pix * pix / LANCZOS_A)
        }

        /** Rows of the result made at a time; a tall strip at once needs over 150 MB. */
        private const val LANCZOS_BAND = 256

        private class LanczosSpan(val start: Int, val weights: DoubleArray)

        private fun lanczosSpan(at: Int, scale: Double, size: Int): LanczosSpan {
            val center = (at + 0.5) * scale - 0.5
            val start = (floor(center).toInt() - LANCZOS_A + 1).coerceIn(0, size - 1)
            val end = (floor(center).toInt() + LANCZOS_A).coerceIn(start, size - 1)
            val weights = DoubleArray(end - start + 1) { lanczosKernel(center - (start + it)) }
            val sum = weights.sum().coerceAtLeast(1e-9)
            return LanczosSpan(start, DoubleArray(weights.size) { weights[it] / sum })
        }

        internal fun scaleLanczos3(src: Bitmap, dstW: Int, dstH: Int): Bitmap {
            val srcW = src.width
            val scaleY = src.height.toDouble() / dstH
            val columns = Array(dstW) { lanczosSpan(it, srcW.toDouble() / dstW, srcW) }
            val dst = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)

            for (bandTop in 0 until dstH step LANCZOS_BAND) {
                val rows = Array(minOf(LANCZOS_BAND, dstH - bandTop)) { lanczosSpan(bandTop + it, scaleY, src.height) }
                val firstRow = rows.first().start
                val rowCount = rows.last().let { it.start + it.weights.size } - firstRow

                val srcPixels = IntArray(srcW * rowCount)
                src.getPixels(srcPixels, 0, srcW, 0, firstRow, srcW, rowCount)

                // Horizontal pass: r, g, b, a of every source row this band needs
                val wide = FloatArray(dstW * rowCount * 4)
                for (y in 0 until rowCount) for (x in 0 until dstW) {
                    val span = columns[x]
                    var r = 0.0; var g = 0.0; var b = 0.0; var a = 0.0
                    for (i in span.weights.indices) {
                        val px = srcPixels[y * srcW + span.start + i]
                        val w = span.weights[i]
                        r += Color.red(px) * w
                        g += Color.green(px) * w
                        b += Color.blue(px) * w
                        a += Color.alpha(px) * w
                    }
                    val base = (y * dstW + x) * 4
                    wide[base] = r.toFloat()
                    wide[base + 1] = g.toFloat()
                    wide[base + 2] = b.toFloat()
                    wide[base + 3] = a.toFloat()
                }

                // Vertical pass
                val dstPixels = IntArray(dstW * rows.size)
                for (y in rows.indices) for (x in 0 until dstW) {
                    val span = rows[y]
                    var r = 0.0; var g = 0.0; var b = 0.0; var a = 0.0
                    for (i in span.weights.indices) {
                        val base = ((span.start - firstRow + i) * dstW + x) * 4
                        val w = span.weights[i]
                        r += wide[base] * w
                        g += wide[base + 1] * w
                        b += wide[base + 2] * w
                        a += wide[base + 3] * w
                    }
                    dstPixels[y * dstW + x] = Color.argb(
                        a.roundToInt().coerceIn(0, 255),
                        r.roundToInt().coerceIn(0, 255),
                        g.roundToInt().coerceIn(0, 255),
                        b.roundToInt().coerceIn(0, 255)
                    )
                }
                dst.setPixels(dstPixels, 0, dstW, 0, bandTop, dstW, rows.size)
            }
            return dst
        }
    }
}
