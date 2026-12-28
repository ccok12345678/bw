package studio.bw.camera

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20.*
import android.opengl.GLES30.GL_UNPACK_ROW_LENGTH
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.Build
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.min

data class Display(
    val image: Bitmap?, val crop: Crop, val mirror: Boolean,
    val recipe: Recipe, val samples: List<Recipe>
)

class Viewfinder(context: Context) : GLSurfaceView(context), GLSurfaceView.Renderer {
    var onSamples: (List<Bitmap>) -> Unit = {}
    var onFailure: () -> Unit = {}
    @Volatile var frame: Frame? = null
        private set
    @Volatile private var renderState: Display? = null
    private var shader: MonoProgram? = null
    private var viewW = 0
    private var viewH = 0
    private var texW = 0
    private var texH = 0
    private var uploadBuffer: ByteBuffer? = null
    private var angle = 0
    private var loaded: Bitmap? = null
    private var previous = emptyList<Recipe>()
    private var lastSamples = 0L
    private val thumbnailBuffer = ByteBuffer.allocateDirect(96 * 96 * 4)
    private val lock = Any()
    private var pending: ImageProxy? = null
    private var active = true

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun update(next: Display) {
        if (next != renderState) {
            renderState = next
            requestRender()
        }
    }

    fun submit(image: ImageProxy) {
        synchronized(lock) {
            if (!active) {
                image.close()
                return
            }
            pending?.close()
            pending = image
        }
        requestRender()
    }

    private fun stopFrames() {
        synchronized(lock) {
            active = false
            pending?.close()
            pending = null
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        synchronized(lock) { active = true }
    }

    override fun onDetachedFromWindow() {
        stopFrames()
        super.onDetachedFromWindow()
    }

    override fun onPause() {
        stopFrames()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        synchronized(lock) { active = true }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        texW = 0
        texH = 0
        loaded = null
        shader = runCatching { MonoProgram(resources) }.getOrElse {
            post { onFailure() }
            null
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width
        viewH = height
    }

    private fun upload(image: ImageProxy) {
        val plane = image.planes[0]
        val source = plane.buffer
        source.rewind()
        // The emulator's GL driver can hang on camera-backed buffers during surface teardown.
        val bytes = if (Build.HARDWARE == "ranchu") {
            val buffer = uploadBuffer?.takeIf { it.capacity() >= source.remaining() }
                ?: ByteBuffer.allocateDirect(source.remaining()).also { uploadBuffer = it }
            buffer.clear()
            buffer.put(source)
            buffer.flip()
        } else source
        angle = image.imageInfo.rotationDegrees
        glPixelStorei(GL_UNPACK_ROW_LENGTH, plane.rowStride / 4)
        if (texW != image.width || texH != image.height || loaded != null) {
            texW = image.width
            texH = image.height
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, texW, texH, 0, GL_RGBA, GL_UNSIGNED_BYTE, bytes)
            loaded = null
        } else {
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, texW, texH, GL_RGBA, GL_UNSIGNED_BYTE, bytes)
        }
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        val image = synchronized(lock) { pending.also { pending = null } }
        val state = renderState
        val program = shader
        if (state == null || program == null || viewW == 0 || viewH == 0) {
            image?.close()
            return
        }
        try {
            if (state.image != null && loaded !== state.image) {
                GLUtils.texImage2D(GL_TEXTURE_2D, 0, state.image, 0)
                texW = state.image.width
                texH = state.image.height
                loaded = state.image
            } else if (image != null && state.image == null) {
                upload(image)
            }
        } finally {
            image?.close()
        }
        if (texW == 0) return
        val crop = if (state.image == null) state.crop.copy(rotation = angle) else state.crop
        val current = crop.frame(texW, texH, state.mirror, viewW.toFloat() / viewH)
        frame = current
        // Render the small swatches before the full frame overwrites the back buffer.
        val now = SystemClock.elapsedRealtime()
        if (state.samples.isNotEmpty() && (previous != state.samples || now - lastSamples > 1200)) {
            val size = min(96, min(viewW, viewH))
            val square = crop.frame(texW, texH, state.mirror, 1f)
            val samples = state.samples.map {
                program.draw(size, size, square, it, false)
                thumbnailBuffer.rewind()
                glReadPixels(0, 0, size, size, GL_RGBA, GL_UNSIGNED_BYTE, thumbnailBuffer)
                thumbnailBuffer.rewind()
                Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                    copyPixelsFromBuffer(thumbnailBuffer)
                }
            }
            lastSamples = now
            post { onSamples(samples) }
        }
        previous = state.samples
        program.draw(viewW, viewH, current, state.recipe, true)
    }
}
