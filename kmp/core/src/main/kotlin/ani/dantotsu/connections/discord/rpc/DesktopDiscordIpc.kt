package ani.dantotsu.connections.discord.rpc

import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import java.io.EOFException
import java.io.IOException
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Byte stream to the locally running Discord desktop app (Unix socket on macOS/Linux, named pipe on Windows). */
interface DiscordIpcPipe : AutoCloseable {
    fun write(bytes: ByteArray)
    fun readFully(size: Int): ByteArray
}

/** Local Discord desktop IPC wire framing: 4-byte LE opcode + 4-byte LE byte length + UTF-8 JSON. */
object DiscordIpcFraming {
    const val EDITOTSU_APP_ID: Long = 1540568327712153743L
    const val OP_HANDSHAKE = 0
    const val OP_FRAME = 1
    const val OP_CLOSE = 2
    const val OP_PING = 3
    const val OP_PONG = 4

    private const val MAX_FRAME_BYTES = 1_048_576
    private val json = Json { prettyPrint = false; ignoreUnknownKeys = true }
    private val controlChars = Regex("[\\p{Cc}\\p{Cf}]")

    fun encodeFrame(opcode: Int, payload: String): ByteArray {
        val body = payload.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(opcode)
        buffer.putInt(body.size)
        buffer.put(body)
        return buffer.array()
    }

    fun readFrame(pipe: DiscordIpcPipe): Pair<Int, String> {
        val header = ByteBuffer.wrap(pipe.readFully(8)).order(ByteOrder.LITTLE_ENDIAN)
        val opcode = header.int
        val length = header.int
        if (length < 0 || length > MAX_FRAME_BYTES) {
            throw IOException("Invalid Discord IPC frame length: $length")
        }
        val body = if (length == 0) ByteArray(0) else pipe.readFully(length)
        return opcode to body.toString(Charsets.UTF_8)
    }

    /** Public app-id handshake only — no user token is ever sent or stored. */
    fun encodeHandshake(appId: Long = EDITOTSU_APP_ID): String =
        json.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("v", 1)
                put("client_id", appId.toString())
            },
        )

    /**
     * Desktop IPC SET_ACTIVITY payload. Unlike Android's Social SDK Binder envelope, Discord's
     * desktop IPC binds the app id in the handshake and rejects `application_id` / `name` inside
     * `args.activity`, so the show title goes in `details` and progress/episode title in `state`.
     */
    fun encodeDesktopSetActivity(presence: DiscordPresence, pid: Int, nonce: String = UUID.randomUUID().toString()): String {
        val detailsLine = desktopText(presence.name, DiscordRpcCodec.DETAILS_MAX) ?: DiscordRpcCodec.FALLBACK_NAME
        val combinedState = listOfNotNull(
            presence.state?.trim()?.takeIf { it.isNotEmpty() },
            presence.details?.trim()?.takeIf { it.isNotEmpty() },
        ).joinToString(" • ").ifEmpty { null }
        val stateLine = desktopText(combinedState, DiscordRpcCodec.STATE_MAX)

        val activity = buildJsonObject {
            put("type", presence.type.value)
            put("details", detailsLine)
            stateLine?.let { put("state", it) }
            if (presence.startTimestamp != null || presence.endTimestamp != null) {
                putJsonObject("timestamps") {
                    presence.startTimestamp?.let { put("start", toEpochSeconds(it)) }
                    presence.endTimestamp?.let { put("end", toEpochSeconds(it)) }
                }
            }
            if (presence.largeImageKey != null || presence.largeImageText != null ||
                presence.smallImageKey != null || presence.smallImageText != null
            ) {
                putJsonObject("assets") {
                    clean(presence.largeImageKey, DiscordRpcCodec.IMAGE_KEY_MAX)?.let { put("large_image", it) }
                    desktopText(presence.largeImageText, DiscordRpcCodec.IMAGE_TEXT_MAX)?.let { put("large_text", it) }
                    clean(presence.smallImageKey, DiscordRpcCodec.IMAGE_KEY_MAX)?.let { put("small_image", it) }
                    desktopText(presence.smallImageText, DiscordRpcCodec.IMAGE_TEXT_MAX)?.let { put("small_text", it) }
                }
            }
            if (presence.buttons.isNotEmpty()) {
                putJsonArray("buttons") {
                    presence.buttons.take(2).forEach { b ->
                        val label = clean(b.label, DiscordRpcCodec.BUTTON_LABEL_MAX) ?: return@forEach
                        val url = clean(b.url, DiscordRpcCodec.BUTTON_URL_MAX) ?: return@forEach
                        addJsonObject {
                            put("label", label)
                            put("url", url)
                        }
                    }
                }
            }
        }
        val frame = buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            putJsonObject("args") {
                put("pid", pid)
                put("activity", activity)
            }
            put("nonce", nonce)
        }
        return json.encodeToString(JsonObject.serializer(), frame)
    }

    fun encodeDesktopClear(pid: Int, nonce: String = UUID.randomUUID().toString()): String {
        val frame = buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            putJsonObject("args") {
                put("pid", pid)
                put("activity", JsonNull)
            }
            put("nonce", nonce)
        }
        return json.encodeToString(JsonObject.serializer(), frame)
    }

    private fun toEpochSeconds(ts: Long): Long = if (ts >= 10_000_000_000L) ts / 1000L else ts

    private fun clean(raw: String?, max: Int): String? {
        val trimmed = raw?.trim()?.replace(controlChars, "") ?: return null
        if (trimmed.isEmpty()) return null
        val cps = trimmed.codePoints().limit(max.toLong()).toArray()
        return String(cps, 0, cps.size)
    }

    /** Discord desktop IPC requires at least 2 characters for text fields like details/state. */
    private fun desktopText(raw: String?, max: Int): String? {
        val cleaned = clean(raw, max) ?: return null
        return if (cleaned.length == 1) "$cleaned " else cleaned
    }
}

/** Opens the local Discord desktop IPC endpoint without any user token, or null if Discord isn't running. */
fun openLocalDiscordPipe(): DiscordIpcPipe? {
    val isWindows = System.getProperty("os.name").orEmpty().startsWith("Win", ignoreCase = true)
    if (isWindows) {
        for (slot in 0..9) {
            val path = "\\\\.\\pipe\\discord-ipc-$slot"
            val raf = runCatching { RandomAccessFile(path, "rw") }.getOrNull() ?: continue
            return object : DiscordIpcPipe {
                override fun write(bytes: ByteArray) = raf.write(bytes)
                override fun readFully(size: Int): ByteArray = ByteArray(size).also { raf.readFully(it) }
                override fun close() { runCatching { raf.close() } }
            }
        }
        return null
    }

    val dirs = listOfNotNull(
        System.getenv("XDG_RUNTIME_DIR"),
        System.getenv("XDG_RUNTIME_DIR")?.let { "$it/app/com.discordapp.Discord" },
        System.getenv("XDG_RUNTIME_DIR")?.let { "$it/snap.discord" },
        System.getenv("TMPDIR"),
        System.getenv("TMP"),
        System.getenv("TEMP"),
        "/tmp",
    ).map { it.trimEnd('/') }.filter { it.isNotEmpty() }.distinct()

    for (dir in dirs) {
        for (slot in 0..9) {
            val candidate = Path.of(dir, "discord-ipc-$slot")
            if (!Files.exists(candidate)) continue
            val channel = runCatching {
                SocketChannel.open(StandardProtocolFamily.UNIX).apply {
                    configureBlocking(true)
                    connect(UnixDomainSocketAddress.of(candidate))
                }
            }.getOrNull() ?: continue
            return object : DiscordIpcPipe {
                override fun write(bytes: ByteArray) {
                    val buf = ByteBuffer.wrap(bytes)
                    while (buf.hasRemaining()) {
                        if (channel.write(buf) <= 0) throw IOException("Short write to Discord IPC")
                    }
                }

                override fun readFully(size: Int): ByteArray {
                    val out = ByteArray(size)
                    val buf = ByteBuffer.wrap(out)
                    while (buf.hasRemaining()) {
                        if (channel.read(buf) < 0) throw EOFException("Discord IPC closed")
                    }
                    return out
                }

                override fun close() { runCatching { channel.close() } }
            }
        }
    }
    return null
}

/**
 * Local-IPC [PresenceTransport] talking directly to the running Discord desktop app.
 * Fails silently when Discord is not running and reconnects lazily on the next presence update.
 */
class DesktopDiscordIpcTransport(
    private val appId: Long = DiscordIpcFraming.EDITOTSU_APP_ID,
    private val pid: Int = ProcessHandle.current().pid().toInt(),
    private val pipeOpener: () -> DiscordIpcPipe? = ::openLocalDiscordPipe,
    private val retryBackoffMs: Long = 15_000L,
    private val clock: () -> Long = System::currentTimeMillis,
) : PresenceTransport {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "discord-ipc").apply { isDaemon = true }
    }
    @Volatile private var pipe: DiscordIpcPipe? = null
    @Volatile private var ready = false
    @Volatile private var lastFailedAt = 0L

    override fun setPresence(presence: DiscordPresence) {
        if (executor.isShutdown) return
        executor.execute {
            if (!ensureConnected()) return@execute
            val frame = DiscordIpcFraming.encodeDesktopSetActivity(presence, pid)
            sendFrame(frame)
        }
    }

    override fun clearPresence() {
        if (executor.isShutdown) return
        executor.execute {
            if (!ready || pipe == null) return@execute
            sendFrame(DiscordIpcFraming.encodeDesktopClear(pid))
        }
    }

    override fun shutdown() {
        if (executor.isShutdown) return
        executor.execute { disconnectLocked() }
    }

    private fun ensureConnected(): Boolean {
        if (ready && pipe != null) return true
        val now = clock()
        if (lastFailedAt > 0L && now - lastFailedAt < retryBackoffMs) return false
        disconnectLocked()
        val opened = pipeOpener()
        if (opened == null) {
            lastFailedAt = now
            return false
        }
        return try {
            opened.write(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_HANDSHAKE, DiscordIpcFraming.encodeHandshake(appId)))
            val (op, body) = DiscordIpcFraming.readFrame(opened)
            if (op == DiscordIpcFraming.OP_CLOSE) throw IOException("Discord closed during handshake")
            val parsed = DiscordRpcCodec.parseInbound(body)
            if (!parsed.isReady) throw IOException("Expected READY from Discord IPC, got cmd=${parsed.command} evt=${parsed.event}")
            pipe = opened
            ready = true
            lastFailedAt = 0L
            true
        } catch (e: Exception) {
            Logger.log("Discord IPC handshake failed: ${e.message}")
            runCatching { opened.close() }
            lastFailedAt = now
            false
        }
    }

    private fun sendFrame(jsonFrame: String) {
        val current = pipe ?: return
        try {
            current.write(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_FRAME, jsonFrame))
            // Drain the immediate reply (or answer PING before reading reply).
            repeat(3) {
                val (op, body) = DiscordIpcFraming.readFrame(current)
                when (op) {
                    DiscordIpcFraming.OP_PING -> current.write(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_PONG, body))
                    DiscordIpcFraming.OP_CLOSE -> { disconnectLocked(); return }
                    DiscordIpcFraming.OP_FRAME -> {
                        val parsed = DiscordRpcCodec.parseInbound(body)
                        if (parsed.isError) Logger.log("Discord IPC error (${parsed.errorCode}): ${parsed.errorMessage}")
                        return
                    }
                    else -> return
                }
            }
        } catch (e: Exception) {
            Logger.log("Discord IPC send failed: ${e.message}")
            disconnectLocked()
            lastFailedAt = clock()
        }
    }

    private fun disconnectLocked() {
        val old = pipe
        pipe = null
        ready = false
        if (old != null) {
            runCatching { old.write(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_CLOSE, "{}")) }
            runCatching { old.close() }
        }
    }
}

private class DaemonPresenceScheduler : PresenceScheduler {
    private val pool: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "discord-presence-debounce").apply { isDaemon = true }
    }

    override fun schedule(delayMs: Long, action: () -> Unit): PresenceScheduler.PresenceTask {
        val future = pool.schedule(action, delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        return object : PresenceScheduler.PresenceTask {
            override fun cancel() { future.cancel(false) }
        }
    }
}

/**
 * Desktop Rich Presence publisher: reuses Android's ownership, debouncing, cover/button/text
 * rules, and suppression gates (opt-in, offline, incognito, adult), over local Discord IPC.
 */
object DesktopDiscordPresence {
    private val ownership = DiscordPresenceOwnership()
    private val lock = Any()
    private val scheduler = DaemonPresenceScheduler()

    @Volatile private var transportOverride: PresenceTransport? = null
    @Volatile private var controller: DiscordRpcSessionController? = null

    fun createAnimeToken(): DiscordPresenceOwnership.OwnerToken =
        ownership.createToken(DiscordPresenceOwnership.OwnerKind.ANIME)

    fun createMangaToken(): DiscordPresenceOwnership.OwnerToken =
        ownership.createToken(DiscordPresenceOwnership.OwnerKind.MANGA)

    /** Test seam: replaces the underlying transport without touching a real Discord socket. */
    fun setTransportForTests(transport: PresenceTransport?) {
        synchronized(lock) {
            controller?.teardown()
            controller = null
            transportOverride = transport
        }
    }

    private fun publishingEnabled(): Boolean = PrefManager.getVal(PrefName.DiscordRichPresenceEnabled)

    private fun blocked(media: Media?): Boolean {
        if (media == null) return true
        if (!publishingEnabled()) return true
        if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return true
        if (PrefManager.getVal<Boolean>(PrefName.Incognito)) return true
        if (DiscordRpcUtils.shouldSuppressForAdultMedia(media.isAdult)) return true
        return false
    }

    private fun ensureController(): DiscordRpcSessionController = synchronized(lock) {
        controller?.let { return it }
        val transport = transportOverride ?: DesktopDiscordIpcTransport()
        val coordinator = DiscordPresenceCoordinator(
            sender = transport::setPresence,
            clock = System::currentTimeMillis,
            scheduler = scheduler,
        )
        DiscordRpcSessionController(
            transport = transport,
            ownership = ownership,
            coordinator = coordinator,
            isEnabled = ::publishingEnabled,
        ).also { controller = it }
    }

    private fun nameToPublish(token: DiscordPresenceOwnership.OwnerToken, media: Media): String? {
        if (!publishingEnabled()) {
            teardown()
            return null
        }
        val name = if (blocked(media)) null
        else DiscordProgressText.resolveMediaName(media.userPreferredName, media.mainName())
        if (name == null) synchronized(lock) { controller?.suppressClear(token) }
        return name
    }

    fun publishAnime(
        token: DiscordPresenceOwnership.OwnerToken,
        media: Media?,
        episodeNumber: String?,
        episodeTitle: String?,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
    ) {
        if (media == null || episodeNumber.isNullOrBlank()) {
            synchronized(lock) { controller?.suppressClear(token) }
            return
        }
        val displayName = nameToPublish(token, media) ?: return
        val number = DiscordProgressText.number(episodeNumber)
        val details = DiscordProgressText.distinctDetails(episodeTitle, number, isAnime = true)
        val state = DiscordProgressText.progress("Episode", number, media.anime?.totalEpisodes)
        val (start, end) = if (isPlaying && durationMs > 0) {
            val now = System.currentTimeMillis()
            val pos = positionMs.coerceAtLeast(0L)
            (now - pos) to (now - pos + durationMs)
        } else null to null

        val presence = DiscordPresenceMapper.animePresence(
            name = displayName,
            details = details,
            state = state,
            largeImageKey = DiscordCoverResolver.resolveLargeImage(media.cover),
            largeImageText = displayName,
            smallImageKey = if (isPlaying) DiscordPresenceMapper.ANIME_SMALL_IMAGE_URL else DiscordPresenceMapper.ANIME_PAUSED_SMALL_IMAGE_URL,
            smallImageText = if (isPlaying) DiscordPresenceMapper.ANIME_SMALL_TEXT else DiscordPresenceMapper.ANIME_PAUSED_SMALL_TEXT,
            startTimestamp = start,
            endTimestamp = end,
            buttons = DiscordButtonBuilder.mediaButtons(media.id, "anime", media.idMAL),
        )
        ensureController().publish(token, presence)
    }

    fun publishManga(
        token: DiscordPresenceOwnership.OwnerToken,
        media: Media?,
        chapterNumber: String?,
        chapterTitle: String?,
    ) {
        if (media == null || chapterNumber.isNullOrBlank()) {
            synchronized(lock) { controller?.suppressClear(token) }
            return
        }
        val displayName = nameToPublish(token, media) ?: return
        val number = DiscordProgressText.number(chapterNumber)
        val details = DiscordProgressText.distinctDetails(chapterTitle, number, isAnime = false)
        val state = DiscordProgressText.progress("Reading chapter", number, media.manga?.totalChapters)

        val presence = DiscordPresenceMapper.mangaPresence(
            name = displayName,
            details = details,
            state = state,
            largeImageKey = DiscordCoverResolver.resolveLargeImage(media.cover),
            largeImageText = displayName,
            smallImageKey = DiscordPresenceMapper.MANGA_SMALL_IMAGE_URL,
            smallImageText = DiscordPresenceMapper.MANGA_SMALL_TEXT,
            buttons = DiscordButtonBuilder.mediaButtons(media.id, "manga", media.idMAL),
        )
        ensureController().publish(token, presence)
    }

    fun clear(token: DiscordPresenceOwnership.OwnerToken) {
        if (!publishingEnabled()) {
            teardown()
            return
        }
        val released = synchronized(lock) { controller?.clear(token) } ?: false
        if (released) synchronized(lock) { controller = null }
    }

    fun teardown() {
        synchronized(lock) {
            controller?.teardown()
            controller = null
        }
    }

    fun shutdown() {
        if (!publishingEnabled()) {
            teardown()
            return
        }
        synchronized(lock) {
            controller?.shutdown()
            controller = null
        }
    }
}
