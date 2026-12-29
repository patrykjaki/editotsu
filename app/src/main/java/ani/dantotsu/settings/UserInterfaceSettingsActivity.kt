package ani.dantotsu.settings

import android.view.View
import android.view.ViewGroup
import ani.dantotsu.media.CoverHold
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.foryou.ForYou
import ani.dantotsu.foryou.NotInterestedSheet
import ani.dantotsu.home.HomeBanner
import ani.dantotsu.looks.LooksSheet
import ani.dantotsu.media.CoverShape
import ani.dantotsu.media.CoverSize
import ani.dantotsu.media.InfoSection
import ani.dantotsu.others.IconTile
import ani.dantotsu.databinding.SheetNavTabsBinding
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.others.NavTab
import android.os.Build
import android.os.Bundle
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
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.themes.ThemeSwitch
import ani.dantotsu.util.Logger

/** Same order as [ani.dantotsu.media.CoverCountMode]. */
private val COVER_COUNT_LABELS = listOf(
    R.string.cover_episode_count_cover, R.string.cover_episode_count_below, R.string.cover_episode_count_new,
    R.string.cover_episode_count_off,
)
private val COVER_COUNT_DETAILS = listOf(
    R.string.cover_episode_count_cover_detail, R.string.cover_episode_count_below_detail,
    R.string.cover_episode_count_new_detail,
)

/** Same order as [ani.dantotsu.media.MediaTabs.opening]. */
private val TITLE_OPENS_ON = listOf(R.string.title_opens_on_last, R.string.info, R.string.title_opens_on_main)

/** Settings > Appearance ([AppearanceScreen]). Theme changes apply in place ([ThemeSwitch]). */
class UserInterfaceSettingsActivity : SettingsScreenActivity() {
    override val screen get() = AppearanceScreen

    private var onBannerPicked = {}
    private val bannerPicker = HomeBanner.Picker(
        this, scope = { lifecycleScope }, context = { this }, onChange = { onBannerPicked() },
    )

    internal fun pickBanner(onPicked: () -> Unit) {
        onBannerPicked = onPicked
        bannerPicker.show()
    }

    override fun onResume() {
        super.onResume()
        LooksSheet.offerUndo(this)
    }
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
        switchRow(PrefName.UseOLED, R.string.oled_theme_variant, R.string.oled_theme_variant_desc,
            R.drawable.ic_round_brightness_4_24,
            enabled = ::isDarkModeActive,
            onChange = { host, _ -> reloadTheme(host) }),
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
            icon = R.drawable.ic_palette,
            visible = { sdkS() && PrefManager.getVal<Boolean>(PrefName.UseCustomTheme) },
            keys = listOf(PrefName.CustomThemeInt),
            trailing = { _, slot -> ThemeSwatchPicker.bindColorDot(slot, PrefManager.getVal(PrefName.CustomThemeInt)) },
            kind = Kind.Action(onClick = { host, _ -> pickColor(host) }),
        ),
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
        Section(0, listOf(
            actionRow("looks", R.string.looks, R.string.looks_desc, R.drawable.ic_round_auto_awesome_24,
                keys = listOf(PrefName.Looks, PrefName.LookBefore),
                onClick = { host, _ -> LooksSheet(host.activity).show() }),
        )),
        Section(R.string.theme, themeCoreRows() + listOf(
            switchRow(PrefName.UseSystemFont, R.string.use_system_font, icon = R.drawable.ic_round_font_size_24,
                onChange = { host, _ -> reloadTheme(host) }),
            switchRow(PrefName.UseSourceTheme, R.string.use_unique_theme_for_each_item,
                R.string.use_unique_theme_for_each_item_desc, R.drawable.ic_palette, visible = sdkS),
        )),
        Section(R.string.settings_section_navigation, listOf(
            startTabRow(),
            actionRow(PrefName.NavTabs.name, R.string.nav_tabs, icon = R.drawable.ic_round_view_list_24,
                keys = listOf(PrefName.NavTabs),
                current = { c -> NavTab.shown().joinToString(", ") { c.getString(it.label) } },
                onClick = { host, _ -> editNavTabs(host) }),
            homeTopButtonRow(),
            switchRow(PrefName.ImmersiveMode, R.string.immersive_mode, R.string.immersive_mode_info,
                R.drawable.ic_round_fullscreen_24, onChange = { host, _ -> reloadTheme(host) }),
        )),
        Section(R.string.home, listOf(
            actionRow(PrefName.HomeBanner.name, R.string.home_banner, icon = R.drawable.ic_round_photo_size_select_actual_24,
                keys = listOf(PrefName.HomeBanner),
                current = { c -> c.getString(HomeBanner.chosen().label) },
                onClick = { host, _ -> (host.activity as? UserInterfaceSettingsActivity)?.pickBanner(host::refresh) }),
            actionRow(PrefName.HomeLayout.name, R.string.home_layout_show, icon = R.drawable.ic_round_playlist_add_24,
                keys = listOf(PrefName.HomeLayout, PrefName.HomeLayoutOrder, PrefName.HomeOwnRows),
                onClick = { host, _ -> HomeLayoutEditor.show(host.activity) { ThemeSwitch.applyBelow(host.activity) } }),
            actionRow("not_interested", R.string.not_interested, icon = R.drawable.ic_round_visibility_off_24,
                visible = { ForYou.notInterested().titles.isNotEmpty() },
                keywords = listOf(R.string.recommended),
                current = { c ->
                    ForYou.notInterested().titles.size.let { c.resources.getQuantityString(R.plurals.downloads_summary_titles, it, it) }
                },
                onClick = { host, _ -> NotInterestedSheet.manage(host.activity, host::refresh) }),
            switchRow(PrefName.ContinueWatchingPlayButton, R.string.continue_watching_play_button,
                R.string.continue_watching_play_button_desc, R.drawable.ic_round_play_arrow_24),
            switchRow(PrefName.SmallView, R.string.small_view, icon = R.drawable.ic_round_art_track_24, onChange = redraw),
            switchRow(PrefName.CarouselClearLogo, R.string.carousel_clearlogo, icon = R.drawable.ic_round_auto_awesome_24,
                onChange = redraw),
            switchRow(PrefName.RecentlyListOnly, R.string.recentlyListOnly,
                icon = R.drawable.ic_round_new_releases_24),
        )),
        Section(R.string.settings_section_covers, listOf(
            actionRow(PrefName.CoverShape.name, R.string.cover_shape, icon = R.drawable.ic_tri_box_blank,
                keys = listOf(PrefName.CoverShape),
                current = { c -> c.getString(CoverShape.chosen().label) },
                onClick = { host, _ -> CoverShape.pick(host.activity) {
                    host.refresh()
                    ThemeSwitch.applyBelow(host.activity)
                } }),
            choiceRow(PrefName.CoverSize, R.string.cover_size, R.drawable.ic_round_grid_view_24,
                labels = { c -> CoverSize.entries.map { c.getString(it.label) } }),
            switchRow(PrefName.CoverTitles, R.string.cover_titles, icon = R.drawable.format_title_24, onChange = redraw),
            switchRow(PrefName.CoverScore, R.string.cover_score, icon = R.drawable.ic_round_star_24, onChange = redraw),
            // Where covers show the episode count: progress pill on the cover, the line below it,
            // or only what's out and unseen. One place at a time.
            choiceRow(PrefName.CoverEpisodeCount, R.string.cover_episode_count, R.drawable.ic_round_art_track_24,
                labels = { c -> COVER_COUNT_LABELS.map { c.getString(it) } },
                details = { c -> COVER_COUNT_DETAILS.map { c.getString(it) } + "" },
                onChange = redraw),
            choiceRow(PrefName.CoverHold, R.string.cover_hold, R.drawable.ic_round_touch_app_24,
                labels = { c -> CoverHold.entries.map { c.getString(it.label) } }),
        )),
        Section(R.string.settings_section_title_pages, listOf(
            choiceRow(PrefName.TitleOpensOn, R.string.title_opens_on, R.drawable.ic_round_touch_app_24,
                labels = { c -> TITLE_OPENS_ON.map { c.getString(it) } }),
            switchRow(PrefName.ContinueMedia, R.string.always_continue_content, R.string.always_continue_content_desc,
                R.drawable.ic_round_play_arrow_24),
            switchRow(PrefName.NewestFirst, R.string.newest_first, R.string.newest_first_desc, R.drawable.ic_round_swipe_down_alt_24),
            actionRow(PrefName.HiddenInfoSections.name, R.string.info_sections, icon = R.drawable.ic_round_info_24,
                keys = listOf(PrefName.HiddenInfoSections, PrefName.InfoSectionOrder),
                current = { c ->
                    InfoSection.hidden().takeIf { it.isNotEmpty() }
                        ?.let { hidden -> c.getString(R.string.info_sections_hidden, hidden.joinToString(", ") { c.getString(it.label) }) }
                },
                onClick = { host, _ -> InfoSection.edit(host.activity, host::refresh) }),
            switchRow(PrefName.HideSpoilerTags, R.string.hide_spoiler_tags, icon = R.drawable.format_spoiler_24),
            switchRow(PrefName.HideEpisodeSpoilers, R.string.hide_episode_spoilers, R.string.hide_episode_spoilers_desc, R.drawable.format_spoiler_24),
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

    /** The tabs in the navigation bar; one that was taken out can't be started on. */
    private fun startTabRow(): Row {
        // the whole bar; the tabs the app can't open on are locked
        val tabs = NavTab.shown()
        val startable = NavTab.startTabs()
        return Row(
            id = PrefName.DefaultStartUpTab.name, title = R.string.startUpTab, icon = R.drawable.ic_round_home_24,
            keys = listOf(PrefName.DefaultStartUpTab),
            kind = Kind.Segmented(
                options = tabs.map { Segment(it.icon, it.label, locked = it !in startable) }, // four words don't fit
                get = { tabs.indexOf(NavTab.ofPage(NavTab.startPage())) },
                set = { host, index ->
                    PrefManager.setVal(PrefName.DefaultStartUpTab, tabs[index].page)
                    initActivity(host.activity)
                },
            ),
        )
    }

    /** The button beside the avatar on Home; those in the navigation bar already, or without an account, are locked. */
    private fun homeTopButtonRow(): Row {
        val buttons = NavTab.TOP_BUTTONS
        val bar = NavTab.shown()
        return Row(
            id = PrefName.HomeTopButton.name, title = R.string.home_top_button, icon = R.drawable.ic_round_smart_button_24,
            keys = listOf(PrefName.HomeTopButton),
            kind = Kind.Segmented(
                options = buttons.map {
                    if (it == null) Segment(R.drawable.ic_round_settings_24, R.string.settings)
                    else Segment(it.icon, it.label, locked = it in bar || !it.works())
                },
                get = { buttons.indexOf(NavTab.topButton()) },
                set = { _, index -> PrefManager.setVal(PrefName.HomeTopButton, index) },
            ),
        )
    }

    /** Pick the tabs with the bar itself above them; it is the real one, so tabs are moved and dropped right in it. */
    private fun editNavTabs(host: SettingsHost) = with(host.activity) {
        val b = SheetNavTabsBinding.inflate(layoutInflater)
        val bar = b.navTabsPreview
        // the button at the top of Home is locked here, like the tabs of the bar are in its own row
        var top = NavTab.settleTop()
        val note = getString(R.string.nav_tabs_note, NavTab.MAX - 1)
        // a new tab goes where the last one was taken out, so Home stays where it is
        var freed = NavTab.MAX
        val tiles = NavTab.OPTIONAL.associateWith { tab ->
            IconTile.into(b.navTabsTiles, tab.icon, tab.label)
        }
        /** Why [tab] can't be put in now, or null when it can. */
        fun obstacle(tab: NavTab): String? = when {
            tab in NavTab.shown() -> null
            tab == top -> getString(R.string.nav_tabs_on_top, getString(tab.label))
            tab.works() -> null
            else -> tab.accountProblem()?.let(::getString)
        }
        fun show(animate: Boolean) {
            val shown = NavTab.shown()
            tiles.forEach { (tab, tile) ->
                if (!animate || tile.checked != (tab in shown)) tile.show(tab in shown, animate)
                tile.dimmed = !tab.works() || tab == top && tab !in shown
            }
            bar.applyTabs()
        }
        bar.onArranged = { show(animate = true) }
        tiles.forEach { (tab, tile) ->
            // held, a tile can be dropped where it should stand in the bar
            tile.card.setOnLongClickListener { card ->
                obstacle(tab)?.let { toast(it); return@setOnLongClickListener true }
                card.startDragAndDrop(null, View.DragShadowBuilder(card), tab, 0)
            }
            tile.card.setOnClickListener {
                obstacle(tab)?.let { toast(it); return@setOnClickListener }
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
                top = NavTab.settleTop()
                show(animate = true)
            },
            onClose = { host.refresh() },
        )
        // a tab pulled out of the bar stays whole
        (b.root.parent as? ViewGroup)?.clipChildren = false
    }
}
