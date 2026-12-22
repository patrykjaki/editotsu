package ani.dantotsu.settings

import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.parsers.novel.ConfigurableNovelSource
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.settings.extensionprefs.AnimeSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.MangaSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.NovelSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.sourceChoiceLabels
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.source.ConfigurableSource

/** The settings of one source; [page] makes their page, which calls back when it closes. */
class SourceSettings(
    val name: String,
    val lang: String,
    val page: (title: String?, onClose: () -> Unit) -> Fragment,
)

fun AnimeExtension.Installed.settings() = sources.filterIsInstance<ConfigurableAnimeSource>().map { source ->
    SourceSettings(source.name, source.lang) { title, onClose ->
        AnimeSourcePreferencesFragment().getInstance(source.id, title, onClose)
    }
}

fun MangaExtension.Installed.settings() = sources.filterIsInstance<ConfigurableSource>().map { source ->
    SourceSettings(source.name, source.lang) { title, onClose ->
        MangaSourcePreferencesFragment().getInstance(source.id, title, onClose)
    }
}

/** A novel extension has one page for all its sources. */
fun NovelExtension.settings(): List<SourceSettings> {
    val configurable = (this as? NovelExtension.Installed)?.sources.orEmpty().any { source ->
        source is ConfigurableNovelSource || source.javaClass.methods.any { it.name == "setupPreferenceScreen" }
    }
    if (!configurable) return emptyList()
    return listOf(
        SourceSettings(name, "") { title, onClose ->
            NovelSourcePreferencesFragment().getInstance(pkgName, title, onClose)
        }
    )
}

/**
 * Opens the settings of one of [sources], asking which when there are several.
 * [onShown] hears true when the page opens, false when it closes or nothing was picked.
 */
fun Fragment.openSourceSettings(
    sources: List<SourceSettings>,
    prompt: String,
    title: String? = null,
    onShown: (Boolean) -> Unit,
    onClosed: () -> Unit = {},
) {
    fun open(source: SourceSettings) {
        onShown(true)
        val page = source.page(title) {
            onShown(false)
            onClosed()
        }
        parentFragmentManager.beginTransaction()
            .setCustomAnimations(R.anim.slide_up, R.anim.slide_down)
            .replace(R.id.fragmentExtensionsContainer, page)
            .addToBackStack(null)
            .commit()
    }
    if (sources.size == 1) return open(sources.single())
    ChoiceSheet.single(
        requireContext(),
        prompt,
        sourceChoiceLabels(sources.map { it.name }, sources.map { it.lang }).map { ChoiceOption(it) },
        -1,
        onCancel = { onShown(false) },
    ) { which -> open(sources[which]) }
}

fun Fragment.showExtensionInfo(ext: NovelExtension) {
    requireContext().customAlertDialog().apply {
        setTitle(ext.name)
        setMessage(buildString {
            append("Package: ${ext.pkgName}\n")
            append("Version: ${ext.versionName}\n")
            if (ext is NovelExtension.Installed) {
                ext.repository?.let { append("Repository: $it\n") }
                append("Sources: ${ext.sources.size}")
            }
        })
        setPosButton(R.string.ok)
        show()
    }
}
