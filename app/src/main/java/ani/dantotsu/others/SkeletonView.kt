package ani.dantotsu.others

import ani.dantotsu.R
import android.util.TypedValue
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import ani.dantotsu.media.CoverSize
import ani.dantotsu.getThemeColor
import kotlin.math.ceil

/**
 * Placeholder for content that is loading, with a highlight sweeping left to right across it.
 * Drawn rather than inflated, so a screen pays for one view. The layout picks the shape with
 * android:tag:
 *  - none: episode cards (item_episode_list), inside the 8dp padding of the episode list
 *  - "episode_grid", "episode_compact": the other two episode layouts, "compact" also for chapters
 *  - "chapters": chapter rows (item_chapter_list)
 *  - "page": a source card and a heading above the episode cards, for a tab not built yet
 *  - "covers": one row of cover tiles with a title under each (item_media_compact)
 *  - "rows": 72dp rows with a 40dp avatar and two text bars, no card
 *  - "extensions": the same rows as one grouped card (item_extension)
 *  - "themes": the openings tab, its title and one section of grouped songs (item_anime_theme_row)
 *  - "comments", "posts": cards with an avatar, a name and body text (item_comments, item_activity,
 *    item_forum_thread)
 *  - "notifications": cards with a small cover (item_notification)
 *  - "people": 80dp cards with a large avatar (item_follower, item_developer)
 *  - "circles": one row of round avatars with a name bar under each (item_user_status)
 *  - "grid": rows of cover tiles, as many across as the list screens use
 *  - "genres": wide genre tiles (item_genre)
 *  - "titles": grouped rows with a small cover and a title (TitleSearchSheet)
 *  - "lines": label and value bars, for a details page
 *  - "tabs": a strip of tab labels
 *  - "agenda": the calendar's day, a section title and rows with a cover and three text bars
 *  - "form": the list editor, a title then outlined fields (status, progress, score, two dates)
 *  - "order": the watch order, a line with stops, big main rows and small optional rows
 *
 * Every shape copies the measurements of the row it stands for, so nothing moves when the real
 * rows arrive. SkeletonViewTest measures those rows; change both together.
 */
class SkeletonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val cardColor
        get() = context.getThemeColor(
            when (tag) {
                COMMENTS, POSTS -> com.google.android.material.R.attr.colorSurfaceContainerLow
                NOTIFICATIONS -> com.google.android.material.R.attr.colorSurfaceContainer
                PEOPLE, EXTENSIONS, MEDIA_LIST -> com.google.android.material.R.attr.colorSurfaceContainerHigh
                else -> com.google.android.material.R.attr.colorSurfaceVariant
            }
        )
    private val surface = context.getThemeColor(com.google.android.material.R.attr.colorSurface)
    private val ink = context.getThemeColor(com.google.android.material.R.attr.colorOnSurface)

    /** Blocks on a card are a tone darker than the card; blocks on the page are the card tone. */
    private val onCard get() = tag == null || tag in ON_CARD

    // On the bare page the tone comes from the text colour over the surface, which reads in
    // every theme; a card keeps the card colour the real rows use.
    // on a near-black surface (dark, OLED) 11% ink reads as nothing once the rows fade out
    private val darkSurface = ColorUtils.calculateLuminance(surface) < 0.05
    private val blockColor
        get() = if (onCard) ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ink, 30), cardColor)
        else ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ink, if (darkSurface) 46 else 28), surface)
    private val shineColor
        get() = if (onCard) ColorUtils.blendARGB(cardColor, surface, 0.7f)
        else ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ink, if (darkSurface) 18 else 8), surface)

    private val coverCorner = corner(R.attr.coverCorner, 16)
    private val coverCornerSmall = corner(R.attr.coverCornerSmall, 12)

    private fun corner(attr: Int, fallbackDp: Int): Float {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(attr, value, true)) value.getDimension(resources.displayMetrics) else fallbackDp * dp
    }

    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shift = Matrix()
    private var shader: LinearGradient? = null
    private var shown = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Switches the skeleton shape at runtime and refreshes the card/surface shader. */
    fun setMode(mode: String?) {
        if (tag == mode) return
        tag = mode
        if (width > 0) rebuildShader(width)
        requestLayout()
        invalidate()
    }

    private fun wantedDp() = when (tag) {
        COVERS -> COVER_ROW_DP
        CIRCLES -> CIRCLE_ROW_DP
        GRID -> 2 * COVER_ROW_DP
        GENRES -> 6 * GENRE_ROW_DP
        GENRES_BIG -> 8 * GENRE_BIG_ROW_DP
        EPISODE_GRID -> 4 * EPISODE_GRID_ROW_DP
        EPISODE_COMPACT -> 4 * EPISODE_COMPACT_ROW_DP
        CHAPTERS -> 6 * CHAPTER_ROW_DP
        THEMES -> THEME_HEAD_DP + 4 * THEME_ROW_DP
        EXTENSIONS -> EXTENSION_TOP_DP + ROW_COUNT * (ROW_DP + 2)
        COMMENTS, POSTS, NOTIFICATIONS, PEOPLE -> ROW_COUNT * rowDp(tag as? String) + 4
        MEDIA_LIST -> 4 * (MEDIA_LIST_CARD_DP + 8)
        TITLES -> TITLE_COUNT * (TITLE_ROW_DP + 2)
        LINES -> LINE_COUNT * LINE_DP
        ROWS -> ROW_COUNT * ROW_DP
        TABS -> 48
        AGENDA -> AGENDA_HEAD_DP + ROW_COUNT * AGENDA_ROW_DP
        FORM -> FORM_DP
        ORDER -> ORDER_PATTERN.sumOf { if (it) ORDER_BIG_DP else ORDER_SMALL_DP }
        PAGE -> HEAD_DP + CARDS * (CARD_DP + GAP_DP)
        else -> CARDS * (CARD_DP + GAP_DP)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize((wantedDp() * dp).toInt(), heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rebuildShader(w)
    }

    private fun rebuildShader(w: Int) {
        cardPaint.color = cardColor
        // a wide soft band, leaning; the matrix slides it left to right
        shader = LinearGradient(
            0f, 0f, w * BAND, w * BAND * 0.35f,
            intArrayOf(blockColor, shineColor, blockColor), null, Shader.TileMode.CLAMP
        )
        blockPaint.shader = shader
    }

    override fun onDraw(canvas: Canvas) {
        // Driven by the clock, not an animator: this is the only sign that loading is going on,
        // so it keeps moving when the system's animation scale is zero.
        val phase = (SystemClock.uptimeMillis() % SWEEP_MS) / SWEEP_MS.toFloat()
        shader?.let {
            shift.setTranslate((-BAND + phase * (1f + 2 * BAND)) * width, 0f)
            it.setLocalMatrix(shift)
        }
        when (tag) {
            COVERS -> drawCovers(canvas)
            ROWS -> drawRows(canvas)
            CIRCLES -> drawCircles(canvas)
            GRID -> drawGrid(canvas)
            GENRES -> drawTiles(canvas, 12 * dp, (width / dp / 156).toInt().coerceAtLeast(2), 52, 4, 16, false)
            GENRES_BIG -> drawTiles(canvas, 12 * dp, (width / dp / 156).toInt().coerceAtLeast(2), 72, 4, 16, false)
            EPISODE_GRID -> drawTiles(canvas, 0f, episodeSpans() / 2, 96, 8, 16, true)
            EPISODE_COMPACT -> drawTiles(canvas, 0f, episodeSpans(), 64, 8, 16, false)
            CHAPTERS -> drawChapters(canvas)
            THEMES -> drawThemes(canvas)
            EXTENSIONS -> drawExtensions(canvas)
            COMMENTS, POSTS, NOTIFICATIONS, PEOPLE -> drawAvatarCards(canvas)
            MEDIA_LIST -> drawMediaList(canvas)
            TITLES -> drawTitles(canvas)
            LINES -> drawLines(canvas)
            TABS -> drawTabs(canvas)
            AGENDA -> drawAgenda(canvas)
            FORM -> drawForm(canvas)
            ORDER -> drawOrder(canvas)
            else -> drawCards(canvas)
        }
        if (shown) postInvalidateOnAnimation()
    }

    private fun drawCards(canvas: Canvas) {
        // the episode list has 8dp of its own padding, the not yet built page has none
        val side = (if (tag == PAGE) 16 else EPISODE_SIDE_DP) * dp
        val radius = 16 * dp
        val bar = 12 * dp
        val end = width - side
        var head = 0f
        if (tag == PAGE) {
            // the tab before it has loaded: the source card, "Wrong title?" and the "Episodes" line come first
            head = HEAD_DP * dp
            cardPaint.alpha = 255
            blockPaint.alpha = 255
            canvas.drawRoundRect(side, 0f, end, SOURCE_DP * dp, radius, radius, cardPaint)
            val tile = 40 * dp
            val tileTop = (SOURCE_DP * dp - tile) / 2
            canvas.drawRoundRect(side + 12 * dp, tileTop, side + 12 * dp + tile, tileTop + tile, 10 * dp, 10 * dp, blockPaint)
            pill(canvas, side + 64 * dp, SOURCE_DP * dp / 2 - bar / 2, side + 64 * dp + (end - side) * 0.4f, bar)
            pill(canvas, end - 108 * dp, (SOURCE_DP + 24) * dp, end - 16 * dp, bar)
            pill(canvas, side, (SOURCE_DP + 72) * dp, side + 80 * dp, 16 * dp)
        }
        for (card in 0 until CARDS) {
            val top = head + (card * (CARD_DP + GAP_DP) + GAP_DP / 2) * dp
            // the list trails off: each card is fainter than the one above
            val fade = 255 - card * (255 / CARDS)
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            canvas.drawRoundRect(side, top, end, top + CARD_DP * dp, radius, radius, cardPaint)
            val left = side + 12 * dp
            val thumbTop = top + 12 * dp
            val thumbBottom = thumbTop + THUMB_H_DP * dp
            canvas.drawRoundRect(left, thumbTop, left + THUMB_W_DP * dp, thumbBottom, 12 * dp, 12 * dp, blockPaint)
            // title on two lines, the date, then the download button's column
            val textStart = left + (THUMB_W_DP + 12) * dp
            val textWidth = (end - 52 * dp - textStart).coerceAtLeast(24 * dp)
            val middle = (thumbTop + thumbBottom) / 2
            pill(canvas, textStart, middle - 28 * dp, textStart + textWidth, bar)
            pill(canvas, textStart, middle - 8 * dp, textStart + textWidth * 0.7f, bar)
            pill(canvas, textStart, middle + 14 * dp, textStart + textWidth * 0.5f, 10 * dp)
            // the description, three lines
            val lineEnd = end - 12 * dp
            for (line in 0 until 3) {
                val right = if (line == 2) left + (lineEnd - left) * 0.6f else lineEnd
                pill(canvas, left, thumbBottom + (17 + line * 21) * dp, right, 10 * dp)
            }
        }
        cardPaint.alpha = 255
    }

    /** AnimeWatchFragment and MangaReadFragment: four columns, more on wide screens, always even. */
    private fun episodeSpans(): Int {
        val columns = Math.round((width / dp + 16) / 100f)
        return maxOf(4, columns - columns % 2)
    }

    /** Equal tiles, [columns] across, [margin] on every side of each. */
    private fun drawTiles(canvas: Canvas, side: Float, columns: Int, tileDp: Int, margin: Int, radiusDp: Int, text: Boolean) {
        val cell = (width - 2 * side) / columns
        val gap = margin * dp
        val pitch = tileDp * dp + 2 * gap
        val rows = ceil(height / pitch).toInt().coerceAtLeast(1)
        for (row in 0 until rows) {
            val top = row * pitch + gap
            val fade = (255 - row * (255 / rows)).coerceAtLeast(40)
            for (column in 0 until columns) {
                val left = side + column * cell + gap
                val right = side + (column + 1) * cell - gap
                blockPaint.alpha = fade
                if (!text) {
                    canvas.drawRoundRect(left, top, right, top + tileDp * dp, radiusDp * dp, radiusDp * dp, blockPaint)
                    continue
                }
                cardPaint.alpha = fade
                canvas.drawRoundRect(left, top, right, top + tileDp * dp, radiusDp * dp, radiusDp * dp, cardPaint)
                pill(canvas, left + 12 * dp, top + 16 * dp, right - 16 * dp, 12 * dp)
                pill(canvas, left + 12 * dp, top + 36 * dp, left + (right - left) * 0.6f, 12 * dp)
            }
        }
        cardPaint.alpha = 255
    }

    /** item_chapter_list: 65dp cards with 12dp corners, the chapter's name and the download icon. */
    private fun drawChapters(canvas: Canvas) {
        val left = 8 * dp
        val right = width - 8 * dp
        val pitch = CHAPTER_ROW_DP * dp
        val rows = ceil(height / pitch).toInt().coerceAtLeast(1)
        for (row in 0 until rows) {
            val top = row * pitch + 8 * dp
            val middle = top + 65 * dp / 2
            val fade = (255 - row * (255 / rows)).coerceAtLeast(40)
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            canvas.drawRoundRect(left, top, right, top + 65 * dp, 12 * dp, 12 * dp, cardPaint)
            pill(canvas, left + 10 * dp, middle - 7 * dp, left + (right - left) * 0.5f, 14 * dp)
            canvas.drawCircle(right - 24 * dp, middle, 10 * dp, blockPaint)
        }
        cardPaint.alpha = 255
    }

    private fun drawCovers(canvas: Canvas) {
        val pitch = COVER_PITCH_DP * dp
        blockPaint.alpha = 255
        for (i in 0 until ceil(width / pitch).toInt()) drawCover(canvas, 24 * dp + i * pitch, 0f)
    }

    /** item_media_compact: the cover 6dp down, a title of up to two lines under it. */
    private fun drawCover(canvas: Canvas, left: Float, cellTop: Float, scale: Float = 1f) {
        val top = cellTop + 6 * dp
        val right = left + COVER_W_DP * scale * dp
        val bottom = top + COVER_H_DP * scale * dp
        canvas.drawRoundRect(left, top, right, bottom, coverCorner, coverCorner, blockPaint)
        pill(canvas, left, bottom + 13 * dp, right - 6 * dp, 11 * dp)
        pill(canvas, left, bottom + 31 * dp, left + COVER_W_DP * scale * 0.55f * dp, 11 * dp)
    }

    /** item_user_status: a 64dp avatar inside a 76dp ring, the name under it. */
    private fun drawCircles(canvas: Canvas) {
        val pitch = 88 * dp
        val radius = 32 * dp
        blockPaint.alpha = 255
        for (i in 0 until ceil(width / pitch).toInt()) {
            val middle = (18 + 44) * dp + i * pitch
            canvas.drawCircle(middle, 42 * dp, radius, blockPaint)
            pill(canvas, middle - 26 * dp, 90 * dp, middle + 26 * dp, 10 * dp)
        }
    }

    /** The "grid" follows the size the user chose, like the grids it stands for. */
    var coverSize = if (isInEditMode) CoverSize.NORMAL else CoverSize.chosen()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    // follows the list screens: the same columns, item_media_compact centred in each
    private fun drawGrid(canvas: Canvas) {
        val columns = coverSize.columns(width / dp)
        val scale = coverSize.scale(width / dp)
        val cell = width / columns.toFloat()
        val pitch = (COVER_ROW_DP + COVER_H_DP * (scale - 1)) * dp
        val rows = ceil(height / pitch).toInt().coerceAtLeast(1)
        for (row in 0 until rows) {
            blockPaint.alpha = (255 - row * (255 / (rows + 1))).coerceAtLeast(40)
            for (column in 0 until columns) {
                drawCover(canvas, column * cell + (cell - COVER_W_DP * scale * dp) / 2, row * pitch, scale)
            }
        }
    }

    private fun drawTabs(canvas: Canvas) {
        blockPaint.alpha = 255
        val bar = 12 * dp
        val top = (height - bar) / 2
        var left = 48 * dp
        for (w in intArrayOf(96, 112, 84, 72)) {
            if (left > width) break
            pill(canvas, left, top, left + w * dp, bar)
            left += (w + 32) * dp
        }
    }

    private fun drawLines(canvas: Canvas) {
        val side = SIDE_DP * dp
        val bar = 12 * dp
        val lines = ceil(height / (LINE_DP * dp)).toInt()
        for (line in 0 until lines) {
            val top = line * LINE_DP * dp + 8 * dp
            blockPaint.alpha = (255 - line * (255 / (lines + 1))).coerceAtLeast(40)
            // label left, value right, widths varied so it does not read as a table of equals
            val label = width * (0.22f + 0.06f * (line % 3))
            val value = width * (0.18f + 0.08f * ((line + 1) % 3))
            pill(canvas, side, top, side + label, bar)
            pill(canvas, width - side - value, top, width - side, bar)
        }
    }

    private fun drawRows(canvas: Canvas) {
        val rows = ceil(height / (ROW_DP * dp)).toInt()
        for (row in 0 until rows) {
            blockPaint.alpha = (255 - row * (255 / rows)).coerceAtLeast(40)
            drawRow(canvas, row * ROW_DP * dp, 20 * dp)
        }
    }

    /** One 72dp row: a 40dp picture at the 16dp edge, a name and a line under it. */
    private fun drawRow(canvas: Canvas, top: Float, radius: Float, side: Float = 16 * dp) {
        val picture = 40 * dp
        val textStart = side + picture + 12 * dp
        val textWidth = width - side - 40 * dp - textStart
        canvas.drawRoundRect(side, top + 16 * dp, side + picture, top + 16 * dp + picture, radius, radius, blockPaint)
        pill(canvas, textStart, top + 19 * dp, textStart + textWidth * 0.6f, 14 * dp)
        pill(canvas, textStart, top + 43 * dp, textStart + textWidth * 0.4f, 10 * dp)
    }

    /** The title with the audio switch, a section label, then the songs as one grouped card. */
    private fun drawThemes(canvas: Canvas) {
        val side = SIDE_DP * dp
        val end = width - side
        cardPaint.alpha = 255
        blockPaint.alpha = 255
        pill(canvas, side, 16 * dp, side + 160 * dp, 16 * dp)
        canvas.drawRoundRect(end - 166 * dp, 8 * dp, end - 40 * dp, 40 * dp, 8 * dp, 8 * dp, cardPaint)
        pill(canvas, side, 76 * dp, side + 72 * dp, 14 * dp)
        for (row in 0 until 4) {
            val top = (THEME_HEAD_DP + row * THEME_ROW_DP) * dp
            val bottom = top + (THEME_ROW_DP - 2) * dp
            val fade = 255 - row * 55
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            groupedCard(canvas, side, top, end, bottom, first = row == 0)
            canvas.drawCircle(side + 36 * dp, top + 47 * dp, 20 * dp, blockPaint)
            val text = side + 72 * dp
            val room = (end - 104 * dp - text).coerceAtLeast(24 * dp)
            pill(canvas, text, top + 16 * dp, text + 28 * dp, 10 * dp)
            pill(canvas, text, top + 38 * dp, text + room * 0.85f, 14 * dp)
            pill(canvas, text, top + 65 * dp, text + room, 10 * dp)
        }
        cardPaint.alpha = 255
    }

    /** One row of a grouped card: 20dp corners at the top of the group, 4dp where rows meet. */
    private fun groupedCard(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, first: Boolean, last: Boolean = false) {
        val t = if (first) 20 * dp else 4 * dp
        val b = if (last) 20 * dp else 4 * dp
        rowPath.rewind()
        rowPath.addRoundRect(left, top, right, bottom, floatArrayOf(t, t, t, t, b, b, b, b), android.graphics.Path.Direction.CW)
        canvas.drawPath(rowPath, cardPaint)
    }

    /** item_extension under ExtensionCardDecoration: rows 2dp apart, rounded as one card. */
    private fun drawExtensions(canvas: Canvas) {
        val rowH = ROW_DP * dp
        val first = EXTENSION_TOP_DP * dp
        val rows = ceil((height - first) / (rowH + 2 * dp)).toInt().coerceAtLeast(1)
        for (row in 0 until rows) {
            val top = first + row * (rowH + 2 * dp)
            val fade = (255 - row * (255 / rows)).coerceAtLeast(40)
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            groupedCard(canvas, SIDE_DP * dp, top, width - SIDE_DP * dp, top + rowH, first = row == 0)
            drawRow(canvas, top, 10 * dp, 36 * dp)
        }
        cardPaint.alpha = 255
    }

    /** Sizes in dp of a card with a picture on the left and text beside or under it. */
    private class AvatarCard(
        val height: Int, val gap: Int, val corner: Int, val padX: Int, val padY: Int,
        val picW: Int, val picH: Int, val body: Int, val bodyUnderPicture: Boolean,
    ) {
        val pitch get() = height + gap
    }

    private fun drawAvatarCards(canvas: Canvas) {
        val card = avatarCard(tag as? String) ?: return
        val left = 16 * dp
        val right = width - left
        val rows = ceil(height / (card.pitch * dp)).toInt().coerceAtLeast(1)
        for (row in 0 until rows) {
            val top = 4 * dp + (row * card.pitch + card.gap / 2) * dp
            val fade = (255 - row * (255 / rows)).coerceAtLeast(40)
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            canvas.drawRoundRect(left, top, right, top + card.height * dp, card.corner * dp, card.corner * dp, cardPaint)
            val picLeft = left + card.padX * dp
            val picTop = top + card.padY * dp
            val picRight = picLeft + card.picW * dp
            val picBottom = picTop + card.picH * dp
            val picRadius = if (card.picW == card.picH) card.picW / 2 * dp else 12 * dp
            canvas.drawRoundRect(picLeft, picTop, picRight, picBottom, picRadius, picRadius, blockPaint)
            val textStart = picRight + 12 * dp
            val textEnd = right - 16 * dp
            // a name (and a time) beside the picture, centred on it unless body text follows there
            val nameTop = if (card.body == 0 || card.bodyUnderPicture) (picTop + picBottom) / 2 - 16 * dp else picTop + 4 * dp
            pill(canvas, textStart, nameTop, textStart + (textEnd - textStart) * 0.45f, 12 * dp)
            if (card.body == 0 || card.bodyUnderPicture) {
                pill(canvas, textStart, nameTop + 21 * dp, textStart + (textEnd - textStart) * 0.25f, 10 * dp)
            }
            val bodyStart = if (card.bodyUnderPicture) picLeft else textStart
            val bodyTop = if (card.bodyUnderPicture) picBottom + 17 * dp else nameTop + 25 * dp
            for (line in 0 until card.body) {
                val share = if (line == card.body - 1) 0.6f else 1f
                pill(canvas, bodyStart, bodyTop + line * 20 * dp, bodyStart + (textEnd - bodyStart) * share, 10 * dp)
            }
        }
        cardPaint.alpha = 255
    }

    /** The calendar's today: a section title, then item_calendar_entry rows in one grouped card. */
    private fun drawAgenda(canvas: Canvas) {
        val side = SIDE_DP * dp
        val coverLeft = side + 12 * dp
        val coverRight = coverLeft + 60 * dp
        val textStart = coverRight + 16 * dp
        val textWidth = width - side - 12 * dp - textStart
        blockPaint.alpha = 255
        pill(canvas, side, 28 * dp, side + 96 * dp, 14 * dp)
        val head = AGENDA_HEAD_DP * dp
        val rows = ceil((height - head) / (AGENDA_ROW_DP * dp)).toInt().coerceAtLeast(1)
        for (row in 0 until rows) {
            val top = head + row * AGENDA_ROW_DP * dp
            val fade = (255 - row * (255 / rows)).coerceAtLeast(40)
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            groupedCard(canvas, side, top, width - side, top + (AGENDA_ROW_DP - 2) * dp, first = row == 0)
            canvas.drawRoundRect(coverLeft, top + 12 * dp, coverRight, top + 96 * dp, 12 * dp, 12 * dp, blockPaint)
            pill(canvas, textStart, top + 26 * dp, textStart + textWidth * 0.4f, 10 * dp)
            pill(canvas, textStart, top + 46 * dp, textStart + textWidth * 0.8f, 14 * dp)
            pill(canvas, textStart, top + 70 * dp, textStart + textWidth * 0.35f, 12 * dp)
        }
        cardPaint.alpha = 255
    }

    /** bottom_sheet_media_list: 32dp margins, 54dp title row, 56dp outlined fields 16dp apart */
    private fun drawForm(canvas: Canvas) {
        val side = 32 * dp
        val end = width - side
        val field = 56 * dp
        val gap = 16 * dp
        val radius = 12 * dp
        blockPaint.alpha = 255
        pill(canvas, side, side + 18 * dp, side + (end - side) * 0.6f, 18 * dp)
        var top = side + 54 * dp + 8 * dp
        fun box(left: Float, right: Float, fade: Int) {
            outline.shader = shader
            outline.alpha = fade
            outline.strokeWidth = 1.5f * dp
            canvas.drawRoundRect(left, top, right, top + field, radius, radius, outline)
            blockPaint.alpha = fade
            pill(canvas, left + 16 * dp, top + field / 2 - 6 * dp, left + (right - left) * 0.4f, 12 * dp)
        }
        box(side, end, 255)
        top += field + gap
        // progress: the field and the +1 box beside it
        val button = 72 * dp
        box(side, end - button - 12 * dp, 220)
        outline.alpha = 220
        canvas.drawRoundRect(end - button, top - 4 * dp, end, top + field + 4 * dp, radius, radius, outline)
        top += field + gap
        box(side, end, 180)
        top += field + gap
        val half = (end - side - 12 * dp) / 2
        box(side, side + half, 140)
        box(end - half, end, 140)
        // delete and save
        top += field + 72 * dp
        outline.alpha = 100
        val delete = (end - side) * 0.38f
        canvas.drawRoundRect(side, top, side + delete, top + 64 * dp, 20 * dp, 20 * dp, outline)
        canvas.drawRoundRect(side + delete + 16 * dp, top, end, top + 64 * dp, 20 * dp, 20 * dp, outline)
    }

    /**
     * item_watch_order: a 56dp column with the line, then the row. Main rows sit on a 16dp-round
     * card with a 56x80dp cover and a numbered stop; optional rows have no card, a 40x56dp cover
     * and a small dot.
     */
    private fun drawOrder(canvas: Canvas) {
        val lineX = 28 * dp
        val left = 56 * dp
        val right = width - 16 * dp
        var top = 0f
        ORDER_PATTERN.forEachIndexed { i, big ->
            val rowH = (if (big) ORDER_BIG_DP else ORDER_SMALL_DP) * dp
            val middle = top + rowH / 2
            val fade = (255 - i * 36).coerceAtLeast(60)
            blockPaint.alpha = fade
            // the line through the row, broken around the stop
            val stop = if (big) 14 * dp else 6 * dp
            canvas.drawRect(lineX - dp, top, lineX + dp, middle - stop - 4 * dp, blockPaint)
            canvas.drawRect(lineX - dp, middle + stop + 4 * dp, lineX + dp, top + rowH, blockPaint)
            canvas.drawCircle(lineX, middle, stop, blockPaint)
            val coverW = (if (big) 56 else 40) * dp
            val coverH = (if (big) 80 else 56) * dp
            if (big) {
                cardPaint.alpha = fade
                canvas.drawRoundRect(left, top + 4 * dp, right, top + rowH - 4 * dp, 16 * dp, 16 * dp, cardPaint)
            }
            val coverLeft = left + 10 * dp
            canvas.drawRoundRect(coverLeft, middle - coverH / 2, coverLeft + coverW, middle + coverH / 2, 12 * dp, 12 * dp, blockPaint)
            val textStart = coverLeft + coverW + 12 * dp
            val textWidth = right - 12 * dp - textStart
            if (big) {
                pill(canvas, textStart, middle - 16 * dp, textStart + textWidth * 0.75f, 14 * dp)
                pill(canvas, textStart, middle + 6 * dp, textStart + textWidth * 0.5f, 12 * dp)
            } else {
                pill(canvas, textStart, middle - 18 * dp, textStart + textWidth * 0.25f, 10 * dp)
                pill(canvas, textStart, middle - 2 * dp, textStart + textWidth * 0.55f, 12 * dp)
                pill(canvas, textStart, middle + 16 * dp, textStart + textWidth * 0.4f, 10 * dp)
            }
            top += rowH
        }
        cardPaint.alpha = 255
    }

    private val rowPath = android.graphics.Path()

    private fun drawTitles(canvas: Canvas) {
        val side = 16 * dp
        val end = width - side
        val rowH = TITLE_ROW_DP * dp
        for (i in 0 until TITLE_COUNT) {
            val top = i * (rowH + 2 * dp)
            val fade = 255 - i * (255 / (TITLE_COUNT + 1))
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            groupedCard(canvas, side, top, end, top + rowH, first = i == 0, last = i == TITLE_COUNT - 1)
            val left = side + 12 * dp
            canvas.drawRoundRect(left, top + 12 * dp, left + 56 * dp, top + 92 * dp, 12 * dp, 12 * dp, blockPaint)
            val text = left + 68 * dp
            pill(canvas, text, top + 30 * dp, text + (end - 12 * dp - text) * 0.85f, 14 * dp)
            pill(canvas, text, top + 56 * dp, text + (end - 12 * dp - text) * 0.4f, 12 * dp)
        }
    }

    /** item_media_large: 16dp side gutter, 16dp card, 88x132dp cover (12dp corners) + title & metadata bars. */
    private fun drawMediaList(canvas: Canvas) {
        val side = 16 * dp
        val end = width - side
        val cardH = MEDIA_LIST_CARD_DP * dp
        val gap = 8 * dp
        val pad = 12 * dp
        val coverW = 88 * dp
        val coverH = 132 * dp
        val textStart = side + pad + coverW + 16 * dp
        val textWidth = (end - pad - textStart).coerceAtLeast(48 * dp)
        val rows = ceil(height / (cardH + gap)).toInt().coerceIn(1, 5)
        for (i in 0 until rows) {
            val top = 8 * dp + i * (cardH + gap)
            val fade = (255 - i * (255 / (rows + 1))).coerceAtLeast(45)
            cardPaint.alpha = fade
            blockPaint.alpha = fade
            canvas.drawRoundRect(side, top, end, top + cardH, 16 * dp, 16 * dp, cardPaint)
            canvas.drawRoundRect(side + pad, top + pad, side + pad + coverW, top + pad + coverH, coverCornerSmall, coverCornerSmall, blockPaint)
            val bottom = top + cardH - pad - 4 * dp
            pill(canvas, textStart, bottom - 12 * dp, textStart + textWidth * 0.38f, 12 * dp)
            pill(canvas, textStart, bottom - 34 * dp, textStart + textWidth * 0.65f, 14 * dp)
            pill(canvas, textStart, bottom - 56 * dp, textStart + textWidth * 0.9f, 14 * dp)
        }
        cardPaint.alpha = 255
    }

    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun pill(canvas: Canvas, left: Float, top: Float, right: Float, height: Float) {
        canvas.drawRoundRect(left, top, right, top + height, height / 2, height / 2, blockPaint)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        shown = isVisible
        if (isVisible) postInvalidateOnAnimation()
    }

    companion object {
        /** The episode list's layouts, as [ani.dantotsu.media.Selected.recyclerStyle] numbers them. */
        fun episodes(style: Int): String? = when (style) {
            1 -> EPISODE_GRID
            2 -> EPISODE_COMPACT
            else -> null
        }

        /** What one row takes from the list in dp, gaps included. SkeletonViewTest checks it against the real rows. */
        fun rowDp(mode: String?): Int = when (mode) {
            null, PAGE -> CARD_DP + GAP_DP
            EPISODE_GRID -> EPISODE_GRID_ROW_DP
            EPISODE_COMPACT -> EPISODE_COMPACT_ROW_DP
            CHAPTERS -> CHAPTER_ROW_DP
            THEMES -> THEME_ROW_DP
            COVERS, GRID -> COVER_ROW_DP
            CIRCLES -> CIRCLE_ROW_DP
            GENRES -> GENRE_ROW_DP
            GENRES_BIG -> GENRE_BIG_ROW_DP
            MEDIA_LIST -> MEDIA_LIST_CARD_DP + 8
            else -> avatarCard(mode)?.pitch ?: ROW_DP
        }

        private fun avatarCard(mode: String?): AvatarCard? = when (mode) {
            COMMENTS -> AvatarCard(COMMENT_DP, 10, 20, 14, 12, 36, 36, 2, false)
            POSTS -> AvatarCard(POST_DP, 12, 14, 16, 14, 40, 40, 2, true)
            NOTIFICATIONS -> AvatarCard(NOTIFICATION_DP, 8, 16, 12, 10, 48, 68, 1, false)
            PEOPLE -> AvatarCard(80, 8, 16, 12, 12, 56, 56, 0, false)
            else -> null
        }

        /** An episode card's distance from the edge of the list, inside the list's own padding. */
        const val EPISODE_SIDE_DP = 8

        val MODES
            get() = listOf(
                null, PAGE, EPISODE_GRID, EPISODE_COMPACT, CHAPTERS, THEMES, COVERS, ROWS, EXTENSIONS, COMMENTS, POSTS,
                NOTIFICATIONS, PEOPLE, CIRCLES, GRID, GENRES, GENRES_BIG, MEDIA_LIST, TITLES, LINES, TABS, AGENDA, FORM, ORDER,
            )

        /** [episodes] for chapters, which have no thumbnail grid. */
        fun chapters(style: Int): String = if (style == 1) EPISODE_COMPACT else CHAPTERS

        private const val PAGE = "page"
        private const val THEMES = "themes"
        private const val THEME_HEAD_DP = 108
        private const val THEME_ROW_DP = 101
        private const val EPISODE_GRID = "episode_grid"
        private const val EPISODE_GRID_ROW_DP = 112
        private const val EPISODE_COMPACT = "episode_compact"
        private const val EPISODE_COMPACT_ROW_DP = 80
        private const val CHAPTERS = "chapters"
        private const val CHAPTER_ROW_DP = 81
        private const val EXTENSIONS = "extensions"
        private const val EXTENSION_TOP_DP = 8
        private const val COMMENTS = "comments"
        private const val COMMENT_DP = 140
        private const val POSTS = "posts"
        private const val POST_DP = 164
        private const val NOTIFICATIONS = "notifications"
        private const val NOTIFICATION_DP = 92
        private const val PEOPLE = "people"
        private const val GENRES = "genres"
        private const val GENRE_ROW_DP = 60
        /** the Genres page: GenreAdapter makes its tiles 72dp tall */
        private const val GENRES_BIG = "genres_big"
        private const val GENRE_BIG_ROW_DP = 80
        private const val COVERS = "covers"
        private const val ROWS = "rows"
        private const val CIRCLES = "circles"
        private const val GRID = "grid"
        private const val MEDIA_LIST = "media_list"
        private val ON_CARD = setOf(PAGE, "order", MEDIA_LIST, "titles", EPISODE_GRID, "chapters", "themes", EXTENSIONS, "comments", "posts", "notifications", "people")
        private const val TITLES = "titles"
        private const val TITLE_COUNT = 4
        private const val TITLE_ROW_DP = 104
        private const val MEDIA_LIST_CARD_DP = 156
        private const val LINES = "lines"
        private const val TABS = "tabs"
        private const val AGENDA = "agenda"
        private const val FORM = "form"
        private const val FORM_DP = 560
        private const val ORDER = "order"
        private const val ORDER_BIG_DP = 108
        private const val ORDER_SMALL_DP = 80
        private val ORDER_PATTERN = listOf(false, true, true, false, true, true)
        private const val AGENDA_ROW_DP = 110
        private const val AGENDA_HEAD_DP = 56
        private const val LINE_DP = 30
        private const val LINE_COUNT = 10
        private const val CIRCLE_ROW_DP = 108
        private const val CARDS = 3
        private const val SOURCE_DP = 64
        private const val HEAD_DP = SOURCE_DP + 116
        private const val SWEEP_MS = 1400L
        private const val BAND = 0.6f
        private const val CARD_DP = 200
        private const val GAP_DP = 12
        private const val SIDE_DP = 16
        private const val THUMB_W_DP = 150
        private const val THUMB_H_DP = 100
        private const val COVER_W_DP = CoverSize.COVER_DP
        private const val COVER_H_DP = CoverSize.COVER_HEIGHT_DP
        private const val COVER_PITCH_DP = 114
        private const val COVER_ROW_DP = 240
        private const val ROW_DP = 72
        private const val ROW_COUNT = 4
    }
}
