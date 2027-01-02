package ani.dantotsu.linux

import ani.dantotsu.desktop.Tab
import org.gnome.gdk.ContentProvider
import org.gnome.gdk.DragAction
import org.gnome.gobject.Value
import org.gnome.graphene.Point
import org.gnome.graphene.Rect
import org.gnome.gtk.DragSource
import org.gnome.gtk.DropTarget
import org.gnome.gtk.ListBox
import org.gnome.gtk.Widget
import org.gnome.gtk.WidgetPaintable
import org.javagi.gobject.types.Types

/**
 * The sidebar's rows, pulled to another place or, onto the [page], out of it. Let go anywhere else, or with Escape, nothing changes.
 * The whole [sidebar] takes them, so that a row pulled a little too far comes first or last.
 */
class PulledRows(private val list: ListBox, private val sidebar: Widget, page: Widget, private val tabs: () -> List<Tab>, private val arrange: (List<Tab>) -> Unit) {
    private var pulled: Tab? = null
    private var marked: Widget? = null

    init {
        // GTK would frame all of it. The line between the rows says more.
        listOf(sidebar, page).forEach { it.addCssClass("takes-rows") }
        sidebar.addController(target({ true }, { y -> mark(placeAt(y)) }) { tab, y ->
            val all = tabs()
            val to = placeAt(y)
            val order = (all.take(to) - tab) + tab + (all.drop(to) - tab)
            if (order != all) arrange(order)
        })
        // Home stays, as everywhere.
        page.addController(target({ it != Tab.HOME }, {}) { tab, _ -> arrange(tabs() - tab) })
    }

    fun add(row: Widget, tab: Tab) {
        val source = DragSource().apply { setActions(DragAction.MOVE) }
        source.onPrepare { x, y ->
            // As it is now, before the one in the list fades.
            source.setIcon(WidgetPaintable(row).getCurrentImage(), x.toInt(), y.toInt())
            ContentProvider.forValue(Value().init(Types.STRING).apply { setString(tab.name) })
        }
        source.onDragBegin { pulled = tab; row.addCssClass("pulled") }
        source.onDragEnd { _, _ -> pulled = null; row.removeCssClass("pulled"); unmark() }
        row.addController(source)
    }

    /** Only for our own rows: other apps can pull words over the window too. */
    private fun target(takes: (Tab) -> Boolean, over: (Double) -> Unit, take: (Tab, Double) -> Unit) = DropTarget(Types.STRING, DragAction.MOVE).apply {
        onAccept { pulled?.let(takes) == true }
        onMotion { _, y -> over(y); setOf(DragAction.MOVE) }
        onLeave { unmark() }
        onDrop { _, _, y -> pulled?.also { take(it, y) } != null }
    }

    /** Before which row that is, counted from the top. */
    private fun placeAt(y: Double): Int {
        val at = Point()
        if (!sidebar.computePoint(list, Point(0f, y.toFloat()), at)) return tabs().size
        val down = at.readY()
        return tabs().indices.firstOrNull { index ->
            val room = Rect()
            list.getRowAtIndex(index)?.computeBounds(list, room) == true && down < room.getY() + room.getHeight() / 2
        } ?: tabs().size
    }

    private fun mark(place: Int) {
        unmark()
        val last = tabs().lastIndex
        marked = list.getRowAtIndex(minOf(place, last))?.apply { addCssClass(if (place > last) "drop-below" else "drop-above") }
    }

    private fun unmark() {
        marked?.removeCssClass("drop-above")
        marked?.removeCssClass("drop-below")
        marked = null
    }

    companion object {
        const val STYLE = """
            .takes-rows:drop(active) { box-shadow: none; }
            .pulled { opacity: 0.4; }
            .drop-above { box-shadow: 0 -2px var(--accent-color); }
            .drop-below { box-shadow: 0 2px var(--accent-color); }
        """
    }
}
