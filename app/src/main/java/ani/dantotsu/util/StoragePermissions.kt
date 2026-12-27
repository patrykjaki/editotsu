package ani.dantotsu.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.anggrayudi.storage.file.getAbsolutePath
import ani.dantotsu.R
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast

class StoragePermissions {
    companion object {
        fun downloadsPermission(activity: AppCompatActivity): Boolean {
            if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) return true
            val permissions = arrayOf(
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.READ_EXTERNAL_STORAGE
            )

            val requiredPermissions = permissions.filter {
                ContextCompat.checkSelfPermission(activity, it) != PackageManager.PERMISSION_GRANTED
            }.toTypedArray()

            return if (requiredPermissions.isNotEmpty()) {
                ActivityCompat.requestPermissions(
                    activity,
                    requiredPermissions,
                    DOWNLOADS_PERMISSION_REQUEST_CODE
                )
                false
            } else {
                true
            }
        }

        fun hasDirAccess(context: Context, path: String): Boolean {
            val uri = pathToUri(path)
            return context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }

        }

        fun hasDirAccess(context: Context, uri: Uri): Boolean {
            return context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }
        }

        fun hasDirAccess(context: Context): Boolean {
            val path = PrefManager.getVal<String>(PrefName.DownloadsDir)
            return hasDirAccess(context, path)
        }

        fun AppCompatActivity.accessAlertDialog(
            launcher: LauncherWrapper,
            force: Boolean = false,
            complete: (Boolean) -> Unit
        ) {
            if (hasDirAccess(this) && !force) {
                complete(true)
                return
            }
            customAlertDialog().apply {
                setTitle(getString(R.string.dir_access))
                setMessage(getString(R.string.dir_access_msg))
                setPosButton(getString(R.string.beta_migration_choose_folder)) {
                    launcher.registerForCallback(complete)
                    launcher.launch()
                }
                setNegButton(getString(R.string.cancel)) {
                    complete(false)
                }
            }.show()
        }

        /** Takes persistable read/write access, validates it, saves [PrefName.DownloadsDir], and writes `.nomedia`. */
        fun adoptDownloadsDir(context: Context, uri: Uri): Boolean {
            return try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                if (!hasDirAccess(context, uri)) return false
                PrefManager.setVal(PrefName.DownloadsDir, uri.toString())
                DownloadsManager.addNoMedia(context)
                true
            } catch (_: SecurityException) {
                false
            }
        }

        /** Human-readable path for the selected downloads folder URI (or default public path). */
        fun readableDownloadsPath(context: Context, uriString: String): String =
            downloadsPath(context, uriString)
                .removePrefix("${Environment.getExternalStorageDirectory().path}/")

        private fun downloadsPath(context: Context, uriString: String): String {
            val defaultPath =
                "${Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path}/Editotsu"
            if (uriString.isBlank()) return defaultPath

            return try {
                val uri = Uri.parse(uriString)
                val docFile = DocumentFile.fromTreeUri(context, uri)
                val resolvedPath = runCatching { docFile?.getAbsolutePath(context) }.getOrNull()
                if (!resolvedPath.isNullOrBlank() && !resolvedPath.contains("/tree/") && !resolvedPath.contains("msd:")) {
                    return resolvedPath
                }

                val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
                    ?: uri.lastPathSegment ?: ""
                if (docId.startsWith("msd:") || uriString.contains("msd:")) {
                    val mediaId = docId.substringAfterLast(":")
                    if (mediaId.isNotEmpty() && mediaId.all { it.isDigit() }) {
                        val contentUri = MediaStore.Files.getContentUri("external")
                        val projection = arrayOf(
                            MediaStore.MediaColumns.DATA,
                            MediaStore.MediaColumns.RELATIVE_PATH,
                            MediaStore.MediaColumns.DISPLAY_NAME,
                        )
                        context.contentResolver.query(
                            contentUri,
                            projection,
                            "${MediaStore.MediaColumns._ID} = ?",
                            arrayOf(mediaId),
                            null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                                if (dataIdx != -1) {
                                    val path = cursor.getString(dataIdx)
                                    if (!path.isNullOrBlank()) return path
                                }
                                val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                                val rel = if (relIdx != -1) cursor.getString(relIdx) else null
                                val name = if (nameIdx != -1) cursor.getString(nameIdx) else null
                                if (!rel.isNullOrBlank()) {
                                    return "/storage/emulated/0/${rel.trimEnd('/')}"
                                } else if (!name.isNullOrBlank()) {
                                    return "/storage/emulated/0/Download/$name"
                                }
                            }
                        }
                    }
                }

                if (docId.contains("primary:") || uriString.contains("primary:") || uriString.contains("primary%3A")) {
                    val decoded = Uri.decode(docId)
                    val relative = decoded.substringAfter("primary:").substringAfter("primary%3A").trimStart('/')
                    return "/storage/emulated/0/$relative"
                }

                if (docId.contains(":")) {
                    val volume = docId.substringBefore(":")
                    val relative = docId.substringAfter(":").trimStart('/')
                    if (volume.matches(Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}"))) {
                        return "/storage/$volume/$relative"
                    }
                }

                val docName = docFile?.name
                if (!docName.isNullOrBlank() && !docName.contains("msd:")) {
                    return "/storage/emulated/0/Download/$docName"
                }

                defaultPath
            } catch (_: Exception) {
                defaultPath
            }
        }

        private fun pathToUri(path: String): Uri {
            return Uri.parse(path)
        }

        private const val DOWNLOADS_PERMISSION_REQUEST_CODE = 100
    }
}


class LauncherWrapper(
    activity: AppCompatActivity,
    contract: ActivityResultContracts.OpenDocumentTree
) {
    private var launcher: ActivityResultLauncher<Uri?>
    var complete: (Boolean) -> Unit = {}

    init {
        launcher = activity.registerForActivityResult(contract) { uri ->
            if (uri != null && StoragePermissions.adoptDownloadsDir(activity, uri)) {
                complete(true)
            } else {
                toast(activity.getString(if (uri == null) R.string.dir_not_chosen else R.string.dir_error))
                complete(false)
            }
        }
    }

    fun registerForCallback(callback: (Boolean) -> Unit) {
        complete = callback
    }

    fun launch() {
        launcher.launch(null)
    }
}