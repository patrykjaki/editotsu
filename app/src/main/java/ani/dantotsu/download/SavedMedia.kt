package ani.dantotsu.download

import android.content.Context
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.download.DownloadCompat.Companion.loadMediaCompat
import ani.dantotsu.download.DownloadCompat.Companion.loadOfflineItemCompat
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import com.anggrayudi.storage.file.openInputStream
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SAnimeImpl
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.SEpisodeImpl
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SChapterImpl
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Reads and writes [Media] as JSON, with the source interfaces it contains. */
val savedMediaGson: Gson by lazy {
    GsonBuilder()
        .registerTypeAdapter(SChapter::class.java, InstanceCreator<SChapter> { SChapterImpl() })
        .registerTypeAdapter(SAnime::class.java, InstanceCreator<SAnime> { SAnimeImpl() })
        .registerTypeAdapter(SEpisode::class.java, InstanceCreator<SEpisode> { SEpisodeImpl() })
        .create()
}

/** The details that were saved next to a download, or null when they can't be read. */
fun loadSavedMedia(context: Context, download: DownloadedType): Media? = try {
    val file = DownloadsManager.findSubDirectory(context, download.type, download.titleName)?.findFile("media.json")
    if (file == null) loadMediaCompat(download)
    else file.openInputStream(context)?.bufferedReader()?.use { savedMediaGson.fromJson(it.readText(), Media::class.java) }
} catch (e: Exception) {
    Logger.log("Error loading media.json: ${e.message}")
    Logger.log(e)
    Injekt.get<CrashlyticsInterface>().logException(e)
    null
}

/** The "cover" or "banner" kept for a title whose files came without one, if any. */
fun savedImage(kind: String, title: String): String? =
    PrefManager.getCustomVal<String>("local_${kind}_$title", "").takeIf { it.isNotEmpty() && it != "null" }

/** One card for the downloads pages; downloads from old versions are looked up in their old folder. */
fun loadOfflineItem(context: Context, download: DownloadedType): OfflineItem {
    val folder = DownloadsManager.findSubDirectory(context, download.type, download.titleName)
    val cover = folder?.findFile("cover.jpg")?.uri
    val banner = folder?.findFile("banner.jpg")?.uri
    val media = if (folder?.findFile("media.json") == null) null else loadSavedMedia(context, download)
    return if (media == null) loadOfflineItemCompat(context, download)
    else OfflineItem.of(media, download.type, context.getString(R.string.status_releasing), cover, banner)
}
