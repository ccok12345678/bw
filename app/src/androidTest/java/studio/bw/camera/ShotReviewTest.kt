package studio.bw.camera

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ShotReviewTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val model by lazy { ui.runOnIdle { ViewModelProvider(ui.activity)[StudioModel::class.java] } }
    private val saved = Uri.parse("content://studio.bw.camera.test/photo")

    private fun control(label: Int) = ui.onNodeWithContentDescription(ui.activity.getString(label))

    private fun capture(save: CompletableDeferred<Uri>): Bitmap {
        val source = Bitmap.createBitmap(2400, 1600, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        ui.waitUntil(10_000) { model.ready }
        ui.runOnIdle {
            model.shoot(capture = { Shot(source, 90, true) }, save = { _, _ -> save.await() })
        }
        ui.waitUntil(10_000) { model.review != null }
        control(R.string.shot_preview).assertIsDisplayed()
        control(R.string.take_photo).assertDoesNotExist()
        return source
    }

    @Test fun previewPrecedesSavingAndKeepsOriginalForEditing() {
        val save = CompletableDeferred<Uri>()
        val source = capture(save)
        val review = checkNotNull(model.review)
        assertEquals(2048, review.photo.preview.width)
        assertEquals(Crop(model.settings.format, 90), review.photo.crop)
        assertTrue(review.photo.mirror)
        control(R.string.share).assertIsNotEnabled()
        control(R.string.edit).assertIsNotEnabled()

        save.complete(saved)
        ui.waitUntil(10_000) { model.review?.uri == saved }
        ui.activityRule.scenario.recreate()
        ui.mainClock.advanceTimeBy(6000)
        control(R.string.shot_preview).assertIsDisplayed()
        control(R.string.share).assertIsEnabled()
        control(R.string.edit).performClick()
        control(R.string.shot_preview).assertDoesNotExist()
        control(R.string.save_copy).assertIsDisplayed()
        assertSame(source, model.editor?.source)
        assertSame(review.photo, model.editor)
        assertEquals(review.recipe, model.settings.recipe)
    }

    @Test fun dismissWhileSavingDoesNotReopenPreview() {
        val save = CompletableDeferred<Uri>()
        capture(save)
        control(R.string.shot_preview).performClick()
        assertNull(model.review)
        save.complete(saved)
        ui.waitUntil(10_000) { !model.busy }
        control(R.string.shot_preview).assertDoesNotExist()
        control(R.string.take_photo).assertIsDisplayed()
    }

    @Test fun failedSaveKeepsPhotoAvailableForEditingButNotSharing() {
        val save = CompletableDeferred<Uri>()
        capture(save)
        save.completeExceptionally(java.io.IOException())
        ui.waitUntil(10_000) { !model.busy }
        control(R.string.share).assertIsNotEnabled()
        control(R.string.edit).assertIsEnabled()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        control(R.string.shot_preview).assertDoesNotExist()
        control(R.string.take_photo).assertIsDisplayed()
    }
}
