package ani.dantotsu.download

internal const val DOWNLOADS_FOLDER = "Editotsu"

/** What the folder was called before, and still is for everyone who downloaded with it. */
internal const val OLD_DOWNLOADS_FOLDER = "Dantotsu"

/**
 * Which folder holds the downloads. The old one stays in use where it has some: the original app
 * may share it, and renaming it would lose those. A folder with the new name alone proves nothing,
 * since backups and saved themes make one too.
 */
internal fun pickDownloadsFolder(hasDownloads: (String) -> Boolean): String = when {
    hasDownloads(DOWNLOADS_FOLDER) -> DOWNLOADS_FOLDER
    hasDownloads(OLD_DOWNLOADS_FOLDER) -> OLD_DOWNLOADS_FOLDER
    else -> DOWNLOADS_FOLDER
}
