package ani.dantotsu.together

import ani.dantotsu.together.jvm.JvmUnpack
import ani.dantotsu.together.jvm.LineReader
import ani.dantotsu.together.jvm.SocketRoomConnector
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.security.cert.CertificateException
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import javax.net.ssl.SSLHandshakeException
import kotlin.concurrent.thread

/** What a server or a member could send to hurt the app. */
class HostileInputTest {
    private fun gzip(data: ByteArray) = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(data) } }.toByteArray()
    private fun share(json: String) = "S:" + Base64.getUrlEncoder().withoutPadding().encodeToString(gzip(json.toByteArray()))
    private fun ShareReader.whole(payload: String) = add("bo", "~dt1|id|0|1|$payload", 0)

    @Test
    fun `a decompression bomb stops at the limit`() {
        val bomb = gzip(ByteArray(50_000_000))
        assertNull(JvmUnpack.gzip(bomb, 16 * 1024))
        assertNull(ShareReader(JvmUnpack).read("S:" + Base64.getUrlEncoder().encodeToString(gzip(ByteArray(5_000_000)))))
        assertNull(JvmUnpack.gzip(byteArrayOf(1, 2, 3), 100))
        assertNull(JvmUnpack.gzip(bomb.copyOf(500), 16 * 1024))
        assertArrayEquals(ByteArray(100), JvmUnpack.gzip(gzip(ByteArray(100)), 100))
        assertNull(JvmUnpack.gzip(gzip(ByteArray(101)), 100))
    }

    @Test
    fun `a share gives its title and never its link`() {
        val reader = ShareReader(JvmUnpack)
        val json = """{"i":"Show\n","n":"5","u":"https://stream.example/x.m3u8"}"""
        assertEquals(ShareReader.SharedTitle("Show", "5"), reader.whole(share(json)))
        assertNull(reader.whole(share("""{"u":"https://stream.example/x"}""")))
        assertNull(reader.whole(share("""{"i":5,"n":["x"]}""")))
        assertNull(reader.whole(share("[".repeat(10_000))))
        for (bad in listOf("", "S:", "S:***", "W:abc", "S:AAAA")) assertNull(bad, reader.whole(bad))
    }

    @Test
    fun `pieces of a share arrive in any order and don't pile up`() {
        val reader = ShareReader(JvmUnpack)
        val text = share("""{"i":"Show","n":"5"}""")
        val half = text.length / 2
        assertNull(reader.add("bo", "~dt1|a|1|2|${text.substring(half)}", 0))
        assertEquals(ShareReader.SharedTitle("Show", "5"), reader.add("bo", "~dt1|a|0|2|${text.substring(0, half)}", 1))
        // too old, wrong counts, too long
        assertNull(reader.add("bo", "~dt1|b|1|2|${text.substring(half)}", 0))
        assertNull(reader.add("bo", "~dt1|b|0|2|${text.substring(0, half)}", 60_001))
        for (bad in listOf("~dt1|c|0|999999|x", "~dt1|c|-1|2|x", "~dt1|c|2|2|x", "~dt1|c|0|0|x", "~dt1|c", "~dt1|c|0|2|" + "x".repeat(401)))
            assertNull(bad, reader.add("bo", bad, 0))
        // the oldest of too many goes
        for (i in 0..ShareReader.MAX_PENDING) reader.add("bo", "~dt1|p$i|1|2|${text.substring(half)}", 70_000)
        assertNull(reader.add("bo", "~dt1|p0|0|2|${text.substring(0, half)}", 70_001))
        assertEquals(ShareReader.SharedTitle("Show", "5"), reader.add("bo", "~dt1|p${ShareReader.MAX_PENDING}|0|2|${text.substring(0, half)}", 70_002))
    }

    @Test
    fun `an endless line is read past, then refused`() {
        fun reader(text: String, max: Int, skip: Int) = LineReader(text.byteInputStream(), max, skip)
        val lines = reader("ab\r\n" + "x".repeat(50) + "\nok\nrest", 10, 100)
        assertEquals(listOf("ab", "", "ok", null), List(4) { lines.next() })
        val exact = reader("x".repeat(10) + "\n", 10, 0)
        assertEquals(10, exact.next()?.length)
        assertTrue(runCatching { reader("x".repeat(1_000), 10, 100).next() }.exceptionOrNull() is IOException)
        assertTrue(runCatching { reader("x".repeat(11) + "\n", 10, 0).next() }.exceptionOrNull() is IOException)
    }

    @Test
    fun `addresses of the local network are not public`() {
        for (ip in listOf("127.0.0.1", "10.1.1.1", "192.168.0.1", "172.16.0.1", "169.254.0.1", "100.64.0.1", "0.0.0.0", "255.255.255.255", "::1", "fe80::1", "fd00::1", "::ffff:10.0.0.1"))
            assertFalse(ip, SocketRoomConnector.isPublic(InetAddress.getByName(ip)))
        for (ip in listOf("8.8.8.8", "2001:4860::1")) assertTrue(ip, SocketRoomConnector.isPublic(InetAddress.getByName(ip)))
    }

    @Test
    fun `a wrong certificate is told from a lost connection`() {
        val wrong = SSLHandshakeException("x").apply { initCause(CertificateException("not trusted")) }
        assertEquals(CloseReason.BAD_CERTIFICATE, SocketRoomConnector.reasonFor(wrong))
        assertEquals(CloseReason.LOST, SocketRoomConnector.reasonFor(SSLHandshakeException("reset")))
    }

    /** What a connection to a local server that gives [answer] ends with. */
    private fun outcome(publicOnly: Boolean, answer: String): CloseReason? {
        val closed = LinkedBlockingQueue<CloseReason>()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                runCatching { server.accept().use { it.getInputStream().read(); it.getOutputStream().write(answer.toByteArray()); Thread.sleep(200) } }
            }
            SocketRoomConnector { it() }.open(RoomServer("127.0.0.1", server.localPort), publicOnly, object : RoomConnector.Listener {
                override fun onOpen() = error("must not open")
                override fun onLine(line: String) = error("must not read")
                override fun onClosed(reason: CloseReason) { closed.add(reason) }
            })
            return closed.poll(5, TimeUnit.SECONDS)
        }
    }

    @Test
    fun `no encryption means no connection`() {
        assertEquals(CloseReason.NO_ENCRYPTION, outcome(false, "{\"TLS\":{\"startTLS\":\"false\"}}\r\n"))
        assertEquals(CloseReason.NO_ENCRYPTION, outcome(false, "{\"Hello\":{}}\r\n"))
        assertEquals(CloseReason.LOST, outcome(false, "x".repeat(10_000)))
        assertEquals(CloseReason.LOST, outcome(false, "{\"TLS\":{\"startTLS\":\"true\"}}\r\nnot tls at all"))
        assertEquals(CloseReason.PRIVATE_ADDRESS, outcome(true, ""))
    }
}
