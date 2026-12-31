package ani.dantotsu.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Surface

/** So few points across that only the colours are left. */
private const val POINTS = 32

/**
 * Colours are worked out finer than the screen shows them, and each point is rounded a little differently: a dark, wide
 * gradient would otherwise fall into stripes.
 */
private val effect by lazy {
    RuntimeEffect.makeForShader(
        """
        uniform shader picture;
        uniform float2 end;
        uniform float strength;
        uniform float left;
        uniform float saturation;
        uniform float light;
        half4 main(float2 at) {
            float3 color = picture.eval(at).rgb;
            color = clamp(mix(float3(dot(color, float3(0.213, 0.715, 0.072))), color, saturation), 0.0, 1.0) * light;
            float way = clamp(dot(at, end) / dot(end, end), 0.0, 1.0);
            float alpha = strength * mix(1.0, left, way);
            float grain = fract(52.9829189 * fract(dot(floor(at), float2(0.06711056, 0.00583715)))) - 0.5;
            return half4(half3(clamp(color * alpha + grain / 255.0, 0.0, alpha)), half(alpha));
        }
        """.trimIndent(),
    )
}

private const val STEPS = 5

private val fade by lazy {
    RuntimeEffect.makeForShader(
        """
        uniform float height;
        uniform float at[$STEPS];
        uniform float left[$STEPS];
        half4 main(float2 place) {
            float y = place.y / height;
            float alpha = left[0];
            for (int i = 1; i < $STEPS; i++) {
                if (y >= at[i - 1] && at[i] > at[i - 1]) alpha = mix(left[i - 1], left[i], clamp((y - at[i - 1]) / (at[i] - at[i - 1]), 0.0, 1.0));
            }
            float grain = fract(52.9829189 * fract(dot(floor(place), float2(0.06711056, 0.00583715)))) - 0.5;
            // More than one step of the screen, as a dark picture takes only a part of it.
            return half4(0.0, 0.0, 0.0, half(clamp(alpha + grain * 4.0 / 255.0, 0.0, 1.0)));
        }
        """.trimIndent(),
    )
}

/** For the layer of a picture: how much is left of it from top to bottom, without stripes on dark ones. */
fun fadePaint(height: Float, strength: List<Pair<Float, Float>>): Paint {
    require(strength.size <= STEPS)
    val all = strength + List(STEPS - strength.size) { strength.last() }
    val mask = RuntimeShaderBuilder(fade).apply {
        uniform("height", height)
        uniform("at", all.map { it.first }.toFloatArray())
        uniform("left", all.map { it.second }.toFloatArray())
    }.makeShader()
    return Paint().apply {
        shader = mask
        blendMode = BlendMode.DST_IN
    }
}

/**
 * Only the colours of a picture, spread softly over the whole place. [left] of the [strength] remains at the far end: the bottom, or the
 * right side with [sideways]. A usual blur of this size shows squares, because it stretches a small copy in straight steps.
 */
@Composable
fun SoftColors(
    address: String?, modifier: Modifier, strength: Float, left: Float, sideways: Boolean = false, saturation: Float = 1f, light: Float = 1f,
) {
    val context = LocalPlatformContext.current
    val request = picture(address, 64, 64)
    val colors by produceState<Image?>(null, address) {
        value = withContext(Dispatchers.Default) {
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.let { softened(Image.makeFromBitmap(it)) }
        }
    }
    Canvas(modifier) {
        val image = colors ?: return@Canvas
        if (size.isEmpty()) return@Canvas
        // Fills the place and is cut at the sides, as other pictures.
        val scale = max(size.width / image.width, size.height / image.height)
        val place = Matrix33.makeTranslate((size.width - image.width * scale) / 2, (size.height - image.height * scale) / 2)
            .makeConcat(Matrix33.makeScale(scale))
        val shader = RuntimeShaderBuilder(effect).apply {
            // The softest of the curves: it has no corner anywhere.
            child("picture", image.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, CubicResampler(1f, 0f), place))
            if (sideways) uniform("end", size.width, 0f) else uniform("end", 0f, size.height)
            uniform("strength", strength)
            uniform("left", left)
            uniform("saturation", saturation)
            uniform("light", light)
        }.makeShader()
        drawContext.canvas.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), Paint().also { it.shader = shader })
    }
}

private fun softened(picture: Image): Image {
    val height = (POINTS * picture.height / picture.width.toFloat()).roundToInt().coerceIn(8, 2 * POINTS)
    val surface = Surface.makeRasterN32Premul(POINTS, height)
    val soft = Paint().apply { imageFilter = ImageFilter.makeBlur(1.6f, 1.6f, FilterTileMode.CLAMP) }
    surface.canvas.drawImageRect(
        picture, Rect.makeWH(picture.width.toFloat(), picture.height.toFloat()), Rect.makeWH(POINTS.toFloat(), height.toFloat()),
        FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), soft, true,
    )
    return surface.makeImageSnapshot()
}
