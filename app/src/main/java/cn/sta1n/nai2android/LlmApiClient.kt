package cn.sta1n.nai2android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

/**
 * 模型及能力。能力按模型配置：同一供应商下不同模型能力可能不同
 * （如 deepseek-v4-flash 无视觉，kimi/glm/qwen 支持视觉）。
 * supportsVision 默认 false：不支持视觉的模型永远不会收到图片
 */
data class LlmModel(
    val name: String,
    val supportsThinking: Boolean = true,
    val hasReasoningContent: Boolean = true,
    val supportsTools: Boolean = true,
    val supportsVision: Boolean = false
)

/**
 * LLM 供应商配置（OpenAI 兼容 /chat/completions）
 * 供应商只负责连接（地址/密钥/模型列表），能力在 LlmModel 上按模型配置
 */
data class LlmProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String = "",
    val models: List<LlmModel> = emptyList(),
    val activeModel: String = ""
)

data class LlmToolDefinition(
    val name: String,
    val description: String,
    val parameters: JSONObject
)

data class LlmToolCall(
    val id: String,
    val name: String,
    val arguments: String
)

/** 附加到消息的图片：dataUri 用于发送（base64），previewPath 用于气泡内展示缩略图 */
data class LlmImageAttachment(
    val dataUri: String,
    val previewPath: String
)

data class LlmMessage(
    val role: String, // system / user / assistant / tool
    val content: String = "",
    val toolCallId: String? = null,
    val toolCalls: List<LlmToolCall> = emptyList(),
    val reasoningContent: String = "",
    val images: List<LlmImageAttachment> = emptyList()
) {
    /** 转为存储 JSON（不含图片 dataUri，载入时按 previewPath 重新编码） */
    fun toStorageJson(): JSONObject {
        val json = JSONObject()
            .put("role", role)
            .put("content", content)
        if (toolCallId != null) json.put("toolCallId", toolCallId)
        if (reasoningContent.isNotBlank()) json.put("reasoningContent", reasoningContent)
        if (toolCalls.isNotEmpty()) {
            json.put("toolCalls", JSONArray().apply {
                toolCalls.forEach { call ->
                    put(JSONObject()
                        .put("id", call.id)
                        .put("name", call.name)
                        .put("arguments", call.arguments))
                }
            })
        }
        if (images.isNotEmpty()) {
            json.put("images", JSONArray().apply {
                images.forEach { image ->
                    put(JSONObject().put("previewPath", image.previewPath))
                }
            })
        }
        return json
    }

    companion object {
        fun fromStorageJson(obj: JSONObject): LlmMessage {
            val toolCalls = obj.optJSONArray("toolCalls")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val t = arr.optJSONObject(i) ?: return@mapNotNull null
                    LlmToolCall(
                        id = t.optString("id"),
                        name = t.optString("name"),
                        arguments = t.optString("arguments")
                    )
                }
            } ?: emptyList()
            val images = obj.optJSONArray("images")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val im = arr.optJSONObject(i) ?: return@mapNotNull null
                    val path = im.optString("previewPath")
                    path.takeIf(String::isNotBlank)?.let {
                        LlmImageAttachment(dataUri = "", previewPath = it)
                    }
                }
            } ?: emptyList()
            return LlmMessage(
                role = obj.optString("role"),
                content = obj.optString("content"),
                toolCallId = obj.optString("toolCallId").takeIf(String::isNotBlank),
                toolCalls = toolCalls,
                reasoningContent = obj.optString("reasoningContent"),
                images = images
            )
        }
    }

    /** 转为 API 请求中的 message 对象（带 tool_calls 的 assistant 必须原样回传；带图时 content 为多模态数组） */
    fun toRequestJson(): JSONObject {
        val json = JSONObject().put("role", role)
        if (images.isEmpty()) {
            json.put("content", content)
        } else {
            val contentArr = JSONArray()
            if (content.isNotBlank()) {
                contentArr.put(JSONObject().put("type", "text").put("text", content))
            }
            // 只发送有 dataUri 的图片（历史载入失败/文件被删的图片跳过，避免空 url 请求）
            images.forEach { image ->
                if (image.dataUri.isNotBlank()) {
                    contentArr.put(JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", image.dataUri)))
                }
            }
            json.put("content", contentArr)
        }
        if (toolCallId != null) json.put("tool_call_id", toolCallId)
        if (toolCalls.isNotEmpty()) {
            json.put("tool_calls", JSONArray().apply {
                toolCalls.forEach { call ->
                    put(JSONObject()
                        .put("id", call.id)
                        .put("type", "function")
                        .put("function", JSONObject()
                            .put("name", call.name)
                            .put("arguments", call.arguments)))
                }
            })
        }
        return json
    }
}

data class LlmChatResponse(
    val content: String,
    val reasoningContent: String,
    val toolCalls: List<LlmToolCall>,
    val finishReason: String,
    val usage: LlmUsage = LlmUsage()
)

/** 单次请求的 token 统计（对应响应 usage 字段；缓存字段兼容 DeepSeek 与 OpenAI 两种命名） */
data class LlmUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val promptCacheHitTokens: Int = 0,
    val promptCacheMissTokens: Int = 0,
    val reasoningTokens: Int = 0
) {
    /** 本次对话累计统计用 */
    operator fun plus(other: LlmUsage): LlmUsage = LlmUsage(
        promptTokens = promptTokens + other.promptTokens,
        completionTokens = completionTokens + other.completionTokens,
        totalTokens = totalTokens + other.totalTokens,
        promptCacheHitTokens = promptCacheHitTokens + other.promptCacheHitTokens,
        promptCacheMissTokens = promptCacheMissTokens + other.promptCacheMissTokens,
        reasoningTokens = reasoningTokens + other.reasoningTokens
    )

    /** 缓存命中率 0-100（不含缓存提示词为空的情况返回 0） */
    fun cacheHitPercent(): Int = if (promptTokens > 0) {
        (promptCacheHitTokens * 100 / promptTokens).coerceIn(0, 100)
    } else {
        0
    }
}

class LlmApiException(message: String, val statusCode: Int? = null) : Exception(message)

object LlmApiClient {
    // 部分网关（如 opencode.ai）会对非浏览器 UA 返回 Cloudflare 403/1010
    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    /** GET /models 拉取模型列表 */
    suspend fun fetchModels(provider: LlmProvider): List<String> = withContext(Dispatchers.IO) {
        val connection = openConnection(resolve(provider.baseUrl, "/models"), "GET", provider.apiKey)
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw LlmApiException(extractError(connection, status), status)
            val json = JSONObject(connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() })
            val data = json.optJSONArray("data") ?: return@withContext emptyList()
            (0 until data.length()).mapNotNull {
                data.optJSONObject(it)?.optString("id")?.takeIf { it.isNotBlank() }
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * 非流式对话。
     * 思考相关参数只在模型声明 supportsThinking 时发送；
     * tools 只在模型声明 supportsTools 时发送。
     */
    suspend fun chat(
        provider: LlmProvider,
        model: LlmModel,
        thinkingEnabled: Boolean,
        reasoningEffort: String,
        messages: List<LlmMessage>,
        tools: List<LlmToolDefinition>
    ): LlmChatResponse = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("model", model.name)
            .put("messages", JSONArray().apply { messages.forEach { put(it.toRequestJson()) } })
        if (tools.isNotEmpty() && model.supportsTools) {
            body.put("tools", JSONArray().apply {
                tools.forEach { tool ->
                    put(JSONObject()
                        .put("type", "function")
                        .put("function", JSONObject()
                            .put("name", tool.name)
                            .put("description", tool.description)
                            .put("parameters", tool.parameters)))
                }
            })
        }
        if (model.supportsThinking) {
            body.put("thinking", JSONObject()
                .put("type", if (thinkingEnabled) "enabled" else "disabled")
                .put("reasoning_effort", reasoningEffort))
        }
        val connection = openConnection(resolve(provider.baseUrl, "/chat/completions"), "POST", provider.apiKey)
        try {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) throw LlmApiException(extractError(connection, status), status)
            val responseText = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            parseChatResponse(JSONObject(responseText))
        } finally {
            connection.disconnect()
        }
    }

    /**
     * 流式对话（SSE）。
     * 通过 onDelta 逐块推送 content / reasoning_content / tool_calls 增量；
     * 结束返回完整结果（含 usage，请求带 stream_options.include_usage）。
     */
    suspend fun chatStream(
        provider: LlmProvider,
        model: LlmModel,
        thinkingEnabled: Boolean,
        reasoningEffort: String,
        messages: List<LlmMessage>,
        tools: List<LlmToolDefinition>,
        onDelta: (content: String, reasoning: String, toolCalls: List<LlmToolCall>) -> Unit
    ): LlmChatResponse = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("model", model.name)
            .put("messages", JSONArray().apply { messages.forEach { put(it.toRequestJson()) } })
            .put("stream", true)
            .put("stream_options", JSONObject().put("include_usage", true))
        if (tools.isNotEmpty() && model.supportsTools) {
            body.put("tools", JSONArray().apply {
                tools.forEach { tool ->
                    put(JSONObject()
                        .put("type", "function")
                        .put("function", JSONObject()
                            .put("name", tool.name)
                            .put("description", tool.description)
                            .put("parameters", tool.parameters)))
                }
            })
        }
        if (model.supportsThinking) {
            body.put("thinking", JSONObject()
                .put("type", if (thinkingEnabled) "enabled" else "disabled")
                .put("reasoning_effort", reasoningEffort))
        }
        val connection = openConnection(resolve(provider.baseUrl, "/chat/completions"), "POST", provider.apiKey)
        try {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) throw LlmApiException(extractError(connection, status), status)

            val contentAcc = StringBuilder()
            val reasoningAcc = StringBuilder()
            val toolCallAcc = LinkedHashMap<Int, LlmToolCallBuilder>()
            var finishReason = ""
            var usage = LlmUsage()
            val reader = connection.inputStream.bufferedReader(StandardCharsets.UTF_8)
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") break
                val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                if (chunk.has("usage")) {
                    usage = parseUsage(chunk)
                }
                val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: continue
                val delta = choice.optJSONObject("delta") ?: continue
                delta.optStringOrEmpty("content").takeIf(String::isNotEmpty)?.let { contentAcc.append(it) }
                delta.optStringOrEmpty("reasoning_content").takeIf(String::isNotEmpty)?.let { reasoningAcc.append(it) }
                delta.optJSONArray("tool_calls")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val tc = arr.optJSONObject(i) ?: continue
                        val index = tc.optInt("index", toolCallAcc.size)
                        val builder = toolCallAcc.getOrPut(index) { LlmToolCallBuilder() }
                        tc.optStringOrEmpty("id").takeIf(String::isNotEmpty)?.let { builder.id = it }
                        tc.optJSONObject("function")?.let { fn ->
                            fn.optStringOrEmpty("name").takeIf(String::isNotEmpty)?.let { builder.name = it }
                            fn.optStringOrEmpty("arguments").takeIf(String::isNotEmpty)?.let { builder.arguments.append(it) }
                        }
                    }
                }
                choice.optStringOrEmpty("finish_reason").takeIf(String::isNotEmpty)?.let { finishReason = it }
                onDelta(
                    contentAcc.toString(),
                    reasoningAcc.toString(),
                    toolCallAcc.values.map { it.toLlmToolCall() }
                )
            }
            LlmChatResponse(
                content = contentAcc.toString(),
                reasoningContent = reasoningAcc.toString(),
                toolCalls = toolCallAcc.values.map { it.toLlmToolCall() },
                finishReason = finishReason,
                usage = usage
            )
        } finally {
            connection.disconnect()
        }
    }

    private class LlmToolCallBuilder {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()

        fun toLlmToolCall(): LlmToolCall = LlmToolCall(
            id = id,
            name = name,
            arguments = arguments.toString()
        )
    }

    /**
     * org.json 陷阱：optString 遇到 JSON null 会返回字符串 "null" 而非空串。
     * 流式 chunk 的 content/reasoning_content/arguments 常为 null，必须用本函数取值。
     */
    private fun JSONObject.optStringOrEmpty(key: String): String {
        val value = opt(key)
        return if (value == null || value == JSONObject.NULL) "" else value.toString()
    }

    private fun openConnection(url: String, method: String, apiKey: String): HttpURLConnection {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15_000
        connection.readTimeout = 180_000
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", BROWSER_UA)
        // 不设置会被 HttpURLConnection 默认成 x-www-form-urlencoded，网关会拒绝
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", "application/json")
        if (apiKey.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $apiKey")
        return connection
    }

    /** baseUrl 可能已带 /chat/completions 或 /v1，统一拼接 */
    private fun resolve(baseUrl: String, path: String): String {
        val base = baseUrl.trim().trimEnd('/').ifEmpty { "https://api.deepseek.com" }
        if (base.endsWith(path)) return base
        return "$base$path"
    }

    private fun parseChatResponse(json: JSONObject): LlmChatResponse {
        val choice = json.optJSONArray("choices")?.optJSONObject(0)
            ?: throw LlmApiException("接口未返回 choices")
        val message = choice.optJSONObject("message") ?: JSONObject()
        val calls = mutableListOf<LlmToolCall>()
        message.optJSONArray("tool_calls")?.let { arr ->
            for (i in 0 until arr.length()) {
                val call = arr.optJSONObject(i) ?: continue
                val fn = call.optJSONObject("function") ?: continue
                calls += LlmToolCall(
                    id = call.optStringOrEmpty("id"),
                    name = fn.optStringOrEmpty("name"),
                    arguments = fn.optStringOrEmpty("arguments")
                )
            }
        }
        return LlmChatResponse(
            content = message.optStringOrEmpty("content"),
            reasoningContent = message.optStringOrEmpty("reasoning_content"),
            toolCalls = calls,
            finishReason = choice.optStringOrEmpty("finish_reason"),
            usage = parseUsage(json)
        )
    }

    private fun parseUsage(json: JSONObject): LlmUsage {
        val usage = json.optJSONObject("usage") ?: return LlmUsage()
        val completionDetails = usage.optJSONObject("completion_tokens_details")
        val promptDetails = usage.optJSONObject("prompt_tokens_details")
        return LlmUsage(
            promptTokens = usage.optInt("prompt_tokens", 0),
            completionTokens = usage.optInt("completion_tokens", 0),
            totalTokens = usage.optInt("total_tokens", 0),
            // DeepSeek: prompt_cache_hit_tokens；OpenAI 风格: prompt_tokens_details.cached_tokens
            promptCacheHitTokens = maxOf(
                usage.optInt("prompt_cache_hit_tokens", 0),
                promptDetails?.optInt("cached_tokens", 0) ?: 0
            ),
            promptCacheMissTokens = usage.optInt("prompt_cache_miss_tokens", 0),
            reasoningTokens = completionDetails?.optInt("reasoning_tokens", 0) ?: 0
        )
    }

    /** 多路径提取错误信息：OpenAI 标准 / DeepSeek / opencode 网关（{"type":"error","error":{...}}）等格式 */
    private fun extractError(connection: HttpURLConnection, status: Int): String {
        val responseText = runCatching {
            connection.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
        }.getOrDefault("")
        if (responseText.isBlank()) return "接口请求失败（HTTP $status）"
        return runCatching {
            val root = JSONObject(responseText)
            root.optJSONObject("error")?.optString("message")?.takeIf(String::isNotBlank)
                ?: root.optJSONObject("error")?.optString("type")?.takeIf(String::isNotBlank)
                ?: root.optString("message").takeIf(String::isNotBlank)
                ?: root.optString("detail").takeIf(String::isNotBlank)
                ?: responseText.take(300)
        }.getOrDefault(responseText.take(300))
    }
}
