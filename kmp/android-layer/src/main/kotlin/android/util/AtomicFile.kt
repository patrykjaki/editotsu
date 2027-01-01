package android.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Minimal desktop shim for Android's AtomicFile. */
class AtomicFile(val baseFile: File) {
    private val tempFile = File(baseFile.parentFile, "${baseFile.name}.new")

    fun openRead(): FileInputStream = FileInputStream(baseFile)

    fun startWrite(): FileOutputStream {
        baseFile.parentFile?.mkdirs()
        return FileOutputStream(tempFile)
    }

    fun finishWrite(stream: FileOutputStream?) {
        if (stream == null) return
        runCatching { stream.flush(); stream.fd.sync() }
        runCatching { stream.close() }
        if (!tempFile.renameTo(baseFile)) {
            baseFile.delete()
            tempFile.renameTo(baseFile)
        }
    }

    fun failWrite(stream: FileOutputStream?) {
        runCatching { stream?.close() }
        if (tempFile.exists()) tempFile.delete()
    }
}
