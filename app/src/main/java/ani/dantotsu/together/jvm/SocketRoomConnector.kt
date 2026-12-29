package ani.dantotsu.together.jvm

import ani.dantotsu.together.CloseReason
import ani.dantotsu.together.RoomConnection
import ani.dantotsu.together.RoomConnector
import ani.dantotsu.together.RoomServer
import ani.dantotsu.together.SyncplayMessages
import ani.dantotsu.together.Unpack
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.util.concurrent.LinkedBlockingQueue
import java.util.zip.GZIPInputStream
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/**
 * Room connections over a socket. StartTLS is required: a server that doesn't offer it is
 * refused. Lines are capped so a server can't grow memory without end.
 * [post] moves a call to the session's thread.
 */
class SocketRoomConnector(
    private val factory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
    private val post: (() -> Unit) -> Unit,
) : RoomConnector {

    override fun open(server: RoomServer, publicOnly: Boolean, listener: RoomConnector.Listener): RoomConnection =
        Link(server, publicOnly, listener).also { it.start() }

    private inner class Link(
        private val server: RoomServer,
        private val publicOnly: Boolean,
        private val listener: RoomConnector.Listener,
    ) : RoomConnection {
        private val outgoing = LinkedBlockingQueue<String>(MAX_QUEUED)
        private val lock = Any()
        private var socket: Socket? = null
        @Volatile private var closed = false

        fun start() {
            thread(name = "room-in", isDaemon = true) {
                val reason = try {
                    read(connect())
                    CloseReason.LOST
                } catch (e: Exception) {
                    reasonFor(e)
                }
                val byUs = closed
                shut()
                if (!byUs) post { if (!closedByOwner) listener.onClosed(reason) }
            }
        }

        // only touched on the session's thread
        private var closedByOwner = false

        override fun send(line: String) {
            // a full queue means the connection is stuck; the read timeout ends it
            if (!closed) outgoing.offer(line)
        }

        override fun close() {
            closedByOwner = true
            closed = true
            // closing an encrypted socket writes to the network
            thread(name = "room-close", isDaemon = true) { shut() }
        }

        private fun shut() {
            closed = true
            outgoing.clear()
            outgoing.offer(END)
            synchronized(lock) { socket }?.let { runCatching { it.close() } }
        }

        /** Remembered at once, so [close] can end a connection that is still being made. */
        private fun hold(s: Socket) {
            synchronized(lock) { socket = s }
            if (closed) {
                runCatching { s.close() }
                throw IOException("closed")
            }
        }

        private fun connect(): SSLSocket {
            val address = InetAddress.getAllByName(server.host).let { found ->
                if (publicOnly && !found.all(::isPublic)) throw PrivateAddressException()
                found.first()
            }
            val raw = Socket()
            hold(raw)
            raw.connect(InetSocketAddress(address, server.port), CONNECT_TIMEOUT_MS)
            raw.soTimeout = CONNECT_TIMEOUT_MS
            raw.getOutputStream().apply { write(SyncplayMessages.startTls().toByteArray()); flush() }
            // unbuffered until the upgrade: no byte may be read past the answer
            val answer = LineReader(raw.getInputStream(), MAX_TLS_ANSWER, skipLimit = 0).next()
                ?: throw IOException("no answer")
            val tls = SyncplayMessages.parse(answer, "").filterIsInstance<SyncplayMessages.Incoming.TlsAnswer>()
            if (tls.firstOrNull()?.supported != true) throw NoTlsException()
            val ssl = factory.createSocket(raw, server.host, server.port, true) as SSLSocket
            hold(ssl)
            // without this the certificate's name isn't compared with the host
            ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            ssl.enabledProtocols = ssl.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
            ssl.startHandshake()
            ssl.soTimeout = READ_TIMEOUT_MS
            return ssl
        }

        private fun read(ssl: SSLSocket) {
            val output = ssl.outputStream
            thread(name = "room-out", isDaemon = true) {
                try {
                    while (true) {
                        val line = outgoing.take()
                        if (line === END) break
                        output.write(line.toByteArray())
                        output.flush()
                    }
                } catch (_: Exception) {
                    // the reader sees the closed socket and reports it
                    runCatching { ssl.close() }
                }
            }
            post { if (!closedByOwner) listener.onOpen() }
            val lines = LineReader(ssl.inputStream.buffered(), SyncplayMessages.MAX_LINE, MAX_SKIPPED)
            var windowStart = System.nanoTime()
            var inWindow = 0
            while (true) {
                val line = lines.next() ?: return
                val now = System.nanoTime()
                if (now - windowStart > FLOOD_WINDOW_NS) {
                    windowStart = now
                    inWindow = 0
                }
                if (++inWindow > MAX_LINES_IN_WINDOW) throw IOException("too many messages")
                if (line.isNotEmpty()) post { if (!closedByOwner) listener.onLine(line) }
            }
        }
    }

    class NoTlsException : IOException("server has no encryption")
    class PrivateAddressException : IOException("address in the local network")

    companion object {
        private const val MAX_TLS_ANSWER = 4 * 1024
        /** A list of all rooms can be longer than a line may be; it is read past, not kept. */
        private const val MAX_SKIPPED = 1024 * 1024
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 45_000
        private const val MAX_QUEUED = 256
        private const val FLOOD_WINDOW_NS = 10_000_000_000L
        private const val MAX_LINES_IN_WINDOW = 400
        private val END = String(charArrayOf('\n'))

        internal fun reasonFor(e: Throwable): CloseReason = when {
            e is NoTlsException -> CloseReason.NO_ENCRYPTION
            e is PrivateAddressException -> CloseReason.PRIVATE_ADDRESS
            e is SSLPeerUnverifiedException || generateSequence(e) { it.cause }.take(8).any { it is CertificateException } ->
                CloseReason.BAD_CERTIFICATE
            else -> CloseReason.LOST
        }

        internal fun isPublic(address: InetAddress): Boolean {
            if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
                address.isSiteLocalAddress || address.isMulticastAddress
            ) return false
            val b = address.address.map { it.toInt() and 0xff }
            return if (address is Inet6Address) b[0] and 0xfe != 0xfc // unique local
            else !(b[0] == 0 || b[0] == 100 && b[1] in 64..127 || b[0] >= 240)
        }
    }
}

/** Reads '\n' ended lines of at most [max] bytes. Longer ones come back empty, up to [skipLimit] bytes. */
internal class LineReader(private val input: InputStream, private val max: Int, private val skipLimit: Int) {
    /** Null at the end of the stream; an unfinished last line is dropped. */
    fun next(): String? {
        val line = ByteArrayOutputStream()
        var skipped = 0
        while (true) {
            val b = input.read()
            when {
                b < 0 -> return null
                b == '\n'.code -> return if (skipped > 0) "" else line.toString("UTF-8").trimEnd('\r')
                skipped == 0 && line.size() < max -> line.write(b)
                ++skipped > skipLimit -> throw IOException("line too long")
                else -> line.reset()
            }
        }
    }
}

fun jvmMd5(text: String): String =
    MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

val JvmUnpack = Unpack { data, max ->
    runCatching {
        GZIPInputStream(ByteArrayInputStream(data)).use { gzip ->
            val out = ByteArray(max + 1)
            var size = 0
            while (size < out.size) {
                val n = gzip.read(out, size, out.size - size)
                if (n < 0) break
                size += n
            }
            if (size > max) null else out.copyOf(size)
        }
    }.getOrNull()
}
