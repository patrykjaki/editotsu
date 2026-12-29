package ani.dantotsu.together

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Syncplay wire format: one JSON object per line. Only what a watch party needs:
 * Hello, State, Set (file, ready, user), List, Chat, Error and the StartTLS offer.
 * Compatible with the desktop client and other apps' watch-together rooms.
 */
object SyncplayMessages {
    const val VERSION = "1.2.255"
    const val REAL_VERSION = "1.7.3"

    const val MAX_LINE = 16 * 1024
    const val MAX_MEMBERS = 64
    const val MAX_NAME = 64
    const val MAX_CHAT = 500
    /** The usual server cuts longer ones. */
    const val MAX_CHAT_SENT = 150
    const val MAX_FILE_NAME = 250
    const val MAX_SECONDS = 12.0 * 60 * 60
    private const val MAX_COUNTER = 1_000_000
    private const val MAX_DEPTH = 16

    fun startTls(): String = line { put("TLS", buildJsonObject { put("startTLS", "send") }) }

    /** [passwordMd5] is the hex the protocol asks for; null for a server without a password. */
    fun hello(username: String, room: String, passwordMd5: String? = null): String = line {
        put("Hello", buildJsonObject {
            put("username", username)
            put("room", buildJsonObject { put("name", room) })
            passwordMd5?.let { put("password", it) }
            put("version", VERSION)
            put("realversion", REAL_VERSION)
            put("features", buildJsonObject {
                put("sharedPlaylists", false)
                put("chat", true)
                put("featureList", true)
                put("readiness", true)
                put("managedRooms", false)
            })
        })
    }

    fun file(name: String, durationMs: Long): String = line {
        put("Set", buildJsonObject {
            put("file", buildJsonObject {
                put("name", name.take(MAX_FILE_NAME))
                put("duration", durationMs / 1000.0)
                // some servers drop a file without a size; streams have none
                put("size", 0)
            })
        })
    }

    fun ready(isReady: Boolean): String = line {
        put("Set", buildJsonObject {
            put("ready", buildJsonObject {
                put("isReady", isReady)
                put("manuallyInitiated", false)
            })
        })
    }

    fun chat(message: String): String = line { put("Chat", message) }

    fun list(): String = line { put("List", JsonNull) }

    /** Our play state; null [report] answers the ping only. The counters are explained in [RoomSync]. */
    internal fun state(
        report: Report?,
        echoServerTime: Double?,
        nowSec: Double,
        rttSec: Double,
        clientIgnoring: Int,
        serverIgnoring: Int,
    ): String = line {
        put("State", buildJsonObject {
            if (report != null) put("playstate", buildJsonObject {
                put("position", report.positionMs / 1000.0)
                put("paused", !report.playing)
                if (report.seek) put("doSeek", true)
            })
            put("ping", buildJsonObject {
                echoServerTime?.let { put("latencyCalculation", it) }
                put("clientLatencyCalculation", nowSec)
                put("clientRtt", rttSec)
            })
            if (clientIgnoring > 0 || serverIgnoring > 0) {
                put("ignoringOnTheFly", buildJsonObject {
                    if (serverIgnoring > 0) put("server", serverIgnoring)
                    if (clientIgnoring > 0) put("client", clientIgnoring)
                })
            }
        })
    }

    // ---- incoming ----

    sealed interface Incoming {
        data class TlsAnswer(val supported: Boolean) : Incoming
        data class Hello(val username: String?, val room: String?) : Incoming
        data class State(
            val positionMs: Long?,
            val paused: Boolean?,
            val doSeek: Boolean,
            val setBy: String?,
            val serverTime: Double?,
            val echoedClientTime: Double?,
            val serverIgnoring: Int?,
            val clientIgnoring: Int?,
        ) : Incoming
        data class User(
            val name: String,
            val room: String?,
            val file: File?,
            val left: Boolean,
        ) : Incoming
        data class Ready(val name: String, val isReady: Boolean) : Incoming
        data class Members(val members: List<Member>) : Incoming
        data class Chat(val name: String, val message: String) : Incoming
        data class Error(val message: String) : Incoming
    }

    /** [durationMs] 0 = not told. */
    data class File(val name: String, val durationMs: Long)

    data class Member(val name: String, val file: File?, val isReady: Boolean?)

    /** Every message in one line; unknown or malformed parts are skipped. Never throws. */
    fun parse(line: String, currentRoom: String): List<Incoming> {
        val root = readObject(line) ?: return emptyList()
        val out = mutableListOf<Incoming>()
        root.obj("TLS")?.let { tls ->
            out += Incoming.TlsAnswer(tls.text("startTLS").equals("true", ignoreCase = true))
        }
        root.obj("Hello")?.let { h -> out += Incoming.Hello(h.name("username"), h.obj("room")?.name("name")) }
        root.obj("Error")?.let { e -> out += Incoming.Error(WatchPartyText.cleanText(e.text("message").orEmpty(), 200)) }
        root.obj("Set")?.let { set ->
            set.obj("user")?.entries?.take(MAX_MEMBERS)?.forEach { (name, value) ->
                val user = value as? JsonObject ?: return@forEach
                if (!validName(name)) return@forEach
                out += Incoming.User(name, user.obj("room")?.name("name"), file(user), user.obj("event")?.containsKey("left") == true)
            }
            set.obj("ready")?.let { r ->
                val name = r.name("username")
                val ready = r.bool("isReady")
                if (name != null && ready != null) out += Incoming.Ready(name, ready)
            }
        }
        root.obj("List")?.obj(currentRoom)?.let { room ->
            out += Incoming.Members(room.entries.take(MAX_MEMBERS).mapNotNull { (name, value) ->
                val m = value as? JsonObject ?: return@mapNotNull null
                if (validName(name)) Member(name, file(m), m.bool("isReady")) else null
            })
        }
        root.obj("Chat")?.let { c ->
            val name = c.name("username")
            val message = c.text("message")
            if (name != null && message != null) out += Incoming.Chat(name, message.take(MAX_CHAT))
        }
        root.obj("State")?.let { s ->
            val play = s.obj("playstate")
            val ping = s.obj("ping")
            val ignoring = s.obj("ignoringOnTheFly")
            out += Incoming.State(
                positionMs = play?.millis("position"),
                paused = play?.bool("paused"),
                doSeek = play?.bool("doSeek") ?: false,
                setBy = play?.name("setBy"),
                serverTime = ping?.number("latencyCalculation"),
                echoedClientTime = ping?.number("clientLatencyCalculation"),
                serverIgnoring = ignoring?.counter("server"),
                clientIgnoring = ignoring?.counter("client"),
            )
        }
        return out
    }

    /** One JSON object, or null when it is too long, too deep or broken. */
    internal fun readObject(text: String): JsonObject? {
        if (text.length > MAX_LINE || tooDeep(text)) return null
        return runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
    }

    private fun tooDeep(text: String): Boolean {
        var depth = 0
        var quoted = false
        var escaped = false
        for (c in text) when {
            escaped -> escaped = false
            quoted -> if (c == '\\') escaped = true else if (c == '"') quoted = false
            c == '"' -> quoted = true
            c == '{' || c == '[' -> if (++depth > MAX_DEPTH) return true
            c == '}' || c == ']' -> depth--
        }
        return false
    }

    private fun file(of: JsonObject): File? {
        val file = of.obj("file") ?: return null
        val name = file.text("name") ?: return null
        return File(name.take(MAX_FILE_NAME), file.millis("duration") ?: 0)
    }

    private fun validName(name: String) = name.isNotBlank() && name.length <= MAX_NAME

    private fun line(build: JsonObjectBuilder.() -> Unit): String = buildJsonObject(build).toString() + "\r\n"

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.value(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }
    private fun JsonObject.name(key: String): String? = text(key)?.takeIf(::validName)
    // "NaN" and "Infinity" read as numbers, so only finite ones count
    private fun JsonObject.number(key: String): Double? =
        value(key)?.takeUnless { it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
    private fun JsonObject.millis(key: String): Long? =
        number(key)?.takeIf { it in 0.0..MAX_SECONDS }?.let { (it * 1000).toLong() }
    private fun JsonObject.counter(key: String): Int? = value(key)?.intOrNull?.takeIf { it in 1..MAX_COUNTER }
    private fun JsonObject.bool(key: String): Boolean? = value(key)?.takeUnless { it.isString }?.booleanOrNull
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
