package ani.dantotsu.torrent

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream

/**
 * MAX MERGE M7A: system-intent receipt point for manual torrents.
 *
 * Memory-only and TTL-bound (see [PendingManualTorrent]): a received
 * torrent is offered here by `MainActivity.handleViewIntent` and attached
 * to a concrete (anime, episode) only through explicit user action in
 * [ManualTorrentBottomSheet]. Staged `.torrent` files are deleted
 * deterministically — on replace/clear/expiry, or by the sheet after a
 * successful resolve — so no orphaned cache files accumulate.
 */
object ManualTorrentInbox {

    private val holder = PendingManualTorrent(
        timeProvider = { System.currentTimeMillis() },
        onDrop = { payload ->
            (payload as? ManualTorrentPayload.StagedFile)
                ?.locator?.let { runCatching { File(it).delete() } }
        }
    )

    fun offer(payload: ManualTorrentPayload): Long = holder.offer(payload)

    /**
     * Claims a staging token for one async file-stage task. The completed
     * copy must be published via [offerStaged], never [offer], so a slow
     * stage cannot overwrite a newer receipt.
     */
    fun beginStage(): Long = holder.beginStage()

    /**
     * Publishes one staged copy iff [token] is still current; a stale
     * completion's file is deleted and `false` returned. Only
     * [ManualTorrentPayload.StagedFile] is accepted.
     */
    fun offerStaged(token: Long, staged: ManualTorrentPayload.StagedFile): Boolean =
        holder.offerStaged(token, staged)

    fun peekLive(): ManualTorrentPayload? = holder.peekLive()

    fun consume(generation: Long): ManualTorrentPayload? = holder.consume(generation)

    fun currentGeneration(): Long = holder.currentGeneration()

    fun clear() = holder.clear()

    /**
     * Copies a content-URI `.torrent` document into private cache, bounded
     * by [ManualTorrentEntry.MAX_TORRENT_FILE_BYTES]. Returns the absolute
     * staged path, or null when the document is missing, empty, oversized,
     * or unreadable. Call off the main thread. Never logs URI contents.
     * Every failure path deletes the partial temp (exactly-once ownership:
     * on success the caller owns the path).
     */
    fun stageContentUri(context: Context, uri: Uri): String? =
        stage(context) { context.contentResolver.openInputStream(uri) }

    /** The same for a `file://` document; the original is never modified or deleted. */
    fun stageFileUri(context: Context, uri: Uri): String? = stage(context) {
        uri.path?.let(::File)?.takeIf { it.isFile && it.canRead() }?.inputStream()
    }

    private fun stage(context: Context, open: () -> InputStream?): String? {
        var staged: File? = null
        var complete = false
        return try {
            val input = open() ?: return null
            val tmp = File.createTempFile("manual_", ".torrent", context.cacheDir).also { staged = it }
            val total = input.use { source ->
                tmp.outputStream().use { copyBounded(source, it, ManualTorrentEntry.MAX_TORRENT_FILE_BYTES.toLong()) }
            }
            // null: over the limit
            complete = total != null && total > 0L
            if (complete) tmp.absolutePath else null
        } catch (_: Exception) {
            null
        } finally {
            if (!complete) staged?.let { runCatching { it.delete() } }
        }
    }

    /** Display name of a document URI, for the picker allowlist. */
    fun displayNameOf(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx != -1 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
