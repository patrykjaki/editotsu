package ani.dantotsu.looks

import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.home.HomeBanner
import ani.dantotsu.media.CoverShape
import ani.dantotsu.media.CoverSize
import ani.dantotsu.media.InfoSection
import ani.dantotsu.others.NavTab
import ani.dantotsu.sections.SectionOrder
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager

private const val OPAQUE = 0xFF000000.toInt()

/** Reads the look the app has now from the settings and writes one to them. The only link between the two. */
object LookPrefs {
    val RULES = LookRules(
        themes = ThemeManager.Companion.Theme.entries.mapTo(HashSet()) { it.name },
        picks = mapOf(
            LookField.MODE to 0..2,
            LookField.TOP_BUTTON to NavTab.TOP_BUTTONS.indices,
            LookField.HOME_BANNER to HomeBanner.entries.indices,
            LookField.COVER_SHAPE to CoverShape.entries.indices,
            LookField.COVER_SIZE to CoverSize.entries.indices,
            LookField.COVER_COUNT to 0..3,
            LookField.BLUR_RADIUS to 1..10,
            LookField.BLUR_SAMPLING to 1..10,
        ),
        names = mapOf(
            LookField.NAV_BAR to { ids -> if (NavTab.entries.none { it.id in ids }) null else NavTab.read(ids).map { it.id } },
            LookField.HOME_ROWS to { ids -> known(ids) { it.toIntOrNull() in 0 until HomeLayoutDefaults.SECTION_COUNT }?.let(::fixedFirst) },
            LookField.HIDDEN_INFO to { ids -> known(ids) { id -> InfoSection.entries.any { it.id == id && it != InfoSection.DESCRIPTION } }?.sorted() },
            LookField.INFO_ORDER to { ids -> if (InfoSection.entries.none { it.id in ids }) null else InfoSection.orderOf(ids).map { it.id } },
        ),
        staysHere = mapOf(LookField.HOME_BANNER to LookValue.Pick(HomeBanner.PICTURE.ordinal)),
    )

    private fun known(ids: List<String>, isKnown: (String) -> Boolean): List<String>? =
        ids.filter(isKnown).distinct().takeIf { it.isNotEmpty() || ids.isEmpty() }

    private fun fixedFirst(rows: List<String>) = rows.sortedBy { it != HomeLayoutDefaults.FIXED_INDEX.toString() }

    /** Fields that are one setting with the same meaning; the others are put together in [value] and [settings]. */
    private val SAME = mapOf(
        LookField.MODE to PrefName.DarkMode,
        LookField.BLACK to PrefName.UseOLED,
        LookField.COVER_COLOURS to PrefName.UseSourceTheme,
        LookField.SYSTEM_FONT to PrefName.UseSystemFont,
        LookField.TOP_BUTTON to PrefName.HomeTopButton,
        LookField.HIDE_STATUS_BAR to PrefName.ImmersiveMode,
        LookField.HOME_BANNER to PrefName.HomeBanner,
        LookField.PLAY_BUTTON to PrefName.ContinueWatchingPlayButton,
        LookField.SMALL_TRENDING to PrefName.SmallView,
        LookField.TITLE_LOGOS to PrefName.CarouselClearLogo,
        LookField.COVER_SHAPE to PrefName.CoverShape,
        LookField.COVER_SIZE to PrefName.CoverSize,
        LookField.COVER_TITLES to PrefName.CoverTitles,
        LookField.COVER_SCORE to PrefName.CoverScore,
        LookField.COVER_COUNT to PrefName.CoverEpisodeCount,
        LookField.MOVING_BANNERS to PrefName.BannerAnimations,
        LookField.BLUR to PrefName.BlurBanners,
        LookField.BLUR_RADIUS to PrefName.BlurRadius,
        LookField.BLUR_SAMPLING to PrefName.BlurSampling,
    )

    /** The look the app has now; [setting] gives the value of a setting. */
    fun current(setting: (PrefName) -> Any = { PrefManager.getVal(it) }): Map<LookField, LookValue> =
        LookField.entries.associateWith { value(it, setting) }

    private fun value(field: LookField, setting: (PrefName) -> Any): LookValue = when (field) {
        LookField.COLOURS -> LookValue.Word(
            when {
                setting(PrefName.UseCustomTheme) == true ->
                    "#" + (setting(PrefName.CustomThemeInt) as Int and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')
                setting(PrefName.UseMaterialYou) == true -> LookValue.MATERIAL_YOU
                else -> ThemeManager.Companion.Theme.fromString(setting(PrefName.Theme) as String).name
            }
        )
        LookField.NAV_BAR -> LookValue.Names(NavTab.read(strings(setting(PrefName.NavTabs))).map { it.id })
        LookField.HOME_ROWS -> {
            val visible = visibility(setting)
            val shown = HomeLayoutDefaults.shownAndHidden(order(setting), visible).first
            val fixed = listOf(HomeLayoutDefaults.FIXED_INDEX).filter { visible[it] }
            LookValue.Names((fixed + shown).map { it.toString() })
        }
        LookField.HIDDEN_INFO -> LookValue.Names(InfoSection.read(strings(setting(PrefName.HiddenInfoSections))).map { it.id }.sorted())
        LookField.INFO_ORDER -> LookValue.Names(InfoSection.readOrder(setting(PrefName.InfoSectionOrder) as String).map { it.id })
        else -> when (val value = setting(SAME.getValue(field))) {
            is Boolean -> LookValue.Flag(value)
            is Float -> LookValue.Pick(value.toInt())
            else -> LookValue.Pick(value as Int)
        }
    }

    /** The settings that give [value]; [setting] gives what they are now. */
    fun settings(field: LookField, value: LookValue, setting: (PrefName) -> Any): Map<PrefName, Any> = when (value) {
        is LookValue.Flag -> mapOf(SAME.getValue(field) to value.on)
        is LookValue.Pick -> SAME.getValue(field).let { key ->
            mapOf(key to if (key.data.type == Float::class) value.index.toFloat() else value.index)
        }
        is LookValue.Word -> buildMap {
            val own = LookValue.OWN_COLOUR.matches(value.text)
            val materialYou = value.text == LookValue.MATERIAL_YOU
            put(PrefName.UseCustomTheme, own)
            put(PrefName.UseMaterialYou, materialYou)
            if (own) put(PrefName.CustomThemeInt, value.text.drop(1).toInt(16) or OPAQUE)
            else if (!materialYou) put(PrefName.Theme, ThemeManager.Companion.Theme.valueOf(value.text).theme)
        }
        is LookValue.Names -> when (field) {
            LookField.NAV_BAR -> mapOf(PrefName.NavTabs to value.ids)
            LookField.HIDDEN_INFO -> mapOf(
                PrefName.HiddenInfoSections to InfoSection.toSave(InfoSection.entries.filter { it.id in value.ids })
            )
            LookField.INFO_ORDER -> mapOf(PrefName.InfoSectionOrder to SectionOrder.write(value.ids))
            else -> {
                val rows = value.ids.map { it.toInt() }
                val moved = rows - HomeLayoutDefaults.FIXED_INDEX
                mapOf(
                    PrefName.HomeLayout to List(HomeLayoutDefaults.SECTION_COUNT) { it in rows },
                    PrefName.HomeLayoutOrder to moved + (order(setting) - moved.toSet()),
                )
            }
        }
    }

    fun write(values: Map<LookField, LookValue>) = values.forEach { (field, value) ->
        settings(field, value) { PrefManager.getVal(it) }.forEach { (key, new) -> PrefManager.setVal(key, new) }
    }

    private fun strings(value: Any) = (value as List<*>).filterIsInstance<String>()

    private fun order(setting: (PrefName) -> Any) =
        HomeLayoutDefaults.normalizeOrder((setting(PrefName.HomeLayoutOrder) as List<*>).filterIsInstance<Int>())

    private fun visibility(setting: (PrefName) -> Any) =
        HomeLayoutDefaults.normalizeVisibility((setting(PrefName.HomeLayout) as List<*>).filterIsInstance<Boolean>())

    /** What comes with the app. All but the first only name a part, so they can be put on top of each other. */
    enum class ReadyMade(@param:StringRes val label: Int, val values: Map<LookField, LookValue>) {
        DEFAULT(R.string.look_default, current { it.data.default }),
        MIDNIGHT(R.string.look_midnight, mapOf(
            LookField.COLOURS to LookValue.Word("BLUE"), LookField.MODE to LookValue.Pick(2), LookField.BLACK to LookValue.Flag(true),
        )),
        GALLERY(R.string.look_gallery, mapOf(
            LookField.COVER_SHAPE to LookValue.Pick(CoverShape.ROUND.ordinal), LookField.COVER_SIZE to LookValue.Pick(CoverSize.LARGE.ordinal),
            LookField.COVER_TITLES to LookValue.Flag(false), LookField.COVER_SCORE to LookValue.Flag(false),
            LookField.COVER_COUNT to LookValue.Pick(3),
        )),
        COMPACT(R.string.compact, mapOf(
            LookField.COVER_SHAPE to LookValue.Pick(CoverShape.SQUARE.ordinal), LookField.COVER_SIZE to LookValue.Pick(CoverSize.SMALL.ordinal),
            LookField.SMALL_TRENDING to LookValue.Flag(true), LookField.HOME_BANNER to LookValue.Pick(HomeBanner.NONE.ordinal),
        ));

        fun look(name: (Int) -> String) = Look(name(label), values)
    }

    private fun load(key: PrefName) = LookJson.readAll(PrefManager.getVal(key), RULES)

    var saved: List<Look>
        get() = load(PrefName.Looks)
        set(looks) = PrefManager.setVal(PrefName.Looks, LookJson.writeAll(looks))

    /** What the last applied look replaced, under that look's name; null when there is nothing to undo. */
    var before: Look?
        get() = load(PrefName.LookBefore).firstOrNull()
        set(look) = PrefManager.setVal(PrefName.LookBefore, LookJson.writeAll(listOfNotNull(look)))
}
