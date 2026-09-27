package cn.sta1n.nai2android

import android.app.Application
import android.content.Context
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class GptGenerationState { IDLE, LOADING, SUCCESS, ERROR }

data class GptProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val model: String
)

class GptViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("gpt_playground", Context.MODE_PRIVATE)
    private val historyStorage = GptHistoryStorage(application)

    // === 多供应商系统 ===
    var providers by mutableStateOf<List<GptProvider>>(loadProviders())
        private set
    var activeProviderId by mutableStateOf(prefs.getString("active_provider_id", "") ?: "")
    var isConfigExpanded by mutableStateOf(false)
    var isEditingProvider by mutableStateOf(false)
    var editingProviderName by mutableStateOf("")
    var editingProviderUrl by mutableStateOf("https://api.openai.com/v1")
    var editingProviderKey by mutableStateOf("")
    var editingProviderModel by mutableStateOf("gpt-image-2")
    var editingProviderId by mutableStateOf<String?>(null)

    val activeProvider: GptProvider?
        get() = providers.find { it.id == activeProviderId }

    val apiBaseUrl: String get() = activeProvider?.baseUrl ?: ""
    val apiKey: String get() = activeProvider?.apiKey ?: ""
    val apiModel: String get() = activeProvider?.model ?: ""

    var prompt by mutableStateOf("")
    var sizeMode by mutableStateOf("ratio") // "auto", "ratio", "custom"
    var selectedResolution by mutableStateOf("2K") // "1K", "2K", "4K"
    var selectedRatio by mutableStateOf("1:1")
    var customWidth by mutableStateOf(1024)
    var customHeight by mutableStateOf(1024)
    var selectedSize by mutableStateOf("1024x1024")
    var selectedQuality by mutableStateOf("auto")
    var selectedFormat by mutableStateOf("png")
    var selectedModeration by mutableStateOf("auto")
    var outputCompression by mutableStateOf<Int?>(null)
    var transparentOutput by mutableStateOf(false)
    var imageCount by mutableStateOf(1)
    var inputImageUris by mutableStateOf<List<Uri>>(emptyList())

    var generationState by mutableStateOf(GptGenerationState.IDLE)
        private set
    var errorMessage by mutableStateOf("")
        private set
    var resultImages by mutableStateOf<List<String>>(emptyList())
        private set
    var history by mutableStateOf<List<GptTaskRecord>>(emptyList())
        private set

    // 结果详情 / 全屏
    var detailImagePath by mutableStateOf<String?>(null)
    var detailRecord by mutableStateOf<GptTaskRecord?>(null)
    var fullScreenImagePath by mutableStateOf<String?>(null)
    var fullScreenImages by mutableStateOf<List<String>>(emptyList())
    var fullScreenIndex by mutableStateOf(0)

    private var generationJob: Job? = null

    val effectiveSize: String
        get() = when (sizeMode) {
            "auto" -> "auto"
            "custom" -> {
                val w = clampDim(customWidth)
                val h = clampDim(customHeight)
                "${w}x${h}"
            }
            else -> computeSize(selectedResolution, selectedRatio)
        }

    val customSizeError: String?
        get() {
            if (sizeMode != "custom") return null
            val w = customWidth
            val h = customHeight
            if (w < 16 || h < 16) return "宽高最小为 16"
            if (w > 3840 || h > 3840) return "宽高最大为 3840"
            if (w * h < 655_360) return "总像素太少（最少 655360）"
            if (w * h > 8_294_400) return "总像素太多（最多 8294400）"
            val ratio = maxOf(w.toFloat() / h, h.toFloat() / w)
            if (ratio > 3f) return "宽高比不能超过 3:1"
            return null
        }

    private fun clampDim(v: Int): Int {
        val clamped = v.coerceIn(16, 3840)
        return (clamped / 16) * 16
    }

    fun updateSize() {
        selectedSize = effectiveSize
    }

    companion object {
        val RATIOS = listOf("1:1", "3:2", "2:3", "16:9", "9:16", "4:3", "3:4", "21:9")
        val RESOLUTIONS = listOf("1K", "2K", "4K")

        // resolution -> ratio -> "WxH" (照搬自 gpt_image_playground 源码 size.ts)
        private val SIZE_MAP = mapOf(
            "1K" to mapOf(
                "1:1" to "1024x1024",
                "3:2" to "1536x1024",
                "2:3" to "1024x1536",
                "16:9" to "1280x720",
                "9:16" to "720x1280",
                "4:3" to "1024x768",
                "3:4" to "768x1024",
                "21:9" to "1280x544"
            ),
            "2K" to mapOf(
                "1:1" to "2048x2048",
                "3:2" to "2160x1440",
                "2:3" to "1440x2160",
                "16:9" to "2560x1440",
                "9:16" to "1440x2560",
                "4:3" to "2048x1536",
                "3:4" to "1536x2048",
                "21:9" to "2560x1088"
            ),
            "4K" to mapOf(
                "1:1" to "2880x2880",
                "3:2" to "3456x2304",
                "2:3" to "2304x3456",
                "16:9" to "3840x2160",
                "9:16" to "2160x3840",
                "4:3" to "3200x2400",
                "3:4" to "2400x3200",
                "21:9" to "3840x1600"
            )
        )

        fun computeSize(resolution: String, ratio: String): String {
            return SIZE_MAP[resolution]?.get(ratio) ?: "1024x1024"
        }
    }

    init {
        loadHistory()
        if (providers.isEmpty()) isConfigExpanded = true
    }

    // === 供应商管理 ===
    fun startAddProvider() {
        editingProviderId = null
        editingProviderName = ""
        editingProviderUrl = "https://api.openai.com/v1"
        editingProviderKey = ""
        editingProviderModel = "gpt-image-2"
        isEditingProvider = true
    }

    fun startEditProvider(provider: GptProvider) {
        editingProviderId = provider.id
        editingProviderName = provider.name
        editingProviderUrl = provider.baseUrl
        editingProviderKey = provider.apiKey
        editingProviderModel = provider.model
        isEditingProvider = true
    }

    fun saveProvider() {
        if (editingProviderName.isBlank() || editingProviderKey.isBlank()) return
        val id = editingProviderId ?: java.util.UUID.randomUUID().toString()
        val provider = GptProvider(id, editingProviderName, editingProviderUrl, editingProviderKey, editingProviderModel)
        val list = if (editingProviderId != null) {
            providers.map { if (it.id == id) provider else it }
        } else {
            providers + provider
        }
        providers = list
        if (activeProviderId.isBlank()) activeProviderId = id
        saveProviders(list)
        prefs.edit().putString("active_provider_id", activeProviderId).apply()
        isEditingProvider = false
    }

    fun deleteProvider(id: String) {
        providers = providers.filter { it.id != id }
        if (activeProviderId == id) activeProviderId = providers.firstOrNull()?.id ?: ""
        saveProviders(providers)
        prefs.edit().putString("active_provider_id", activeProviderId).apply()
    }

    fun switchProvider(id: String) {
        activeProviderId = id
        prefs.edit().putString("active_provider_id", id).apply()
    }

    private fun loadProviders(): List<GptProvider> {
        val json = prefs.getString("providers", null) ?: return migrateOldConfig()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                GptProvider(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    baseUrl = obj.optString("baseUrl"),
                    apiKey = obj.optString("apiKey"),
                    model = obj.optString("model")
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun migrateOldConfig(): List<GptProvider> {
        val key = prefs.getString("api_key", "") ?: ""
        if (key.isBlank()) return emptyList()
        val p = GptProvider(
            id = java.util.UUID.randomUUID().toString(),
            name = "默认",
            baseUrl = prefs.getString("base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1",
            apiKey = key,
            model = prefs.getString("model", "gpt-image-1") ?: "gpt-image-1"
        )
        activeProviderId = p.id
        prefs.edit().putString("active_provider_id", p.id).apply()
        saveProviders(listOf(p))
        return listOf(p)
    }

    private fun saveProviders(list: List<GptProvider>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("baseUrl", p.baseUrl)
                put("apiKey", p.apiKey)
                put("model", p.model)
            })
        }
        prefs.edit().putString("providers", arr.toString()).apply()
    }

    fun addInputImage(uri: Uri) {
        if (inputImageUris.size < 4) {
            inputImageUris = inputImageUris + uri
        }
    }

    fun removeInputImage(uri: Uri) {
        inputImageUris = inputImageUris - uri
    }

    fun generate() {
        if (prompt.isBlank()) {
            errorMessage = "请输入提示词"
            generationState = GptGenerationState.ERROR
            return
        }
        if (apiKey.isBlank()) {
            errorMessage = "请先配置 API Key"
            generationState = GptGenerationState.ERROR
            isConfigExpanded = true
            return
        }

        generationJob?.cancel()
        generationState = GptGenerationState.LOADING
        errorMessage = ""
        resultImages = emptyList()

        val config = GptApiConfig(
            baseUrl = apiBaseUrl,
            apiKey = apiKey,
            model = apiModel
        )
        val params = GptImageParams(
            size = effectiveSize,
            quality = selectedQuality,
            n = imageCount,
            outputFormat = selectedFormat,
            outputCompression = outputCompression,
            moderation = selectedModeration,
            transparentOutput = transparentOutput
        )
        val currentPrompt = prompt
        val hasInput = inputImageUris.isNotEmpty()

        generationJob = viewModelScope.launch {
            try {
                val inputImageBytes = if (hasInput) {
                    withContext(Dispatchers.IO) {
                        inputImageUris.map { uri ->
                            getApplication<Application>().contentResolver.openInputStream(uri)
                                ?.use { it.readBytes() }
                                ?: throw Exception("无法读取参考图")
                        }
                    }
                } else emptyList()

                val result = if (hasInput) {
                    GptApiClient.editImage(config, currentPrompt, inputImageBytes, params)
                } else {
                    GptApiClient.generateImage(config, currentPrompt, params)
                }

                val record = historyStorage.saveRecord(
                    prompt = currentPrompt,
                    size = effectiveSize,
                    quality = selectedQuality,
                    imageBytesList = result.images,
                    hasInputImages = hasInput,
                    format = selectedFormat,
                    moderation = selectedModeration,
                    outputCompression = outputCompression,
                    transparentOutput = transparentOutput,
                    inputImageBytesList = inputImageBytes
                )

                // 先把历史索引读回来再发布结果图：保证结果区一定能匹配到刚写入的记录
                // （请求尺寸对比、点击缩略图打开详情都依赖这条记录）
                history = historyStorage.loadHistory()
                resultImages = record.imagePaths
                generationState = GptGenerationState.SUCCESS
            } catch (e: Exception) {
                errorMessage = e.message ?: "生成失败"
                generationState = GptGenerationState.ERROR
            }
        }
    }

    fun cancelGeneration() {
        generationJob?.cancel()
        generationState = GptGenerationState.IDLE
    }

    fun loadHistory() {
        viewModelScope.launch {
            history = historyStorage.loadHistory()
        }
    }

    fun deleteHistoryRecord(record: GptTaskRecord) {
        viewModelScope.launch {
            historyStorage.deleteRecord(record)
            history = historyStorage.loadHistory()
        }
    }

    /** 删除记录里的单张图片：删到 0 张时整条记录被移除；详情页自动切到剩余图片或关闭。 */
    fun deleteImageFromRecord(record: GptTaskRecord, imagePath: String) {
        viewModelScope.launch {
            val updated = historyStorage.deleteImage(record.id, imagePath)
            history = historyStorage.loadHistory()
            // 结果区同步移除这张：全删完时「生成结果」卡片整体消失，不留空壳
            resultImages = resultImages - imagePath
            // 全屏查看器的图片列表可能正包含这张图
            if (imagePath in fullScreenImages) {
                fullScreenImages = fullScreenImages - imagePath
                if (fullScreenImagePath == imagePath) {
                    if (fullScreenImages.isEmpty()) {
                        closeFullScreen()
                    } else {
                        val next = fullScreenIndex.coerceIn(0, fullScreenImages.size - 1)
                        fullScreenIndex = next
                        fullScreenImagePath = fullScreenImages[next]
                    }
                }
            }
            if (detailRecord?.id != record.id) return@launch
            val remaining = updated?.imagePaths.orEmpty()
            if (remaining.isEmpty()) {
                closeDetail()
                return@launch
            }
            detailRecord = updated
            if (detailImagePath == imagePath) {
                // 停在原位，越界则退到最后一张
                val next = record.imagePaths.indexOf(imagePath).coerceIn(0, remaining.size - 1)
                detailImagePath = remaining[next]
            }
        }
    }

    fun reusePrompt(record: GptTaskRecord) {
        prompt = record.prompt
        selectedQuality = record.quality
        selectedFormat = record.format
        selectedModeration = record.moderation
        outputCompression = record.outputCompression
        transparentOutput = record.transparentOutput
        // 解析 size 回填尺寸选择器
        if (record.size == "auto") {
            sizeMode = "auto"
        } else if (record.size.contains("x")) {
            val parts = record.size.split("x")
            val w = parts.getOrNull(0)?.toIntOrNull() ?: 1024
            val h = parts.getOrNull(1)?.toIntOrNull() ?: 1024
            // 尝试匹配预设比例
            val matched = findMatchingPreset(w, h)
            if (matched != null) {
                sizeMode = "ratio"
                selectedResolution = matched.first
                selectedRatio = matched.second
            } else {
                sizeMode = "custom"
                customWidth = w
                customHeight = h
            }
        }
        updateSize()
        // 如果是图生图记录，恢复原始输入参考图
        if (record.hasInputImages && record.inputImagePaths.isNotEmpty()) {
            val uris = record.inputImagePaths
                .filter { java.io.File(it).exists() }
                .map { android.net.Uri.fromFile(java.io.File(it)) }
            if (uris.isNotEmpty()) {
                inputImageUris = uris
            }
        }
    }

    private fun findMatchingPreset(w: Int, h: Int): Pair<String, String>? {
        for ((res, ratios) in SIZE_MAP) {
            for ((ratio, size) in ratios) {
                if (size == "${w}x${h}") return res to ratio
            }
        }
        return null
    }

    fun useAsInputImage(imagePath: String) {
        val file = java.io.File(imagePath)
        if (!file.exists()) return
        val uri = android.net.Uri.fromFile(file)
        if (inputImageUris.size < 4 && uri !in inputImageUris) {
            inputImageUris = inputImageUris + uri
        }
        detailImagePath = null
        detailRecord = null
    }

    fun saveImageToDevice(imagePath: String) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    exportImageToSystemGallery(imagePath)
                    "已保存到系统相册（Pictures/GPT-Image）"
                } catch (error: Exception) {
                    "保存失败：${error.message.orEmpty().ifBlank { "未知错误" }}"
                }
            }
            Toast.makeText(getApplication<Application>(), message, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 导出到系统相册：与 NaiViewModel 的导出实现保持一致。
     * IS_PENDING 占位 → 写入 → 取消占位，失败回滚删除占位记录，避免留下零字节/类型不符的文件。
     * 扩展名与 MIME 按文件头判定：历史文件一律以 .png 命名，内容可能是 jpeg/webp。
     */
    private fun exportImageToSystemGallery(imagePath: String) {
        val source = java.io.File(imagePath)
        if (!source.exists()) throw IllegalStateException("图片文件不存在")
        val format = detectImageFormat(imagePath)
        val resolver = getApplication<Application>().contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "gpt_${System.currentTimeMillis()}.${format.extension}")
            put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/GPT-Image")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法创建系统相册文件")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("无法写入系统相册文件")
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null
            )
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    fun openDetail(imagePath: String, record: GptTaskRecord?) {
        detailImagePath = imagePath
        detailRecord = record
    }

    fun closeDetail() {
        detailImagePath = null
        detailRecord = null
    }

    fun openFullScreen(images: List<String>, startIndex: Int) {
        fullScreenImages = images
        fullScreenIndex = startIndex
        fullScreenImagePath = images.getOrNull(startIndex)
    }

    fun closeFullScreen() {
        fullScreenImagePath = null
        fullScreenImages = emptyList()
    }
}
