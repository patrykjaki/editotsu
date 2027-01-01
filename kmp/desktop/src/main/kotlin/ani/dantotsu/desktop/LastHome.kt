package ani.dantotsu.desktop

import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.util.Logger
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The home page as it was the last time, to be there at once at the next start. Only for the account it was made for. */
object LastHome {
    private val usual get() = currContext()?.cacheDir?.resolve("last_home")

    fun save(rows: List<HomeRow>, account: Int, file: File? = usual) {
        file ?: return
        try {
            file.parentFile.mkdirs()
            val new = File.createTempFile(file.name, null, file.parentFile)
            ObjectOutputStream(new.outputStream().buffered()).use { out ->
                out.writeInt(account)
                out.writeInt(rows.size)
                rows.forEach { row ->
                    out.writeUTF(row.heading)
                    out.writeUTF(row.key)
                    out.writeObject(ArrayList(row.media))
                }
            }
            Files.move(new.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            Logger.log(e)
        }
    }

    /** Null without one, for another account, or if an older version of the app wrote it. */
    @Suppress("UNCHECKED_CAST")
    fun read(account: Int, file: File? = usual): List<HomeRow>? = try {
        file?.takeIf { it.isFile }?.let { saved ->
            ObjectInputStream(saved.inputStream().buffered()).use { from ->
                if (from.readInt() != account) null
                else List(from.readInt()) { HomeRow(from.readUTF(), from.readUTF(), from.readObject() as List<Media>) }.ifEmpty { null }
            }
        }
    } catch (e: Exception) {
        file?.delete()
        null
    }

    fun forget(file: File? = usual) {
        file?.delete()
    }
}
