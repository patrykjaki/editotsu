package ani.dantotsu.sections

/**
 * What the row editor changes: which rows are shown and in what order. With [keepsPlace] a hidden row
 * comes back where it was, otherwise at the end of the shown ones.
 */
class RowList<T>(order: List<T>, hidden: Collection<T>, private val keepsPlace: Boolean) {
    private val all = order.toMutableList()
    private val off = hidden.filterTo(LinkedHashSet()) { it in all }

    val shown: List<T> get() = all.filter { it !in off }
    val hidden: List<T> get() = all.filter { it in off }

    /** What to save: every row, and with [keepsPlace] the hidden ones at their old places. */
    val order: List<T> get() = if (keepsPlace) all.toList() else shown + hidden

    /** Moves a shown row to another place among the shown ones; the hidden ones stay where they are. */
    fun move(from: Int, to: Int): Boolean {
        val moved = shown.toMutableList()
        if (from !in moved.indices || to !in moved.indices || from == to) return false
        moved.add(to, moved.removeAt(from))
        val next = moved.iterator()
        all.indices.forEach { if (all[it] !in off) all[it] = next.next() }
        return true
    }

    fun set(row: T, on: Boolean) {
        if (row !in all || on == (row !in off)) return
        if (on) off -= row else off += row
        if (keepsPlace) return
        all -= row
        if (on) all += row else all.add(0, row)
    }
}
