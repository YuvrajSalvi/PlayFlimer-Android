package com.playflimer.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Title(val id: String, val name: String, val cover: String, val year: String, val rating: String)

fun JSONObject.text(vararg keys: String) =
    keys.firstNotNullOfOrNull { k -> if (isNull(k)) null else optString(k).ifBlank { null } } ?: ""
fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONObject.toTitle() = Title(text("subject_id", "id"), text("title"), text("cover", "poster"),
    text("year", "release_date").take(4), text("imdb_rating", "rating"))

internal const val DEFAULT_BASE = "https://playflimer-api.vercel.app"

class Store(context: Context) {
    private val p = context.getSharedPreferences("playflimer", Context.MODE_PRIVATE)
    var base: String
        get() = p.getString("base", DEFAULT_BASE) ?: DEFAULT_BASE
        set(v) = p.edit().putString("base", v.trim().trimEnd('/')).apply()

    fun list(key: String) = JSONArray(p.getString(key, "[]")).objects().map { it.toTitle() }
    fun save(key: String, items: List<Title>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("title", it.name)
            .put("cover", it.cover).put("year", it.year).put("rating", it.rating)) }
        p.edit().putString(key, a.toString()).apply()
    }
    fun position(key: String) = p.getLong("pos_$key", 0L)
    fun setPosition(key: String, ms: Long) = p.edit().putLong("pos_$key", ms).apply()

    fun absolute(url: String) = if (url.startsWith("/")) base + url else url
    suspend fun get(path: String): JSONObject = withContext(Dispatchers.IO) {
        require(base.isNotBlank()) { "Add your Content API URL in Settings." }
        val c = URL(base + path).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 25000
        try {
            check(c.responseCode in 200..299) { "Server error ${c.responseCode}" }
            JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }
}
