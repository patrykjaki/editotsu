package ani.dantotsu.linux

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import org.gnome.gdk.GLContext
import org.gnome.gdk.GLTextureBuilder
import org.gnome.gdk.MemoryFormat
import org.gnome.gdk.MemoryTexture
import org.gnome.gdk.Surface as Window
import org.gnome.gdk.Texture
import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.GLAssembledInterface
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceColorFormat
import org.jetbrains.skia.SurfaceOrigin
import org.jetbrains.skia.makeGLWithInterface

/** So many pictures GTK may still be busy with after it was given newer ones. */
const val KEPT = 3

/** Turns what [paint] draws into a picture GTK can show. */
interface Painter {
    val name: String
    fun paint(width: Int, height: Int, paint: (Canvas) -> Unit): Texture
}

/** With the processor: always works, but slowly for a big window. */
class PlainPainter(why: String) : Painter {
    override val name = "processor ($why)"
    private var bitmap = Bitmap()

    override fun paint(width: Int, height: Int, paint: (Canvas) -> Unit): Texture {
        if (bitmap.width != width || bitmap.height != height) {
            bitmap.close()
            bitmap = Bitmap().apply { allocPixels(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL)) }
        }
        bitmap.erase(0)
        Canvas(bitmap).use(paint)
        val row = width * 4
        return MemoryTexture(width, height, MemoryFormat.R8G8B8A8_PREMULTIPLIED, checkNotNull(bitmap.readPixels()), row.toLong())
    }
}

/**
 * With the graphics chip, in a context of GTK's own. Skia looks for the driver through GLX, but GTK uses EGL under Wayland (and
 * mostly under X11 too), so Skia is told where the functions are.
 */
class ChipPainter(window: Window) : Painter {
    private val linker = Linker.nativeLinker()
    private val arena = Arena.global()
    private val context: GLContext = window.createGlContext().apply { check(realize()) { "GTK has no OpenGL" }; makeCurrent() }
    private val egl = library("libEGL.so.1")?.takeIf { call(it.findOrThrow("eglGetCurrentContext"), ADDRESS) != MemorySegment.NULL }
    private val find: MethodHandle = linker.downcallHandle(
        egl?.findOrThrow("eglGetProcAddress") ?: checkNotNull(library("libGL.so.1")) { "neither EGL nor GLX" }.findOrThrow("glXGetProcAddressARB"),
        FunctionDescriptor.of(ADDRESS, ADDRESS),
    )
    private val skia: DirectContext

    init {
        val asked = MethodHandles.lookup().bind(this, "function", MethodType.methodType(MemorySegment::class.java, MemorySegment::class.java, MemorySegment::class.java))
        val stub = linker.upcallStub(asked, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS), arena)
        skia = DirectContext.makeGLWithInterface(GLAssembledInterface.createFromNativePointers(0, stub.address()))
    }

    private fun function(ignored: MemorySegment, name: MemorySegment): MemorySegment = find.invokeWithArguments(name) as MemorySegment

    private fun library(name: String) = runCatching { SymbolLookup.libraryLookup(name, arena) }.getOrNull()
    private fun call(address: MemorySegment, returns: java.lang.foreign.MemoryLayout) = linker.downcallHandle(address, FunctionDescriptor.of(returns)).invokeWithArguments()

    private fun gl(name: String, returns: java.lang.foreign.MemoryLayout?, vararg takes: java.lang.foreign.MemoryLayout): MethodHandle {
        val address = find.invokeWithArguments(arena.allocateFrom(name)) as MemorySegment
        check(address != MemorySegment.NULL) { "$name is missing" }
        return linker.downcallHandle(address, if (returns == null) FunctionDescriptor.ofVoid(*takes) else FunctionDescriptor.of(returns, *takes))
    }

    private val genTextures = gl("glGenTextures", null, JAVA_INT, ADDRESS)
    private val bindTexture = gl("glBindTexture", null, JAVA_INT, JAVA_INT)
    private val texImage = gl("glTexImage2D", null, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS)
    private val texParameter = gl("glTexParameteri", null, JAVA_INT, JAVA_INT, JAVA_INT)
    private val deleteTextures = gl("glDeleteTextures", null, JAVA_INT, ADDRESS)
    private val genFramebuffers = gl("glGenFramebuffers", null, JAVA_INT, ADDRESS)
    private val bindFramebuffer = gl("glBindFramebuffer", null, JAVA_INT, JAVA_INT)
    private val framebufferTexture = gl("glFramebufferTexture2D", null, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT)
    private val checkFramebuffer = gl("glCheckFramebufferStatus", JAVA_INT, JAVA_INT)
    private val deleteFramebuffers = gl("glDeleteFramebuffers", null, JAVA_INT, ADDRESS)
    private val genRenderbuffers = gl("glGenRenderbuffers", null, JAVA_INT, ADDRESS)
    private val bindRenderbuffer = gl("glBindRenderbuffer", null, JAVA_INT, JAVA_INT)
    private val renderbufferStorage = gl("glRenderbufferStorage", null, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT)
    private val framebufferRenderbuffer = gl("glFramebufferRenderbuffer", null, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT)
    private val deleteRenderbuffers = gl("glDeleteRenderbuffers", null, JAVA_INT, ADDRESS)
    private val fence = gl("glFenceSync", ADDRESS, JAVA_INT, JAVA_INT)
    private val deleteSync = gl("glDeleteSync", null, ADDRESS)
    private val flush = gl("glFlush", null)
    private val one = arena.allocate(JAVA_INT)

    override val name = run {
        fun text(what: Int) = (gl("glGetString", ADDRESS, JAVA_INT).invokeWithArguments(what) as MemorySegment).reinterpret(512).getString(0)
        "graphics chip, ${if (egl != null) "EGL" else "GLX"}, ${text(0x1F01)}, ${text(0x1F02)}"
    }

    private fun made(maker: MethodHandle): Int { maker.invokeWithArguments(1, one); return one.get(JAVA_INT, 0) }
    private fun drop(dropper: MethodHandle, id: Int) { one.set(JAVA_INT, 0, id); dropper.invokeWithArguments(1, one) }

    /** GTK shows a picture without copying it, so a few of them take turns. */
    private inner class Sheet(val width: Int, val height: Int) {
        val texture = made(genTextures)
        val frame = made(genFramebuffers)
        val stencil = made(genRenderbuffers)
        val surface: Surface
        private val target: BackendRenderTarget
        var painted = 0L
        var sync: MemorySegment = MemorySegment.NULL

        init {
            bindTexture.invokeWithArguments(TEXTURE, texture)
            texImage.invokeWithArguments(TEXTURE, 0, RGBA8, width, height, 0, 0x1908, 0x1401, MemorySegment.NULL)
            texParameter.invokeWithArguments(TEXTURE, 0x2801, 0x2601)
            texParameter.invokeWithArguments(TEXTURE, 0x2800, 0x2601)
            bindFramebuffer.invokeWithArguments(FRAMEBUFFER, frame)
            framebufferTexture.invokeWithArguments(FRAMEBUFFER, 0x8CE0, TEXTURE, texture, 0)
            bindRenderbuffer.invokeWithArguments(RENDERBUFFER, stencil)
            renderbufferStorage.invokeWithArguments(RENDERBUFFER, 0x88F0, width, height)
            framebufferRenderbuffer.invokeWithArguments(FRAMEBUFFER, 0x821A, RENDERBUFFER, stencil)
            val state = checkFramebuffer.invokeWithArguments(FRAMEBUFFER) as Int
            check(state == 0x8CD5) { "the picture can't be drawn to: ${state.toString(16)}" }
            target = BackendRenderTarget.makeGL(width, height, 0, 8, frame, RGBA8)
            surface = checkNotNull(Surface.makeFromBackendRenderTarget(skia, target, SurfaceOrigin.TOP_LEFT, SurfaceColorFormat.RGBA_8888, ColorSpace.sRGB)) { "Skia can't draw to the picture" }
        }

        fun free() {
            surface.close()
            target.close()
            if (sync != MemorySegment.NULL) deleteSync.invokeWithArguments(sync)
            drop(deleteFramebuffers, frame)
            drop(deleteRenderbuffers, stencil)
            drop(deleteTextures, texture)
        }
    }

    private val sheets = mutableListOf<Sheet>()
    private var count = 0L

    override fun paint(width: Int, height: Int, paint: (Canvas) -> Unit): Texture {
        context.makeCurrent()
        // Others were busy with this context's state in between.
        skia.resetAll()
        count++
        fun Sheet.isFree() = count - painted > KEPT
        sheets.removeAll { sheet -> (sheet.isFree() && (sheet.width != width || sheet.height != height)).also { if (it) sheet.free() } }
        val sheet = sheets.find { it.isFree() } ?: Sheet(width, height).also { sheets += it; skia.resetAll() }
        sheet.surface.canvas.clear(0)
        paint(sheet.surface.canvas)
        skia.flush()
        if (sheet.sync != MemorySegment.NULL) deleteSync.invokeWithArguments(sheet.sync)
        // GTK waits for this before it shows the picture.
        sheet.sync = fence.invokeWithArguments(0x9117, 0) as MemorySegment
        flush.invokeWithArguments()
        sheet.painted = count
        return GLTextureBuilder().apply {
            // Without its class it would be the builder's own, which is still empty.
            setContext(this@ChipPainter.context)
            setId(sheet.texture)
            setWidth(width)
            setHeight(height)
            setFormat(MemoryFormat.R8G8B8A8_PREMULTIPLIED)
            setSync(sheet.sync)
        }.build(null, null)
    }

    private companion object {
        const val TEXTURE = 0x0DE1
        const val FRAMEBUFFER = 0x8D40
        const val RENDERBUFFER = 0x8D41
        const val RGBA8 = 0x8058
    }
}
