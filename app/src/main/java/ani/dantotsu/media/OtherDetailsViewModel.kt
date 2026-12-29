package ani.dantotsu.media

import ani.dantotsu.connections.mal.JikanRoleMedia
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import ani.dantotsu.client
import ani.dantotsu.Mapper
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.calendar.CalendarWeek
import ani.dantotsu.media.calendar.WeeklyBroadcast
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.others.LatestLoad
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class OtherDetailsViewModel : ViewModel() {
    companion object {
        private const val DUB_FEED_URL =
            "https://raw.githubusercontent.com/RockinChaos/AniSchedule/master/readable/dub-episode-feed-readable.json"
    }

    private val character: MutableLiveData<Character> = MutableLiveData(null)
    fun getCharacter(): LiveData<Character> = character
    suspend fun loadCharacter(m: Character) {
        if (character.value != null) return
        if (PrefManager.getVal(PrefName.RescueMode)) {
            tryWithSuspend {
                val jikanData = MAL.jikan.getCharacterFull(m.id)
                if (jikanData != null) {
                    m.description = jikanData.about

                    parseCharacterAboutFields(m, jikanData.about)

                    jikanData.images?.jpg?.largeImageUrl?.let { m.image = it }
                        ?: jikanData.images?.jpg?.imageUrl?.let { m.image = it }

                    val roles = arrayListOf<Media>()

                    jikanData.anime.forEach { role ->
                        role.anime?.let { animeEntry ->
                            val media = animeEntry.toMedia(isAnime = true)
                            media.relation = role.role
                            roles.add(media)
                        }
                    }

                    jikanData.manga.forEach { role ->
                        role.manga?.let { mangaEntry ->
                            val media = mangaEntry.toMedia(isAnime = false)
                            media.relation = role.role
                            roles.add(media)
                        }
                    }
                    roles.sortByDescending { it.idMAL }
                    m.roles = roles
                    
                    val voiceActors = arrayListOf<Author>()
                    jikanData.voices.forEach { voice ->
                        voice.person?.let { person ->
                            val vActor = Author(
                                id = person.malId,
                                name = person.name,
                                image = person.images?.jpg?.imageUrl,
                                role = voice.language
                            )
                            voiceActors.add(vActor)
                        }
                    }
                    m.voiceActor = voiceActors
                }
            }
            character.postValue(m)
            return
        }
        character.postValue(Anilist.query.getCharacterDetails(m))
    }

    private fun parseCharacterAboutFields(m: Character, about: String?) {
        if (about.isNullOrBlank()) return
        val lines = about.lines()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("Age:", ignoreCase = true) && m.age == null) {
                m.age = trimmed.substringAfter(":").trim()
            }
            if (trimmed.startsWith("Gender:", ignoreCase = true) && m.gender == null) {
                m.gender = trimmed.substringAfter(":").trim()
            }
            if (trimmed.startsWith("Birthday:", ignoreCase = true) && m.dateOfBirth == null) {
                val raw = trimmed.substringAfter(":").trim()
                if (raw.isNotBlank()) {
                    m.dateOfBirth = ani.dantotsu.connections.anilist.api.FuzzyDate()
                    m.description = about.replace(trimmed, "").trim()
                    try {
                        val parts = raw.replace(Regex("[^\\w\\s,]"), "").trim().split("\\s+".toRegex())
                        if (parts.isNotEmpty()) {
                            val months = mapOf(
                                "january" to 1, "february" to 2, "march" to 3, "april" to 4,
                                "may" to 5, "june" to 6, "july" to 7, "august" to 8,
                                "september" to 9, "october" to 10, "november" to 11, "december" to 12
                            )
                            val monthNum = months[parts[0].lowercase()]
                            val day = if (parts.size > 1) parts[1].filter { it.isDigit() }.toIntOrNull() else null
                            m.dateOfBirth = ani.dantotsu.connections.anilist.api.FuzzyDate(
                                month = monthNum,
                                day = day
                            )
                        }
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private val studio: MutableLiveData<Studio> = MutableLiveData(null)
    fun getStudio(): LiveData<Studio> = studio
    /** Its first pages are shown early; turning the phone then must not leave it at those. */
    private var studioComplete = false
    suspend fun loadStudio(m: Studio) {
        if (studioComplete) return
        if (PrefManager.getVal(PrefName.RescueMode)) {
            tryWithSuspend {
                val yearMedia = mutableMapOf<String, ArrayList<Media>>()
                val seenIds = mutableSetOf<Int>()
                var page = 1
                var hasNext = true

                while (hasNext && page <= 10) {
                    val resp = MAL.jikan.getProducerAnime(m.id.toIntOrNull() ?: 0, page) ?: break
                    resp.data.forEach { jikanData ->
                        if (!seenIds.contains(jikanData.malId)) {
                            seenIds.add(jikanData.malId)
                            val media = Media(jikanData, isAnime = true)
                            val status = jikanData.status?.uppercase() ?: ""
                            val year = jikanData.aired?.from?.take(4) ?: "TBA"
                            val title = if (status.contains("CANCEL")) "CANCELLED" else year
                            if (!yearMedia.containsKey(title)) yearMedia[title] = arrayListOf()
                            yearMedia[title]?.add(media)
                        }
                    }
                    hasNext = resp.pagination?.hasNextPage == true
                    if (hasNext) {
                        kotlinx.coroutines.delay(350)
                        page++
                    }
                }

                if (yearMedia.contains("CANCELLED")) {
                    val cancelled = yearMedia["CANCELLED"]!!
                    yearMedia.remove("CANCELLED")
                    yearMedia["CANCELLED"] = cancelled
                }
                m.yearMedia = yearMedia
            }
            studio.postValue(m)
            studioComplete = true
            return
        }
        studio.postValue(Anilist.query.getStudioDetails(m) { studio.postValue(it) })
        studioComplete = true
    }

    private val author: MutableLiveData<Author> = MutableLiveData(null)
    fun getAuthor(): LiveData<Author> = author
    suspend fun loadAuthor(m: Author) {
        if (author.value != null) return
        if (PrefManager.getVal(PrefName.RescueMode)) {
            tryWithSuspend {
                val jikanData = MAL.jikan.getPersonFull(m.id)
                if (jikanData != null) {
                    if (!jikanData.about.isNullOrBlank()) {
                        m.about = jikanData.about
                    }

                    jikanData.images?.jpg?.largeImageUrl?.let { m.image = it }
                        ?: jikanData.images?.jpg?.imageUrl?.let { m.image = it }

                    if (!jikanData.birthday.isNullOrBlank()) {
                        try {
                            val isoFormat = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
                            val parsed = isoFormat.parse(jikanData.birthday.take(19))
                            if (parsed != null) {
                                val displayFormat = java.text.SimpleDateFormat("MMMM d, yyyy", Locale.getDefault())
                                m.dateOfBirth = displayFormat.format(parsed)
                            }
                        } catch (_: Exception) {
                            m.dateOfBirth = jikanData.birthday.substringBefore("T")
                        }
                    }
                    
                    val yearMedia = mutableMapOf<String, ArrayList<Media>>()

                    jikanData.anime.forEach { role ->
                        role.anime?.let { animeEntry ->
                            val positionKey = role.position?.ifBlank { "Other" } ?: "Other"
                            val title = "$positionKey (Anime)"
                            if (!yearMedia.containsKey(title)) yearMedia[title] = arrayListOf()
                            val media = animeEntry.toMedia(isAnime = true)
                            media.relation = role.position
                            yearMedia[title]?.add(media)
                        }
                    }

                    jikanData.manga.forEach { role ->
                        role.manga?.let { mangaEntry ->
                            val positionKey = role.position?.ifBlank { "Other" } ?: "Other"
                            val title = "$positionKey (Manga)"
                            if (!yearMedia.containsKey(title)) yearMedia[title] = arrayListOf()
                            val media = mangaEntry.toMedia(isAnime = false)
                            media.relation = role.position
                            yearMedia[title]?.add(media)
                        }
                    }

                    val voiceMediaMap = mutableMapOf<Int, Media>()
                    jikanData.voices.forEach { voice ->
                        voice.anime?.let { animeEntry ->
                            val characterInfo = if (voice.character != null) {
                                "${voice.character.name ?: ""}${if (!voice.role.isNullOrBlank()) " (${voice.role})" else ""}"
                            } else ""
                            
                            val existing = voiceMediaMap[animeEntry.malId]
                            if (existing != null) {
                                if (characterInfo.isNotEmpty()) {
                                    existing.relation = if (existing.relation.isNullOrBlank()) {
                                        characterInfo
                                    } else {
                                        "${existing.relation} / $characterInfo"
                                    }
                                }
                            } else {
                                val media = animeEntry.toMedia(isAnime = true)
                                media.relation = characterInfo
                                voiceMediaMap[animeEntry.malId] = media
                            }
                        }
                    }
                    if (voiceMediaMap.isNotEmpty()) {
                        yearMedia["Voice Roles (Anime)"] = ArrayList(voiceMediaMap.values)
                    }

                    yearMedia.forEach { (_, list) ->
                        list.sortByDescending { it.idMAL }
                    }

                    val sortedYearMedia = linkedMapOf<String, ArrayList<Media>>()
                    yearMedia.entries
                        .sortedByDescending { it.value.size }
                        .forEach { sortedYearMedia[it.key] = it.value }
                    m.yearMedia = sortedYearMedia

                    val characters = arrayListOf<Character>()
                    jikanData.voices.forEach { voice ->
                        voice.character?.let { charEntry ->
                            val c = Character(
                                id = charEntry.malId,
                                name = charEntry.name,
                                image = charEntry.images?.jpg?.imageUrl ?: charEntry.images?.webp?.imageUrl,
                                banner = null,
                                role = voice.role ?: "",
                                isFav = false
                            )
                            characters.add(c)
                        }
                    }
                    m.character = characters
                }
            }
            author.postValue(m)
            return
        }
        author.postValue(Anilist.query.getAuthorDetails(m))
    }

    private var cachedAllCalendarData: Map<String, MutableList<Media>>? = null
    private var cachedLibraryCalendarData: Map<String, MutableList<Media>>? = null
    private var cachedDubAnilistIds: Set<Int>? = null
    private var cachedDubMalIds: Set<Int>? = null
    private val calendar: MutableLiveData<Map<String, MutableList<Media>>> = MutableLiveData(null)
    private val calendarLoad = LatestLoad()
    fun getCalendar(): LiveData<Map<String, MutableList<Media>>> = calendar
    suspend fun loadCalendar(showOnlyLibrary: Boolean = false, showOnlyDubbed: Boolean = false) {
        calendarLoad.run(
            load = {
                if (PrefManager.getVal(PrefName.RescueMode)) loadCalendarFromJikan(showOnlyLibrary, showOnlyDubbed)
                else loadCalendarFromAnilist(showOnlyLibrary, showOnlyDubbed)
            },
            show = calendar::postValue,
        )
    }

    private suspend fun loadCalendarFromAnilist(showOnlyLibrary: Boolean, showOnlyDubbed: Boolean): Map<String, MutableList<Media>> {
        var fresh: Pair<Map<String, MutableList<Media>>, Map<String, MutableList<Media>>>? = null
        if (cachedAllCalendarData == null || cachedLibraryCalendarData == null) {
            val curr = System.currentTimeMillis() / 1000
            val (res, userLibrary) = coroutineScope {
                val week = async { Anilist.query.recentlyUpdated(curr - 86400, curr + (86400 * 6)) }
                val lists = async { Anilist.query.getMediaLists(true, Anilist.userid ?: 0) }
                week.await() to lists.await()
            }
            val df = DateFormat.getDateInstance(DateFormat.FULL)
            val tf = calendarTimeFormat()
            val allMap = mutableMapOf<String, MutableList<Media>>()
            val libraryMap = mutableMapOf<String, MutableList<Media>>()
            val idMap = mutableMapOf<String, MutableList<Int>>()

            val libraryMediaIds = userLibrary.flatMap { it.value }.map { it.id }

            res.forEach {
                val v = it.relation?.split(",")?.map { i -> i.toLong() }!!
                val dateInfo = df.format(Date(v[1] * 1000))
                val timeInfo = tf.format(Date(v[1] * 1000))
                val list = allMap.getOrPut(dateInfo) { mutableListOf() }
                val libraryList = if (libraryMediaIds.contains(it.id)) {
                    libraryMap.getOrPut(dateInfo) { mutableListOf() }
                } else {
                    null
                }
                val idList = idMap.getOrPut(dateInfo) { mutableListOf() }
                it.relation = CalendarWeek.relation("Episode ${v[0]}", timeInfo, v[1] * 1000)
                if (!idList.contains(it.id)) {
                    idList.add(it.id)
                    list.add(it)
                    libraryList?.add(it)
                }
            }

            // An empty week means the load failed (or returned nothing): don't keep it,
            // so the next load (filter toggle, refresh) fetches again.
            if (allMap.isNotEmpty()) {
                cachedAllCalendarData = allMap
                cachedLibraryCalendarData = libraryMap
            }
            fresh = allMap to libraryMap
        }

        var cacheToUse: Map<String, MutableList<Media>> = if (showOnlyLibrary) {
            cachedLibraryCalendarData ?: fresh?.second ?: emptyMap()
        } else {
            cachedAllCalendarData ?: fresh?.first ?: emptyMap()
        }
        if (showOnlyDubbed) {
            cacheToUse = applyDubFilter(cacheToUse, rescueMode = false)
        }
        return withAllDays(cacheToUse)
    }

    private suspend fun loadCalendarFromJikan(showOnlyLibrary: Boolean, showOnlyDubbed: Boolean): Map<String, MutableList<Media>> {
        var fresh: Pair<Map<String, MutableList<Media>>, Map<String, MutableList<Media>>>? = null
        if (cachedAllCalendarData == null || cachedLibraryCalendarData == null) {
            val jikan = MAL.jikan
            val df = DateFormat.getDateInstance(DateFormat.FULL)

            val tf = calendarTimeFormat()

            val allMap = mutableMapOf<String, MutableList<Media>>()
            val libraryMap = mutableMapOf<String, MutableList<Media>>()

            val watchingMalIds = mutableSetOf<Int>()
            val watchedEpisodesMap = mutableMapOf<Int, Int>()
            if (MAL.token != null) {
                tryWithSuspend {
                    var offset = 0
                    do {
                        val listResp = MAL.query.getUserAnimeList(
                            status = "watching", limit = 100, offset = offset
                        )
                        listResp?.data?.forEach { entry ->
                            watchingMalIds.add(entry.node.id)
                            watchedEpisodesMap[entry.node.id] =
                                entry.listStatus?.numEpisodesWatched ?: 0
                        }
                        offset += 100
                    } while (listResp?.paging?.next != null)
                }
            }

            val viewer = ZoneId.systemDefault()
            val today = LocalDate.now(viewer)
            val week = (-1L..6L).map(today::plusDays)
            val airingsByDate = week.associateWith { mutableListOf<Pair<Long, Media>>() }

            for (day in DayOfWeek.entries) {
                val seenIds = mutableSetOf<Int>()
                var page = 1
                var hasNext = true
                while (hasNext) {
                    val resp = jikan.getSchedules(
                        filter = day.name.lowercase(Locale.ROOT), page = page, limit = 25
                    ) ?: break
                    resp.data.forEach { jikanData ->
                        if (!seenIds.add(jikanData.malId)) return@forEach
                        val broadcast = jikanData.broadcast
                        val startedAt = jikanData.aired?.from?.let { from ->
                            runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(from.take(19))?.time }.getOrNull()
                        }
                        val watched = watchedEpisodesMap[jikanData.malId]
                        WeeklyBroadcast.airings(day, broadcast?.time, broadcast?.timezone, week.first(), week.last(), viewer).forEach { airing ->
                            val moment = airing.airsAt ?: airing.date.atTime(12, 0).atZone(viewer).toInstant().toEpochMilli()
                            val episode = startedAt?.let { WeeklyBroadcast.episodeAt(moment, it, jikanData.episodes) }
                            val media = Media(jikanData, isAnime = true)
                            media.userProgress = watched
                            media.anime?.nextAiringEpisode = episode?.coerceAtLeast(watched ?: 0)
                            // the number is counted, not announced: name it only when the user's own progress agrees
                            val label = if (watched != null && episode == watched + 1) "Episode $episode" else ""
                            media.relation = CalendarWeek.relation(label, airing.airsAt?.let { tf.format(Date(it)) }.orEmpty(), airing.airsAt)
                            airingsByDate.getValue(airing.date).add((airing.airsAt ?: Long.MAX_VALUE) to media)
                        }
                    }
                    hasNext = resp.pagination?.hasNextPage == true
                    page++
                }
            }

            if (airingsByDate.values.any { it.isNotEmpty() }) {
                airingsByDate.forEach { (date, airings) ->
                    val key = df.format(Date.from(date.atStartOfDay(viewer).toInstant()))
                    val media = airings.sortedBy { it.first }.mapTo(mutableListOf()) { it.second }
                    allMap[key] = media
                    media.filterTo(mutableListOf()) { it.id in watchingMalIds }
                        .takeIf { it.isNotEmpty() }?.let { libraryMap[key] = it }
                }
            }

            // An empty week means the load failed (or returned nothing): don't keep it,
            // so the next load (filter toggle, refresh) fetches again.
            if (allMap.isNotEmpty()) {
                cachedAllCalendarData = allMap
                cachedLibraryCalendarData = libraryMap
            }
            fresh = allMap to libraryMap
        }

        var cacheToUse: Map<String, MutableList<Media>> = if (showOnlyLibrary) {
            cachedLibraryCalendarData ?: fresh?.second ?: emptyMap()
        } else {
            cachedAllCalendarData ?: fresh?.first ?: emptyMap()
        }
        if (showOnlyDubbed) {
            cacheToUse = applyDubFilter(cacheToUse, rescueMode = true)
        }
        return withAllDays(cacheToUse)
    }

    /** airing times in the phone's own 12- or 24-hour setting, not the language's default */
    private fun calendarTimeFormat(): DateFormat =
        ani.dantotsu.currContext()?.let { android.text.format.DateFormat.getTimeFormat(it) }
            ?: DateFormat.getTimeInstance(DateFormat.SHORT)

    /**
     * A filter leaves out the days it empties. The calendar keeps every day of the week in
     * place (an empty one says so), so a day never turns into another date under the user.
     */
    private fun withAllDays(filtered: Map<String, MutableList<Media>>): Map<String, MutableList<Media>> {
        val days = cachedAllCalendarData?.keys ?: return filtered
        return days.associateWithTo(linkedMapOf()) { filtered[it] ?: mutableListOf() }
    }

    private suspend fun applyDubFilter(
        data: Map<String, MutableList<Media>>,
        rescueMode: Boolean
    ): Map<String, MutableList<Media>> {
        ensureDubDataLoaded()
        val dubAnilistIds = cachedDubAnilistIds ?: emptySet()
        val dubMalIds = cachedDubMalIds ?: emptySet()

        val filteredMap = linkedMapOf<String, MutableList<Media>>()
        data.forEach { (date, mediaList) ->
            val filteredList = mediaList.filter { media ->
                if (rescueMode) {
                    (media.idMAL != null && dubMalIds.contains(media.idMAL)) || dubMalIds.contains(media.id)
                } else {
                    dubAnilistIds.contains(media.id) || (media.idMAL != null && dubMalIds.contains(media.idMAL))
                }
            }.toMutableList()
            if (filteredList.isNotEmpty()) {
                filteredMap[date] = filteredList
            }
        }
        return filteredMap
    }

    private suspend fun ensureDubDataLoaded() {
        if (cachedDubAnilistIds != null && cachedDubMalIds != null) return

        val feedItems = tryWithSuspend {
            val response = client.get(DUB_FEED_URL)
            Mapper.json.decodeFromString<List<DubEpisodeFeedItem>>(response.text)
        } ?: emptyList()

        if (feedItems.isNotEmpty()) {
            cachedDubAnilistIds = feedItems.mapNotNull { it.id }.toSet()
            cachedDubMalIds = feedItems.mapNotNull { it.idMal }.toSet()
        }
    }
}

@Serializable
private data class DubEpisodeFeedItem(
    @SerialName("id") val id: Int? = null,
    @SerialName("idMal") val idMal: Int? = null,
)

private fun JikanRoleMedia.toMedia(isAnime: Boolean) = Media(
    id = malId,
    idMAL = malId,
    name = title,
    nameRomaji = title ?: "",
    userPreferredName = title ?: "",
    cover = images?.jpg?.largeImageUrl ?: images?.jpg?.imageUrl,
    isAdult = false,
    format = if (isAnime) "TV" else "MANGA",
    anime = if (isAnime) Anime(null, null, null) else null,
    manga = if (isAnime) null else Manga(),
)
