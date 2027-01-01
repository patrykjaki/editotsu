package ani.dantotsu.desktop

import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.settings.saving.PrefManager
import java.io.File

/** What Home begins with, by the phone's names. Saved by [id] and apart from the phone's choice, as a wide window usually begins with everything one watches. */
enum class HomeTop(val id: String, val label: Int) {
    WATCHING("watching", R.string.home_banner_watching),
    PROFILE("profile", R.string.home_banner_profile),
    PICTURE("picture", R.string.home_banner_picture),
    NONE("none", R.string.home_banner_none);

    companion object {
        private const val KEY = "desktop_home_top"
        private val folder get() = File(currContext()!!.filesDir, "home_banner")

        fun saved(): HomeTop = PrefManager.getCustomVal(KEY, WATCHING.id).let { id -> entries.find { it.id == id } ?: WATCHING }
        fun save(top: HomeTop) = PrefManager.setCustomVal(KEY, top.id)

        /** One's own picture: a copy, so that it stays when the original is moved. */
        fun picture(): File? = folder.listFiles()?.filter { it.isFile }?.maxByOrNull { it.name }

        /** Under a new name each time, as a picture that was shown before is remembered by its name. */
        fun keep(from: File) {
            folder.mkdirs()
            val old = folder.listFiles().orEmpty()
            from.copyTo(File(folder, "${System.currentTimeMillis()}.${from.extension.lowercase()}"))
            old.forEach(File::delete)
        }
    }
}
