package ani.dantotsu.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.withContext
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader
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
        value = softly(request, context)
    }
    Canvas(modifier) {
        val image = colors ?: return@Canvas
        if (size.isEmpty()) return@Canvas
        val shader = RuntimeShaderBuilder(effect).apply {
            child("picture", image.filling(size))
            if (sideways) uniform("end", size.width, 0f) else uniform("end", 0f, size.height)
            uniform("strength", strength)
            uniform("left", left)
            uniform("saturation", saturation)
            uniform("light", light)
        }.makeShader()
        drawContext.canvas.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), Paint().also { it.shader = shader })
    }
}

/**
 * Two soft pictures over the page's own colour, one turning into the other. All of it is worked out here and comes out solid: as layers
 * that let something through, each would be rounded on its own, and dark colours fall into stripes then.
 */
private val glow by lazy {
    RuntimeEffect.makeForShader(
        """
        uniform shader before;
        uniform shader after;
        uniform float2 there;
        uniform float turned;
        uniform float height;
        uniform float strength;
        uniform float light;
        uniform float3 page;
        float3 over(float3 color, float alpha) {
            color = clamp(mix(float3(dot(color, float3(0.213, 0.715, 0.072))), color, 1.5), 0.0, 1.0) * light;
            return mix(page, color, alpha);
        }
        $GRAIN
        half4 main(float2 at) {
            float alpha = strength * mix(1.0, 0.35, clamp(at.y / height, 0.0, 1.0));
            float3 color = mix(over(before.eval(at).rgb, alpha * there.x), over(after.eval(at).rgb, alpha * there.y), turned);
            return half4(half3(clamp(color + grain(at) / 255.0, 0.0, 1.0)), 1.0);
        }
        """.trimIndent(),
    )
}

/** What is rounded off goes to some of the points instead, different ones for each colour. */
private const val GRAIN = """
        float3 grain(float2 at) {
            float3 along = floor(at.x) + float3(0.0, 47.0, 101.0);
            return fract(52.9829189 * fract(along * 0.06711056 + floor(at.y) * 0.00583715)) - 0.5;
        }
"""

/** How long one picture's colours take to become the next one's. */
private const val TURN_MS = 900

/**
 * The colours of a picture, spread softly behind the page and strongest at its top. Glass has something to show then. A pale picture would
 * only make the page grey and hard to read, so the colours are strengthened and, in the dark theme, kept dark.
 */
@Composable
fun Glow(address: String?, modifier: Modifier = Modifier) {
    val page = MaterialTheme.colorScheme.surface
    val dark = page.luminance() < 0.5f
    val context = LocalPlatformContext.current
    val wanted by rememberUpdatedState(address?.let { it to picture(it, 64, 64) })
    var before by remember { mutableStateOf<Image?>(null) }
    var after by remember { mutableStateOf<Image?>(null) }
    val turned = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        // One after the other: what comes up while the colours still turn waits for them, and only the newest does.
        snapshotFlow { wanted }.distinctUntilChangedBy { it?.first }.conflate().collect { one ->
            val next = one?.let { softly(it.second, context) }
            if (next == null && after == null) return@collect
            before = after
            turned.snapTo(0f)
            after = next
            turned.animateTo(1f, tween(TURN_MS))
        }
    }
    Canvas(modifier.fillMaxSize()) {
        if (size.isEmpty()) return@Canvas
        val shader = RuntimeShaderBuilder(glow).apply {
            child("before", before?.filling(size) ?: Shader.makeColor(0))
            child("after", after?.filling(size) ?: Shader.makeColor(0))
            uniform("there", if (before == null) 0f else 1f, if (after == null) 0f else 1f)
            uniform("turned", turned.value)
            uniform("height", size.height)
            uniform("strength", if (dark) 0.34f else 0.2f)
            uniform("light", if (dark) 0.5f else 1f)
            uniform("page", page.red, page.green, page.blue)
        }.makeShader()
        drawContext.canvas.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), Paint().also { it.shader = shader })
    }
}

/** A small picture of the same colours, as a PNG, for what the system draws below its glass. */
internal suspend fun glassGround(picture: ImageRequest?, context: PlatformContext, page: Color): ByteArray {
    val soft = picture?.let { softly(it, context) }
    return withContext(Dispatchers.Default) {
        val size = Size(240f, 156f)
        val dark = page.luminance() < 0.5f
        val shader = RuntimeShaderBuilder(glow).apply {
            child("before", Shader.makeColor(0))
            child("after", soft?.filling(size) ?: Shader.makeColor(0))
            uniform("there", 0f, if (soft == null) 0f else 1f)
            uniform("turned", 1f)
            uniform("height", size.height)
            uniform("strength", if (dark) 0.5f else 0.35f)
            uniform("light", if (dark) 0.5f else 1f)
            uniform("page", page.red, page.green, page.blue)
        }.makeShader()
        Surface.makeRasterN32Premul(size.width.toInt(), size.height.toInt()).use { surface ->
            surface.canvas.drawRect(Rect.makeWH(size.width, size.height), Paint().also { it.shader = shader })
            surface.makeImageSnapshot().use { checkNotNull(it.encodeToData()).bytes }
        }
    }
}

/** The picture itself, small: the glass over it blurs it anyway. */
internal suspend fun smallPicture(request: ImageRequest, context: PlatformContext): ByteArray? = withContext(Dispatchers.Default) {
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.let { Image.makeFromBitmap(it).encodeToData()?.bytes }
}

private val wash by lazy {
    RuntimeEffect.makeForShader(
        """
        uniform float3 color;
        uniform float strength;
        uniform float height;
        $GRAIN
        half4 main(float2 at) {
            float alpha = strength * clamp(1.0 - at.y / height, 0.0, 1.0);
            return half4(half3(clamp(color * alpha + grain(at) / 255.0, 0.0, alpha)), half(alpha));
        }
        """.trimIndent(),
    )
}

/** A thin [color] that runs out towards the bottom, without stripes. Only right when nothing around it is a layer of its own. */
fun DrawScope.washDown(color: Color, strength: Float) {
    if (size.isEmpty()) return
    val shader = RuntimeShaderBuilder(wash).apply {
        uniform("color", color.red, color.green, color.blue)
        uniform("strength", strength)
        uniform("height", size.height)
    }.makeShader()
    drawContext.canvas.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), Paint().also { it.shader = shader })
}

private suspend fun softly(request: ImageRequest, context: PlatformContext): Image? = withContext(Dispatchers.Default) {
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()?.let { softened(Image.makeFromBitmap(it)) }
}

/** Fills the place and is cut at the sides, as other pictures. */
private fun Image.filling(size: Size): Shader {
    val scale = max(size.width / width, size.height / height)
    val place = Matrix33.makeTranslate((size.width - width * scale) / 2, (size.height - height * scale) / 2).makeConcat(Matrix33.makeScale(scale))
    // The softest of the curves: it has no corner anywhere.
    return makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, CubicResampler(1f, 0f), place)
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
