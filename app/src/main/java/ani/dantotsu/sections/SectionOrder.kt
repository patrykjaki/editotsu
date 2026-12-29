package ani.dantotsu.sections

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

/** The order a person gave the sections of a page, by their ids. */
object SectionOrder {
    private const val VERSION = 1

    /**
     * [saved] with every id of [default] in it exactly once: unknown ones are dropped, and one that
     * came with a newer version stands behind the section it follows by default.
     */
    fun <T> complete(saved: List<T>, default: List<T>): List<T> {
        val order = saved.filter { it in default }.distinct().toMutableList()
        default.forEachIndexed { index, id ->
            if (id !in order) order.add(if (index == 0) 0 else order.indexOf(default[index - 1]) + 1, id)
        }
        return order
    }

    fun write(order: List<String>): String = buildJsonObject {
        put("v", JsonPrimitive(VERSION))
        put("order", JsonArray(order.map(::JsonPrimitive)))
    }.toString()

    /** Empty for a text that isn't an order. */
    fun read(text: String): List<String> = try {
        ((Json.parseToJsonElement(text) as? JsonObject)?.get("order") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    /** [items] in [order]; those of the same section stay as they were among themselves. */
    fun <V, T> sorted(items: List<V>, order: List<T>, section: (V) -> T): List<V> =
        items.sortedBy { order.indexOf(section(it)) }
}
