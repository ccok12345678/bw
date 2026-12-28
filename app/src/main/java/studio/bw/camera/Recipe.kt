package studio.bw.camera

import kotlin.math.roundToInt

enum class Preset(val label: Int) {
    CLASSIC(R.string.classic), NOIR(R.string.noir), SOFT(R.string.soft),
    FILM(R.string.film), FADE(R.string.fade), STREET(R.string.street)
}

enum class Adjust(val label: Int, val bounds: ClosedFloatingPointRange<Float> = -100f..100f) {
    EXPOSURE(R.string.exposure, -3f..3f),
    CONTRAST(R.string.contrast),
    HIGHLIGHTS(R.string.highlights),
    SHADOWS(R.string.shadows),
    WHITES(R.string.whites),
    BLACKS(R.string.blacks),
    SHARPNESS(R.string.sharpness, 0f..100f),
    GRAIN(R.string.grain, 0f..100f),
    VIGNETTE(R.string.vignette, 0f..100f);

    fun clamp(value: Float): Float {
        val scale = if (this == EXPOSURE) 10f else 1f
        return (value.coerceIn(bounds) * scale).roundToInt() / scale
    }
}

data class Recipe(
    val preset: Preset = Preset.CLASSIC,
    val values: List<Float> = List(Adjust.entries.size) { 0f }
) {
    operator fun get(key: Adjust) = values[key.ordinal]

    fun with(key: Adjust, value: Float) = copy(
        values = values.toMutableList().apply { set(key.ordinal, key.clamp(value)) }
    )
}

data class Favorite(val name: String, val recipe: Recipe)

enum class Format(val label: Int, val ratio: Float) {
    ORIGINAL(R.string.original, 0f),
    STANDARD(R.string.standard, 4f / 3),
    SQUARE(R.string.square, 1f),
    WIDE(R.string.wide, 16f / 9);

    fun aspect(landscape: Boolean) = if (landscape) ratio else 1f / ratio
}
