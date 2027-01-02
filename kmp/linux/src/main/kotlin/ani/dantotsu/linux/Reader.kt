@file:OptIn(InternalComposeUiApi::class)

package ani.dantotsu.linux

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import kotlin.math.roundToInt
import org.gnome.gio.BusType
import org.gnome.gio.DBusCallFlags
import org.gnome.gio.DBusConnection
import org.gnome.gio.DBusSignalFlags
import org.gnome.gio.Gio
import org.gnome.gdk.Texture
import org.gnome.glib.Variant
import org.gnome.gobject.GObject
import org.gnome.graphene.Rect as GtkRect
import org.gnome.gtk.ATContext
import org.gnome.gtk.Accessible
import org.gnome.gtk.AccessiblePlatformState
import org.gnome.gtk.AccessibleProperty
import org.gnome.gtk.AccessibleRole
import org.gnome.gtk.AccessibleState
import org.gnome.gtk.AccessibleTristate
import org.gnome.gtk.Snapshot
import org.gnome.gtk.Widget
import org.javagi.base.Out
import org.javagi.gobject.annotations.Property

/** Where the page is drawn. To GTK it is empty, so it tells a screen reader itself what is on it. */
class PageView : Widget(), Accessible {
    private var picture: Texture? = null
    private var lies: GtkRect? = null
    var first: Accessible? = null

    init { setProperty("accessible-role", AccessibleRole.GROUP) }

    /** Not scaled: GTK brings such a texture to 100 % first and enlarges that again. */
    fun show(picture: Texture, lies: GtkRect) {
        this.picture = picture
        this.lies = lies
        queueDraw()
    }

    override fun snapshot(snapshot: Snapshot) { snapshot.appendTexture(picture ?: return, lies ?: return) }

    override fun getFirstAccessibleChild() = first
}

/** One thing on the page, such as a button or some words, as a screen reader hears of it. */
class Part(val role: AccessibleRole, private val view: PageView) : GObject(), Accessible {
    private val context: ATContext by lazy { checkNotNull(ATContext.create(role, this, view.getDisplay())) }
    var parent: Accessible? = null
    var first: Accessible? = null
    var next: Accessible? = null
    var area = Rect.Zero
    var focusable = false
    var focused = false
    var told: Told? = null

    override fun getAtContext() = context
    override fun getAccessibleParent() = parent
    override fun getFirstAccessibleChild() = first
    override fun getNextAccessibleSibling() = next

    override fun getBounds(x: Out<Int>, y: Out<Int>, width: Out<Int>, height: Out<Int>): Boolean {
        x.set(area.left.roundToInt()); y.set(area.top.roundToInt()); width.set(area.width.roundToInt()); height.set(area.height.roundToInt())
        return true
    }

    override fun getPlatformState(state: AccessiblePlatformState) = when (state) {
        AccessiblePlatformState.FOCUSABLE -> focusable
        AccessiblePlatformState.FOCUSED -> focused
        else -> false
    }

    @Property(name = "accessible-role")
    override fun getAccessibleRole() = role
}

/** GTK's end of a list of properties. Java-GI ends it with nothing, which GTK takes for one more of them. */
const val END = -1

/** What was last said about a [Part]. */
data class Told(val name: String, val more: String, val checked: ToggleableState?, val selected: Boolean?, val disabled: Boolean)

/** Keeps the [Part]s like the page, while a screen reader runs. Nobody else pays for it. */
class Reader(private val view: PageView) : PlatformContext.SemanticsOwnerListener {
    private val owners = mutableListOf<SemanticsOwner>()
    private val parts = HashMap<Pair<SemanticsOwner, Int>, Part>()

    /** Those that are gone wait here for the next of their kind. Java-GI can't take back what GTK may still ask, and ends the app. */
    private val spare = HashMap<AccessibleRole, ArrayDeque<Part>>()
    private var stale = true
    private var last = 0L
    private var on = false
    private val bus: DBusConnection? = runCatching { Gio.busGetSync(BusType.SESSION, null) }.getOrNull()

    init {
        bus?.signalSubscribe(BUS, "org.freedesktop.DBus.Properties", "PropertiesChanged", PATH, null, DBusSignalFlags.NONE) { _, _, _, _, _, _ -> ask() }
        ask()
        view.onNotify("has-focus") { stale = true }
    }

    private fun ask() {
        on = runCatching {
            checkNotNull(bus).callSync(BUS, PATH, "org.freedesktop.DBus.Properties", "Get", Variant.tuple(arrayOf(Variant.string("org.a11y.Status"), Variant.string("ScreenReaderEnabled"))), null, DBusCallFlags.NONE, 1000, null)
                .getChildValue(0).variant.boolean
        }.getOrDefault(false)
        stale = true
    }

    override fun onSemanticsOwnerAppended(semanticsOwner: SemanticsOwner) { owners += semanticsOwner; stale = true }
    override fun onSemanticsOwnerRemoved(semanticsOwner: SemanticsOwner) { owners -= semanticsOwner; stale = true }
    override fun onSemanticsChange(semanticsOwner: SemanticsOwner) { stale = true }
    override fun onLayoutChange(semanticsOwner: SemanticsOwner, semanticsNodeId: Int) { stale = true }

    /** Asked with every frame of the screen. */
    fun look(nanos: Long, scale: Float) {
        if (!on || !stale || nanos - last < OFTEN) return
        stale = false
        last = nanos
        val seen = HashSet<Pair<SemanticsOwner, Int>>()
        val focus = mutableListOf<Part>()
        val top = owners.toList().flatMap { owner -> things(owner, owner.rootSemanticsNode, view, Rect.Zero, scale, seen, focus) }
        view.first = chain(top, view)
        parts.keys.filter { it !in seen }.forEach { parts.remove(it)?.let(::putAway) }
        val now = focus.lastOrNull()
        parts.values.forEach { part ->
            val has = part === now && view.hasFocus()
            if (part.focused != has) { part.focused = has; part.updatePlatformState(AccessiblePlatformState.FOCUSED) }
        }
    }

    private fun putAway(part: Part) {
        part.focused = false
        part.parent = null
        part.first = null
        part.next = null
        part.setAccessibleParent(null, null)
        spare.getOrPut(part.role, ::ArrayDeque) += part
    }

    private fun chain(all: List<Part>, parent: Accessible): Part? {
        all.forEachIndexed { at, part ->
            val next = all.getOrNull(at + 1)
            if (part.parent === parent && part.next === next) return@forEachIndexed
            part.parent = parent
            part.next = next
            part.setAccessibleParent(parent, next)
        }
        return all.firstOrNull()
    }

    /** What doesn't say anything itself is left out, and what is in it takes its place. */
    private fun things(owner: SemanticsOwner, node: SemanticsNode, parent: Accessible, room: Rect, scale: Float, seen: MutableSet<Pair<SemanticsOwner, Int>>, focus: MutableList<Part>): List<Part> {
        val config = node.config
        if (config.contains(SemanticsProperties.HideFromAccessibility)) return emptyList()
        val role = role(config)
        if (role == null) return node.children.flatMap { things(owner, it, parent, room, scale, seen, focus) }
        val key = owner to node.id
        seen += key
        val part = parts[key]?.takeIf { it.role == role } ?: (spare[role]?.removeLastOrNull() ?: Part(role, view)).also { parts.put(key, it)?.let(::putAway) }
        val whole = node.boundsInWindow.let { Rect(it.left / scale, it.top / scale, it.right / scale, it.bottom / scale) }
        part.area = whole.translate(-room.left, -room.top)
        val focused = config.getOrNull(SemanticsProperties.Focused)
        part.focusable = focused != null
        if (focused == true) focus += part
        tell(part, config)
        part.first = chain(node.children.flatMap { things(owner, it, part, whole, scale, seen, focus) }, part)
        return listOf(part)
    }

    private fun tell(part: Part, config: SemanticsConfiguration) {
        val words = config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(", ") { it.text }
        val pictures = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().filter { it.isNotBlank() }.joinToString(", ")
        val secret = config.contains(SemanticsProperties.Password)
        val written = if (secret) null else config.getOrNull(SemanticsProperties.EditableText)?.text
        val name = listOf(pictures, words).filter { it.isNotBlank() }.distinct().joinToString(", ")
        val more = listOfNotNull(written, config.getOrNull(SemanticsProperties.StateDescription)).filter { it.isNotBlank() }.joinToString(", ")
        val now = Told(name, more, config.getOrNull(SemanticsProperties.ToggleableState), config.getOrNull(SemanticsProperties.Selected), config.contains(SemanticsProperties.Disabled))
        val before = part.told
        if (before == now) return
        part.told = now
        if (before?.name != name) part.updateProperty(AccessibleProperty.LABEL, name, END)
        if (before?.more.orEmpty() != more) part.updateProperty(AccessibleProperty.DESCRIPTION, more, END)
        now.checked?.takeIf { it != before?.checked }?.let {
            part.updateState(AccessibleState.CHECKED, when (it) { ToggleableState.On -> AccessibleTristate.TRUE; ToggleableState.Off -> AccessibleTristate.FALSE; ToggleableState.Indeterminate -> AccessibleTristate.MIXED }, END)
        }
        now.selected?.takeIf { it != before?.selected }?.let {
            if (role(config) == AccessibleRole.RADIO) part.updateState(AccessibleState.CHECKED, if (it) AccessibleTristate.TRUE else AccessibleTristate.FALSE, END) else part.updateState(AccessibleState.SELECTED, it, END)
        }
        if (now.disabled != (before?.disabled ?: false)) part.updateState(AccessibleState.DISABLED, now.disabled, END)
    }

    private fun role(config: SemanticsConfiguration): AccessibleRole? = when (config.getOrNull(SemanticsProperties.Role)) {
        Role.Button -> AccessibleRole.BUTTON
        Role.Checkbox -> AccessibleRole.CHECKBOX
        Role.Switch -> AccessibleRole.SWITCH
        Role.RadioButton -> AccessibleRole.RADIO
        Role.Tab -> AccessibleRole.TAB
        Role.DropdownList -> AccessibleRole.COMBO_BOX
        Role.Image -> AccessibleRole.IMG.takeIf { config.contains(SemanticsProperties.ContentDescription) }
        else -> when {
            config.contains(SemanticsActions.SetText) || config.contains(SemanticsProperties.EditableText) -> AccessibleRole.TEXT_BOX
            config.contains(SemanticsActions.SetProgress) -> AccessibleRole.SLIDER
            config.contains(SemanticsProperties.ToggleableState) -> AccessibleRole.SWITCH
            config.contains(SemanticsActions.OnClick) -> AccessibleRole.BUTTON
            config.contains(SemanticsProperties.Heading) -> AccessibleRole.HEADING
            config.contains(SemanticsProperties.Text) -> AccessibleRole.LABEL
            config.contains(SemanticsProperties.ContentDescription) -> AccessibleRole.IMG
            config.contains(SemanticsProperties.Focused) -> AccessibleRole.GROUP
            else -> null
        }
    }

    private companion object {
        const val BUS = "org.a11y.Bus"
        const val PATH = "/org/a11y/bus"

        /** In nanoseconds. */
        const val OFTEN = 100_000_000L
    }
}
