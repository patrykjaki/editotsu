package ani.dantotsu.settings

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.px
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.ThemeSwitch
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors
import kotlin.math.abs

/**
 * Inline horizontal theme swatch carousel for Settings > Appearance.
 *
 * Replaces the text-only ChoiceSheet and the two overriding switches (Material You, Custom theme)
 * with one mutually-exclusive palette strip showing each theme's real Light/Dark/OLED colors.
 */
object ThemeSwatchPicker {

    sealed class Option {
        data object MaterialYou : Option()
        data object Custom : Option()
        data class Preset(val theme: ThemeManager.Companion.Theme) : Option()
    }

    data class SelectionPrefs(
        val useMaterialYou: Boolean,
        val useCustomTheme: Boolean,
        val presetName: String?,
    )

    private data class PalettePreview(
        val background: Int,
        val surfaceHigh: Int,
        val surfaceHighest: Int,
        val primary: Int,
        val onPrimary: Int,
        val secondaryContainer: Int,
        val onSecondaryContainer: Int,
        val tertiary: Int,
        val onSurface: Int,
        val onSurfaceVariant: Int,
        val outlineVariant: Int,
    )

    private val PRESET_ORDER = listOf(
        ThemeManager.Companion.Theme.OCEAN,
        ThemeManager.Companion.Theme.SAIKOU,
        ThemeManager.Companion.Theme.PURPLE,
        ThemeManager.Companion.Theme.BLUE,
        ThemeManager.Companion.Theme.GREEN,
        ThemeManager.Companion.Theme.PINK,
        ThemeManager.Companion.Theme.ORIAX,
        ThemeManager.Companion.Theme.RED,
        ThemeManager.Companion.Theme.LAVENDER,
        ThemeManager.Companion.Theme.MONOCHROME,
    )

    private const val COLOR_ROW_DP = 96f

    private var savedScrollPosition = -1
    private var savedScrollOffset = 0
    private var revealPicked = false

    /** Saves the current horizontal swatch scroll before an external recreate (DarkMode, OLED, Custom). */
    fun preserveScroll(activity: Activity) {
        val list = activity.window?.decorView?.findViewById<RecyclerView>(R.id.themeSwatchList) ?: return
        val lm = list.layoutManager as? LinearLayoutManager ?: return
        saveScroll(lm, list)
    }

    /** Clears any saved scroll offset (e.g. when a color-picker dialog is cancelled). */
    fun clearSavedScroll() {
        savedScrollPosition = -1
        savedScrollOffset = 0
    }

    internal fun orderedOptions(supportsDynamic: Boolean): List<Option> = buildList {
        if (supportsDynamic) {
            add(Option.MaterialYou)
            add(Option.Custom)
        }
        val ordered = PRESET_ORDER + ThemeManager.Companion.Theme.entries.filter { it !in PRESET_ORDER }
        ordered.forEach { add(Option.Preset(it)) }
    }

    internal fun activeOption(
        supportsDynamic: Boolean,
        useMaterialYou: Boolean,
        useCustomTheme: Boolean,
        presetName: String,
    ): Option = when {
        supportsDynamic && useCustomTheme -> Option.Custom
        supportsDynamic && useMaterialYou -> Option.MaterialYou
        else -> Option.Preset(ThemeManager.Companion.Theme.fromString(presetName))
    }

    internal fun selectionPrefs(option: Option): SelectionPrefs = when (option) {
        Option.MaterialYou -> SelectionPrefs(useMaterialYou = true, useCustomTheme = false, presetName = null)
        Option.Custom -> SelectionPrefs(useMaterialYou = false, useCustomTheme = true, presetName = null)
        is Option.Preset -> SelectionPrefs(useMaterialYou = false, useCustomTheme = false, presetName = option.theme.theme)
    }

    internal fun presetDisplayName(theme: ThemeManager.Companion.Theme): String =
        // the saved name of Monochrome still says beta
        theme.theme.substringBefore(" (").let { it.take(1) + it.drop(1).lowercase() }

    private fun optionLabel(context: Context, option: Option): String = when (option) {
        Option.MaterialYou -> context.getString(R.string.use_material_you)
        Option.Custom -> context.getString(R.string.theme_custom_short)
        is Option.Preset -> presetDisplayName(option.theme)
    }

    fun bind(host: SettingsHost, root: View, onPickColor: (SettingsHost) -> Unit) =
        bind(
            activity = host.activity,
            root = root,
            onPickColor = { onPickColor(host) },
            onThemeChanged = { ThemeSwitch.apply(host.activity) },
        )

    fun bind(
        activity: Activity,
        root: View,
        onPickColor: () -> Unit,
        onThemeChanged: () -> Unit = { ThemeSwitch.apply(activity) },
    ) {
        val context = activity
        val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val options = orderedOptions(supportsDynamic)
        val active = activeOption(
            supportsDynamic = supportsDynamic,
            useMaterialYou = PrefManager.getVal(PrefName.UseMaterialYou),
            useCustomTheme = PrefManager.getVal(PrefName.UseCustomTheme),
            presetName = PrefManager.getVal(PrefName.Theme),
        )
        val useOLED = PrefManager.getVal<Boolean>(PrefName.UseOLED) &&
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val customColor: Int = PrefManager.getVal(PrefName.CustomThemeInt)

        root.findViewById<TextView>(R.id.themePickerSummary).text = optionLabel(context, active)

        val list = root.findViewById<RecyclerView>(R.id.themeSwatchList)
        val lm = (list.layoutManager as? LinearLayoutManager)
            ?: LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false).also {
                list.layoutManager = it
            }

        val adapter = (list.adapter as? SwatchAdapter) ?: SwatchAdapter(
            onSelect = { option, clickedView ->
                ViewCompat.performHapticFeedback(clickedView, HapticFeedbackConstantsCompat.CLOCK_TICK)
                val current = activeOption(
                    supportsDynamic = supportsDynamic,
                    useMaterialYou = PrefManager.getVal(PrefName.UseMaterialYou),
                    useCustomTheme = PrefManager.getVal(PrefName.UseCustomTheme),
                    presetName = PrefManager.getVal(PrefName.Theme),
                )
                val itemView = clickedView.parent as? View ?: clickedView
                if (option == current) {
                    reveal(list, itemView)
                    if (option == Option.Custom) onPickColor()
                    return@SwatchAdapter
                }
                // the strip stands still while the look fades, then the picked one comes into view
                saveScroll(lm, list)
                revealPicked = true
                val next = selectionPrefs(option)
                PrefManager.setVal(PrefName.UseMaterialYou, next.useMaterialYou)
                PrefManager.setVal(PrefName.UseCustomTheme, next.useCustomTheme)
                next.presetName?.let { PrefManager.setVal(PrefName.Theme, it) }
                onThemeChanged()
            },
        ).also { list.adapter = it }

        adapter.update(
            context = context,
            items = options,
            active = active,
            useOLED = useOLED,
            customColor = customColor,
        )

        if (list.getTag(R.id.themeSwatchList) == null) {
            list.setTag(R.id.themeSwatchList, true)
            // Keep ViewPager2 from hijacking horizontal drags across the swatch carousel;
            // a drag that turns out to be vertical scrolls the page.
            list.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
                private val slop = ViewConfiguration.get(context).scaledTouchSlop
                private var downX = 0f
                private var downY = 0f

                override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = e.x
                            downY = e.y
                            rv.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dy = abs(e.y - downY)
                            if (rv.scrollState != RecyclerView.SCROLL_STATE_DRAGGING && dy > slop && dy > abs(e.x - downX)) {
                                rv.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                            rv.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    return false
                }
                override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) = Unit
                override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
            })
            if (savedScrollPosition >= 0) {
                lm.scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset)
                savedScrollPosition = -1
                if (revealPicked) list.post {
                    ThemeSwitch.afterFade {
                        lm.findViewByPosition(options.indexOf(active))?.let { reveal(list, it) }
                        // the color picker's row has just appeared below, maybe out of sight
                        if (active == Option.Custom) {
                            root.requestRectangleOnScreen(Rect(0, 0, root.width, root.height + COLOR_ROW_DP.px))
                        }
                    }
                }
                revealPicked = false
            } else {
                val idx = options.indexOf(active).coerceAtLeast(0)
                if (idx > 2) lm.scrollToPositionWithOffset(idx, (48 * context.resources.displayMetrics.density).toInt())
            }
        }
    }

    private fun saveScroll(lm: LinearLayoutManager, list: RecyclerView) {
        val first = lm.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return
        savedScrollPosition = first
        savedScrollOffset = (lm.findViewByPosition(first)?.left ?: 0) - list.paddingLeft
    }

    /** Slides a swatch cut off by the edge into view. */
    private fun reveal(list: RecyclerView, swatch: View) {
        val dx = edgeScrollDelta(
            childLeft = swatch.left,
            childRight = swatch.right,
            visibleLeft = list.paddingLeft,
            visibleRight = list.width - list.paddingRight,
            edgePadding = (12 * list.resources.displayMetrics.density).toInt(),
        )
        if (dx != 0) list.smoothScrollBy(dx, 0)
    }

    internal fun edgeScrollDelta(
        childLeft: Int,
        childRight: Int,
        visibleLeft: Int,
        visibleRight: Int,
        edgePadding: Int,
    ): Int = when {
        childLeft < visibleLeft + edgePadding -> childLeft - (visibleLeft + edgePadding)
        childRight > visibleRight - edgePadding -> childRight - (visibleRight - edgePadding)
        else -> 0
    }

    /** Builds a live 24dp circular swatch view for the Color picker row's trailing slot. */
    fun bindColorDot(container: ViewGroup, color: Int) {
        val context = container.context
        val d = context.resources.displayMetrics.density
        val size = (24 * d).toInt()
        val dot = container.getChildAt(0) ?: View(context).also {
            container.removeAllViews()
            container.addView(it, ViewGroup.LayoutParams(size, size))
        }
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke((1.5f * d).toInt(), MaterialColors.getColor(container, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY))
        }
    }

    /**
     * Draws a look on [view], an item_theme_swatch: [option] in the light or dark it asks for
     * ([darkMode] as in the settings) with covers of [coverCornerDp].
     */
    internal fun drawLook(
        view: View,
        name: String,
        selected: Boolean,
        option: Option,
        customColor: Int,
        darkMode: Int,
        black: Boolean,
        coverCornerDp: Float,
    ) {
        val context = view.context
        val system = context.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val night = when (darkMode) {
            2 -> Configuration.UI_MODE_NIGHT_YES
            1 -> Configuration.UI_MODE_NIGHT_NO
            else -> system
        }
        val config = Configuration(context.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        val themed = ContextThemeWrapper(context.createConfigurationContext(config), R.style.Theme_Dantotsu)
        val useOLED = black && night == Configuration.UI_MODE_NIGHT_YES
        Holder(view).run {
            // the card of a swatch is about 0.6 of a cover
            paint(resolvePreview(themed, option, useOLED, customColor), selected, custom = false, coverCornerDp * 0.625f)
            name(name, selected)
        }
    }

    private fun resolvePreview(
        context: Context,
        option: Option,
        useOLED: Boolean,
        customColor: Int,
    ): PalettePreview {
        val themed: Context = runCatching {
            when (option) {
                Option.MaterialYou -> {
                    val base = DynamicColors.wrapContextIfAvailable(context, DynamicColorsOptions.Builder().build())
                    if (useOLED) ContextThemeWrapper(base, R.style.AppTheme_Amoled) else base
                }
                Option.Custom -> {
                    val base = DynamicColors.wrapContextIfAvailable(
                        context,
                        DynamicColorsOptions.Builder().setContentBasedSource(customColor).build(),
                    )
                    if (useOLED) ContextThemeWrapper(base, R.style.AppTheme_Amoled) else base
                }
                is Option.Preset -> ContextThemeWrapper(
                    context,
                    ThemeManager.styleResFor(option.theme.theme, useOLED),
                )
            }
        }.getOrDefault(context)

        fun attr(res: Int, fallback: Int): Int =
            MaterialColors.getColor(themed, res, fallback)

        val bg = attr(android.R.attr.colorBackground, if (useOLED) Color.BLACK else Color.DKGRAY)
        val primary = attr(androidx.appcompat.R.attr.colorPrimary, Color.CYAN)
        return PalettePreview(
            background = bg,
            surfaceHigh = attr(com.google.android.material.R.attr.colorSurfaceContainerHigh, bg),
            surfaceHighest = attr(com.google.android.material.R.attr.colorSurfaceContainerHighest, bg),
            primary = primary,
            onPrimary = attr(com.google.android.material.R.attr.colorOnPrimary, Color.WHITE),
            secondaryContainer = attr(com.google.android.material.R.attr.colorSecondaryContainer, primary),
            onSecondaryContainer = attr(com.google.android.material.R.attr.colorOnSecondaryContainer, Color.WHITE),
            tertiary = attr(com.google.android.material.R.attr.colorTertiary, primary),
            onSurface = attr(com.google.android.material.R.attr.colorOnSurface, Color.WHITE),
            onSurfaceVariant = attr(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.LTGRAY),
            outlineVariant = attr(com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY),
        )
    }

    private class SwatchAdapter(
        private val onSelect: (Option, View) -> Unit,
    ) : RecyclerView.Adapter<Holder>() {

        private var items: List<Option> = emptyList()
        private var previews: List<PalettePreview> = emptyList()
        private var active: Option = Option.Preset(ThemeManager.Companion.Theme.OCEAN)
        private var lastPreviewKey: Triple<Boolean, Int, Int>? = null

        fun update(
            context: Context,
            items: List<Option>,
            active: Option,
            useOLED: Boolean,
            customColor: Int,
        ) {
            val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val previewKey = Triple(useOLED, customColor, nightMode)
            val itemsChanged = this.items != items
            val previewsChanged = itemsChanged || lastPreviewKey != previewKey
            val oldActive = this.active

            this.items = items
            this.active = active
            if (previewsChanged) {
                this.previews = items.map { resolvePreview(context, it, useOLED, customColor) }
                this.lastPreviewKey = previewKey
                notifyDataSetChanged()
            } else if (oldActive != active) {
                val oldIdx = items.indexOf(oldActive)
                val newIdx = items.indexOf(active)
                if (oldIdx >= 0) notifyItemChanged(oldIdx)
                if (newIdx >= 0) notifyItemChanged(newIdx)
            }
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_theme_swatch, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val option = items[position]
            val selected = option == active
            holder.paint(previews[position], selected, custom = option == Option.Custom)
            holder.name(optionLabel(holder.itemView.context, option), selected)
            holder.card.setOnClickListener { onSelect(option, it) }
        }
    }

    /** One theme drawn as a small screen in its own colours. */
    private class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.swatchCard)
        private val topTitle: View = view.findViewById(R.id.swatchTopTitle)
        private val topDot: View = view.findViewById(R.id.swatchTopDot)
        private val miniCard: View = view.findViewById(R.id.swatchMiniCard)
        private val primaryBar: View = view.findViewById(R.id.swatchPrimaryBar)
        private val subBar: View = view.findViewById(R.id.swatchSubBar)
        private val chipActive: View = view.findViewById(R.id.swatchChipActive)
        private val chipIdle: View = view.findViewById(R.id.swatchChipIdle)
        private val navPill: View = view.findViewById(R.id.swatchNavPill)
        private val navActive: View = view.findViewById(R.id.swatchNavActive)
        private val badge: ImageView = view.findViewById(R.id.swatchBadge)
        private val label: TextView = view.findViewById(R.id.swatchLabel)

        fun paint(p: PalettePreview, selected: Boolean, custom: Boolean, cardCornerDp: Float = 10f) {
            val d = itemView.resources.displayMetrics.density
            card.setCardBackgroundColor(p.background)
            card.strokeWidth = ((if (selected) 2.5f else 1f) * d).toInt()
            card.strokeColor = if (selected) p.primary else p.outlineVariant

            topTitle.background = pill(ColorUtils.setAlphaComponent(p.onSurface, 190), 3f * d)
            topDot.background = oval(p.tertiary)
            miniCard.background = pill(p.surfaceHigh, cardCornerDp * d)
            primaryBar.background = pill(p.primary, 3f * d)
            subBar.background = pill(ColorUtils.setAlphaComponent(p.onSurfaceVariant, 140), 2f * d)
            chipActive.background = pill(p.secondaryContainer, 5f * d)
            chipIdle.background = pill(p.surfaceHighest, 5f * d)
            navPill.background = pill(p.surfaceHigh, 5f * d)
            navActive.background = pill(p.primary, 2f * d)

            badge.isVisible = selected || custom
            if (selected || custom) {
                badge.setImageResource(if (custom) R.drawable.ic_palette else R.drawable.ic_chip_check)
                badge.background = oval(if (selected) p.primary else p.secondaryContainer)
                ImageViewCompat.setImageTintList(
                    badge, ColorStateList.valueOf(if (selected) p.onPrimary else p.onSecondaryContainer),
                )
            }
        }

        fun name(text: String, selected: Boolean) {
            label.text = text
            label.typeface = ResourcesCompat.getFont(
                label.context,
                if (selected) R.font.poppins_semi_bold else R.font.poppins,
            )
            label.setTextColor(
                MaterialColors.getColor(
                    label,
                    if (selected) androidx.appcompat.R.attr.colorPrimary
                    else com.google.android.material.R.attr.colorOnSurfaceVariant,
                )
            )
            card.contentDescription = text
            card.isSelected = selected
        }

        private fun pill(color: Int, radiusPx: Float) = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
        }

        private fun oval(color: Int) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }
}
