package ani.dantotsu.parsers

import java.util.concurrent.ConcurrentHashMap

/**
 * What each source listed for a title. Asked for by position, kept by name: updating an extension
 * moves it to another position while the title is still open.
 */
class SourceLists<T : Any>(private val names: () -> List<String>) {
    private val lists = ConcurrentHashMap<String, T>()

    /** The position that was loaded last, and which source was there then. */
    @Volatile
    private var loading: Pair<Int, String>? = null

    /** Remembers which source is at [i] now; its list belongs to the returned key, wherever the source moves. */
    fun start(i: Int): String = keyAt(names(), i).also { loading = i to it }

    /** Where the source that was loaded from [i] is now; [i] itself when it did not move or is not there. */
    fun follow(i: Int): Int {
        val (index, key) = loading?.takeIf { it.first == i } ?: return i
        val now = names()
        if (keyAt(now, index) == key) return i
        val moved = now.indices.firstOrNull { keyAt(now, it) == key } ?: return i
        loading = moved to key
        return moved
    }

    operator fun get(i: Int): T? = lists[keyAt(names(), i)]
    operator fun get(key: String): T? = lists[key]
    operator fun set(key: String, list: T) {
        lists[key] = list
    }
    operator fun contains(i: Int): Boolean = get(i) != null
    fun remove(i: Int) {
        lists.remove(keyAt(names(), i))
    }

    companion object {
        /** Two sources may share a name: the second one is told apart by its count. */
        internal fun keyAt(names: List<String>, i: Int): String {
            val name = names.getOrNull(i) ?: return "#$i"
            val before = names.subList(0, i).count { it == name }
            return if (before == 0) name else "$name#$before"
        }
    }
}
