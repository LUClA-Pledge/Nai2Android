package cn.sta1n.nai2android

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 一段完整对话（含全部消息，可载入后继续对话） */
data class LlmConversation(
    val id: String,
    val title: String,
    val providerId: String,
    val providerName: String,
    val model: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<LlmMessage>
)

/** 历史列表摘要（不加载消息体） */
data class LlmConversationSummary(
    val id: String,
    val title: String,
    val providerName: String,
    val model: String,
    val updatedAt: Long,
    val messageCount: Int
)

/**
 * LLM 对话历史存储：每段对话一个 JSON 文件（filesDir/llm-history/{id}.json）
 * 图片只存 previewPath，载入时由 ViewModel 重新编码 dataUri
 */
class LlmHistoryStorage(context: Context) {
    private val dir = File(context.filesDir, "llm-history").apply { mkdirs() }

    suspend fun saveConversation(conversation: LlmConversation) = withContext(Dispatchers.IO) {
        val messages = JSONArray()
        conversation.messages.forEach { messages.put(it.toStorageJson()) }
        val json = JSONObject()
            .put("id", conversation.id)
            .put("title", conversation.title)
            .put("providerId", conversation.providerId)
            .put("providerName", conversation.providerName)
            .put("model", conversation.model)
            .put("createdAt", conversation.createdAt)
            .put("updatedAt", conversation.updatedAt)
            .put("messages", messages)
        file(conversation.id).writeText(json.toString())
    }

    suspend fun loadConversation(id: String): LlmConversation? = withContext(Dispatchers.IO) {
        val f = file(id)
        if (!f.exists()) return@withContext null
        runCatching { parseConversation(JSONObject(f.readText())) }.getOrNull()
    }

    suspend fun listConversations(): List<LlmConversationSummary> = withContext(Dispatchers.IO) {
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }
            ?.mapNotNull { file ->
                runCatching {
                    val json = JSONObject(file.readText())
                    val messages = json.optJSONArray("messages")
                    LlmConversationSummary(
                        id = json.optString("id"),
                        title = json.optString("title"),
                        providerName = json.optString("providerName"),
                        model = json.optString("model"),
                        updatedAt = json.optLong("updatedAt"),
                        messageCount = messages?.length() ?: 0
                    )
                }.getOrNull()
            }
            ?.sortedByDescending { it.updatedAt }
            ?: emptyList()
    }

    suspend fun deleteConversation(id: String) = withContext(Dispatchers.IO) {
        file(id).delete()
    }

    private fun parseConversation(json: JSONObject): LlmConversation {
        val messages = json.optJSONArray("messages") ?: JSONArray()
        return LlmConversation(
            id = json.optString("id"),
            title = json.optString("title"),
            providerId = json.optString("providerId"),
            providerName = json.optString("providerName"),
            model = json.optString("model"),
            createdAt = json.optLong("createdAt"),
            updatedAt = json.optLong("updatedAt"),
            messages = (0 until messages.length()).mapNotNull { i ->
                messages.optJSONObject(i)?.let { LlmMessage.fromStorageJson(it) }
            }
        )
    }

    private fun file(id: String): File = File(dir, "$id.json")
}
