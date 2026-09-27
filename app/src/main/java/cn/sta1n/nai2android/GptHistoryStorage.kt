package cn.sta1n.nai2android

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class GptTaskRecord(
    val id: String,
    val prompt: String,
    val size: String,
    val quality: String,
    val imagePaths: List<String>,
    val createdAt: Long,
    val hasInputImages: Boolean,
    val format: String = "png",
    val moderation: String = "auto",
    val outputCompression: Int? = null,
    val transparentOutput: Boolean = false,
    val inputImagePaths: List<String> = emptyList()
)

class GptHistoryStorage(context: Context) {
    private val historyDir = File(context.filesDir, "gpt-history").apply { mkdirs() }
    private val indexFile = File(historyDir, "index.json")

    suspend fun loadHistory(): List<GptTaskRecord> = withContext(Dispatchers.IO) {
        if (!indexFile.exists()) return@withContext emptyList()
        try {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                jsonToRecord(obj)
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveRecord(
        prompt: String,
        size: String,
        quality: String,
        imageBytesList: List<ByteArray>,
        hasInputImages: Boolean,
        format: String = "png",
        moderation: String = "auto",
        outputCompression: Int? = null,
        transparentOutput: Boolean = false,
        inputImageBytesList: List<ByteArray> = emptyList()
    ): GptTaskRecord = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val paths = imageBytesList.mapIndexed { index, bytes ->
            val file = File(historyDir, "$id-$index.png")
            file.writeBytes(bytes)
            file.absolutePath
        }
        val inputPaths = inputImageBytesList.mapIndexed { index, bytes ->
            val file = File(historyDir, "$id-input-$index.png")
            file.writeBytes(bytes)
            file.absolutePath
        }
        val record = GptTaskRecord(
            id = id,
            prompt = prompt,
            size = size,
            quality = quality,
            imagePaths = paths,
            createdAt = System.currentTimeMillis(),
            hasInputImages = hasInputImages,
            format = format,
            moderation = moderation,
            outputCompression = outputCompression,
            transparentOutput = transparentOutput,
            inputImagePaths = inputPaths
        )
        appendToIndex(record)
        record
    }

    suspend fun deleteRecord(record: GptTaskRecord) = withContext(Dispatchers.IO) {
        record.imagePaths.forEach { path -> File(path).delete() }
        record.inputImagePaths.forEach { path -> File(path).delete() }
        val all = loadHistorySync().filter { it.id != record.id }
        rewriteIndex(all)
    }

    /**
     * 删除某条记录里的单张生成图：从 imagePaths 移除该 path、删除文件、重写索引。
     * 删到 0 张时连参考图一起移除整条记录；返回更新后的记录（整条被移除时返回 null）。
     */
    suspend fun deleteImage(recordId: String, path: String): GptTaskRecord? = withContext(Dispatchers.IO) {
        val all = loadHistorySync()
        val target = all.firstOrNull { it.id == recordId } ?: return@withContext null
        val remaining = target.imagePaths.filter { it != path }
        if (remaining.size == target.imagePaths.size) return@withContext target
        File(path).delete()
        if (remaining.isEmpty()) {
            target.inputImagePaths.forEach { inputPath -> File(inputPath).delete() }
            rewriteIndex(all.filter { it.id != recordId })
            return@withContext null
        }
        val updated = target.copy(imagePaths = remaining)
        rewriteIndex(all.map { if (it.id == recordId) updated else it })
        updated
    }

    private fun appendToIndex(record: GptTaskRecord) {
        val arr = if (indexFile.exists()) {
            try { JSONArray(indexFile.readText()) } catch (_: Exception) { JSONArray() }
        } else {
            JSONArray()
        }
        arr.put(recordToJson(record))
        indexFile.writeText(arr.toString())
    }

    private fun recordToJson(r: GptTaskRecord) = JSONObject().apply {
        put("id", r.id)
        put("prompt", r.prompt)
        put("size", r.size)
        put("quality", r.quality)
        put("imagePaths", JSONArray(r.imagePaths))
        put("createdAt", r.createdAt)
        put("hasInputImages", r.hasInputImages)
        put("format", r.format)
        put("moderation", r.moderation)
        if (r.outputCompression != null) put("outputCompression", r.outputCompression)
        put("transparentOutput", r.transparentOutput)
        if (r.inputImagePaths.isNotEmpty()) put("inputImagePaths", JSONArray(r.inputImagePaths))
    }

    private fun jsonToRecord(obj: JSONObject): GptTaskRecord {
        val images = obj.optJSONArray("imagePaths")
        val paths = (0 until (images?.length() ?: 0)).mapNotNull { images?.optString(it) }
        val inputs = obj.optJSONArray("inputImagePaths")
        val inputPaths = (0 until (inputs?.length() ?: 0)).mapNotNull { inputs?.optString(it) }
        return GptTaskRecord(
            id = obj.optString("id"),
            prompt = obj.optString("prompt"),
            size = obj.optString("size"),
            quality = obj.optString("quality"),
            imagePaths = paths,
            createdAt = obj.optLong("createdAt"),
            hasInputImages = obj.optBoolean("hasInputImages"),
            format = obj.optString("format", "png"),
            moderation = obj.optString("moderation", "auto"),
            outputCompression = if (obj.has("outputCompression")) obj.optInt("outputCompression") else null,
            transparentOutput = obj.optBoolean("transparentOutput", false),
            inputImagePaths = inputPaths
        )
    }

    private fun loadHistorySync(): List<GptTaskRecord> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                jsonToRecord(obj)
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun rewriteIndex(records: List<GptTaskRecord>) {
        val arr = JSONArray()
        records.forEach { r -> arr.put(recordToJson(r)) }
        indexFile.writeText(arr.toString())
    }
}
