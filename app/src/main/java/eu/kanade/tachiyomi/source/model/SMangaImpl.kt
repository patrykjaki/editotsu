@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject

class SMangaImpl : SManga {

    override lateinit var url: String

    override var title: String = ""

    override var altTitles: List<String> = emptyList()

    override var artist: String? = null

    override var author: String? = null

    override var description: String? = null

    @Deprecated("Provide SManga.genres instead")
    override var genre: String? = null
        set(value) {
            field = value
            _genres = null
        }

    @Transient
    private var _genres: List<String>? = null

    override var genres: List<String>
        get() {
            return _genres ?: genre?.split(", ")?.map { it.trim() }?.filterNot { it.isBlank() }?.distinct().orEmpty()
        }
        set(value) {
            _genres = value
            genre = value.joinToString(", ")
        }

    override var status: Int = 0

    override var thumbnail_url: String? = null

    override var banner: String? = null

    override var language: String? = null

    override var originalLanguage: String? = null

    // The next ones are only for the running app: their types can't be written to disk.
    @Transient
    override var contentRating: SManga.ContentRating? = null

    @Transient
    override var rating: SManga.Rating? = null

    @Transient
    private var _externalLinks: List<SManga.ExternalLink>? = null

    override var externalLinks: List<SManga.ExternalLink>
        get() = _externalLinks.orEmpty()
        set(value) {
            _externalLinks = value
        }

    @Transient
    private var _extraInfo: List<SManga.ExtraInfo>? = null

    override var extraInfo: List<SManga.ExtraInfo>
        get() = _extraInfo.orEmpty()
        set(value) {
            _extraInfo = value
        }

    @Transient
    private var _trackers: Map<SManga.Tracker, String>? = null

    override var trackers: Map<SManga.Tracker, String>
        get() = _trackers.orEmpty()
        set(value) {
            _trackers = value
        }

    @Transient
    private var _stats: SManga.Stats? = null

    override var stats: SManga.Stats
        get() = _stats ?: SManga.Stats()
        set(value) {
            _stats = value
        }

    @Transient
    override var readingMode: SManga.ReadingMode? = null

    override var update_strategy: UpdateStrategy = UpdateStrategy.ALWAYS_UPDATE

    override var initialized: Boolean = false

    @Transient
    private var _memo: JsonObject? = JsonObject(emptyMap())

    override var memo: JsonObject
        get() = _memo ?: JsonObject(emptyMap())
        set(value) {
            _memo = value
        }
}
