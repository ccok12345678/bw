package studio.bw.camera

import org.junit.Assert.*
import org.junit.Test

class FramingTest {
    @Test fun portraitAndLandscape() {
        val photo = Crop(rotation = 90).frame(4000, 3000)
        assertEquals(3000, photo.width)
        assertEquals(4000, photo.height)
        assertEquals(Point(0f, 1f), photo.at(0f, 0f))
        assertEquals(Point(1f, 0f), photo.at(1f, 1f))
        val wide = Crop(Format.WIDE).frame(4000, 3000)
        assertEquals(4000, wide.width)
        assertEquals(2250, wide.height)
        val square = Crop(Format.SQUARE).frame(4000, 3000, mirrored = true)
        assertEquals(Point(.875f, 0f), square.at(0f, 0f))
        assertEquals(Point(.125f, 1f), square.at(1f, 1f))
    }

    @Test fun focusFollowsPreviewAndStaysInsideSource() {
        for (angle in listOf(0, 90, 180, 270)) for (mirror in listOf(false, true)) {
            for (format in Format.entries) {
                val crop = Crop(format, angle).pan(4000, 3000, 2f, -4f, 12f)
                assertEquals(8f, crop.zoom, .001f)
                val output = crop.frame(4000, 3000, mirror)
                val preview = crop.frame(960, 720, mirror)
                for (x in listOf(0f, .5f, 1f)) for (y in listOf(0f, .5f, 1f)) {
                    val point = output.at(x, y)
                    assertEquals(point.x, preview.at(x, y).x, .0001f)
                    assertEquals(point.y, preview.at(x, y).y, .0001f)
                    assertTrue(point.x in -.0001f..1.0001f && point.y in -.0001f..1.0001f)
                }
            }
        }
    }

    @Test fun recipeAndFavoriteSelection() {
        val adjusted = Recipe(Preset.FILM).with(Adjust.EXPOSURE, 5f).with(Adjust.GRAIN, -15f)
        assertEquals(3f, adjusted[Adjust.EXPOSURE], 0f)
        assertEquals(0f, adjusted[Adjust.GRAIN], 0f)
        val initial = Settings(favorites = listOf(Favorite("Grain", adjusted)))
        val last = initial.choose(-1)
        assertEquals(adjusted, last.recipe)
        assertEquals("Grain", last.selected)
        assertEquals(initial, last.choose(last.index + 1))
    }
}
