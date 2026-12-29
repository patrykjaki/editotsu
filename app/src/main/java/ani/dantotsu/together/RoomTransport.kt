package ani.dantotsu.together

/** Where a room lives. Named by the person or by an invite. */
data class RoomServer(val host: String, val port: Int) {
    override fun toString() = if (':' in host) "[$host]:$port" else "$host:$port"

    companion object {
        const val DEFAULT_PORT = 8999

        /**
         * Watch party links of the related apps leave this server out, so a link without one
         * means it. Used to read and write links only, never picked without being shown.
         */
        val LINK_DEFAULT = RoomServer("syncplay.pl", DEFAULT_PORT)
        private val NAME = Regex("""[a-z0-9]([a-z0-9._-]{0,251}[a-z0-9])?""")
        private val V6 = Regex("""[0-9a-f:.]{2,45}""")

        /** "host", "host:port", "[v6]:port". Null when it can't be a server. */
        fun parse(input: String?): RoomServer? {
            val text = input?.trim()?.lowercase()?.removePrefix("syncplay://")?.substringBefore('/').orEmpty()
            val v6 = text.startsWith("[")
            val host = if (v6) text.substring(1).substringBefore(']') else text.substringBefore(':')
            val rest = if (v6) text.substringAfter(']', "?") else text.substring(host.length)
            val port = when {
                rest.isEmpty() -> DEFAULT_PORT
                rest.startsWith(":") -> rest.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
                else -> return null
            }
            val valid = if (v6) ':' in host && V6.matches(host) else NAME.matches(host)
            return if (valid) RoomServer(host, port) else null
        }
    }
}

enum class CloseReason {
    /** Dropped, unreachable or timed out: worth another try. */
    LOST,
    NO_ENCRYPTION,
    BAD_CERTIFICATE,
    /** An invite pointed into the local network. */
    PRIVATE_ADDRESS,
}

/** Opens encrypted line connections. Implementations never fall back to an unencrypted one. */
fun interface RoomConnector {
    /**
     * Returns at once. [listener] is called on the session's own thread.
     * With [publicOnly] an address inside the local network is refused after the name lookup.
     */
    fun open(server: RoomServer, publicOnly: Boolean, listener: Listener): RoomConnection

    interface Listener {
        /** Encrypted and ready for lines. */
        fun onOpen()
        fun onLine(line: String)
        /** Called once; nothing follows. Not called after [RoomConnection.close]. */
        fun onClosed(reason: CloseReason)
    }
}

interface RoomConnection {
    /** Never blocks; a line for a closed connection is dropped. */
    fun send(line: String)
    fun close()
}

/** A clock that never jumps, and its timers. Everything runs on the session's one thread. */
interface RoomClock {
    val nowMs: Long
    fun after(delayMs: Long, run: () -> Unit): Timer

    fun interface Timer {
        fun cancel()
    }
}

/** Undoes gzip. Null when the data is broken or longer than [max] bytes. */
fun interface Unpack {
    fun gzip(data: ByteArray, max: Int): ByteArray?
}
