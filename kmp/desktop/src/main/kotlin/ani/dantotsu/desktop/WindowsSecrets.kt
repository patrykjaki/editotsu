package ani.dantotsu.desktop

import ani.dantotsu.util.Logger
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT

/**
 * Windows' Credential Manager: it keeps the login encrypted, for this user of this computer alone. All copies of the app share it, so each
 * login is named after the [folder] with the settings it belongs to.
 */
class WindowsSecrets(private val folder: File) : SecretStore {
    private fun name(key: String) = "${folder.path}/$key"

    override fun get(key: String): String? = ask("read") {
        val found = allocate(ADDRESS)
        if (read.invokeWithArguments(allocateFrom(name(key), Charsets.UTF_16LE), GENERIC, 0, found) as Int == 0) return@ask null
        val it = found.get(ADDRESS, 0).reinterpret(BYTES)
        try {
            it.get(ADDRESS, SECRET).reinterpret(it.get(JAVA_INT, LENGTH).toLong()).toArray(JAVA_BYTE).decodeToString()
        } finally {
            free.invokeWithArguments(it)
        }
    }

    /** False if Windows doesn't take it, as with more than 2560 bytes. */
    override fun set(key: String, value: String): Boolean = ask("write") {
        val secret = value.encodeToByteArray()
        val it = allocate(BYTES, 8)
        it.set(JAVA_INT, KIND, GENERIC)
        it.set(ADDRESS, NAME, allocateFrom(name(key), Charsets.UTF_16LE))
        it.set(JAVA_INT, LENGTH, secret.size)
        it.set(ADDRESS, SECRET, allocateFrom(JAVA_BYTE, *secret))
        it.set(JAVA_INT, KEPT, ON_THIS_COMPUTER)
        it.set(ADDRESS, USER, allocateFrom("Editotsu", Charsets.UTF_16LE))
        write.invokeWithArguments(it, 0) as Int != 0
    } ?: false

    override fun delete(key: String) {
        ask("delete") { delete.invokeWithArguments(allocateFrom(name(key), Charsets.UTF_16LE), GENERIC, 0) }
    }

    /** What went wrong is only named by its kind: the secret itself must not get into the log. */
    private fun <T> ask(what: String, act: Arena.() -> T?): T? = runCatching { Arena.ofConfined().use { it.act() } }
        .onFailure { Logger.log("Credential Manager, $what: ${it.javaClass.simpleName}") }.getOrNull()

    private companion object {
        const val GENERIC = 1
        const val ON_THIS_COMPUTER = 2

        // Places in Windows' CREDENTIALW.
        const val BYTES = 80L
        const val KIND = 4L
        const val NAME = 8L
        const val LENGTH = 32L
        const val SECRET = 40L
        const val KEPT = 48L
        const val USER = 72L

        private val library by lazy { SymbolLookup.libraryLookup("advapi32", Arena.global()) }
        private fun call(name: String, kind: FunctionDescriptor) = Linker.nativeLinker().downcallHandle(library.findOrThrow(name), kind)
        val read by lazy { call("CredReadW", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS)) }
        val write by lazy { call("CredWriteW", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT)) }
        val delete by lazy { call("CredDeleteW", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT)) }
        val free by lazy { call("CredFree", FunctionDescriptor.ofVoid(ADDRESS)) }
    }
}
