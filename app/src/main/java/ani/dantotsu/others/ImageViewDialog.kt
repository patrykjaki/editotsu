package ani.dantotsu.others

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.databinding.BottomSheetImageBinding
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter.Companion.loadBitmap
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter.Companion.loadBitmapOld
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter.Companion.mergeBitmap
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.saveImageToDownloads
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.shareImage
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.StoragePermissions.Companion.downloadsPermission
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.davemorrissey.labs.subscaleview.ImageSource
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch

class ImageViewDialog : BottomSheetDialogFragment() {

    private var _binding: BottomSheetImageBinding? = null
    private val binding get() = _binding!!

    private var reload = false
    private var _title: String? = null
    private var _shownTitle: String? = null
    private var _image: FileUrl? = null
    private var _image2: FileUrl? = null

    var onReloadPressed: ((ImageViewDialog) -> Unit)? = null
    var trans1: List<BitmapTransformation>? = null
    var trans2: List<BitmapTransformation>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            _shownTitle = it.getString("title")
            _title = it.getString("title")?.replace(Regex("[\\\\/:*?\"<>|]"), "")
            reload = it.getBoolean("reload")
            _image = it.getSerialized("image")!!
            _image2 = it.getSerialized("image2")
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetImageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
        val baseBottom = binding.bottomImageActions.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomImageActions) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.updatePadding(bottom = baseBottom + bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.bottomImageActions)

        val (title, image, image2) = Triple(_title, _image, _image2)
        if (image == null || title == null) {
            dismiss()
            snackString(getString(R.string.error_getting_image_data))
            return
        }
        if (reload) {
            binding.bottomImageReload.visibility = View.VISIBLE
            binding.bottomImageReload.setSafeOnClickListener {
                onReloadPressed?.invoke(this)
            }
        }

        // "Title [cover]" is the file name; on screen it is the title with what it is under it
        val shown = _shownTitle ?: title
        binding.bottomImageTitle.text = shown.replace(KIND, "").trim()
        val kind = KIND.find(shown)?.groupValues?.get(1)
        binding.bottomImageKind.isVisible = kind != null
        binding.bottomImageKind.text = kind?.replaceFirstChar { it.uppercase() }
        binding.bottomImageReload.setOnLongClickListener {
            openLinkInBrowser(image.url)
            if (image2 != null) openLinkInBrowser(image2.url)
            true
        }
        val context = requireContext()

        viewLifecycleOwner.lifecycleScope.launch {
            val binding = _binding ?: return@launch

            val preloaded = preloadedBitmap
            preloadedBitmap = null

            // HOLD2: no global bitmap-cache read here. The candidate's
            // MangaCache bitmap LRU had no writers and shared instances
            // across recycling owners; decode fresh below instead.
            var bitmap = if (preloaded != null && !preloaded.isRecycled) {
                preloaded
            } else {
                null
            }

            var bitmap2: android.graphics.Bitmap? = null

            if (bitmap == null) {
                bitmap = context.loadBitmap(image, trans1 ?: listOf())
                if (bitmap == null) {
                    bitmap = context.loadBitmapOld(image, trans1 ?: listOf())
                }
            }
            if (image2 != null && bitmap2 == null) {
                bitmap2 = context.loadBitmap(image2, trans2 ?: listOf())
                if (bitmap2 == null) {
                    bitmap2 = context.loadBitmapOld(image2, trans2 ?: listOf())
                }
            }

            bitmap =
                if (bitmap2 != null && bitmap != null) mergeBitmap(bitmap, bitmap2) else bitmap

            if (bitmap != null) {
                binding.bottomImageShare.isEnabled = true
                binding.bottomImageSave.isEnabled = true
                binding.bottomImageSave.setOnClickListener {
                    if (downloadsPermission(requireActivity() as AppCompatActivity))
                        saveImageToDownloads(title, bitmap, requireActivity())
                }
                binding.bottomImageShare.setOnClickListener {
                    shareImage(title, bitmap, requireContext())
                }

                fitArea(bitmap.width, bitmap.height)
                binding.bottomImageView.setImage(ImageSource.cachedBitmap(bitmap))
                ObjectAnimator.ofFloat(binding.bottomImageView, "alpha", 0f, 1f).setDuration(400L)
                    .start()
                binding.bottomImageProgress.visibility = View.GONE
            } else {
                toast(context.getString(R.string.loading_image_failed))
                binding.bottomImageNo.visibility = View.VISIBLE
                binding.bottomImageProgress.visibility = View.GONE
            }
        }
    }

    /** The area takes the picture's own shape, up to 55% of the screen so the actions stay visible. */
    private fun fitArea(imageWidth: Int, imageHeight: Int) {
        val area = _binding?.bottomImageArea ?: return
        if (imageWidth <= 0 || imageHeight <= 0) return
        val screen = resources.displayMetrics
        val padding = (32 * screen.density).toInt()
        val width = (area.width.takeIf { it > 0 } ?: screen.widthPixels) - padding
        val wanted = width * imageHeight / imageWidth + padding
        val minH = (140 * screen.density).toInt()
        val maxH = (screen.heightPixels * 0.55f).toInt()
        area.updateLayoutParams { height = wanted.coerceIn(minH, maxH) }
    }

    override fun onDestroyView() {
        _binding?.bottomImageView?.recycle()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private val KIND = Regex("""\s*\[([^\]]+)]\s*$""")

        var preloadedBitmap: android.graphics.Bitmap? = null

        fun newInstance(
            title: String,
            image: FileUrl,
            showReload: Boolean = false,
            image2: FileUrl?,
            bitmap: android.graphics.Bitmap? = null
        ) = ImageViewDialog().apply {
            preloadedBitmap = bitmap
            arguments = Bundle().apply {
                putString("title", title)
                putBoolean("reload", showReload)
                putSerializable("image", image)
                putSerializable("image2", image2)
            }
        }

        fun newInstance(activity: FragmentActivity, title: String?, image: String?): Boolean {
            ImageViewDialog().apply {
                arguments = Bundle().apply {
                    putString("title", title ?: return false)
                    putSerializable("image", FileUrl(image ?: return false))
                }
                show(activity.supportFragmentManager, "image")
            }
            return true
        }
    }
}
