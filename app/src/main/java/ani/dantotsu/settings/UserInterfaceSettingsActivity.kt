package ani.dantotsu.settings

import ani.dantotsu.others.IconTile
import ani.dantotsu.databinding.SheetNavTabsBinding
import ani.dantotsu.databinding.ItemIconTileBinding
import android.widget.GridLayout
import ani.dantotsu.px
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.others.NavTab
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.settings.rows.ColorPickerSheet
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.Segment
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.segmentedRow
import ani.dantotsu.settings.rows.sliderRow
import ani.dantotsu.settings.rows.textSegment
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeSwitch
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.materialswitch.MaterialSwitch

/** Same order as [ani.dantotsu.media.CoverCountMode]. */
private val COVER_COUNT_LABELS = listOf(
    R.string.cover_episode_count_cover, R.string.cover_episode_count_below, R.string.cover_episode_count_new,
)
private val COVER_COUNT_DETAILS = listOf(
    R.string.cover_episode_count_cover_detail, R.string.cover_episode_count_below_detail,
    R.string.cover_episode_count_new_detail,
)

/** Settings > Appearance ([AppearanceScreen]). Theme changes apply in place ([ThemeSwitch]). */
class UserInterfaceSettingsActivity : SettingsScreenActivity() {
    override val screen get() = AppearanceScreen
}

/** Settings > Appearance: theme, general, home, animations, blur. */
object AppearanceScreen : SettingsScreen("appearance", R.string.settings_appearance, R.drawable.ic_palette, R.string.settings_appearance_desc) {

    override val activity get() = UserInterfaceSettingsActivity::class.java

    private val sdkS = { Build.VERSION.SDK_INT > Build.VERSION_CODES.R }

    private fun isDarkModeActive(): Boolean {
        val mode: Int = PrefManager.getVal(PrefName.DarkMode)
        if (mode == 2) return true
        if (mode == 1) return false
        val uiMode = ani.dantotsu.currContext()?.resources?.configuration?.uiMode ?: return false
        return (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun reloadTheme(host: SettingsHost) {
        ThemeSwatchPicker.preserveScroll(host.activity)
        ThemeSwitch.apply(host.activity)
    }

    private val redraw: (SettingsHost, Any) -> Unit = { host, _ -> ThemeSwitch.applyBelow(host.activity) }

    /** Single source of truth for the core theme controls shared by Settings > Appearance and Onboarding. */
    private fun themeCoreRows(): List<Row> = listOf(
        segmentedRow(PrefName.DarkMode, R.string.theme_mode, R.drawable.ic_round_brightness_auto_24,
            options = listOf(
                Segment(R.drawable.ic_round_brightness_auto_24, R.string.theme_mode_auto),
                Segment(R.drawable.ic_round_brightness_high_24, R.string.theme_mode_light),
                Segment(R.drawable.ic_round_brightness_4_24, R.string.theme_mode_dark),
            ),
            onChange = { host, mode ->
                if (mode == 1) PrefManager.setVal(PrefName.UseOLED, false)
                val mask = android.content.res.Configuration.UI_MODE_NIGHT_MASK
                val currentIsNight = (host.activity.resources.configuration.uiMode and mask) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                val systemIsNight = (host.activity.applicationContext.resources.configuration.uiMode and mask) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                val targetIsNight = when (mode) {
                    2 -> true
                    1 -> false
                    else -> systemIsNight
                }
                if (targetIsNight != currentIsNight) {
                    ThemeSwatchPicker.preserveScroll(host.activity)
                    ThemeSwitch.apply(host.activity, settleMs = 180L)
                } else {
                    initActivity(host.activity)
                }
            }),
        Row(
            id = PrefName.Theme.name, title = R.string.theme, icon = R.drawable.ic_palette,
            keys = listOf(PrefName.Theme, PrefName.UseMaterialYou, PrefName.UseCustomTheme),
            keywords = listOf(R.string.use_material_you, R.string.use_custom_theme, R.string.color_picker),
            kind = Kind.Custom(
                layout = R.layout.item_setting_theme_picker,
                inSection = true,
                bind = { host, view -> ThemeSwatchPicker.bind(host, view, ::pickColor) },
            ),
        ),
        Row(
            id = PrefName.CustomThemeInt.name, title = R.string.color_picker,
            summary = R.string.color_picker_desc, icon = R.drawable.ic_palette,
            visible = { sdkS() && PrefManager.getVal<Boolean>(PrefName.UseCustomTheme) },
            keys = listOf(PrefName.CustomThemeInt),
            trailing = { _, slot -> ThemeSwatchPicker.bindColorDot(slot, PrefManager.getVal(PrefName.CustomThemeInt)) },
            kind = Kind.Action(onClick = { host, _ -> pickColor(host) }),
        ),
        switchRow(PrefName.UseOLED, R.string.oled_theme_variant, R.string.oled_theme_variant_desc,
            R.drawable.ic_round_brightness_4_24,
            enabled = ::isDarkModeActive,
            onChange = { host, _ -> reloadTheme(host) }),
    )

    /** Shared Appearance theme section for Onboarding Page 2. */
    fun onboardingThemeSection(): Section = Section(0, themeCoreRows())

    /** Animation speed: slider position (multiplier) to stored duration scale. */
    private val SPEED_TO_PREF = mapOf(
        2f to 0.5f, 1.75f to 0.625f, 1.5f to 0.75f, 1.25f to 0.875f, 1f to 1f,
        0.75f to 1.25f, 0.5f to 1.5f, 0.25f to 1.75f, 0f to 0f,
    )
    private val PREF_TO_SPEED = SPEED_TO_PREF.entries.associate { it.value to it.key }

    override fun sections() = listOf(
        Section(R.string.theme, themeCoreRows() + listOf(
            switchRow(PrefName.UseSystemFont, R.string.use_system_font, icon = R.drawable.ic_round_font_size_24,
                onChange = { host, _ -> reloadTheme(host) }),
            switchRow(PrefName.UseSourceTheme, R.string.use_unique_theme_for_each_item,
                R.string.use_unique_theme_for_each_item_desc, R.drawable.ic_palette, visible = sdkS),
        )),
        Section(R.string.general, listOf(
            segmentedRow(PrefName.DefaultStartUpTab, R.string.startUpTab, R.drawable.ic_round_home_24,
                listOf(textSegment(R.string.anime), textSegment(R.string.home), textSegment(R.string.manga)),
                onChange = { host, _ -> initActivity(host.activity) }),
            actionRow(PrefName.NavTabs.name, R.string.nav_tabs, icon = R.drawable.ic_round_view_list_24,
                keys = listOf(PrefName.NavTabs),
                current = { c -> NavTab.shown().joinToString(", ") { c.getString(it.label) } },
                onClick = { host, _ -> editNavTabs(host) }),
            choiceRow(PrefName.HomeTopButton, R.string.home_top_button, R.drawable.ic_round_home_24,
                labels = { c -> NavTab.TOP_BUTTONS.map { c.getString(it.label) } },
                note = { c -> c.getString(R.string.home_top_button_note) }),
            switchRow(PrefName.ContinueMedia, R.string.always_continue_content, R.string.always_continue_content_desc,
                R.drawable.ic_round_play_arrow_24),
            switchRow(PrefName.RecentlyListOnly, R.string.recentlyListOnly, R.string.recentlyListOnly_desc,
                R.drawable.ic_round_new_releases_24),
        )),
        Section(R.string.tab_display, listOf(
            switchRow(PrefName.HideSpoilerTags, R.string.hide_spoiler_tags, icon = R.drawable.format_spoiler_24),
            switchRow(PrefName.HideEpisodeSpoilers, R.string.hide_episode_spoilers, icon = R.drawable.format_spoiler_24),
            switchRow(PrefName.ImmersiveMode, R.string.immersive_mode, R.string.immersive_mode_info,
                R.drawable.ic_round_fullscreen_24, onChange = { host, _ -> reloadTheme(host) }),
            actionRow(PrefName.HomeLayout.name, R.string.home_layout_show, icon = R.drawable.ic_round_playlist_add_24,
                keys = listOf(PrefName.HomeLayout, PrefName.HomeLayoutOrder),
                onClick = { host, _ -> editHomeLayout(host) }),
            switchRow(PrefName.ContinueWatchingPlayButton, R.string.continue_watching_play_button,
                R.string.continue_watching_play_button_desc, R.drawable.ic_round_play_arrow_24),
            switchRow(PrefName.SmallView, R.string.small_view, icon = R.drawable.ic_round_art_track_24, onChange = redraw),
            // Where covers show the episode count: progress pill on the cover, the line below it,
            // or only what's out and unseen. One place at a time.
            choiceRow(PrefName.CoverEpisodeCount, R.string.cover_episode_count, R.drawable.ic_round_art_track_24,
                labels = { c -> COVER_COUNT_LABELS.map { c.getString(it) } },
                details = { c -> COVER_COUNT_DETAILS.map { c.getString(it) } },
                onChange = redraw),
            switchRow(PrefName.CarouselClearLogo, R.string.carousel_clearlogo, icon = R.drawable.ic_round_auto_awesome_24,
                onChange = redraw),
        )),
        Section(R.string.animations, listOf(
            switchRow(PrefName.BannerAnimations, R.string.banner_animations,
                icon = R.drawable.ic_round_photo_size_select_actual_24, onChange = redraw),
            switchRow(PrefName.LayoutAnimations, R.string.layout_animations, icon = R.drawable.ic_round_animation_24,
                onChange = redraw),
            switchRow(PrefName.TrendingScroller, R.string.trending_scroller, icon = R.drawable.trail_length_short,
                advanced = true),
            Row(
                id = PrefName.AnimationSpeed.name, title = R.string.animation_speed,
                icon = R.drawable.ic_round_slow_motion_video_24, keys = listOf(PrefName.AnimationSpeed),
                kind = Kind.Slider(
                    from = 0f, to = 2f, step = 0.25f,
                    get = { PREF_TO_SPEED[PrefManager.getVal<Float>(PrefName.AnimationSpeed)] ?: 1f },
                    set = { host, v ->
                        PrefManager.setVal(PrefName.AnimationSpeed, SPEED_TO_PREF[v] ?: 1f)
                        ThemeSwitch.applyBelow(host.activity)
                    },
                    format = { c, v ->
                        if (v == 0f) c.getString(R.string.disabled)
                        else c.getString(R.string.speed_multiplier, v.toString().removeSuffix(".0"))
                    },
                ),
            ),
        )),
        Section(R.string.blur, listOf(
            switchRow(PrefName.BlurBanners, R.string.blur_banners, icon = R.drawable.blur_on, onChange = redraw),
            sliderRow(PrefName.BlurRadius, R.string.radius, icon = R.drawable.adjust, from = 1f, to = 10f, step = 1f,
                format = { _, v -> v.toInt().toString() }, advanced = true,
                onChange = redraw),
            sliderRow(PrefName.BlurSampling, R.string.sampling, icon = R.drawable.stacks, from = 1f, to = 10f, step = 1f,
                format = { _, v -> v.toInt().toString() }, advanced = true,
                onChange = redraw),
        )),
    )

    private fun pickColor(host: SettingsHost) {
        val activity = host.activity
        ThemeSwatchPicker.preserveScroll(activity)
        val originalColor: Int = PrefManager.getVal(PrefName.CustomThemeInt)
        ColorPickerSheet.show(
            context = activity,
            title = activity.getString(R.string.custom_theme).trimEnd(':'),
            initialColor = originalColor,
            allowAlpha = false,
            liveThemePreview = true,
            onCancel = { ThemeSwatchPicker.clearSavedScroll() },
        ) { color ->
            ThemeSwatchPicker.preserveScroll(activity)
            PrefManager.setVal(PrefName.CustomThemeInt, color)
            PrefManager.setVal(PrefName.UseCustomTheme, true)
            PrefManager.setVal(PrefName.UseMaterialYou, false)
            Logger.log("Custom Theme: $color")
            ThemeSwitch.apply(activity)
        }
    }

    /** Home sections: show/hide each, drag to reorder; the first one stays first. */
    /** Pick the tabs with the bar itself above them; it is the real one, so tabs can be moved in it too. */
    private fun editNavTabs(host: SettingsHost) = with(host.activity) {
        val b = SheetNavTabsBinding.inflate(layoutInflater)
        val bar = b.navTabsPreview
        val note = getString(R.string.nav_tabs_note, NavTab.MAX - 1)
        // a new tab goes where the last one was taken out, so Home stays where it is
        var freed = NavTab.MAX
        val tiles = NavTab.OPTIONAL.associateWith { tab ->
            val tile = ItemIconTileBinding.inflate(layoutInflater, b.navTabsTiles, false)
            b.navTabsTiles.addView(tile.root, GridLayout.LayoutParams().apply {
                width = 0
                height = 72f.px
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(4f.px, 4f.px, 4f.px, 4f.px)
            })
            IconTile(tile, tab.icon, tab.shortLabel, tab.label)
        }
        fun show(animate: Boolean) {
            val shown = NavTab.shown()
            tiles.forEach { (tab, tile) -> if (!animate || tile.checked != (tab in shown)) tile.show(tab in shown, animate) }
            bar.applyTabs()
        }
        tiles.forEach { (tab, tile) ->
            tile.card.setOnClickListener {
                val shown = NavTab.shown()
                val next = NavTab.toggled(shown, tab, freed)
                if (next == shown) {
                    bar.refuse()
                    tile.card.announceForAccessibility(note)
                    return@setOnClickListener
                }
                freed = if (tab in shown) shown.indexOf(tab) else NavTab.MAX
                NavTab.save(next)
                show(animate = true)
            }
        }
        show(animate = false)
        bar.refreshAccount()
        ChoiceSheet.custom(
            this, getString(R.string.nav_tabs), note, b.root,
            onReset = {
                NavTab.save(NavTab.DEFAULT)
                show(animate = true)
            },
            onClose = { host.refresh() },
        )
    }

    private fun editHomeLayout(host: SettingsHost) = with(host.activity) {
        val views = resources.getStringArray(R.array.home_layouts)
        val fixedIndex = HomeLayoutDefaults.FIXED_INDEX
        val currentVisibility = HomeLayoutDefaults.normalizeVisibility(
            PrefManager.getVal(PrefName.HomeLayout)
        ).toMutableList()
        val currentOrder = HomeLayoutDefaults.normalizeOrder(
            PrefManager.getVal(PrefName.HomeLayoutOrder)
        )

        if (currentVisibility.size < views.size) {
            repeat(views.size - currentVisibility.size) { currentVisibility.add(true) }
        } else if (currentVisibility.size > views.size) {
            currentVisibility.subList(views.size, currentVisibility.size).clear()
        }

        val displayList = mutableListOf(fixedIndex)
        displayList.addAll(currentOrder.filter { it != fixedIndex && it in views.indices })

        val recyclerView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@with)
            setPadding(0, 32, 0, 0)
            clipToPadding = false
        }
        val adapter = HomeLayoutAdapter(displayList, views, currentVisibility)
        recyclerView.adapter = adapter

        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                if (fromPos == 0 || toPos == 0) return false
                val item = displayList.removeAt(fromPos)
                displayList.add(toPos, item)
                adapter.notifyItemMoved(fromPos, toPos)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.elevation = 0f
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) viewHolder?.itemView?.elevation = 8f
            }
        }).attachToRecyclerView(recyclerView)

        customAlertDialog().apply {
            setTitle(getString(R.string.home_layout_show))
            setCustomView(recyclerView)
            setPosButton(R.string.ok) {
                // a row turned on has not been loaded yet
                if (currentVisibility != PrefManager.getVal<List<Boolean>>(PrefName.HomeLayout)) {
                    ani.dantotsu.Refresh.activity[1]?.value = true
                }
                PrefManager.setVal(PrefName.HomeLayout, currentVisibility)
                PrefManager.setVal(PrefName.HomeLayoutOrder, displayList.drop(1))
                ThemeSwitch.applyBelow(this@with)
            }
            setNegButton(R.string.cancel, null)
            show()
        }
    }

    private class HomeLayoutAdapter(
        private val displayList: MutableList<Int>,
        private val views: Array<String>,
        private val currentVisibility: MutableList<Boolean>
    ) : RecyclerView.Adapter<HomeLayoutAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val dragHandle: ImageView = view.findViewById(R.id.itemHomeLayoutDragHandle)
            val title: TextView = view.findViewById(R.id.itemHomeLayoutTitle)
            val switch: MaterialSwitch = view.findViewById(R.id.itemHomeLayoutSwitch)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_home_layout, parent, false)
        )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val originalIndex = displayList[position]
            holder.title.text = views[originalIndex]
            holder.switch.setOnCheckedChangeListener(null)
            holder.switch.isChecked = currentVisibility[originalIndex]
            holder.switch.setOnCheckedChangeListener { _, isChecked -> currentVisibility[originalIndex] = isChecked }
            holder.dragHandle.visibility = if (position == 0) View.INVISIBLE else View.VISIBLE
        }

        override fun getItemCount(): Int = displayList.size
    }
}
