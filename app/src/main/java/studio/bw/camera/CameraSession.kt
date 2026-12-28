package studio.bw.camera

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Shot(val image: Bitmap, val rotation: Int, val mirror: Boolean)

class CameraSession {
    var camera by mutableStateOf<Camera?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var canFlip by mutableStateOf(false)
        private set
    var front by mutableStateOf(false)
        private set
    var zoom by mutableStateOf(1f)
        private set
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var capture: ImageCapture? = null
    private var generation = 0

    fun bind(context: Context, owner: LifecycleOwner, view: Viewfinder, preferFront: Boolean) {
        val token = ++generation
        failed = false
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (token != generation) return@addListener
            try {
                val source = future.get()
                provider = source
                val hasBack = source.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                val hasFront = source.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                canFlip = hasBack && hasFront
                val useFront = (preferFront && hasFront) || !hasBack
                if (front != useFront) zoom = 1f
                front = useFront
                val lens = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val rotation = view.display?.rotation ?: android.view.Surface.ROTATION_0
                val sizes = ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(
                        Size(960, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )).build()
                val frames = ImageAnalysis.Builder()
                    .setResolutionSelector(sizes)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setTargetRotation(rotation)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                frames.setAnalyzer(context.mainExecutor) { image ->
                    if (token == generation) view.submit(image) else image.close()
                }
                analysis = frames
                val still = ImageCapture.Builder()
                    .setTargetRotation(rotation)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                capture = still
                camera = source.bindToLifecycle(owner, lens, frames, still)
                // The camera is released during photo review. Restore zoom on the same lens.
                if (zoom != 1f) zoomBy(1f)
            } catch (_: Exception) {
                failed = true
            }
        }, context.mainExecutor)
    }

    fun clearFailure() { failed = false }

    fun unbind() {
        generation++
        analysis?.clearAnalyzer()
        provider?.unbind(*listOfNotNull(analysis, capture).toTypedArray())
        camera = null
        capture = null
        analysis = null
        provider = null
    }

    fun focus(point: Point) {
        val active = camera ?: return
        val factory = SurfaceOrientedMeteringPointFactory(1f, 1f, analysis ?: return)
        val target = factory.createPoint(point.x, point.y)
        active.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(target).build())
    }

    fun zoomBy(scale: Float) {
        val active = camera ?: return
        val bounds = active.cameraInfo.zoomState.value ?: return
        zoom = (zoom * scale).coerceIn(bounds.minZoomRatio, bounds.maxZoomRatio)
        active.cameraControl.setZoomRatio(zoom)
    }

    suspend fun shoot(flash: Boolean): Shot {
        val still = checkNotNull(capture)
        val mirror = front
        still.flashMode = if (flash && camera?.cameraInfo?.hasFlashUnit() == true)
            ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        return suspendCancellableCoroutine { cont ->
            still.takePicture(Dispatchers.IO.asExecutor(), object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        if (cont.isActive) cont.resume(Shot(image.toBitmap(), image.imageInfo.rotationDegrees, mirror))
                    } catch (failure: OutOfMemoryError) {
                        cont.resumeWithException(failure)
                    } catch (failure: Exception) {
                        cont.resumeWithException(failure)
                    } finally {
                        image.close()
                    }
                }
                override fun onError(exception: ImageCaptureException) {
                    cont.resumeWithException(exception)
                }
            })
        }
    }
}
