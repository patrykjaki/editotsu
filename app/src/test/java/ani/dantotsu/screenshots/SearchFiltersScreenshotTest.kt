package ani.dantotsu.screenshots

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AnilistSearch
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.media.GenreTagSheet
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.media.SearchFilterPolicy
import ani.dantotsu.media.SearchFiltersSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** Search screen header, compact Filters chip + active input chips, Filters grid sheet and Genres & tags sheet. */
class SearchFiltersScreenshotTest : ScreenshotTest() {

    @Before
    fun seedGenresAndTags() {
        Anilist.genres = arrayListOf("Action", "Adventure", "Comedy", "Drama", "Fantasy", "Romance", "Sci-Fi")
        Anilist.tags = mapOf(
            false to listOf("Female Protagonist", "Male Protagonist", "Time Travel", "Isekai", "Swordplay", "Cyberpunk"),
            true to listOf("Female Protagonist", "Male Protagonist", "Time Travel", "Isekai", "Swordplay", "Cyberpunk"),
        )
        Anilist.tagCategories = mapOf(
            "Female Protagonist" to "Cast-Main Cast",
            "Male Protagonist" to "Cast-Main Cast",
            "Time Travel" to "Theme-Sci-Fi",
            "Cyberpunk" to "Theme-Sci-Fi",
            "Isekai" to "Theme-Fantasy",
            "Swordplay" to "Theme-Action",
        )
    }

    @After
    fun restoreThemePrefs() {
        SearchFilterPolicy.resetSessionMemory()
        PrefManager.setVal(PrefName.Theme, "OCEAN")
        PrefManager.setVal(PrefName.UseOLED, false)
        PrefManager.setVal(PrefName.UseCustomTheme, false)
    }

    /** The chips in the filter row, without the divider after the type chip. */
    private fun chips(row: LinearLayout): List<Chip> = (0 until row.childCount).mapNotNull { row.getChildAt(it) as? Chip }

    @Test
    fun `chip row shows type and Filters only when unset, then removable input chips for set filters`() {
        val activity = Robolectric.buildActivity(SearchActivity::class.java).setup().get()
        idle()

        val chipRow = activity.findViewById<LinearLayout>(R.id.searchChips)
        val initialChips = chips(chipRow)
        assertEquals("only Type, Filters and Sort when nothing is set", 3, initialChips.size)
        assertTrue(initialChips[0].text.toString().startsWith("Anime"))
        assertEquals("Filters", initialChips[1].text.toString())
        assertFalse(initialChips[1].isChecked)

        val dialog = GenreTagSheet.show(activity, activity.aniMangaResult) { activity.updateChips() }!!
        idle()
        val list = dialog.findViewById<RecyclerView>(R.id.genreTagList)!!
        settle(list)
        val strip = dialog.findViewById<View>(R.id.genreTagSelectedScroll)!!
        val picked = dialog.findViewById<LinearLayout>(R.id.genreTagSelectedRow)!!
        fun section(i: Int) = list.findViewHolderForAdapterPosition(i)!!.itemView
        fun sectionChips(i: Int) = section(i).findViewById<ChipGroup>(R.id.genreTagChipGroup)!!
            .let { g -> (0 until g.childCount).map { g.getChildAt(it) as Chip } }
        assertEquals(View.GONE, strip.visibility)

        // include: filled
        val action = sectionChips(0).first { it.text.toString() == "Action" }
        action.performClick()
        idle()
        assertEquals(listOf("Action"), activity.aniMangaResult.genres)
        assertTrue(action.isChecked)
        assertEquals(View.VISIBLE, strip.visibility)
        assertTrue(chips(picked).single().text.startsWith("Action"))
        assertEquals("Filters 1", chips(chipRow)[1].text.toString())
        assertTrue(chips(chipRow)[3].text.startsWith("Action"))

        // exclude mode: the same chip switches over, struck through, and a second tap clears it
        dialog.findViewById<View>(R.id.genreTagExclude)!!.performClick()
        action.performClick()
        idle()
        assertEquals(emptyList<String>(), activity.aniMangaResult.genres)
        assertEquals(listOf("Action"), activity.aniMangaResult.excludedGenres)
        assertTrue(action.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG != 0)
        assertTrue(chips(chipRow)[3].text.startsWith("\u2212Action"))
        action.performClick()
        idle()
        assertEquals(emptyList<String>(), activity.aniMangaResult.excludedGenres)
        assertFalse(action.isChecked)
        assertEquals(View.GONE, strip.visibility)
        assertEquals(3, chips(chipRow).size)

        // tag categories are open; a picked tag counts on its header and leaves from the strip
        dialog.findViewById<View>(R.id.genreTagInclude)!!.performClick()
        val fantasy = (1 until list.adapter!!.itemCount).first {
            section(it).findViewById<TextView>(R.id.genreTagSectionTitle)!!.text == "Theme / Fantasy"
        }
        val isekai = sectionChips(fantasy).single()
        isekai.performClick()
        idle()
        val count = section(fantasy).findViewById<TextView>(R.id.genreTagSectionCount)!!
        assertEquals("1", count.text.toString())
        chips(picked).single().performClick()
        idle()
        settle(list)
        assertEquals(emptyList<String>(), activity.aniMangaResult.tags)
        assertFalse(isekai.isChecked)
        assertEquals(View.GONE, strip.visibility)
        assertEquals(View.GONE, count.visibility)

        // search: one group of matches
        dialog.findViewById<EditText>(R.id.genreTagSearchText)!!.setText("isekai")
        idle()
        settle(list)
        assertEquals(1, list.adapter!!.itemCount)
        assertEquals(listOf("Isekai"), sectionChips(0).map { it.text.toString() })
        dialog.dismiss()
    }

    @Test
    fun `filters sheet shows picker dropdowns, inline choice rows, long-press clear, reset and commits on dismiss`() {
        val activity = Robolectric.buildActivity(SearchActivity::class.java).setup().get()
        activity.aniMangaResult.genres = mutableListOf("Action")
        activity.aniMangaResult.format = "TV"
        activity.aniMangaResult.seasonYear = 2024
        activity.updateChips()
        idle()

        val chipRow = activity.findViewById<LinearLayout>(R.id.searchChips)
        assertEquals("Filters 3", chips(chipRow)[1].text.toString())
        assertEquals(listOf("Remove Action", "Remove TV", "Remove 2024"), chips(chipRow).drop(3).map { it.contentDescription })

        var commitCount = 0
        val sheet = SearchFiltersSheet.show(activity, SearchType.ANIME, activity.aniMangaResult) {
            commitCount++
            activity.updateChips()
        }!!
        idle()

        val countBadge = sheet.findViewById<TextView>(R.id.searchFiltersCount)!!
        assertEquals(View.VISIBLE, countBadge.visibility)
        assertEquals("3", countBadge.text.toString())

        fun groupChips(group: ChipGroup) = (0 until group.childCount).map { group.getChildAt(it) as Chip }
        val pickers = sheet.findViewById<ChipGroup>(R.id.searchFiltersPickers)!!
        assertEquals(
            listOf("Genres & tags: Action", "Format: TV", "Year: 2024", "Source"),
            groupChips(pickers).map { it.contentDescription.toString() },
        )
        assertEquals(listOf(true, true, true, false), groupChips(pickers).map { it.isChecked })
        assertTrue(groupChips(pickers).none { it.isCheckedIconVisible })

        // Inline choice rows render directly (Status, Season, Country; no "More" fold) with no checkmarks.
        val inlineContainer = sheet.findViewById<LinearLayout>(R.id.searchFiltersInlineContainer)!!
        val inlineTitles = (0 until inlineContainer.childCount).map {
            inlineContainer.getChildAt(it).findViewById<TextView>(R.id.filterInlineTitle)!!.text.toString()
        }
        assertEquals(listOf("Status", "Season", "Country"), inlineTitles)

        val statusGroup = inlineContainer.getChildAt(0).findViewById<ChipGroup>(R.id.filterInlineChips)!!
        val statusChips = groupChips(statusGroup)
        assertTrue(statusChips.none { it.isCheckedIconVisible })
        statusChips.first { it.text.toString() == "Finished" }.performClick()
        idle()
        assertEquals("FINISHED", activity.aniMangaResult.status)
        assertEquals("4", countBadge.text.toString())
        assertTrue(statusChips.first { it.text.toString() == "Finished" }.isChecked)
        assertFalse(statusChips.first { it.text.toString() == "Finished" }.isCheckedIconVisible)

        // Tapping the active inline choice chip clears it back to unset.
        statusChips.first { it.text.toString() == "Finished" }.performClick()
        idle()
        assertEquals(null, activity.aniMangaResult.status)
        assertEquals("3", countBadge.text.toString())

        // Long-pressing an active dropdown chip clears just that filter.
        groupChips(pickers).first { it.contentDescription.toString() == "Format: TV" }.performLongClick()
        idle()
        assertEquals(null, activity.aniMangaResult.format)
        assertEquals("2", countBadge.text.toString())
        assertEquals("Format", groupChips(pickers)[1].contentDescription.toString())
        assertFalse(groupChips(pickers)[1].isChecked)

        // Reset clears all filters inside the sheet and hides the reset icon and count pill.
        val reset = sheet.findViewById<View>(R.id.searchFiltersReset)!!
        assertEquals(View.VISIBLE, reset.visibility)
        reset.performClick()
        idle()
        assertEquals(View.GONE, reset.visibility)
        assertEquals(View.GONE, countBadge.visibility)
        assertTrue(groupChips(pickers).none { it.isChecked })

        // Primary CTA ("Show results", no check icon) commits once and dismisses.
        assertEquals(0, commitCount)
        val apply = sheet.findViewById<com.google.android.material.button.MaterialButton>(R.id.searchFiltersApply)!!
        assertEquals(null, apply.icon)
        apply.performClick()
        idle()
        assertEquals(1, commitCount)
        assertEquals(3, chips(chipRow).size)
        assertEquals("Filters", chips(chipRow)[1].text.toString())
    }

    @Test
    fun `filters sheet hides non-applicable facets on manga and rescue, and swipe dismiss preserves choices`() {
        val mangaIntent = Intent().putExtra("type", "MANGA")
        val activity = Robolectric.buildActivity(SearchActivity::class.java, mangaIntent).setup().get()
        idle()

        var commits = 0
        val mangaSheet = SearchFiltersSheet.show(activity, SearchType.MANGA, activity.aniMangaResult, rescue = false) {
            commits++
            activity.updateChips()
        }!!
        idle()

        val mangaInline = mangaSheet.findViewById<LinearLayout>(R.id.searchFiltersInlineContainer)!!
        val mangaInlineTitles = (0 until mangaInline.childCount).map {
            mangaInline.getChildAt(it).findViewById<TextView>(R.id.filterInlineTitle)!!.text.toString()
        }
        assertEquals(listOf("Status", "Country"), mangaInlineTitles)

        // Pick a year via the compact 4-column Year grid picker (no duplicate years) and swipe-dismiss the sheet.
        val yearPicker = SearchFiltersSheet.openYear(activity, anime = false, activity.aniMangaResult) {}!!
        idle()
        val yearGrid = yearPicker.findViewById<RecyclerView>(R.id.yearPickerGrid)!!
        settle(yearGrid)
        yearGrid.findViewHolderForAdapterPosition(0)!!.itemView.performClick()
        idle()
        assertNotNull(activity.aniMangaResult.startYear)

        // Dismissing the main sheet without tapping "Show results" still preserves and commits choices.
        mangaSheet.dismiss()
        idle()
        assertEquals(1, commits)
        assertNotNull(activity.aniMangaResult.startYear)

        // Rescue mode hides Source from pickers and shows only Status inline (hiding Season, Country, List).
        val rescueSheet = SearchFiltersSheet.show(activity, SearchType.ANIME, activity.aniMangaResult, rescue = true) {}!!
        idle()
        val rescuePickers = rescueSheet.findViewById<ChipGroup>(R.id.searchFiltersPickers)!!
        val rescuePickerLabels = (0 until rescuePickers.childCount).map {
            (rescuePickers.getChildAt(it) as Chip).contentDescription.toString()
        }
        assertEquals(listOf("Genres", "Format", "Year"), rescuePickerLabels)
        val rescueInline = rescueSheet.findViewById<LinearLayout>(R.id.searchFiltersInlineContainer)!!
        assertEquals(1, rescueInline.childCount)
        assertEquals(
            "Status",
            rescueInline.getChildAt(0).findViewById<TextView>(R.id.filterInlineTitle)!!.text.toString(),
        )
        rescueSheet.dismiss()
    }

    @Test
    fun `All shows every type and no Filters, one type folds the others away`() {
        val intent = Intent().putExtra("type", "ALL")
        val activity = Robolectric.buildActivity(SearchActivity::class.java, intent).setup().get()
        idle()

        val chipRow = activity.findViewById<LinearLayout>(R.id.searchChips)
        val rowChips = chips(chipRow)
        assertEquals(
            listOf("All", "Anime", "Manga", "Characters", "Staff", "Studios", "Users"),
            rowChips.map { it.text.toString() },
        )
        assertEquals(listOf("All"), rowChips.filter { it.isChecked }.map { it.text.toString() })

        // the same screen narrows to a type and comes back
        activity.switchToType(AnilistSearch.SearchType.CHARACTER, autoSearch = false)
        idle()
        assertEquals(1, chips(chipRow).size)
        assertTrue(chips(chipRow)[0].text.toString().startsWith("Characters"))
        activity.switchToType(AnilistSearch.SearchType.MANGA, autoSearch = false)
        idle()
        assertEquals(3, chips(chipRow).size)
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertEquals(7, chips(chipRow).size)
    }

    private fun renderSheetInTheme(
        theme: String,
        oled: Boolean,
        shotName: String,
        scrollToTags: Boolean = false,
    ) {
        PrefManager.setVal(PrefName.Theme, theme)
        PrefManager.setVal(PrefName.UseOLED, oled)
        PrefManager.setVal(PrefName.UseCustomTheme, false)

        val activity = Robolectric.buildActivity(SearchActivity::class.java).setup().get()
        activity.aniMangaResult.genres = mutableListOf("Action")
        activity.aniMangaResult.format = "TV"
        activity.aniMangaResult.seasonYear = 2024
        activity.aniMangaResult.excludedTags = mutableListOf("Isekai")
        activity.updateChips()
        idle()

        shot("search/${shotName}_header")

        val filtersDialog = SearchFiltersSheet.show(activity, SearchType.ANIME, activity.aniMangaResult) {
            activity.updateChips()
        }!!
        idle()
        shot("search/${shotName}_filters_sheet")
        filtersDialog.dismiss()

        val dialog = GenreTagSheet.show(activity, activity.aniMangaResult) { activity.updateChips() }!!
        idle()
        if (scrollToTags) {
            val list = dialog.findViewById<RecyclerView>(R.id.genreTagList)!!
            settle(list)
            list.scrollToPosition(list.adapter!!.itemCount - 1)
            idle()
            settle(list)
        }
        shot("search/${shotName}_sheet")
        dialog.dismiss()
    }

    @Test
    @Config(qualifiers = "+night")
    fun theme_ocean_dark() = renderSheetInTheme("OCEAN", oled = false, shotName = "ocean_dark")

    @Test
    @Config(qualifiers = "+night")
    fun theme_monochrome_dark() = renderSheetInTheme("MONOCHROME (BETA)", oled = false, shotName = "monochrome_dark")

    @Test
    fun theme_pink_light() = renderSheetInTheme("PINK", oled = false, shotName = "pink_light")

    @Test
    @Config(qualifiers = "+night")
    fun theme_oled() = renderSheetInTheme("OCEAN", oled = true, shotName = "oled")

    @Test
    @Config(qualifiers = "+night")
    fun theme_red_tags() = renderSheetInTheme("RED", oled = false, shotName = "red_tags", scrollToTags = true)
}
