package cn.sta1n.nai2android

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

data class StylePreset(
    val id: Int,
    val name: String,
    val artistPrompt: String,
    val positivePrompt: String,
    val negativePrompt: String,
    val steps: Int,
    val scale: Double,
    val cfg: Double,
    val sampler: String,
    val imageUrl: String,
    val tags: Map<String, List<String>>
)

object StyleLibraryClient {
    private const val BASE_URL = "https://lib.luoheyan.xyz"
    private const val CACHE_FILE = "style_library_cache.json"
    private const val META_PREFS = "style_library_meta"
    private const val KEY_MANUALLY_REMOVED = "manually_removed_ids"
    private const val KEY_SEEN_IDS = "seen_style_ids"

    fun loadFromLocal(context: Context): List<StylePreset> {
        val file = File(context.filesDir, CACHE_FILE)
        if (!file.exists()) return emptyList()
        return try {
            parseStyles(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveToLocal(context: Context, styles: List<StylePreset>) {
        val arr = JSONArray()
        styles.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("status", "approved")
                put("artistPrompt", s.artistPrompt)
                put("positivePrompt", s.positivePrompt)
                put("negativePrompt", s.negativePrompt)
                put("params", JSONObject().apply {
                    put("step", s.steps)
                    put("scale", s.scale)
                    put("cfg", s.cfg)
                    put("sampler", s.sampler)
                })
                put("images", JSONArray().put(s.imageUrl))
                val tagsObj = JSONObject()
                s.tags.forEach { (k, v) -> tagsObj.put(k, JSONArray(v)) }
                put("tags", tagsObj)
            })
        }
        File(context.filesDir, CACHE_FILE).writeText(JSONObject().put("items", arr).toString())
    }

    /** 用户手动移除的风格 id：同步时不再加回 */
    fun loadManuallyRemovedIds(context: Context): Set<Int> {
        val prefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_MANUALLY_REMOVED, emptySet())
            .orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
    }

    fun addManuallyRemovedId(context: Context, id: Int) {
        val prefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        val updated = prefs.getStringSet(KEY_MANUALLY_REMOVED, emptySet()).orEmpty() + id.toString()
        prefs.edit().putStringSet(KEY_MANUALLY_REMOVED, updated).apply()
    }

    /** 上次刷新时见过的远端风格 id：用于识别"本次启动新增" */
    fun loadSeenStyleIds(context: Context): Set<Int> {
        val prefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_SEEN_IDS, emptySet())
            .orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
    }

    fun saveSeenStyleIds(context: Context, ids: Set<Int>) {
        val prefs = context.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_SEEN_IDS, ids.map(Int::toString).toSet()).apply()
    }

    suspend fun fetchStyles(): List<StylePreset> = withContext(Dispatchers.IO) {
        val connection = URI("$BASE_URL/api/styles").toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", "Nai2Android/0.1")
        try {
            val status = connection.responseCode
            if (status !in 200..299) return@withContext emptyList()
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            parseStyles(text)
        } catch (_: Exception) {
            emptyList()
        } finally {
            connection.disconnect()
        }
    }

    private fun parseStyles(json: String): List<StylePreset> {
        val root = JSONObject(json)
        val items = root.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val obj = items.optJSONObject(i) ?: return@mapNotNull null
            if (obj.optString("status") != "approved") return@mapNotNull null
            val params = obj.optJSONObject("params") ?: JSONObject()
            val images = obj.optJSONArray("images")
            val firstImage = images?.optString(0).orEmpty()
            val imageUrl = if (firstImage.startsWith("http")) firstImage else "$BASE_URL$firstImage"
            val tagsObj = obj.optJSONObject("tags") ?: JSONObject()
            val tags = mutableMapOf<String, List<String>>()
            tagsObj.keys().forEach { key ->
                val arr = tagsObj.optJSONArray(key)
                if (arr != null) {
                    tags[key] = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                }
            }
            StylePreset(
                id = obj.optInt("id"),
                name = obj.optString("name"),
                artistPrompt = obj.optString("artistPrompt"),
                positivePrompt = obj.optString("positivePrompt"),
                negativePrompt = obj.optString("negativePrompt"),
                steps = params.optInt("step", 28).coerceIn(1, 50),
                scale = (params.opt("scale") as? Number)?.toDouble() ?: 6.0,
                cfg = (params.opt("cfg") as? Number)?.toDouble() ?: 0.0,
                sampler = normalizeSampler(params.optString("sampler", "")),
                imageUrl = imageUrl,
                tags = tags
            )
        }
    }

    private fun normalizeSampler(raw: String): String = when {
        raw.isBlank() -> "k_dpmpp_2m_sde"
        raw.contains("2M SDE", ignoreCase = true) -> "k_dpmpp_2m_sde"
        raw.contains("2M", ignoreCase = true) -> "k_dpmpp_2m"
        raw.contains("SDE", ignoreCase = true) -> "k_dpmpp_sde"
        raw.contains("2S", ignoreCase = true) -> "k_dpmpp_2s_ancestral"
        raw.contains("Euler A", ignoreCase = true) -> "k_euler_ancestral"
        raw.contains("Euler", ignoreCase = true) -> "k_euler"
        else -> "k_dpmpp_2m_sde"
    }
}
