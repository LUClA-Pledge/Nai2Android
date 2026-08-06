package cn.sta1n.nai2android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

/**
 * MCP（Model Context Protocol）客户端 —— Streamable HTTP 传输，JSON-RPC 2.0
 *
 * 流程：initialize → notifications/initialized → tools/list → tools/call
 * 支持 application/json 与 text/event-stream 两种响应；会话通过 Mcp-Session-Id 头维持。
 * 协议格式已用 scripts/mcp_server_mock.py + mcp_client_test.py 验证。
 */

data class McpServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val token: String = "",
    val enabled: Boolean = true
)

data class McpTool(
    val name: String,
    val description: String = "",
    val inputSchema: JSONObject = JSONObject()
)

/** 一次连接的会话（含协商结果与服务器返回的 sessionId） */
data class McpSession(
    val serverId: String,
    val sessionId: String,
    val protocolVersion: String,
    val serverName: String
)

data class McpCallResult(
    val text: String,
    val isError: Boolean
)

enum class McpState { DISCONNECTED, CONNECTING, CONNECTED, FAILED }

data class McpServerStatus(
    val state: McpState,
    val message: String,
    val toolCount: Int
)

class McpException(message: String, val statusCode: Int? = null) : Exception(message)

object McpClient {
    private const val PROTOCOL_VERSION = "2025-06-18"
    private const val UA = "Nai2Android/0.1"
    private val requestId = AtomicLong(1)

    /** initialize + initialized 通知，返回会话 */
    suspend fun initialize(server: McpServerConfig): McpSession = withContext(Dispatchers.IO) {
        val initRequest = buildRequest(
            "initialize",
            JSONObject()
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("capabilities", JSONObject())
                .put("clientInfo", JSONObject().put("name", "Nai2Android").put("version", "0.1"))
        )
        val (sessionId, response) = post(server, null, initRequest)
        val result = response.getJSONObject("result")
        // 发送 initialized 通知（fire-and-forget，无 id、无响应体）
        post(server, sessionId, JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized"), isNotification = true)
        McpSession(
            serverId = server.id,
            sessionId = sessionId,
            protocolVersion = result.optString("protocolVersion", PROTOCOL_VERSION),
            serverName = result.optJSONObject("serverInfo")?.optString("name") ?: server.name
        )
    }

    suspend fun listTools(server: McpServerConfig, session: McpSession): List<McpTool> =
        withContext(Dispatchers.IO) {
            val (_, response) = post(server, session.sessionId, buildRequest("tools/list", JSONObject()))
            val result = response.getJSONObject("result")
            val arr = result.optJSONArray("tools") ?: return@withContext emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                McpTool(
                    name = obj.optString("name"),
                    description = obj.optString("description"),
                    inputSchema = obj.optJSONObject("inputSchema") ?: JSONObject()
                )
            }
        }

    suspend fun callTool(
        server: McpServerConfig,
        session: McpSession,
        name: String,
        arguments: JSONObject
    ): McpCallResult = withContext(Dispatchers.IO) {
        val (_, response) = post(server, session.sessionId, buildRequest("tools/call", JSONObject()
            .put("name", name)
            .put("arguments", arguments)))
        val result = response.getJSONObject("result")
        val content = result.optJSONArray("content") ?: JSONArray()
        val texts = (0 until content.length()).mapNotNull { i ->
            val item = content.optJSONObject(i) ?: return@mapNotNull null
            when (item.optString("type")) {
                "text" -> item.optString("text")
                "image" -> "[图片内容 ${(item.optString("data").length * 3 / 4) / 1024} KB，已跳过]"
                else -> "[${item.optString("type")} 内容已跳过]"
            }
        }
        McpCallResult(text = texts.joinToString("\n"), isError = result.optBoolean("isError", false))
    }

    private fun buildRequest(method: String, params: JSONObject?, hasId: Boolean = true): JSONObject {
        val json = JSONObject().put("jsonrpc", "2.0").put("method", method)
        if (hasId) json.put("id", requestId.getAndIncrement())
        if (params != null) json.put("params", params)
        return json
    }

    /** 返回 (会话ID, JSON-RPC 响应)。通知请求无响应体。 */
    private fun post(
        server: McpServerConfig,
        sessionId: String?,
        body: JSONObject,
        isNotification: Boolean = false
    ): Pair<String, JSONObject> {
        val connection = URI(server.url.trim().trimEnd('/')).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15_000
        connection.readTimeout = 120_000
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", "application/json, text/event-stream")
        connection.setRequestProperty("User-Agent", UA)
        if (server.token.isNotBlank()) {
            connection.setRequestProperty("Authorization", "Bearer ${server.token}")
        }
        if (!sessionId.isNullOrBlank()) {
            connection.setRequestProperty("Mcp-Session-Id", sessionId)
        }
        connection.doOutput = true
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            if (isNotification) {
                if (status !in 200..299) throw McpException("MCP 通知失败（HTTP $status）", status)
                return "" to JSONObject()
            }
            val newSessionId = connection.getHeaderField("Mcp-Session-Id") ?: sessionId ?: ""
            if (status !in 200..299) {
                val errText = runCatching {
                    connection.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                throw McpException(extractJsonRpcError(errText) ?: "MCP 请求失败（HTTP $status）", status)
            }
            val responseText = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val contentType = connection.contentType ?: ""
            val json = if (contentType.contains("text/event-stream")) {
                parseSse(responseText)
            } else {
                JSONObject(responseText)
            }
            if (json.has("error")) {
                val err = json.getJSONObject("error")
                throw McpException("MCP ${err.optString("code")}: ${err.optString("message")}")
            }
            return newSessionId to json
        } finally {
            connection.disconnect()
        }
    }

    /** SSE 响应解析：收集所有 data: 行（单次请求只会有一个 message 事件） */
    private fun parseSse(raw: String): JSONObject {
        val data = raw.lineSequence()
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .filter { it.isNotEmpty() && it != "[DONE]" }
            .joinToString("\n")
        return if (data.isBlank()) JSONObject() else JSONObject(data)
    }

    private fun extractJsonRpcError(text: String): String? = runCatching {
        JSONObject(text).optJSONObject("error")?.optString("message")
    }.getOrNull()?.takeIf(String::isNotBlank)
}
