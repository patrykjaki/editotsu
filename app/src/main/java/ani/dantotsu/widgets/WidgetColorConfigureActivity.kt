package ani.dantotsu.widgets

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.view.isVisible
import ani.dantotsu.databinding.WidgetConfigureBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.px
import ani.dantotsu.settings.rows.ColorPickerSheet
import ani.dantotsu.themes.ThemeManager

/** Colours of one home screen widget: the app's theme, or picked ones. */
class WidgetColorConfigureActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        setResult(RESULT_CANCELED)

        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        val kind = WidgetKind.of(this, widgetId)
        if (kind == null) {
            finish()
            return
        }

        val binding = WidgetConfigureBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.widgetTitle.setText(kind.title)

        val prefs = kind.prefs(this, widgetId)
        val picked = mutableMapOf<String, Int>()
        listOf(
            binding.topBackgroundButton, binding.bottomBackgroundButton,
            binding.titleColorButton, binding.detailColorButton,
        ).zip(kind.colorSlots).forEach { (button, slot) ->
            button.icon = swatch(prefs.getInt(slot.key, slot.default))
            button.setOnClickListener {
                ColorPickerSheet.show(
                    context = this,
                    title = button.text.toString(),
                    initialColor = picked[slot.key] ?: prefs.getInt(slot.key, slot.default),
                    allowAlpha = slot.allowAlpha,
                ) { color ->
                    picked[slot.key] = color
                    button.icon = swatch(color)
                }
            }
        }

        binding.useAppTheme.isChecked = WidgetKind.usesAppTheme(prefs)
        binding.colorRows.isVisible = !binding.useAppTheme.isChecked
        binding.useAppTheme.setOnCheckedChangeListener { _, isChecked ->
            binding.colorRows.isVisible = !isChecked
        }

        binding.saveButton.setOnClickListener {
            prefs.edit { picked.forEach { (key, color) -> putInt(key, color) } }
            WidgetKind.setUsesAppTheme(prefs, binding.useAppTheme.isChecked)
            kind.redraw(this, kind.sharing(this, widgetId))
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }
    }

    /** The outline keeps white, and see-through colours, visible on the card. */
    private fun swatch(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(1f.px, getThemeColor(com.google.android.material.R.attr.colorOutline))
        setSize(24f.px, 24f.px)
    }
}
