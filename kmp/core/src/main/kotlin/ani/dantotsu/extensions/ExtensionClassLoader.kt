package ani.dantotsu.extensions

import java.io.File
import java.net.URLClassLoader

/**
 * An extension's own classes first, so that a library it brings along is the version it was made with; ours for the rest.
 * Java's own classes always come from Java.
 */
internal class ExtensionClassLoader(jar: File, private val ours: ClassLoader) :
    URLClassLoader(arrayOf(jar.toURI().toURL()), getPlatformClassLoader()) {

    override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
        val found = findLoadedClass(name)
            ?: runCatching { getPlatformClassLoader().loadClass(name) }.getOrNull()
            ?: try { findClass(name) } catch (_: ClassNotFoundException) { null }
            ?: ours.loadClass(name)
        if (resolve) resolveClass(found)
        found
    }
}
