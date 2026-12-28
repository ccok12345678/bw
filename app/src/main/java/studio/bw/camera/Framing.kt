package studio.bw.camera

import kotlin.math.min
import kotlin.math.roundToInt

data class Crop(
    val format: Format = Format.ORIGINAL,
    val rotation: Int = 0,
    val zoom: Float = 1f,
    val centerX: Float = .5f,
    val centerY: Float = .5f
) {
    fun rotate() = copy(rotation = (rotation + 90) % 360, centerX = 1f - centerY, centerY = centerX)

    fun frame(width: Int, height: Int, mirrored: Boolean = false, target: Float? = null): Frame {
        val w = if (rotation % 180 == 0) width else height
        val h = if (rotation % 180 == 0) height else width
        val aspect = target ?: if (format == Format.ORIGINAL) w.toFloat() / h else format.aspect(w > h)
        val dx = min(1f, aspect * h / w) / zoom
        val dy = min(1f, w / (aspect * h)) / zoom
        return Frame(
            centerX.coerceIn(dx / 2, 1f - dx / 2),
            centerY.coerceIn(dy / 2, 1f - dy / 2),
            dx, dy, rotation, mirrored,
            (w * dx).roundToInt().coerceAtLeast(1), (h * dy).roundToInt().coerceAtLeast(1)
        )
    }

    fun pan(width: Int, height: Int, x: Float, y: Float, scale: Float): Crop {
        val updated = copy(zoom = (zoom * scale).coerceIn(1f, 8f))
        val frame = updated.frame(width, height)
        val moved = updated.copy(centerX = frame.cx - x * frame.dx, centerY = frame.cy - y * frame.dy)
        val clamped = moved.frame(width, height)
        return moved.copy(centerX = clamped.cx, centerY = clamped.cy)
    }
}

data class Point(val x: Float, val y: Float)

// Map a point on the displayed crop to the original sensor or bitmap.
data class Frame(
    val cx: Float, val cy: Float, val dx: Float, val dy: Float,
    val rotation: Int, val mirrored: Boolean, val width: Int, val height: Int
) {
    fun at(x: Float, y: Float): Point {
        val u = cx + (if (mirrored) .5f - x else x - .5f) * dx
        val v = cy + (y - .5f) * dy
        return when (rotation) {
            90 -> Point(v, 1f - u)
            180 -> Point(1f - u, 1f - v)
            270 -> Point(1f - v, u)
            else -> Point(u, v)
        }
    }
}
