package studio.bw.camera

import android.content.ContentResolver
import android.content.ContentValues
import android.content.res.Resources
import android.graphics.*
import android.net.Uri
import android.opengl.EGL14.*
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.provider.MediaStore.Images.Media
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.sqrt

private const val TILE = 1024

// Keep the EGL context on this worker thread for the entire export.
private fun <T> withSurface(block: () -> T): T {
    val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    check(eglInitialize(display, IntArray(1), 0, IntArray(1), 0))
    var context = EGL_NO_CONTEXT
    var surface = EGL_NO_SURFACE
    try {
        val spec = intArrayOf(
            EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, 0x40, // ES3
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE
        )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val count = IntArray(1)
        check(eglChooseConfig(display, spec, 0, configs, 0, 1, count, 0) && count[0] > 0)
        val config = checkNotNull(configs[0])
        context = eglCreateContext(display, config, EGL_NO_CONTEXT,
            intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE), 0)
        check(context != EGL_NO_CONTEXT)
        surface = eglCreatePbufferSurface(display, config,
            intArrayOf(EGL_WIDTH, TILE, EGL_HEIGHT, TILE, EGL_NONE), 0)
        check(surface != EGL_NO_SURFACE)
        check(eglMakeCurrent(display, surface, surface, context))
        return block()
    } finally {
        eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
        if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface)
        if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
        eglReleaseThread()
        eglTerminate(display)
    }
}

fun render(resources: Resources, source: Bitmap, frame: Frame, recipe: Recipe): Bitmap = withSurface {
    val program = MonoProgram(resources)
    val output = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
    val tile = Bitmap.createBitmap(TILE + 2, TILE + 2, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(tile)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val buffer = ByteBuffer.allocateDirect(TILE * TILE * 4).order(ByteOrder.nativeOrder())
    val pixels = IntArray(TILE * TILE)
    val w = frame.width.toFloat()
    val h = frame.height.toFloat()
    val src = listOf(frame.at(0f, 0f), frame.at(1f, 0f), frame.at(0f, 1f)).flatMap {
        listOf(it.x * source.width, it.y * source.height)
    }.toFloatArray()
    val transform = Matrix()
    check(transform.setPolyToPoly(src, 0, floatArrayOf(0f, 0f, w, 0f, 0f, h), 0, 3))
    val side = tile.width.toFloat()
    // The extra pixel on each edge lets sharpening sample across tile boundaries.
    for (y in 0 until frame.height step TILE) for (x in 0 until frame.width step TILE) {
        val tw = min(TILE, frame.width - x)
        val th = min(TILE, frame.height - y)
        canvas.drawColor(Color.BLACK)
        canvas.save()
        canvas.translate(1f - x, 1f - y)
        canvas.drawBitmap(source, transform, paint)
        canvas.restore()
        // Replicate only the outer edges of the source for a clamped texture.
        if (x == 0) canvas.drawBitmap(tile, Rect(1, 0, 2, th + 2), Rect(0, 0, 1, th + 2), null)
        if (y == 0) canvas.drawBitmap(tile, Rect(0, 1, tw + 2, 2), Rect(0, 0, tw + 2, 1), null)
        if (x + tw == frame.width) canvas.drawBitmap(tile, Rect(tw, 0, tw + 1, th + 2),
            Rect(tw + 1, 0, tw + 2, th + 2), null)
        if (y + th == frame.height) canvas.drawBitmap(tile, Rect(0, th, tw + 2, th + 1),
            Rect(0, th + 1, tw + 2, th + 2), null)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, tile, 0)
        val window = Frame((tw * .5f + 1) / side, (th * .5f + 1) / side,
            tw / side, th / side, 0, false, tw, th)
        program.draw(tw, th, window, recipe, false, x / w, y / h, tw / w, th / h)
        buffer.rewind()
        glReadPixels(0, 0, tw, th, GL_RGBA, GL_UNSIGNED_BYTE, buffer)
        check(glGetError() == GL_NO_ERROR)
        // R == G == B, so native little-endian ABGR is also ARGB.
        buffer.rewind()
        buffer.asIntBuffer().get(pixels, 0, tw * th)
        output.setPixels(pixels, 0, tw, 0, x, y, tw, th)
    }
    tile.recycle()
    output
}

fun loadPhoto(resolver: ContentResolver, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        val size = info.size
        val budget = min(24_000_000L, Runtime.getRuntime().maxMemory() / 16)
        val scale = sqrt(budget.toDouble() / (size.width.toLong() * size.height))
        if (scale < 1) decoder.setTargetSize((size.width * scale).toInt().coerceAtLeast(1),
            (size.height * scale).toInt().coerceAtLeast(1))
    }

fun saveJpeg(resolver: ContentResolver, bitmap: Bitmap): Uri {
    val values = ContentValues().apply {
        put(Media.DISPLAY_NAME, "BW_${System.currentTimeMillis()}.jpg")
        put(Media.MIME_TYPE, "image/jpeg")
        put(Media.RELATIVE_PATH, "Pictures/BW")
        put(Media.IS_PENDING, 1)
    }
    val uri = checkNotNull(resolver.insert(Media.EXTERNAL_CONTENT_URI, values))
    try {
        checkNotNull(resolver.openOutputStream(uri)).use {
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it))
        }
        values.clear()
        values.put(Media.IS_PENDING, 0)
        check(resolver.update(uri, values, null, null) == 1)
        return uri
    } catch (failure: Throwable) {
        resolver.delete(uri, null, null)
        throw failure
    }
}
