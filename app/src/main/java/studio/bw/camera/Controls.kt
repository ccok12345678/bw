package studio.bw.camera

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import java.util.Locale
import kotlin.math.roundToInt

val Muted = Color(0xFFB3B3B3)
private val Ink = Color(0xFF222222)
private val Shape = RoundedCornerShape(12.dp)

@Composable
fun Glyph(icon: ImageVector, label: Int, enabled: Boolean = true, action: () -> Unit) {
    IconButton(onClick = action, enabled = enabled) {
        Icon(icon, stringResource(label), Modifier.size(25.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Choice(text: String, active: Boolean, reset: (() -> Unit)? = null, click: () -> Unit) {
    Box(Modifier.clip(CircleShape).background(if (active) Color.White else Ink)
        .semantics { selected = active }.combinedClickable(onClick = click, onDoubleClick = reset)
        .heightIn(min = 42.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = if (active) Color.Black else Color.White, fontSize = 13.sp,
            fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun Panel(model: StudioModel, session: CameraSession, tab: Int, onTab: (Int) -> Unit,
          samples: List<Bitmap>, modifier: Modifier) {
    val edit = model.editor
    val labels = listOf(R.string.filter, R.string.adjust, if (edit == null) R.string.camera else R.string.crop)
    Column(modifier.background(Color(0xF5111111), RoundedCornerShape(24.dp))
        .padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            labels.forEachIndexed { i, res ->
                Column(Modifier.weight(1f).clip(Shape).semantics { selected = tab == i }
                    .clickable { onTab(i) }.heightIn(min = 46.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(stringResource(res), color = if (tab == i) Color.White else Muted,
                        fontSize = 14.sp, fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal)
                    Spacer(Modifier.padding(top = 4.dp).size(18.dp, 2.dp)
                        .background(if (tab == i) Color.White else Color.Transparent))
                }
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (tab) {
                0 -> Filters(model, samples)
                1 -> Adjustments(model)
                else -> if (edit != null) CropControls(model, edit) else CameraControls(model, session)
            }
        }
    }
}

@Composable
private fun Filters(model: StudioModel, samples: List<Bitmap>) {
    val state = model.settings
    val list = rememberLazyListState()
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.index) {
        list.animateScrollToItem((state.index - 1).coerceAtLeast(0))
    }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(state.recipes) { i, recipe ->
            val selectedFilter = i == state.index
            val name = state.favorites.getOrNull(i - Preset.entries.size)?.name
                ?: stringResource(recipe.preset.label)
            Column(Modifier.width(70.dp).clip(Shape).semantics { selected = selectedFilter }
                .clickable { model.settings = state.choose(i) },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(70.dp).border(2.dp,
                    if (selectedFilter) Color.White else Color.Transparent, Shape)
                    .padding(4.dp).clip(RoundedCornerShape(8.dp)).background(Ink),
                    contentAlignment = Alignment.Center) {
                    val sample = samples.getOrNull(i)
                    if (sample == null) Text(name.take(1), color = Muted, fontSize = 20.sp)
                    else Image(sample.asImageBitmap(), null, Modifier.fillMaxSize())
                }
                Text(name, color = if (selectedFilter) Color.White else Muted,
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = {
            if (state.favorites.size < 8) naming = true else model.message = R.string.favorite_limit
        }) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.new_filter))
        }
        if (state.selected != null) Glyph(Icons.Outlined.Delete, R.string.delete) { deleting = state.selected }
    }
    if (naming) {
        var value by rememberSaveable { mutableStateOf("") }
        val name = value.trim()
        AlertDialog(onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.new_filter)) },
            text = {
                OutlinedTextField(value, { value = it.take(24) }, singleLine = true,
                    label = { Text(stringResource(R.string.filter_name)) })
            },
            confirmButton = {
                TextButton(onClick = { model.addFavorite(name); naming = false },
                    enabled = name.isNotBlank() && state.favorites.none { it.name == name }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { naming = false }) { Text(stringResource(R.string.cancel)) }
            })
    }
    deleting?.let { name ->
        Confirm(stringResource(R.string.delete_filter, name), R.string.delete,
            { deleting = null }) { model.removeFavorite(name); deleting = null }
    }
}

@Composable
fun Confirm(title: String, label: Int, dismiss: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        confirmButton = { TextButton(onClick = accept) { Text(stringResource(label)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun Adjustments(model: StudioModel) {
    var key by rememberSaveable { mutableStateOf(Adjust.EXPOSURE) }
    val recipe = model.settings.recipe
    val value = recipe[key]
    val label = stringResource(key.label)
    val reset = stringResource(R.string.reset_value, label)
    val reading = if (key == Adjust.EXPOSURE) String.format(Locale.ROOT, "%+.1f EV", value)
        else value.roundToInt().toString()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (option in Adjust.entries) {
            Choice(stringResource(option.label), key == option,
                reset = { key = option; model.adjust(option, 0f) }) { key = option }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(value, { model.adjust(key, it) }, valueRange = key.bounds,
            modifier = Modifier.weight(1f).semantics { contentDescription = label })
        Text(reading, Modifier.clip(Shape).clickable(onClickLabel = reset) { model.adjust(key, 0f) }
            .padding(10.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { model.adjust(key, 0f) }) { Text(reset) }
        TextButton(onClick = { model.settings = model.settings.copy(recipe = Recipe(recipe.preset), selected = null) }) {
            Text(stringResource(R.string.reset))
        }
    }
}

@Composable
private fun CameraControls(model: StudioModel, session: CameraSession) {
    val state = model.settings
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (format in Format.entries.drop(1)) {
            Choice(stringResource(format.label), format == state.format) {
                model.settings = state.copy(format = format)
            }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Choice(stringResource(R.string.grid), state.grid) { model.settings = state.copy(grid = !state.grid) }
        if (session.camera?.cameraInfo?.hasFlashUnit() == true) {
            Choice(stringResource(R.string.flash), model.flash) { model.flash = !model.flash }
        }
        val timer = if (model.timer == 0) stringResource(R.string.off)
            else stringResource(R.string.seconds, model.timer)
        Choice(stringResource(R.string.timer) + " · " + timer, model.timer > 0) {
            model.timer = when (model.timer) { 0 -> 3; 3 -> 10; else -> 0 }
        }
    }
    Languages()
}

@Composable
private fun Languages() {
    val locale = AppCompatDelegate.getApplicationLocales()[0]
    val current = when (locale?.language) { "zh" -> "zh-Hant"; "en" -> "en"; else -> "" }
    var menu by remember { mutableStateOf(false) }
    val options = mapOf("" to R.string.system, "en" to R.string.english, "zh-Hant" to R.string.traditional)
    Box {
        Row(Modifier.fillMaxWidth().clip(Shape).clickable { menu = true }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Language, null, Modifier.size(20.dp))
            Text(stringResource(R.string.language), fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(stringResource(options.getValue(current)), color = Muted, fontSize = 14.sp)
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            options.forEach { (tag, resource) ->
                DropdownMenuItem(
                    text = { Text(stringResource(resource)) },
                    trailingIcon = { if (tag == current) Icon(Icons.Outlined.Check, null) },
                    onClick = {
                        menu = false
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                    }
                )
            }
        }
    }
}

@Composable
private fun CropControls(model: StudioModel, edit: Editor) {
    val crop = edit.crop
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (format in Format.entries) {
            Choice(stringResource(format.label), format == crop.format) {
                model.updateCrop(crop.copy(format = format, zoom = 1f, centerX = .5f, centerY = .5f))
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { model.rotate() }) {
            Icon(Icons.Outlined.RotateRight, null)
            Text(stringResource(R.string.rotate))
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { model.updateCrop(edit.initialCrop) }) { Text(stringResource(R.string.reset)) }
    }
    Text(stringResource(R.string.crop_hint), color = Muted, fontSize = 13.sp,
        modifier = Modifier.padding(horizontal = 8.dp))
}
