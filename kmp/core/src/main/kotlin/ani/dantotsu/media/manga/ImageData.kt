package ani.dantotsu.media.manga

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource

/** A page and the source that can fetch it. */
data class ImageData(val page: Page, val source: HttpSource)
