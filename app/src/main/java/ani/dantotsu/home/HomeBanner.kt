package ani.dantotsu.home

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import com.bumptech.glide.Glide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What the top of Home shows. [PrefName.HomeBanner] stores the position, so only add at the end. */
enum class HomeBanner(@param:StringRes val label: Int) {
    PROFILE(R.string.home_banner_profile),
    WATCHING(R.string.home_banner_watching),
    PICTURE(R.string.home_banner_picture),
    NONE(R.string.home_banner_none);

    companion object {
        /** Inside filesDir; also carried from the beta to 1.0. */
        const val FOLDER = "home_banner"
        private const val MAX_SIDE = 1440

        fun chosen(): HomeBanner = entries.getOrElse(PrefManager.getVal(PrefName.HomeBanner)) { PROFILE }

        /** The user's own picture, kept as a copy so it stays when the original is deleted. */
        fun picture(context: Context): File? =
            File(context.filesDir, FOLDER).listFiles()?.filter { it.extension == "jpg" }?.maxByOrNull { it.name }

        /**
         * What to load. A choice with nothing to show falls back to the [profile] banner.
         * [lists]: Continue watching and Continue reading, the first banner in them is used.
         */
        fun source(choice: HomeBanner, profile: String?, lists: List<Media>, picture: File?): String? = when (choice) {
            PROFILE -> profile
            WATCHING -> lists.firstNotNullOfOrNull { media -> media.banner?.takeIf { it.isNotBlank() } } ?: profile
            PICTURE -> picture?.path ?: profile
            NONE -> null
        }

        /** Copies the picture at [uri] at screen size, then removes the one before. */
        private fun save(context: Context, uri: Uri) {
            val folder = File(context.filesDir, FOLDER).apply { mkdirs() }
            val request = Glide.with(context).asBitmap().load(uri).centerInside().submit(MAX_SIDE, MAX_SIDE)
            try {
                val part = File(folder, "new.part")
                part.outputStream().use { request.get().compress(Bitmap.CompressFormat.JPEG, 90, it) }
                // A new name each time: image caches go by the path.
                val target = File(folder, "${System.currentTimeMillis()}.jpg")
                check(part.renameTo(target)) { "could not keep the picture" }
                folder.listFiles()?.filter { it != target }?.forEach { it.delete() }
            } finally {
                Glide.with(context).clear(request)
            }
        }
    }

    /** The sheet to choose from. Create it while the screen is being created, like any result launcher. */
    class Picker(
        caller: ActivityResultCaller,
        private val scope: () -> CoroutineScope,
        private val context: () -> Context,
        private val onChange: () -> Unit,
    ) {
        private val gallery = caller.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) scope().launch {
                val app = context().applicationContext
                try {
                    withContext(Dispatchers.IO) { save(app, uri) }
                    set(PICTURE)
                } catch (e: Exception) {
                    Logger.log(e)
                    snackString(app.getString(R.string.error_loading_image))
                }
            }
        }

        fun show() {
            val context = context()
            val current = chosen()
            val options = entries.map { banner ->
                ChoiceOption(
                    context.getString(banner.label),
                    if (banner == WATCHING) context.getString(R.string.home_banner_watching_desc) else null,
                )
            }.toMutableList()
            val hasPicture = picture(context) != null
            if (hasPicture) options += ChoiceOption(context.getString(R.string.home_banner_other_picture))
            ChoiceSheet.single(context, context.getString(R.string.home_banner), options, current.ordinal) { index ->
                val banner = entries.getOrNull(index)
                if (banner == null || banner == PICTURE && !hasPicture) openGallery() else set(banner)
            }
        }

        private fun openGallery() =
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

        private fun set(banner: HomeBanner) {
            PrefManager.setVal(PrefName.HomeBanner, banner.ordinal)
            onChange()
        }
    }
}
