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

data class Editor(val source: Bitmap, val preview: Bitmap, val crop: Crop, val mirror: Boolean,
                  val initialCrop: Crop = crop)
data class Saved(val uri: Uri, val shot: Shot? = null, val format: Format = Format.ORIGINAL,
                 val recipe: Recipe = Recipe())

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
    var editor by mutableStateOf<Editor?>(null)
        private set
    var saved by mutableStateOf<Saved?>(null)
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
        saved = null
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

    private suspend fun export(image: Bitmap, crop: Crop, mirror: Boolean, recipe: Recipe): Uri =
        withContext(Dispatchers.IO) {
            val result = render(app.resources, image, crop.frame(image.width, image.height, mirror), recipe)
            try {
                saveJpeg(app.contentResolver, result)
            } finally {
                result.recycle()
            }
        }

    fun shoot(session: CameraSession) = runTask(R.string.capture_error) {
        val recipe = settings.recipe
        val format = settings.format
        for (second in timer downTo 1) {
            countdown = second
            delay(1000)
        }
        countdown = 0
        val shot = session.shoot(flash)
        val uri = export(shot.image, Crop(format, shot.rotation), shot.mirror, recipe)
        saved = Saved(uri, shot, format, recipe)
    }

    private suspend fun beginEdit(image: Bitmap, crop: Crop, mirror: Boolean) {
        val preview = withContext(Dispatchers.Default) {
            val scale = minOf(1f, 2048f / max(image.width, image.height))
            Bitmap.createScaledBitmap(image, (image.width * scale).roundToInt().coerceAtLeast(1),
                (image.height * scale).roundToInt().coerceAtLeast(1), true)
        }
        beforeEdit = settings.recipe to settings.selected
        editor = Editor(image, preview, crop, mirror)
    }

    fun importPhoto(uri: Uri) = runTask(R.string.import_error) {
        val image = withContext(Dispatchers.IO) { loadPhoto(app.contentResolver, uri) }
        beginEdit(image, Crop(), false)
    }

    fun editShot(item: Saved) = runTask(R.string.import_error) {
        val shot = checkNotNull(item.shot)
        beginEdit(shot.image, Crop(item.format, shot.rotation), shot.mirror)
        settings = settings.copy(recipe = item.recipe, selected = null)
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
            val uri = export(edit.source, edit.crop, edit.mirror, settings.recipe)
            beforeEdit = null
            editor = null
            saved = Saved(uri)
        }
    }
}
