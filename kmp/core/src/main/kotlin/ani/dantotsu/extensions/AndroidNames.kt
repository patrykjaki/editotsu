package ani.dantotsu.extensions

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.SimpleRemapper

/**
 * Some of Java's classes behave differently on Android. Extensions get the layer's own in their place, wherever a name can stand:
 * also in lambdas, signatures and the notes that Java checks a method by. Takes the place of the layer's BytecodeEditor, which
 * leaves those out, so that Java refused to load some extensions.
 */
object AndroidNames {
    private val names = SimpleRemapper(Opcodes.ASM9, listOf("java/text/SimpleDateFormat").associateWith { "xyz/nulldev/androidcompat/replace/$it" })

    fun putInto(jar: Path) = FileSystems.newFileSystem(jar).use { files ->
        Files.walk(files.getPath("/")).use { all -> all.filter { it.toString().endsWith(".class") }.toList() }
            .forEach { Files.write(it, putInto(Files.readAllBytes(it))) }
    }

    fun putInto(code: ByteArray): ByteArray {
        val writer = ClassWriter(0)
        ClassReader(code).accept(ClassRemapper(writer, names), 0)
        return writer.toByteArray()
    }
}
