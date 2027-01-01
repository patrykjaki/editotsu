package ani.dantotsu.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import ani.dantotsu.R

private val KNOWN = listOf(0xFFFFFFFF, 0xFFFFE066, 0xFFFFB300, 0xFFFF6B6B, 0xFFF48FB1, 0xFFB388FF, 0xFF82B1FF, 0xFF80DEEA, 0xFF000000).map { Color(it) }

fun Modifier.squares(): Modifier = drawBehind {
    val one = 6.dp.toPx()
    drawRect(Color.White)
    for (x in 0..(size.width / one).toInt()) for (y in 0..(size.height / one).toInt()) if ((x + y) % 2 == 1) drawRect(Color(0xFFC8C8C8), Offset(x * one, y * one), Size(one, one))
}

/** A colour from a field, by its number, or one of a few. [clear]: also how much shows through. It counts once it is confirmed. */
@Composable
fun ColourSheet(title: String, from: Color, clear: Boolean, close: () -> Unit, choose: (Color) -> Unit) {
    val sheet = rememberSheet(close)
    val start = remember { FloatArray(3).also { java.awt.Color.RGBtoHSB((from.red * 255).toInt(), (from.green * 255).toInt(), (from.blue * 255).toInt(), it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var strong by remember { mutableFloatStateOf(start[1]) }
    var light by remember { mutableFloatStateOf(start[2]) }
    var solid by remember { mutableFloatStateOf(from.alpha) }
    val color = Color.hsv(hue.coerceIn(0f, 1f) * 360f % 360f, strong, light, solid)
    fun written(of: Color) = "%08X".format(of.toArgb()).drop(if (clear) 0 else 2)
    var typed by remember { mutableStateOf<String?>(null) }
    fun take(new: Color) {
        val parts = java.awt.Color.RGBtoHSB((new.red * 255).toInt(), (new.green * 255).toInt(), (new.blue * 255).toInt(), null)
        hue = parts[0]; strong = parts[1]; light = parts[2]; solid = new.alpha
    }
    Sheet(sheet, {}, widest = 400.dp) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Box(Modifier.size(40.dp).clip(CircleShape).squares().background(color))
        }
        val shape = cardShape(14.dp)
        Canvas(Modifier.fillMaxWidth().height(180.dp).clip(shape).pulls { x, y -> strong = x; light = 1f - y; typed = null }) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue * 360f % 360f, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            handle(Offset(size.width * strong, size.height * (1f - light)), color.copy(alpha = 1f))
        }
        Strip({ drawRect(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) })) }, hue, Color.hsv(hue * 360f % 360f, 1f, 1f)) { hue = it.coerceAtMost(0.999f); typed = null }
        if (clear) Strip({ drawRect(Brush.horizontalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = 1f)))) }, solid, color, Modifier.squares()) { solid = it; typed = null }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            KNOWN.forEach { known -> Dot(known, "#${written(known)}") { take(known.copy(alpha = if (clear && solid > 0f) solid else 1f)); typed = null } }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            SmallField(typed ?: written(color), if (clear) "AARRGGBB" else "RRGGBB", Modifier.width(150.dp), Icons.Palette) { words ->
                val number = words.filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' }.take(8).uppercase()
                typed = number
                if (number.length == 6) take(Color(0xFF000000 or number.toLong(16))) else if (number.length == 8 && clear) take(Color(number.toLong(16)))
            }
            Box(Modifier.weight(1f))
            Capsule(text(R.string.cancel), true) { sheet.leave() }
            Capsule(text(R.string.ok), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { choose(color); sheet.leave() }
        }
    }
}

@Composable
private fun Strip(draw: DrawScope.() -> Unit, at: Float, color: Color, under: Modifier = Modifier, set: (Float) -> Unit) = Box(Modifier.fillMaxWidth().height(28.dp).pulls { x, _ -> set(x) }, Alignment.Center) {
    Box(Modifier.fillMaxWidth().height(16.dp).clip(CAPSULE).then(under).drawBehind(draw))
    Canvas(Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 10.dp)) { handle(Offset(size.width * at, center.y), color) }
}

private fun DrawScope.handle(at: Offset, color: Color) {
    drawCircle(Color.Black.copy(alpha = 0.45f), 11.dp.toPx(), at)
    drawCircle(Color.White, 10.dp.toPx(), at)
    drawCircle(color.copy(alpha = 1f), 7.dp.toPx(), at)
}

/** Where the mouse is while it is held, from 0 to 1 each way; it may leave the field. */
private fun Modifier.pulls(to: (Float, Float) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        var at = awaitFirstDown()
        while (true) {
            to((at.position.x / size.width).coerceIn(0f, 1f), (at.position.y / size.height).coerceIn(0f, 1f))
            at.consume()
            at = awaitPointerEvent().changes.first()
            if (!at.pressed) break
        }
    }
}
