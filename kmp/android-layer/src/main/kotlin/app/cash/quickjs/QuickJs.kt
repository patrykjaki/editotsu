package app.cash.quickjs

import com.dokar.quickjs.QuickJs as Engine
import com.dokar.quickjs.binding.define
import java.io.Closeable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * The JavaScript engine that extensions and novel plugins ask for under this name. On a computer the same engine comes from another
 * library, which has it for macOS, Linux and Windows.
 */
class QuickJs private constructor() : Closeable {
    private val engine = Engine.create(Dispatchers.Unconfined)

    fun evaluate(script: String): Any? = evaluate(script, "?")

    fun evaluate(script: String, fileName: String): Any? = asked { ofJava(engine.evaluate<Any?>(script, fileName)) }

    fun compile(sourceCode: String, fileName: String): ByteArray = asked { engine.compile(sourceCode, fileName) }

    fun execute(bytecode: ByteArray): Any? = asked { ofJava(engine.evaluate<Any?>(bytecode)) }

    /** What [type] has, an interface, can be called in scripts as methods of [name]. */
    fun <T : Any> set(name: String, type: Class<T>, instance: T) {
        require(type.isInterface) { "Only interfaces can be bound. Received: $type" }
        engine.define(name) {
            type.methods.forEach { method ->
                method.isAccessible = true
                function<Any?>(method.name) { given -> call(method, instance, given) }
            }
        }
    }

    override fun close() = engine.close()

    private fun call(method: Method, instance: Any, given: Array<Any?>): Any? = try {
        method.invoke(instance, *Array(method.parameterCount) { at -> fitting(given.getOrNull(at), method.parameterTypes[at]) })
    } catch (e: InvocationTargetException) {
        throw e.cause ?: e
    }

    /** Scripts know only one kind of number. */
    private fun fitting(value: Any?, type: Class<*>): Any? = if (value !is Number) value else when (type) {
        Int::class.javaPrimitiveType, Int::class.javaObjectType -> value.toInt()
        Long::class.javaPrimitiveType, Long::class.javaObjectType -> value.toLong()
        Double::class.javaPrimitiveType, Double::class.javaObjectType -> value.toDouble()
        else -> value
    }

    private fun ofJava(value: Any?): Any? = when (value) {
        is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else value.toDouble()
        is List<*> -> Array(value.size) { ofJava(value[it]) }
        Unit -> null
        else -> value
    }

    private fun <T> asked(what: suspend () -> T): T = try {
        runBlocking { what() }
    } catch (e: com.dokar.quickjs.QuickJsException) {
        throw QuickJsException(e.message, e)
    }

    companion object {
        @JvmStatic
        fun create() = QuickJs()
    }
}
