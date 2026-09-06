package cn.sta1n.nai2android

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID

data class GptImageParams(
    val size: String = "auto",
    val quality: String = "auto",
    val n: Int = 1,
    val outputFormat: String = "png",
    val outputCompression: Int? = null,
    val moderation: String = "auto",
    val transparentOutput: Boolean = false
)

data class GptApiConfig(
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-image-1",
    /**
     * 等待生成完成的读超时（秒）。图像接口是同步长请求：生成结束前服务端不返回任何字节，
     * readTimeout 覆盖整个等待期。4K 图生成经常超过 2 分钟，默认值必须远大于此，
     * 否则客户端先超时断开（服务端随后才生成完毕并记录日志），表现为"中断流"报错。
     */
    val timeout: Int = 600
)

data class GptImageResult(
    val images: List<ByteArray>,
    val revisedPrompts: List<String?>
)

object GptApiClient {

    suspend fun generateImage(
        config: GptApiConfig,
        prompt: String,
        params: GptImageParams
    ): GptImageResult = withContext(Dispatchers.IO) {
        val url = "${config.baseUrl.trimEnd('/')}/images/generations"
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15_000
        connection.readTimeout = config.timeout * 1000
        connection.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.doOutput = true

        val body = JSONObject().apply {
            put("model", config.model)
            put("prompt", prompt)
            put("size", params.size)
            put("quality", params.quality)
            put("n", params.n)
            put("output_format", params.outputFormat)
            put("moderation", params.moderation)
            put("response_format", "b64_json")
            if (params.outputFormat != "png" && params.outputCompression != null) {
                put("output_compression", params.outputCompression)
            }
        }

        connection.outputStream.use { it.write(body.toString().toByteArray()) }

        val status = connection.responseCode
        if (status !in 200..299) {
            throw Exception(extractError(connection))
        }

        val responseText = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        parseImageResponse(responseText)
    }

    suspend fun editImage(
        config: GptApiConfig,
        prompt: String,
        imageBytes: List<ByteArray>,
        params: GptImageParams
    ): GptImageResult = withContext(Dispatchers.IO) {
        val url = "${config.baseUrl.trimEnd('/')}/images/edits"
        val boundary = "----FormBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15_000
        connection.readTimeout = config.timeout * 1000
        connection.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        connection.doOutput = true

        val out = ByteArrayOutputStream()

        fun writeField(name: String, value: String) {
            out.write("--$boundary\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".toByteArray())
            out.write("$value\r\n".toByteArray())
        }

        fun writeFileField(name: String, fileName: String, data: ByteArray) {
            out.write("--$boundary\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"$name\"; filename=\"$fileName\"\r\n".toByteArray())
            out.write("Content-Type: image/png\r\n\r\n".toByteArray())
            out.write(data)
            out.write("\r\n".toByteArray())
        }

        writeField("model", config.model)
        writeField("prompt", prompt)
        writeField("size", params.size)
        writeField("quality", params.quality)
        writeField("output_format", params.outputFormat)
        writeField("moderation", params.moderation)
        writeField("response_format", "b64_json")
        if (params.n > 1) writeField("n", params.n.toString())
        if (params.outputFormat != "png" && params.outputCompression != null) {
            writeField("output_compression", params.outputCompression.toString())
        }

        imageBytes.forEachIndexed { index, bytes ->
            writeFileField("image[]", "input-${index + 1}.png", bytes)
        }

        out.write("--$boundary--\r\n".toByteArray())

        connection.outputStream.use { it.write(out.toByteArray()) }

        val status = connection.responseCode
        if (status !in 200..299) {
            throw Exception(extractError(connection))
        }

        val responseText = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        parseImageResponse(responseText)
    }

    private fun parseImageResponse(json: String): GptImageResult {
        val root = JSONObject(json)
        val data = root.optJSONArray("data")
            ?: throw Exception("接口未返回图片数据")

        val images = mutableListOf<ByteArray>()
        val revisedPrompts = mutableListOf<String?>()

        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val b64 = item.optString("b64_json", "")
            if (b64.isNotBlank()) {
                images.add(Base64.decode(b64, Base64.DEFAULT))
                revisedPrompts.add(item.optString("revised_prompt", "").takeIf { it.isNotBlank() })
            } else {
                val imageUrl = item.optString("url", "")
                if (imageUrl.isNotBlank()) {
                    images.add(downloadImage(imageUrl))
                    revisedPrompts.add(item.optString("revised_prompt", "").takeIf { it.isNotBlank() })
                }
            }
        }

        if (images.isEmpty()) throw Exception("接口没有返回可识别的图片数据")
        return GptImageResult(images, revisedPrompts)
    }

    private fun downloadImage(url: String): ByteArray {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        // 4K 图体积大（数十 MB），慢链路下单次 read 间隔可能远超普通请求
        connection.readTimeout = 120_000
        connection.inputStream.use { return it.readBytes() }
    }

    private fun extractError(connection: HttpURLConnection): String {
        return try {
            val errorBody = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            val json = JSONObject(errorBody)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("message")
                ?: json.optString("detail")
                ?: "HTTP ${connection.responseCode}"
        } catch (_: Exception) {
            "HTTP ${connection.responseCode}"
        }
    }
}
