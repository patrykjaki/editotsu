package ani.dantotsu.looks

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDialog
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.databinding.DialogEdittextBinding
import ani.dantotsu.databinding.ItemChoiceOptionBinding
import ani.dantotsu.databinding.ItemSheetRowBinding
import ani.dantotsu.databinding.ItemThemeSwatchBinding
import ani.dantotsu.databinding.SheetLookPreviewBinding
import ani.dantotsu.home.HomeBanner
import ani.dantotsu.media.CoverShape
import ani.dantotsu.media.CoverSize
import ani.dantotsu.media.InfoSection
import ani.dantotsu.others.NavTab
import ani.dantotsu.others.addTile
import ani.dantotsu.others.tileGrid
import ani.dantotsu.settings.ThemeSwatchPicker
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.ThemeSwitch
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.textfield.TextInputLayout

/** Settings > Appearance > Looks: the whole look as one tile, with a preview before it is applied. */
class LooksSheet(private val activity: Activity) {
    private val grid = tileGrid(activity, columns = 3)
    private var sheet: AppCompatDialog? = null

    fun show() {
        fill()
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(grid)
        }
        val rows = listOf(
            row(content, R.drawable.ic_add, R.string.look_save, ::saveCurrent),
            row(content, R.drawable.ic_round_content_paste_24, R.string.look_import, ::importCode),
        )
        rows.forEachIndexed { index, row ->
            content.addView(row)
            SettingsCards.applyToButton(row, first = index == 0, last = index == rows.lastIndex, topMarginDp = 16)
        }
        sheet = ChoiceSheet.custom(
            activity, activity.getString(R.string.looks), note = null,
            NestedScrollView(activity).apply { addView(content) }, onReset = null, onClose = {},
        )
    }

    private fun row(parent: LinearLayout, icon: Int, @StringRes label: Int, onClick: () -> Unit) =
        ItemSheetRowBinding.inflate(LayoutInflater.from(activity), parent, false).root.apply {
            setText(label)
            setIconResource(icon)
            setOnClickListener { onClick() }
        }

    private fun fill() {
        val current = LookPrefs.current()
        val saved = LookPrefs.saved
        grid.removeAllViews()
        fun tile(look: Look, isSaved: Boolean) {
            val swatch = ItemThemeSwatchBinding.inflate(LayoutInflater.from(activity), grid, false)
            draw(swatch, look.name, current + look.values, selected = look.changes(current).isEmpty())
            swatch.swatchCard.setOnClickListener { preview(look, if (isSaved) Origin.SAVED else Origin.READY_MADE) }
            grid.addTile(swatch.root)
        }
        LookPrefs.ReadyMade.entries.forEach { tile(usable(it.look(activity::getString)), isSaved = false) }
        saved.forEach { tile(usable(it), isSaved = true) }
        LookPrefs.before?.let { tile(it.copy(name = activity.getString(R.string.look_before)), isSaved = false) }
    }

    /** Colours taken from a picture or a colour of one's own need Android 12, like in the theme picker. */
    private fun usable(look: Look): Look {
        val colours = (look.values[LookField.COLOURS] as? LookValue.Word)?.text ?: return look
        val works = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || colours in LookPrefs.RULES.themes
        return if (works) look else look.copy(values = look.values - LookField.COLOURS)
    }

    private fun draw(swatch: ItemThemeSwatchBinding, name: String, values: Map<LookField, LookValue>, selected: Boolean) {
        val colours = (values[LookField.COLOURS] as LookValue.Word).text
        val own = LookValue.OWN_COLOUR.matches(colours)
        ThemeSwatchPicker.drawLook(
            swatch.root, name, selected,
            option = when {
                own -> ThemeSwatchPicker.Option.Custom
                colours == LookValue.MATERIAL_YOU -> ThemeSwatchPicker.Option.MaterialYou
                else -> ThemeSwatchPicker.Option.Preset(ThemeManager.Companion.Theme.valueOf(colours))
            },
            customColor = if (own) colours.drop(1).toInt(16) or 0xFF000000.toInt() else 0,
            darkMode = (values[LookField.MODE] as LookValue.Pick).index,
            black = values[LookField.BLACK] == LookValue.Flag(true),
            coverCornerDp = CoverShape.entries[(values[LookField.COVER_SHAPE] as LookValue.Pick).index].cornerDp,
        )
    }

    private enum class Origin { READY_MADE, SAVED, SHARED }

    private fun preview(look: Look, origin: Origin) {
        val current = LookPrefs.current()
        val changes = look.changes(current)
        val b = SheetLookPreviewBinding.inflate(LayoutInflater.from(activity))
        var dialog: AppCompatDialog? = null
        listOf(b.lookNow, b.lookThen).forEach {
            it.swatchCard.isClickable = false
            it.swatchCard.isFocusable = false
        }
        draw(b.lookNow, activity.getString(R.string.look_now), current, selected = false)
        draw(b.lookThen, look.name, current + look.values, selected = true)
        b.lookNow.root.isVisible = changes.isNotEmpty()
        b.lookArrow.isVisible = changes.isNotEmpty()
        b.lookInUse.isVisible = changes.isEmpty()
        changes.entries.forEachIndexed { index, (field, value) ->
            val row = ItemChoiceOptionBinding.inflate(LayoutInflater.from(activity), b.lookChanges, false)
            row.optionLabel.setText(label(field))
            row.optionDetail.text = describe(activity, field, value)
            row.optionDetail.isVisible = true
            row.root.isFocusable = true
            b.lookChanges.addView(row.root)
            SettingsCards.apply(row.root, first = index == 0, last = index == changes.size - 1, onSheet = true)
        }
        b.lookShare.isVisible = origin != Origin.SHARED && look.toShare(LookPrefs.RULES).values.isNotEmpty()
        b.lookShare.setOnClickListener { share(look) }
        b.lookDelete.isVisible = origin == Origin.SAVED
        b.lookDelete.setOnClickListener { delete(look) { dialog?.dismiss() } }
        b.lookSave.isVisible = origin == Origin.SHARED
        b.lookSave.setOnClickListener {
            if (LookPrefs.saved.size >= LookJson.MAX_SAVED) {
                toast(activity.getString(R.string.looks_full, LookJson.MAX_SAVED))
                return@setOnClickListener
            }
            LookPrefs.saved += look.copy(name = LookJson.freeName(look.name, takenNames()))
            fill()
            dialog?.dismiss()
        }
        b.lookApply.isVisible = changes.isNotEmpty()
        b.lookApply.setOnClickListener {
            dialog?.dismiss()
            sheet?.dismiss()
            apply(activity, look)
        }
        dialog = ChoiceSheet.custom(activity, look.name, note = null, b.root, onReset = null, onClose = {})
    }

    private fun takenNames() =
        LookPrefs.saved.map { it.name } + LookPrefs.ReadyMade.entries.map { activity.getString(it.label) }

    private fun share(look: Look) {
        val text = activity.getString(R.string.look_share_text, look.name, LookCode.encode(look, LookPrefs.RULES))
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        activity.startActivity(Intent.createChooser(send, look.name))
    }

    private fun delete(look: Look, onDeleted: () -> Unit) = activity.customAlertDialog().apply {
        setTitle(activity.getString(R.string.look_delete, look.name))
        setPosButton(R.string.delete) {
            LookPrefs.saved = LookPrefs.saved.filter { it.name != look.name }
            fill()
            onDeleted()
        }
        setNegButton(R.string.cancel)
    }.show()

    private fun saveCurrent() = ask(R.string.look_save, R.string.label_name, LookJson.MAX_NAME) { typed ->
        val name = LookJson.cleanName(typed)
        val saved = LookPrefs.saved
        when {
            name.isEmpty() -> activity.getString(R.string.look_name_missing)
            takenNames().any { it.equals(name, ignoreCase = true) } -> activity.getString(R.string.look_name_taken)
            saved.size >= LookJson.MAX_SAVED -> activity.getString(R.string.looks_full, LookJson.MAX_SAVED)
            else -> {
                LookPrefs.saved = saved + Look(name, LookPrefs.current())
                fill()
                null
            }
        }
    }

    // one more than is read, so a text that is too long is refused and not cut
    private fun importCode() = ask(R.string.look_import, R.string.look_code, LookCode.MAX_TEXT + 1) { typed ->
        when (val result = LookCode.decode(typed, LookPrefs.RULES)) {
            is LookCode.Result.Failed -> activity.getString(problem(result.problem))
            is LookCode.Result.Found -> {
                val look = usable(result.look)
                preview(if (look.name.isEmpty()) look.copy(name = activity.getString(R.string.look_unnamed)) else look, Origin.SHARED)
                null
            }
        }
    }

    @StringRes
    private fun problem(problem: LookCode.Problem) = when (problem) {
        LookCode.Problem.NO_CODE -> R.string.look_no_code
        LookCode.Problem.TOO_LONG -> R.string.look_too_long
        LookCode.Problem.DAMAGED -> R.string.look_damaged
        LookCode.Problem.NEWER -> R.string.look_newer
    }

    /** A dialog with one text field; [accept] returns what is wrong with the text, or null when it was fine. */
    private fun ask(@StringRes title: Int, @StringRes hint: Int, maxLength: Int, accept: (String) -> String?) {
        val field = DialogEdittextBinding.inflate(LayoutInflater.from(activity))
        field.dialogEditText.filters = arrayOf(InputFilter.LengthFilter(maxLength))
        field.dialogEditText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        field.dialogEditTextLayout.hint = activity.getString(hint)
        field.dialogEditTextLayout.endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
        activity.customAlertDialog().apply {
            setTitle(title)
            setCustomView(field.root)
            setPosButtonIf(R.string.ok) {
                val problem = accept(field.dialogEditText.text?.toString().orEmpty())
                field.dialogEditTextLayout.error = problem
                problem == null
            }
            setNegButton(R.string.cancel)
        }.show()
    }

    companion object {
        /** The name of a look that was put on just now; the page tells it once it is back in the new look. */
        private var justApplied: String? = null

        private fun apply(activity: Activity, look: Look) {
            val current = LookPrefs.current()
            val changes = look.changes(current)
            LookPrefs.before = Look(look.name, current.filterKeys { it in changes })
            justApplied = look.name
            write(activity, changes)
        }

        private fun undo(activity: Activity) {
            val before = LookPrefs.before ?: return
            LookPrefs.before = null
            write(activity, before.values)
        }

        private fun write(activity: Activity, values: Map<LookField, LookValue>) {
            LookPrefs.write(values)
            // a row that is new on Home has not been loaded yet
            if (LookField.HOME_ROWS in values) Refresh.activity[1]?.value = true
            ThemeSwatchPicker.preserveScroll(activity)
            ThemeSwitch.apply(activity, ThemeSwitch.SHEET_SETTLE_MS)
        }

        /** Offers to undo a look once the page shows it. */
        fun offerUndo(activity: Activity) {
            val name = justApplied ?: return
            justApplied = null
            ThemeSwitch.afterFade {
                if (activity.isFinishing || activity.isDestroyed) return@afterFade
                snackString(activity.getString(R.string.look_applied, name), activity)
                    ?.setAction(R.string.undo) { undo(activity) }?.setDuration(UNDO_MS)?.show()
            }
        }

        private const val UNDO_MS = 8000

        /** The same names as the rows in the settings. */
        @StringRes
        private fun label(field: LookField): Int = when (field) {
            LookField.COLOURS -> R.string.theme
            LookField.MODE -> R.string.theme_mode
            LookField.BLACK -> R.string.oled_theme_variant
            LookField.COVER_COLOURS -> R.string.use_unique_theme_for_each_item
            LookField.SYSTEM_FONT -> R.string.use_system_font
            LookField.NAV_BAR -> R.string.nav_tabs
            LookField.TOP_BUTTON -> R.string.home_top_button
            LookField.HIDE_STATUS_BAR -> R.string.immersive_mode
            LookField.HOME_ROWS -> R.string.home_layout_show
            LookField.HOME_BANNER -> R.string.home_banner
            LookField.PLAY_BUTTON -> R.string.continue_watching_play_button
            LookField.SMALL_TRENDING -> R.string.small_view
            LookField.TITLE_LOGOS -> R.string.carousel_clearlogo
            LookField.COVER_SHAPE -> R.string.cover_shape
            LookField.COVER_SIZE -> R.string.cover_size
            LookField.COVER_TITLES -> R.string.cover_titles
            LookField.COVER_SCORE -> R.string.cover_score
            LookField.COVER_COUNT -> R.string.cover_episode_count
            LookField.HIDDEN_INFO -> R.string.info_sections
            LookField.INFO_ORDER -> R.string.look_info_order
            LookField.MOVING_BANNERS -> R.string.banner_animations
            LookField.BLUR -> R.string.blur_banners
            LookField.BLUR_RADIUS -> R.string.radius
            LookField.BLUR_SAMPLING -> R.string.sampling
        }

        private fun describe(context: Context, field: LookField, value: LookValue): String = when (value) {
            is LookValue.Flag -> context.getString(if (value.on) R.string.filter_on else R.string.filter_off)
            is LookValue.Word -> when {
                value.text == LookValue.MATERIAL_YOU -> context.getString(R.string.use_material_you)
                LookValue.OWN_COLOUR.matches(value.text) -> value.text
                else -> ThemeSwatchPicker.presetDisplayName(ThemeManager.Companion.Theme.valueOf(value.text))
            }
            is LookValue.Pick -> when (field) {
                LookField.MODE -> context.getString(MODES[value.index])
                LookField.TOP_BUTTON -> context.getString(NavTab.TOP_BUTTONS[value.index]?.label ?: R.string.settings)
                LookField.HOME_BANNER -> context.getString(HomeBanner.entries[value.index].label)
                LookField.COVER_SHAPE -> context.getString(CoverShape.entries[value.index].label)
                LookField.COVER_SIZE -> context.getString(CoverSize.entries[value.index].label)
                LookField.COVER_COUNT -> context.getString(COUNTS[value.index])
                else -> value.index.toString()
            }
            is LookValue.Names -> when (field) {
                LookField.NAV_BAR -> NavTab.read(value.ids).joinToString { context.getString(it.label) }
                LookField.HIDDEN_INFO ->
                    if (value.ids.isEmpty()) context.getString(R.string.look_all_shown)
                    else context.getString(R.string.info_sections_hidden, InfoSection.entries.filter { it.id in value.ids }.joinToString { context.getString(it.label) })
                LookField.INFO_ORDER -> InfoSection.orderOf(value.ids).joinToString { context.getString(it.label) }
                else -> context.resources.getStringArray(R.array.home_layouts)
                    .let { names -> value.ids.joinToString { names[it.toInt()] } }
                    .ifEmpty { context.getString(R.string.none) }
            }
        }

        private val MODES = listOf(R.string.theme_mode_auto, R.string.theme_mode_light, R.string.theme_mode_dark)
        /** Same order as [ani.dantotsu.media.CoverCountMode]. */
        private val COUNTS = listOf(
            R.string.cover_episode_count_cover, R.string.cover_episode_count_below, R.string.cover_episode_count_new,
            R.string.cover_episode_count_off,
        )
    }
}
