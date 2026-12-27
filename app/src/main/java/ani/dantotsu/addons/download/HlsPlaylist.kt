package ani.dantotsu.addons.download

import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer

/** How a run of segments is locked. A stream may change the key as often as it likes. */
internal class HlsKey(val url: String, private val iv: ByteArray?) {
    /** Without an IV of its own, a segment uses its number in the stream. */
    fun ivFor(sequence: Long): ByteArray = iv ?: ByteBuffer.allocate(16).putLong(8, sequence).array()
}

internal class HlsSegment(val url: String, val key: HlsKey?, val sequence: Long, val range: String?)

/** The best picture of a master playlist. [audioUrl] is set when its sound comes as a stream of its own. */
internal class HlsVariant(val url: String, val audioUrl: String?, val audioLanguage: String)

/** The parts of a media playlist a download needs. Fragmented MP4 headers count as segments, in their place. */
internal class HlsPlaylist(val segments: List<HlsSegment>, val durationSeconds: Double) {
    companion object {
        private val URI_ATTRIBUTE = Regex("URI=\"([^\"]+)\"")
        private val IV_ATTRIBUTE = Regex("IV=0x([0-9a-fA-F]+)", RegexOption.IGNORE_CASE)
        private val BANDWIDTH = Regex("[:,]BANDWIDTH=(\\d+)")
        private val MAP_RANGE = Regex("BYTERANGE=\"([^\"]+)\"")

        fun resolve(base: String, reference: String): String {
            if (reference.startsWith("http://") || reference.startsWith("https://")) return reference
            return runCatching { URI(base).resolve(reference).toString() }
                .getOrElse { base.substringBefore('?').substringBeforeLast('/') + "/" + reference }
        }

        fun parse(lines: List<String>, playlistUrl: String): HlsPlaylist {
            val segments = mutableListOf<HlsSegment>()
            var key: HlsKey? = null
            var sequence = 0L
            var duration = 0.0
            var range: String? = null
            var rangeEnd = 0L

            // "length@start"; without a start it goes on where the last one ended
            fun byteRange(value: String, from: Long): LongRange? {
                val length = value.substringBefore('@').trim().toLongOrNull() ?: return null
                val start = value.substringAfter('@', "").trim().toLongOrNull() ?: from
                return start until start + length
            }

            for (raw in lines) {
                val line = raw.trim()
                fun uri() = URI_ATTRIBUTE.find(line)?.groupValues?.get(1)?.let { resolve(playlistUrl, it) }
                when {
                    line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                        sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                    line.startsWith("#EXTINF:") ->
                        duration += line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                    // Saving it anyway would give a file nothing can play.
                    line.startsWith("#EXT-X-KEY:") && "METHOD=NONE" !in line && "METHOD=AES-128" !in line ->
                        throw IOException("This video is locked by its provider and can't be downloaded")
                    line.startsWith("#EXT-X-KEY:") -> key = if ("METHOD=NONE" in line) null else uri()?.let { url ->
                        HlsKey(url, IV_ATTRIBUTE.find(line)?.groupValues?.get(1)?.let(::parseIv))
                    }
                    line.startsWith("#EXT-X-MAP:") -> uri()?.let { url ->
                        val part = MAP_RANGE.find(line)?.groupValues?.get(1)?.let { byteRange(it, from = 0L) }
                        segments += HlsSegment(url, key, sequence, part?.header())
                    }
                    line.startsWith("#EXT-X-BYTERANGE:") -> byteRange(line.substringAfter(':'), from = rangeEnd)?.let {
                        rangeEnd = it.last + 1
                        range = it.header()
                    }
                    line.isNotEmpty() && !line.startsWith("#") -> {
                        segments += HlsSegment(resolve(playlistUrl, line), key, sequence++, range)
                        range = null
                    }
                }
            }
            return HlsPlaylist(segments, duration)
        }

        /** Null when [lines] is already a media playlist. */
        fun bestVariant(lines: List<String>, playlistUrl: String): HlsVariant? {
            fun String.quoted(name: String) = Regex("[:,]$name=\"([^\"]*)\"").find(this)?.groupValues?.get(1)
            val best = lines.withIndex().filter { it.value.startsWith("#EXT-X-STREAM-INF") }
                .mapNotNull { (index, info) ->
                    val url = lines.drop(index + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                    url?.let { info to resolve(playlistUrl, it.trim()) }
                }
                .maxByOrNull { (info, _) -> BANDWIDTH.find(info)?.groupValues?.get(1)?.toLongOrNull() ?: 0L }
                ?: return null
            val group = best.first.quoted("AUDIO")
            val sounds = lines.filter {
                it.startsWith("#EXT-X-MEDIA:") && "TYPE=AUDIO" in it && group != null &&
                    it.quoted("GROUP-ID") == group
            }
            val sound = sounds.firstOrNull { "DEFAULT=YES" in it } ?: sounds.firstOrNull()
            return HlsVariant(
                url = best.second,
                audioUrl = sound?.quoted("URI")?.takeIf { it.isNotBlank() }?.let { resolve(playlistUrl, it) },
                audioLanguage = sound?.let { it.quoted("LANGUAGE") ?: it.quoted("NAME") }.orEmpty(),
            )
        }

        private fun LongRange.header() = "bytes=$first-$last"

        private fun parseIv(hex: String): ByteArray {
            val raw = hex.padStart(32, '0').takeLast(32)
            return ByteArray(16) { raw.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }
    }
}
