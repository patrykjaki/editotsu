package ani.dantotsu.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.ThemeSwitch
import com.google.android.material.shape.MaterialShapes

/** The colours a widget is drawn with: the app's theme in light and dark, or the ones picked for it. */
class WidgetStyle private constructor(
    private val light: List<Int>,
    private val dark: List<Int>,
    private val gradient: IntArray?,
) {
    enum class Role(val themeAttr: Int) {
        BACKGROUND(com.google.android.material.R.attr.colorSurfaceContainer),
        TITLE(com.google.android.material.R.attr.colorOnSurface),
        TEXT(com.google.android.material.R.attr.colorOnSurfaceVariant),
        ROW(com.google.android.material.R.attr.colorSurfaceContainerHighest),
        ACCENT(androidx.appcompat.R.attr.colorPrimary),
        ON_ACCENT(com.google.android.material.R.attr.colorOnPrimary),
        SECONDARY_TILE(com.google.android.material.R.attr.colorSecondaryContainer),
        ON_SECONDARY_TILE(com.google.android.material.R.attr.colorOnSecondaryContainer),
        TERTIARY_TILE(com.google.android.material.R.attr.colorTertiaryContainer),
        ON_TERTIARY_TILE(com.google.android.material.R.attr.colorOnTertiaryContainer),
    }

    /** The colours were picked for this widget, so its background has to show. */
    val hasOwnBackground: Boolean get() = gradient != null

    fun text(views: RemoteViews, @IdRes id: Int, role: Role) = views.color(id, "setTextColor", light[role.ordinal], dark[role.ordinal])

    /** Colours a shape or icon; a filter can't make it see-through, so that goes in the alpha. */
    fun tint(views: RemoteViews, @IdRes id: Int, role: Role) {
        val (day, night) = light[role.ordinal] to dark[role.ordinal]
        views.color(id, "setColorFilter", ColorUtils.setAlphaComponent(day, 255), ColorUtils.setAlphaComponent(night, 255))
        views.setInt(id, "setImageAlpha", Color.alpha(day))
    }

    private fun RemoteViews.color(id: Int, method: String, day: Int, night: Int) {
        if (day != night && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setColorInt(id, method, day, night)
        else setInt(id, method, day)
    }

    /** The button that takes the place of the content while signed out; a tap goes to the app like the rest. */
    fun signIn(views: RemoteViews, signedIn: Boolean) {
        views.setViewVisibility(R.id.signIn, if (signedIn) View.GONE else View.VISIBLE)
        tint(views, R.id.signInBackground, Role.ACCENT)
        text(views, R.id.signInText, Role.ON_ACCENT)
    }

    /** One picture for every size of the widget: Android counts each object, and refuses an update with too many. */
    private var ownBackground: Bitmap? = null

    private fun gradientPicture(context: Context, widgetId: Int, colors: IntArray): Bitmap {
        val size = currentSize(context, widgetId)
        val scale = 1.5f
        val shape = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors)
        shape.cornerRadius = context.resources.getDimension(R.dimen.widget_radius) / context.resources.displayMetrics.density * scale
        return shape.toBitmap((size.width * scale).toInt().coerceIn(1, 900), (size.height * scale).toInt().coerceIn(1, 900))
    }

    fun background(context: Context, views: RemoteViews, widgetId: Int) {
        if (gradient == null) {
            views.setImageViewResource(R.id.widgetBackground, R.drawable.widget_background)
            tint(views, R.id.widgetBackground, Role.BACKGROUND)
            return
        }
        val picture = ownBackground ?: gradientPicture(context, widgetId, gradient).also { ownBackground = it }
        views.setImageViewBitmap(R.id.widgetBackground, picture)
        views.setInt(R.id.widgetBackground, "setColorFilter", Color.TRANSPARENT)
        views.setInt(R.id.widgetBackground, "setImageAlpha", 255)
    }

    /** [backdrop] shining through the background; the text on it keeps its contrast in every theme. */
    fun artwork(views: RemoteViews, backdrop: Bitmap?) {
        val shown = backdrop != null && gradient == null
        views.setViewVisibility(R.id.widgetArtwork, if (shown) View.VISIBLE else View.GONE)
        if (!shown) return
        views.setImageViewBitmap(R.id.widgetArtwork, backdrop)
        views.setInt(R.id.widgetArtwork, "setImageAlpha", ARTWORK_ALPHA)
    }

    /** Stands in for a cover that can't be loaded, dark enough for the white title. */
    val plainArtwork: Bitmap
        get() = Bitmap.createBitmap(2, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(ColorUtils.blendARGB(ColorUtils.setAlphaComponent(light[Role.ACCENT.ordinal], 255), Color.BLACK, 0.4f))
        }

    override fun hashCode(): Int = 31 * light.hashCode() + dark.hashCode()
    override fun equals(other: Any?): Boolean = other is WidgetStyle && light == other.light && dark == other.dark

    companion object {
        fun of(context: Context, prefs: SharedPreferences, kind: WidgetKind): WidgetStyle {
            if (WidgetKind.usesAppTheme(prefs)) return appTheme(context)
            val (top, bottom, title, text) = kind.colorSlots.map { prefs.getInt(it.key, it.default) }
            return picked(top, bottom, title, text)
        }

        internal fun picked(top: Int, bottom: Int, title: Int, text: Int): WidgetStyle {
            val soft = ColorUtils.setAlphaComponent(title, 0x24)
            val colors = Role.entries.map {
                when (it) {
                    Role.BACKGROUND -> top
                    Role.TEXT -> text
                    Role.ROW, Role.SECONDARY_TILE, Role.TERTIARY_TILE -> soft
                    Role.ON_ACCENT -> if (ColorUtils.calculateLuminance(title) > 0.4) Color.BLACK else Color.WHITE
                    else -> title
                }
            }
            return WidgetStyle(colors, colors, intArrayOf(top, bottom))
        }

        fun appTheme(context: Context): WidgetStyle {
            val mode = ThemeSwitch.nightModeForPref(PrefManager.getVal(PrefName.DarkMode))
            fun colors(dark: Boolean) = ThemeManager.themedContext(context, dark).let { themed ->
                Role.entries.map { themed.getThemeColor(it.themeAttr) }
            }
            if (mode != AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) {
                return colors(mode == AppCompatDelegate.MODE_NIGHT_YES).let { WidgetStyle(it, it, null) }
            }
            // From Android 12 the launcher switches between the two by itself.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return WidgetStyle(colors(false), colors(true), null)
            val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            return colors(night == Configuration.UI_MODE_NIGHT_YES).let { WidgetStyle(it, it, null) }
        }

        /** The round cookie behind the play button, white so [tint] can colour it. */
        val cookie: Bitmap by lazy {
            MaterialShapes.createShapeDrawable(MaterialShapes.COOKIE_9).apply { paint.color = Color.WHITE }
                .toBitmap(COOKIE_PX, COOKIE_PX)
        }
        private const val COOKIE_PX = 192
        private const val SHAPED_PX = 440
        private const val ARTWORK_ALPHA = 70
        private const val CARD_PX = 440f
        private const val BLUR_REACH = 14
        private const val SHADE = 0xE6000000.toInt()

        /** Where the title starts: white on it reads even over a white cover. */
        private const val TITLE_SHADE = 0x99000000.toInt()
        private const val SHADE_DP = 115f

        /** A poster filling the start of the widget from top to bottom. The corners are top left first, then clockwise. */
        fun sideCover(context: Context, widgetId: Int, image: Bitmap): Bitmap {
            val size = currentSize(context, widgetId)
            val width = minOf(size.height * 0.7f, size.width * 0.4f, 130f)
            val scale = minOf(2f, CARD_PX / size.height)
            return cut(
                image, (width * scale).toInt().coerceAtLeast(1), (size.height * scale).toInt().coerceAtLeast(1), radius(context) * scale,
                focus = 0.2f, corners = booleanArrayOf(true, false, false, true),
            )
        }

        /** The top of a profile card. */
        fun banner(context: Context, widgetId: Int, image: Bitmap): Bitmap {
            val width = currentSize(context, widgetId).width
            val scale = minOf(2f, 700f / width)
            return cut(
                image, (width * scale).toInt().coerceAtLeast(1), (62 * scale).toInt(), radius(context) * scale,
                corners = booleanArrayOf(true, true, false, false),
            )
        }

        /** [image] in the twelve-sided cookie the clock uses too. */
        fun shaped(image: Bitmap): Bitmap {
            val shape = MaterialShapes.createShapeDrawable(MaterialShapes.COOKIE_12).apply { paint.color = Color.WHITE }
                .toBitmap(SHAPED_PX, SHAPED_PX)
            val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
            Canvas(shape).drawBitmap(cut(image, SHAPED_PX, SHAPED_PX, 0f, focus = 0.2f), 0f, 0f, mask)
            return shape
        }

        /** How far a square in the middle is from the sides and from the top, in dp. */
        fun squareInset(context: Context, widgetId: Int): Pair<Float, Float> = currentSize(context, widgetId).run {
            val side = minOf(width, height)
            (width - side) / 2 to (height - side) / 2
        }

        /** Two covers, the second leaning out from behind the first. */
        fun fan(front: Bitmap, back: Bitmap): Bitmap {
            val fan = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(fan)
            val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            canvas.save()
            canvas.rotate(9f, 125f, 100f)
            canvas.drawBitmap(cut(back, 108, 156, 20f), 76f, 24f, smooth)
            canvas.restore()
            smooth.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            canvas.drawRoundRect(4f, 16f, 124f, 184f, 26f, 26f, smooth)
            smooth.xfermode = null
            canvas.drawBitmap(cut(front, 108, 156, 20f), 10f, 22f, smooth)
            return fan
        }

        /** Smaller, since a list sends many of them. */
        fun rowCover(image: Bitmap): Bitmap = cut(image, 120, 180, 24f)

        fun avatar(image: Bitmap): Bitmap = cut(image, 96, 96, 48f)

        /** [image] blurred, in the shape of the widget. */
        fun backdrop(context: Context, widgetId: Int, image: Bitmap): Bitmap {
            val size = currentSize(context, widgetId)
            return cut(blur(image), size.width.toInt().coerceIn(1, 600), size.height.toInt().coerceIn(1, 600), radius(context))
        }

        /** [image] filling a card of the widget's shape, darker where the title goes. */
        fun card(context: Context, widgetId: Int, image: Bitmap): Bitmap {
            val size = currentSize(context, widgetId)
            val scale = minOf(2f, CARD_PX / maxOf(size.width, size.height, 1f))
            val height = (size.height * scale).toInt().coerceAtLeast(1)
            val shade = LinearGradient(
                0f, height - SHADE_DP * scale, 0f, height.toFloat(),
                intArrayOf(Color.TRANSPARENT, TITLE_SHADE, SHADE), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP,
            )
            return cut(image, (size.width * scale).toInt().coerceAtLeast(1), height, radius(context) * scale, focus = 0.2f, shade)
        }

        private fun radius(context: Context) =
            context.resources.getDimension(R.dimen.widget_radius) / context.resources.displayMetrics.density

        /** Shrunk and averaged, along the rows and then the columns, until only soft colours are left. */
        private fun blur(image: Bitmap): Bitmap {
            val width = 120
            val height = 180
            var pixels = IntArray(width * height)
            Bitmap.createScaledBitmap(image, width, height, true).getPixels(pixels, 0, width, 0, 0, width, height)
            repeat(3) {
                pixels = average(pixels, width, height, 1, 0)
                pixels = average(pixels, width, height, 0, 1)
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        }

        private fun average(from: IntArray, width: Int, height: Int, stepX: Int, stepY: Int) = IntArray(from.size) { at ->
            var red = 0
            var green = 0
            var blue = 0
            for (i in -BLUR_REACH..BLUR_REACH) {
                val x = (at % width + i * stepX).coerceIn(0, width - 1)
                val y = (at / width + i * stepY).coerceIn(0, height - 1)
                val pixel = from[y * width + x]
                red += Color.red(pixel)
                green += Color.green(pixel)
                blue += Color.blue(pixel)
            }
            val count = 2 * BLUR_REACH + 1
            Color.rgb(red / count, green / count, blue / count)
        }

        /** [focus]: which part stays when it is too tall, 0 the top and 1 the bottom. */
        private fun cut(
            image: Bitmap, width: Int, height: Int, radius: Float, focus: Float = 0.5f, shade: Shader? = null,
            corners: BooleanArray = BooleanArray(4) { true },
        ): Bitmap {
            val scale = maxOf(width / image.width.toFloat(), height / image.height.toFloat())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(scale, scale)
                    postTranslate((width - image.width * scale) / 2, (height - image.height * scale) * focus)
                })
            }
            val cut = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(cut)
            val outline = Path().apply {
                val radii = FloatArray(8) { if (corners[it / 2]) radius else 0f }
                addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radii, Path.Direction.CW)
            }
            canvas.drawPath(outline, paint)
            shade?.let {
                paint.shader = it
                canvas.drawPath(outline, paint)
            }
            return cut
        }

        /** Size in dp of the widget as it stands upright; the usual one while the launcher hasn't said. */
        private fun currentSize(context: Context, widgetId: Int): SizeF {
            val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: 320
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 180
            return SizeF(width.toFloat(), height.toFloat())
        }

        /** One layout for each of [sizes], smallest first; [build] gets the size it is for. */
        fun responsive(context: Context, widgetId: Int, sizes: List<SizeF>, build: (SizeF) -> RemoteViews): RemoteViews {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return RemoteViews(sizes.associateWith(build))
            return build(bestFit(sizes, currentSize(context, widgetId)))
        }

        internal fun bestFit(sizes: List<SizeF>, space: SizeF): SizeF =
            sizes.filter { it.width <= space.width && it.height <= space.height }
                .maxByOrNull { it.width * it.height } ?: sizes.first()
    }
}
