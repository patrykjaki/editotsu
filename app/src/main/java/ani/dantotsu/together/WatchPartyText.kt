package ani.dantotsu.together

import kotlin.io.encoding.Base64

/** The same episode for everyone, whatever source each person plays it from. */
data class EpisodeKey(val anilistId: Int, val episode: String) {
    companion object {
        private val NUMBER = Regex("""[0-9]{1,5}(\.[0-9]{1,2})?""")

        /** "01" and "1.0" are episode 1. Null for anything that isn't a plain number. */
        fun of(anilistId: Int, episode: String): EpisodeKey? {
            val text = episode.trim()
            if (anilistId <= 0 || !NUMBER.matches(text)) return null
            val whole = text.substringBefore('.').trimStart('0').ifEmpty { "0" }
            val part = text.substringAfter('.', "").trimEnd('0')
            return EpisodeKey(anilistId, if (part.isEmpty()) whole else "$whole.$part")
        }
    }
}

/** Invite links, room names, the file name we announce and what we read from others. */
object WatchPartyText {
    private const val SCHEME = "editotsu"
    private val LINK_SCHEMES = setOf("editotsu", "dantotsu", "dartotsu")
    private const val HOST = "together"
    private const val ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789"
    const val MAX_ROOM = 64
    const val MAX_USERNAME = 16
    private const val MAX_LINK = 1_024

    /** [server] is null when the link doesn't name one. */
    data class Invite(val room: String, val server: RoomServer?)

    /**
     * 12 random characters: rooms on a public server can't be guessed.
     * [random] must be cryptographic; it returns a number from 0 until its argument.
     */
    fun newRoomName(random: (Int) -> Int): String = "edi-" + randomText(12, random)

    fun newUsername(random: (Int) -> Int): String = "edi-" + randomText(4, random)

    private fun randomText(length: Int, random: (Int) -> Int) =
        buildString { repeat(length) { append(ALPHABET[random(ALPHABET.length)]) } }

    fun inviteLink(room: String, server: RoomServer): String =
        "$SCHEME://$HOST?room=${percentEncode(room)}&server=${percentEncode(server.toString())}"

    /** An invite link of this or a related app, or a bare room name. */
    fun parseInvite(input: String?): Invite? {
        val raw = input?.trim()?.takeIf { it.length in 1..MAX_LINK } ?: return null
        if ("://" !in raw) return validRoom(raw)?.let { Invite(it, null) }
        if (raw.substringBefore("://").lowercase() !in LINK_SCHEMES) return null
        val rest = raw.substringAfter("://").substringBefore('#')
        val place = rest.substringBefore('?')
        if (place.substringBefore('/').lowercase() != HOST) return null
        val query = HashMap<String, String>()
        for (pair in rest.substringAfter('?', "").split('&')) {
            val key = pair.substringBefore('=', "")
            if (key.isNotEmpty()) query[key] = percentDecode(pair.substringAfter('=')) ?: return null
        }
        val room = validRoom(query["room"] ?: percentDecode(place.substringAfter('/', ""))) ?: return null
        val named = query["server"]?.takeIf { it.isNotBlank() } ?: return Invite(room, null)
        val server = RoomServer.parse(named)?.takeIf { isPublicHost(it.host) } ?: return null
        return Invite(room, server)
    }

    fun validRoom(room: String?): String? =
        room?.trim()?.takeIf { it.length in 1..MAX_ROOM && it == cleanText(it, MAX_ROOM) && ' ' !in it }

    /**
     * Links may name a server: never loopback, link-local or private ranges, so a link can't
     * make the app probe the local network. Only the name is judged here; the connection
     * checks the address the name leads to.
     */
    fun isPublicHost(host: String): Boolean {
        val h = host.lowercase().trim('[', ']').trimEnd('.')
        if (h.isEmpty() || h == "localhost" || LOCAL_ENDINGS.any { h.endsWith(it) }) return false
        if (':' in h) return !(h.startsWith("::") || h.startsWith("fe") || h.startsWith("fc") || h.startsWith("fd") || h.startsWith("ff"))
        val labels = h.split('.')
        // "2130706433", "0x7f.1" and "127.1" are addresses too
        val last = labels.last()
        if (last.all { it in '0'..'9' } || last.startsWith("0x")) {
            val v4 = labels.map { it.toIntOrNull()?.takeIf { n -> n in 0..255 && n.toString() == it } ?: return false }
            return v4.size == 4 && isPublicV4(v4[0], v4[1])
        }
        return '.' in h
    }

    private fun isPublicV4(a: Int, b: Int) = !(a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) ||
        (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 100 && b in 64..127) || a >= 224)

    private val LOCAL_ENDINGS = listOf(".local", ".localhost", ".internal", ".lan", ".home", ".home.arpa")

    private const val HEX = "0123456789ABCDEF"

    internal fun percentEncode(text: String): String = buildString {
        for (byte in text.encodeToByteArray()) {
            val b = byte.toInt() and 0xff
            val c = b.toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.~") append(c)
            else append('%').append(HEX[b shr 4]).append(HEX[b and 15])
        }
    }

    /** Null when an escape is broken. */
    internal fun percentDecode(text: String): String? {
        val source = text.encodeToByteArray()
        val out = ByteArray(source.size)
        var from = 0
        var to = 0
        while (from < source.size) {
            val c = source[from].toInt()
            out[to++] = when (c) {
                '%'.code -> {
                    if (from + 2 >= source.size) return null
                    val high = hex(source[from + 1])
                    val low = hex(source[from + 2])
                    if (high < 0 || low < 0) return null
                    from += 2
                    (high * 16 + low).toByte()
                }
                '+'.code -> ' '.code.toByte()
                else -> source[from]
            }
            from++
        }
        return out.decodeToString(0, to)
    }

    private fun hex(b: Byte) = HEX.indexOf(b.toInt().toChar(), ignoreCase = true)

    // ---- what we announce: "Title - Episode 5 [al:21 ep:5]" ----

    private val TAG = Regex("""\[al:([0-9]{1,9}) ep:([0-9]{1,5}(?:\.[0-9]{1,2})?)]""")
    private val OTHER_TAG = Regex("""\[dt\|[hg]\|[a-fA-F0-9]+]""")

    /** [title] empty = not told. [key] null = no AniList match, the label only. */
    fun fileName(title: String, episode: String, key: EpisodeKey?): String {
        val name = listOf(cleanText(title, 160), "Episode ${cleanText(episode, 20)}").filter { it.isNotEmpty() }
        return name.joinToString(" - ") + if (key == null) "" else " [al:${key.anilistId} ep:${key.episode}]"
    }

    /** The last tag counts: a title could hold something that looks like one. */
    fun parseTag(fileName: String?): EpisodeKey? =
        fileName?.let { TAG.findAll(it).lastOrNull() }?.let { EpisodeKey.of(it.groupValues[1].toInt(), it.groupValues[2]) }

    /** What another member is on, readable: tags removed. */
    fun describe(fileName: String?): String? =
        fileName?.replace(TAG, "")?.replace(OTHER_TAG, "")?.let { cleanText(it, 120) }?.takeIf { it.isNotEmpty() }

    /** Remote text on one line, without control, zero-width or direction characters. */
    fun cleanText(text: String, max: Int): String {
        val kept = buildString {
            for (c in text.take(max * 4)) when {
                c.isWhitespace() -> if (isNotEmpty() && last() != ' ') append(' ')
                c.isISOControl() || c.category == CharCategory.FORMAT -> Unit
                else -> append(c)
            }
        }.take(max)
        // the cut may have split a surrogate pair
        return (if (kept.lastOrNull()?.isHighSurrogate() == true) kept.dropLast(1) else kept).trim()
    }
}

/**
 * Collects the pieces of another app's share (chat lines "~dt1|id|index|count|data").
 * Only the show title and the episode label are kept; the stream link, headers and subtitle
 * links in it are never read into the app.
 */
class ShareReader(private val unpack: Unpack) {
    data class SharedTitle(val title: String, val episode: String)

    private class Pending(val count: Int, val startedMs: Long, val parts: MutableMap<Int, String> = HashMap())

    private val pending = LinkedHashMap<String, Pending>()

    /** A title when this piece completed a share. */
    fun add(sender: String, message: String, nowMs: Long): SharedTitle? {
        if (!isShare(message)) return null
        val f = message.removePrefix(PREFIX).split('|', limit = 4)
        if (f.size != 4) return null
        val index = f[1].toIntOrNull() ?: return null
        val count = f[2].toIntOrNull() ?: return null
        if (count !in 1..MAX_PIECES || index !in 0 until count || f[3].length > MAX_PIECE) return null
        val stale = pending.filterValues { nowMs - it.startedMs > PENDING_MS }.keys
        stale.forEach { pending.remove(it) }
        val key = "${sender.take(64)}|${f[0].take(32)}"
        if (key !in pending && pending.size >= MAX_PENDING) pending.remove(pending.keys.first())
        val share = pending.getOrPut(key) { Pending(count, nowMs) }
        if (share.count != count) return null
        share.parts[index] = f[3]
        if (share.parts.size < count) return null
        pending.remove(key)
        return read((0 until count).joinToString("") { share.parts[it].orEmpty() })
    }

    fun clear() = pending.clear()

    internal fun read(payload: String): SharedTitle? {
        if (!payload.startsWith("S:") || payload.length > MAX_PACKED * 2) return null
        val packed = runCatching { BASE64.decode(payload.removePrefix("S:").trimEnd('=')) }.getOrNull()
            ?.takeIf { it.size <= MAX_PACKED } ?: return null
        val text = unpack.gzip(packed, MAX_TEXT)?.takeIf { it.size <= MAX_TEXT } ?: return null
        val root = SyncplayMessages.readObject(text.decodeToString()) ?: return null
        val title = WatchPartyText.cleanText(root.text("i").orEmpty(), 120)
        val episode = WatchPartyText.cleanText(root.text("n").orEmpty(), 40)
        return if (title.isEmpty() && episode.isEmpty()) null else SharedTitle(title, episode)
    }

    companion object {
        private const val PREFIX = "~dt1|"
        const val MAX_PIECES = 16
        const val MAX_PIECE = 400
        const val MAX_PENDING = 8
        const val PENDING_MS = 60_000L
        const val MAX_PACKED = 8 * 1024
        const val MAX_TEXT = 16 * 1024
        private val BASE64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

        fun isShare(message: String) = message.startsWith(PREFIX)
    }
}
