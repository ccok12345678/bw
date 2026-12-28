package studio.bw.camera

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import kotlin.math.max
import kotlin.math.roundToInt

data class Photo(val source: Bitmap, val preview: Bitmap, val crop: Crop, val mirror: Boolean,
                 val initialCrop: Crop = crop)
data class ShotReview(val photo: Photo, val recipe: Recipe, val uri: Uri? = null)

class StudioModel(private val app: Application) : AndroidViewModel(app) {
    var settings by mutableStateOf(Settings())
    var ready by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var countdown by mutableIntStateOf(0)
        private set
    var timer by mutableIntStateOf(0)
    var flash by mutableStateOf(false)
    var front by mutableStateOf(false)
    var editor by mutableStateOf<Photo?>(null)
        private set
    var review by mutableStateOf<ShotReview?>(null)
        private set
    val photo get() = review?.photo ?: editor
    var savedCopy by mutableStateOf<Uri?>(null)
    var message by mutableIntStateOf(0)
    private var pending: Job? = null
    private var beforeEdit: Pair<Recipe, String?>? = null

    init {
        viewModelScope.launch {
            try {
                settings = app.readSettings()
            } catch (_: Exception) {
                message = R.string.settings_error
            }
            ready = true
            snapshotFlow { settings }.conflate().collect {
                try {
                    app.writeSettings(it)
                } catch (_: java.io.IOException) {
                    message = R.string.settings_error
                }
            }
        }
    }

    fun adjust(control: Adjust, value: Float) {
        settings = settings.copy(recipe = settings.recipe.with(control, value))
    }

    fun addFavorite(name: String) {
        val list = settings.favorites + Favorite(name, settings.recipe)
        settings = settings.copy(favorites = list, selected = name)
    }

    fun removeFavorite(name: String) {
        settings = settings.copy(favorites = settings.favorites.filterNot { it.name == name },
            selected = settings.selected?.takeUnless { it == name })
    }

    private fun runTask(error: Int, block: suspend () -> Unit) {
        if (busy || !ready) return
        busy = true
        savedCopy = null
        pending = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = error
            } catch (_: OutOfMemoryError) {
                message = R.string.memory_error
            } finally {
                busy = false
                countdown = 0
            }
        }
    }

    fun cancelTimer() {
        if (countdown > 0) pending?.cancel()
    }

    private suspend fun export(photo: Photo, recipe: Recipe): Uri =
        withContext(Dispatchers.IO) {
            val image = photo.source
            val frame = photo.crop.frame(image.width, image.height, photo.mirror)
            val result = render(app.resources, image, frame, recipe)
            try {
                saveJpeg(app.contentResolver, result)
            } finally {
                result.recycle()
            }
        }

    fun shoot(
        capture: suspend (Boolean) -> Shot,
        save: suspend (Photo, Recipe) -> Uri = ::export
    ) = runTask(R.string.capture_error) {
        val recipe = settings.recipe
        val format = settings.format
        for (second in timer downTo 1) {
            countdown = second
            delay(1000)
        }
        countdown = 0
        val shot = capture(flash)
        val photo = preparePhoto(shot.image, Crop(format, shot.rotation), shot.mirror)
        val current = ShotReview(photo, recipe)
        review = current
        val uri = save(photo, recipe)
        // Leaving the review during export must not reopen it when saving finishes.
        if (review === current) review = current.copy(uri = uri)
    }

    fun dismissReview() {
        review = null
    }

    private suspend fun preparePhoto(image: Bitmap, crop: Crop, mirror: Boolean): Photo =
        withContext(Dispatchers.Default) {
            val scale = minOf(1f, 2048f / max(image.width, image.height))
            val preview = Bitmap.createScaledBitmap(image, (image.width * scale).roundToInt().coerceAtLeast(1),
                (image.height * scale).roundToInt().coerceAtLeast(1), true)
            Photo(image, preview, crop, mirror)
        }

    private fun beginEdit(photo: Photo) {
        beforeEdit = settings.recipe to settings.selected
        editor = photo
    }

    fun importPhoto(uri: Uri) = runTask(R.string.import_error) {
        val image = withContext(Dispatchers.IO) { loadPhoto(app.contentResolver, uri) }
        beginEdit(preparePhoto(image, Crop(), false))
    }

    fun editShot() {
        if (busy) return
        val item = review ?: return
        beginEdit(item.photo)
        settings = settings.copy(recipe = item.recipe, selected = null)
        review = null
    }

    fun updateCrop(crop: Crop) {
        editor = editor?.copy(crop = crop)
    }

    fun rotate() {
        val edit = editor ?: return
        val turned = edit.crop.rotate()
        updateCrop(if (edit.mirror) turned.rotate().rotate() else turned)
    }

    fun closeEditor() {
        if (busy) return
        beforeEdit?.let { (recipe, name) ->
            settings = settings.copy(recipe = recipe, selected = name)
        }
        beforeEdit = null
        editor = null
    }

    fun saveEdit() {
        val edit = editor ?: return
        runTask(R.string.save_error) {
            val uri = export(edit, settings.recipe)
            beforeEdit = null
            editor = null
            savedCopy = uri
        }
    }
}
