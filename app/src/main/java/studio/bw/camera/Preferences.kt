package studio.bw.camera

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

data class Settings(
    val recipe: Recipe = Recipe(),
    val favorites: List<Favorite> = emptyList(),
    val selected: String? = null,
    val format: Format = Format.STANDARD,
    val grid: Boolean = false
) {
    val recipes get() = Preset.entries.map { Recipe(it) } + favorites.map { it.recipe }
    val index get() = favorites.indexOfFirst { it.name == selected }.let {
        if (it < 0) recipe.preset.ordinal else Preset.entries.size + it
    }

    fun choose(position: Int): Settings {
        val slot = Math.floorMod(position, Preset.entries.size + favorites.size)
        val custom = favorites.getOrNull(slot - Preset.entries.size)
        return copy(recipe = custom?.recipe ?: Recipe(Preset.entries[slot]), selected = custom?.name)
    }
}

private val Context.store by preferencesDataStore("bw")
private val key = stringPreferencesKey("settings_v1")

private fun Recipe.encode() = JSONObject().apply {
    put("preset", preset.name)
    for (key in Adjust.entries) put(key.name, this@encode[key].toDouble())
}

private fun JSONObject.recipe(): Recipe {
    val base = Preset.entries.firstOrNull { it.name == optString("preset") } ?: Preset.CLASSIC
    return Recipe(base, Adjust.entries.map { it.clamp(optDouble(it.name, 0.0).toFloat()) })
}

suspend fun Context.writeSettings(state: Settings) {
    val data = JSONObject().apply {
        put("recipe", state.recipe.encode())
        put("selected", state.selected)
        put("format", state.format.name)
        put("grid", state.grid)
        put("favorites", JSONArray().apply {
            state.favorites.forEach { put(it.recipe.encode().put("name", it.name)) }
        })
    }
    store.edit { it[key] = data.toString() }
}

suspend fun Context.readSettings(): Settings {
    val data = JSONObject(store.data.first()[key] ?: return Settings())
    val array = data.getJSONArray("favorites")
    return Settings(
        recipe = data.getJSONObject("recipe").recipe(),
        favorites = List(array.length()) {
            val obj = array.getJSONObject(it)
            Favorite(obj.getString("name"), obj.recipe())
        },
        selected = data.optString("selected").ifBlank { null },
        format = Format.entries.firstOrNull { it != Format.ORIGINAL && it.name == data.optString("format") }
            ?: Format.STANDARD,
        grid = data.optBoolean("grid")
    )
}
