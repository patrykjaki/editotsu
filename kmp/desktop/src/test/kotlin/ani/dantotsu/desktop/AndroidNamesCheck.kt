package ani.dantotsu.desktop

import ani.dantotsu.extensions.AndroidNames
import java.io.File
import java.net.URLClassLoader
import java.util.jar.JarFile
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Label
import org.objectweb.asm.Opcodes

private const val FORMAT = "java/text/SimpleDateFormat"

/** A method that keeps a date format over a branch, so that Java's notes name its class. */
private fun made(): ByteArray = ClassWriter(0).run {
    visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "Made", null, "java/lang/Object", null)
    visitMethod(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC, "made", "(Z)Ljava/lang/Object;", null, null).run {
        val end = Label()
        visitCode()
        visitTypeInsn(Opcodes.NEW, FORMAT)
        visitInsn(Opcodes.DUP)
        visitLdcInsn("yyyy")
        visitMethodInsn(Opcodes.INVOKESPECIAL, FORMAT, "<init>", "(Ljava/lang/String;)V", false)
        visitVarInsn(Opcodes.ASTORE, 1)
        visitVarInsn(Opcodes.ILOAD, 0)
        visitJumpInsn(Opcodes.IFEQ, end)
        visitInsn(Opcodes.NOP)
        visitLabel(end)
        visitFrame(Opcodes.F_NEW, 2, arrayOf(Opcodes.INTEGER, FORMAT), 0, emptyArray())
        visitVarInsn(Opcodes.ALOAD, 1)
        visitInsn(Opcodes.ARETURN)
        visitMaxs(3, 2)
        visitEnd()
    }
    visitEnd()
    toByteArray()
}

internal fun androidNames() {
    val code = AndroidNames.putInto(made())
    val made = object : ClassLoader(AndroidNames::class.java.classLoader) { fun make() = defineClass("Made", code, 0, code.size) }.make()
    val format = made.getMethod("made", Boolean::class.java).invoke(null, true)
    check(format.javaClass.name == "xyz.nulldev.androidcompat.replace.java.text.SimpleDateFormat") { "got ${format.javaClass.name}" }
    println("Android's date format is in every place")
}

/** Java looks at a class's code when its methods are asked for. Those of a library that an extension leaves out are no mistake of ours. */
internal fun everyClassHolds(jars: File) = jars.listFiles { file -> file.extension == "jar" }.orEmpty().forEach { jar ->
    val names = JarFile(jar).use { all -> all.entries().asSequence().map { it.name }.filter { it.endsWith(".class") }.map { it.removeSuffix(".class").replace('/', '.') }.toList() }
    val loader = Class.forName("ani.dantotsu.extensions.ExtensionClassLoader").declaredConstructors.first().apply { isAccessible = true }.newInstance(jar, AndroidNames::class.java.classLoader) as URLClassLoader
    val broken = names.mapNotNull { name -> try { Class.forName(name, false, loader).declaredMethods; null } catch (e: VerifyError) { "$name: ${e.message?.lineSequence()?.first()}" } catch (e: LinkageError) { println("$name: $e"); null } }
    println("${names.size} classes, ${broken.size} refused by Java")
    check(broken.isEmpty()) { broken.take(5).joinToString("\n") }
}
