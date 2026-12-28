package studio.bw.camera

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

@Composable
fun Finder(model: StudioModel, session: CameraSession, landscape: Boolean, open: Boolean,
           tab: Int, setOpen: (Boolean) -> Unit, hint: (Int) -> Unit, samples: (List<Bitmap>) -> Unit) {
    val photo = model.photo
    val review = model.review
    val state = model.settings
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { Viewfinder(context) }
    val cropping = open && tab == 2 && model.editor != null
    var focus by remember { mutableStateOf<Offset?>(null) }
    val crop = photo?.crop ?: Crop(state.format)
    val ratio = if (photo != null) {
        val frame = crop.frame(photo.source.width, photo.source.height)
        frame.width.toFloat() / frame.height
    } else state.format.aspect(landscape)
    val display = Display(photo?.preview, crop, photo?.mirror ?: session.front, review?.recipe ?: state.recipe,
        if (open && tab == 0) state.recipes else emptyList())

    DisposableEffect(view, owner) {
        view.onSamples = samples
        view.onFailure = { model.message = R.string.graphics_error }
        if (photo == null) session.bind(context, owner, view, model.front)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            view.onSamples = {}
            view.onFailure = {}
            owner.lifecycle.removeObserver(observer)
            if (photo == null) session.unbind()
        }
    }
    LaunchedEffect(focus) {
        if (focus != null) {
            delay(1100)
            focus = null
        }
    }
    Box(Modifier.aspectRatio(ratio)) {
        AndroidView(factory = { view }, modifier = Modifier.matchParentSize(), update = { it.update(display) })
        if (review != null) {
            val label = stringResource(R.string.shot_preview)
            Box(Modifier.matchParentSize().semantics { contentDescription = label }
                .clickable(interactionSource = null, indication = null,
                    onClickLabel = stringResource(R.string.back_to_camera), onClick = model::dismissReview))
            return@Box
        }
        Canvas(Modifier.matchParentSize().pointerInput(cropping, view) {
            val threshold = 40.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                var delta = Offset.Zero
                var moved = false
                var pinch = false
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size > 1) pinch = true
                    val shift = event.calculatePan()
                    delta += shift
                    if (delta.getDistance() > viewConfiguration.touchSlop) moved = true
                    val zoom = event.calculateZoom()
                    if (cropping) {
                        model.editor?.let {
                            val x = (if (it.mirror) -shift.x else shift.x) / size.width
                            model.updateCrop(it.crop.pan(it.source.width, it.source.height, x, shift.y / size.height, zoom))
                        }
                    } else if (pinch && photo == null && zoom != 1f) {
                        session.zoomBy(zoom)
                    }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                if (!pinch && !cropping) {
                    when {
                        abs(delta.y) > threshold && abs(delta.y) > abs(delta.x) -> setOpen(delta.y < 0)
                        abs(delta.x) > threshold -> {
                            val current = model.settings
                            model.settings = current.choose(current.index + if (delta.x < 0) 1 else -1)
                            hint(model.settings.index)
                        }
                        !moved && photo == null -> view.frame?.let { frame ->
                            focus = down.position
                            session.focus(frame.at(down.position.x / size.width, down.position.y / size.height))
                        }
                    }
                }
            }
        }) {
            if (cropping || (photo == null && state.grid)) {
                for (i in 1..2) {
                    val x = size.width * i / 3
                    val y = size.height * i / 3
                    drawLine(Color.White.copy(.45f), Offset(x, 0f), Offset(x, size.height))
                    drawLine(Color.White.copy(.45f), Offset(0f, y), Offset(size.width, y))
                }
            }
            focus?.let {
                drawCircle(Color.Black.copy(.5f), 30.dp.toPx(), it, style = Stroke(3.dp.toPx()))
                drawCircle(Color.White, 30.dp.toPx(), it, style = Stroke(1.dp.toPx()))
            }
        }
        if (photo == null && session.camera != null) {
            val zoomLabel = stringResource(R.string.zoom)
            val number = String.format(Locale.ROOT, "%.1f", session.zoom).removeSuffix(".0")
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(46.dp)
                .semantics { contentDescription = zoomLabel }
                .clickable { session.zoomBy((if (session.zoom < 1.95f) 2f else 1f) / session.zoom) },
                contentAlignment = Alignment.Center) {
                Text("$number×", Modifier.background(Color.Black.copy(.6f), CircleShape)
                    .padding(horizontal = 11.dp, vertical = 8.dp), fontSize = 13.sp)
            }
        }
    }
}
