package cn.sta1n.nai2android

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.PushbackInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class AppScreen {
    CREATE,
    GALLERY,
    PRESETS,
    PLAYGROUND,
    SETTINGS
}

class NaiViewModel(application: Application) : AndroidViewModel(application) {
    private val database = LocalDatabase(application)
    private val imageStorage = ImageStorage(application)
    private val tokenStore = SecureTokenStore(application)
    private val settingsStore = AppSettingsStore(application)
    private val llmPrefs = application.getSharedPreferences("llm_assist", Context.MODE_PRIVATE)
    private val mcpPrefs = application.getSharedPreferences("mcp_servers", Context.MODE_PRIVATE)
    private val llmHistoryStorage = LlmHistoryStorage(application)
    private val skillStorage = SkillStorage(application)

    var screen by mutableStateOf(AppScreen.CREATE)
        private set
    var accessToken by mutableStateOf(tokenStore.read())
        private set
    var baseUrl by mutableStateOf(settingsStore.baseUrl)
        private set
    var serviceSettings by mutableStateOf<ServiceSettings?>(null)
        private set
    var balance by mutableStateOf<Int?>(null)
        private set
    var form by mutableStateOf(GenerationForm())
        private set
    var isGenerating by mutableStateOf(false)
        private set
    var generationTasks by mutableStateOf<List<GenerationTask>>(emptyList())
        private set
    /** 预览区槽位：Pending 占位（等待下载）+ Ready 图片，新提交在前 */
    var previewSlots by mutableStateOf<List<PreviewSlot>>(emptyList())
        private set
    var archivedGeneratedImageIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var selectedGeneratedImageId by mutableStateOf<String?>(null)
        private set
    var isGeneratedImageActionRunning by mutableStateOf(false)
        private set
    private val notificationChannel = Channel<String>(Channel.BUFFERED)
    val notifications = notificationChannel.receiveAsFlow()
    private var statusMessage: String = ""
        set(value) {
            field = value
            if (value.isNotBlank()) notificationChannel.trySend(value)
        }
    var presets by mutableStateOf<List<Preset>>(emptyList())
        private set
    var galleryImages by mutableStateOf<List<ImageRecord>>(emptyList())
        private set
    var availableArchiveTags by mutableStateOf<List<String>>(emptyList())
        private set
    var sortOrder by mutableStateOf(SortOrder.NEWEST_FIRST)
        private set
    var favoriteOnly by mutableStateOf(false)
        private set
    var selectedArchiveTag by mutableStateOf<String?>(null)
        private set
    var idQuery by mutableStateOf("")
        private set
    var gallerySelectionMode by mutableStateOf(false)
        private set
    var gallerySelection by mutableStateOf(GallerySelection())
        private set
    var isGalleryActionRunning by mutableStateOf(false)
        private set
    var stylePresets by mutableStateOf<List<StylePreset>>(emptyList())
        private set
    var isStyleLibraryLoading by mutableStateOf(false)
        private set
    /** 原网页已删除的风格 id（本地缓存中仍有，但远端列表已不含） */
    var styleIdsMissingOnRemote by mutableStateOf<Set<Int>>(emptySet())
        private set
    /** 本次启动刷新发现的新增风格 id（仅本次会话高亮） */
    var newlyAddedStyleIds by mutableStateOf<Set<Int>>(emptySet())
        private set

    /** 首页选择的生图模型；空串表示跟随服务端默认模型 */
    var selectedModel by mutableStateOf(settingsStore.selectedModel)
        private set

    /** 实际提交使用的模型：手动选择优先，否则用服务端默认（未知默认值回退 V4.5，与网页端一致） */
    val effectiveModel: String
        get() = selectedModel.ifBlank {
            serviceSettings?.defaultModel
                ?.takeIf { known -> NAI_MODELS.any { it.first == known } }
                ?: V4_5_MODEL
        }

    // === LLM 改图助手 ===
    var llmProviders by mutableStateOf(loadLlmProviders())
        private set
    var llmActiveProviderId by mutableStateOf(llmPrefs.getString("active_provider", "") ?: "")
        private set
    var llmThinkingEnabled by mutableStateOf(llmPrefs.getBoolean("thinking_enabled", true))
        private set
    var llmReasoningEffort by mutableStateOf(llmPrefs.getString("reasoning_effort", "high") ?: "high")
        private set
    var llmContextRounds by mutableStateOf(llmPrefs.getInt("context_rounds", 5).takeIf { it > 0 })
        private set
    /** 自定义 system prompt（人设与规则部分；留空使用内置默认，动态上下文始终由应用自动附加） */
    var llmCustomSystemPrompt by mutableStateOf(llmPrefs.getString("system_prompt", "") ?: "")
        private set
    var llmHistory by mutableStateOf<List<LlmMessage>>(emptyList())
        private set
    var llmIsSending by mutableStateOf(false)
        private set
    /** 当前发送协程（用于取消 LLM 生成） */
    private var llmSendJob: Job? = null
    var llmToolStatus by mutableStateOf("")
        private set
    /** 本次对话累计 token 统计（清空对话时重置） */
    var llmSessionStats by mutableStateOf(LlmUsage())
        private set
    /** 待发送的图库图片附件（仅当前供应商 supportsVision 时允许附加/发送） */
    var llmAttachedImages by mutableStateOf<List<LlmImageAttachment>>(emptyList())
        private set
    /** 当前对话标识（首次发送时创建；历史对话载入时恢复） */
    var llmConversationId by mutableStateOf<String?>(null)
        private set
    var llmConversationTitle by mutableStateOf("")
        private set
    var llmConversations by mutableStateOf<List<LlmConversationSummary>>(emptyList())
        private set
    private var llmConversationCreatedAt = 0L
    /** 正在流式输出的助手消息（增量渲染用，结束后并入 llmHistory） */
    var llmStreamingMessage by mutableStateOf<LlmMessage?>(null)
        private set
    /** 技能库（Agent Skills），LLM 助手通过 list_skills / read_skill 按需读取 */
    var skills by mutableStateOf(skillStorage.listSkills())
        private set

    // === MCP 服务器 ===
    var mcpServers by mutableStateOf(loadMcpServers())
        private set
    var mcpStatus by mutableStateOf<Map<String, McpServerStatus>>(emptyMap())
        private set
    var mcpToolsByServer by mutableStateOf<Map<String, List<McpTool>>>(emptyMap())
        private set
    private val mcpSessions = mutableMapOf<String, McpSession>()

    private var allGalleryImages: List<ImageRecord> = emptyList()
    // === 生成批次的并发管理：支持等待出图时继续提交新批次 ===
    private var generationBatchJobs = mutableListOf<Job>()
    private val activeGenerationClients = mutableMapOf<Long, NaiApiClient>()
    private val activeGenerationSessions = mutableSetOf<Long>()
    private var activeGenerationSessionId = 0L
    private var generationBatchCounter = 0

    val currentGeneratedImage: ImageRecord?
        get() {
            val ready = previewSlots.filterIsInstance<PreviewSlot.Ready>()
            return ready.firstOrNull { it.image.id == selectedGeneratedImageId }?.image
                ?: ready.firstOrNull()?.image
        }

    /** 预览区已出图（槽位中的 Ready 部分），新图在前（图片 1 最新） */
    val previewImages: List<ImageRecord>
        get() = previewSlots.filterIsInstance<PreviewSlot.Ready>().map { it.image }

    init {
        viewModelScope.launch {
            loadLocalData()
            loadServiceSettings()
            loadStyleLibrary()
            if (accessToken.isNotBlank()) refreshBalance()
        }
        refreshLlmConversations()
    }

    fun selectScreen(value: AppScreen) {
        screen = value
        if (value == AppScreen.GALLERY) refreshGallery()
        if (value == AppScreen.PRESETS) refreshPresets()
    }

    fun updateForm(transform: (GenerationForm) -> GenerationForm) {
        form = transform(form)
    }

    /**
     * 提交用表单：反向提示词为空或为"默认"时，替换为服务端默认反向提示词；
     * 并发数归一化到 1-4。
     */
    fun submissionForm(): GenerationForm = form.copy(
        batchCount = form.normalizedBatchCount(),
        negativePrompt = effectiveNegativePrompt()
    )

    private fun effectiveNegativePrompt(): String {
        val raw = form.negativePrompt.trim()
        if (raw.isNotEmpty() && raw != "默认") return raw
        return serviceSettings?.defaultNegative?.trim().orEmpty()
    }

    fun applyPreset(preset: Preset) {
        form = form.applyPreset(preset)
        statusMessage = "已套用预设：${preset.name}，内容仍可继续追加修改"
    }

    fun applyArtistPreset(preset: ArtistPreset) {
        form = form.copy(artist = preset.value)
        statusMessage = "已套用 artist：${preset.label}，内容仍可继续追加修改"
    }

    fun saveConnection(newBaseUrl: String, newToken: String) {
        val normalizedUrl = newBaseUrl.trim().trimEnd('/').ifBlank { DEFAULT_BASE_URL }
        val normalizedToken = newToken.trim()
        baseUrl = normalizedUrl
        accessToken = normalizedToken
        settingsStore.baseUrl = normalizedUrl
        tokenStore.save(normalizedToken)
        statusMessage = "连接设置已保存"
        loadServiceSettings()
        if (normalizedToken.isNotBlank()) refreshBalance()
    }

    fun refreshBalance() {
        if (accessToken.isBlank()) {
            balance = null
            return
        }
        viewModelScope.launch {
            runCatching { NaiApiClient(baseUrl).getMe(accessToken) }
                .onSuccess { balance = it.balance; statusMessage = "密钥连接成功，当前额度 ${it.balance} 点" }
                .onFailure { balance = null; statusMessage = "密钥连接失败：${it.message.orEmpty()}" }
        }
    }

    fun loadServiceSettings() {
        viewModelScope.launch {
            runCatching { NaiApiClient(baseUrl).getSettings() }
                .onSuccess { settings ->
                    serviceSettings = settings
                    if (form.artist.isBlank() && settings.defaultArtist.isNotBlank()) {
                        form = form.copy(artist = settings.defaultArtist)
                    }
                    if (form.negativePrompt.isBlank() && settings.defaultNegative.isNotBlank()) {
                        form = form.copy(negativePrompt = settings.defaultNegative)
                    }
                }
                .onFailure { statusMessage = "服务配置读取失败：${it.message.orEmpty()}" }
        }
    }

    fun generate() {
        if (accessToken.isBlank()) {
            statusMessage = "请先在设置中填写 STA1N 访问密钥"
            screen = AppScreen.SETTINGS
            return
        }
        if (form.combinedPrompt().isBlank()) {
            statusMessage = "提示词不能为空"
            return
        }

        // 每次提交独立批次：等图期间可继续提交新任务（各批次独立会话/客户端/协程）
        val requestForm = submissionForm()
        val token = accessToken
        val client = NaiApiClient(baseUrl)
        val model = effectiveModel
        val sessionId = ++activeGenerationSessionId
        val batchNo = ++generationBatchCounter
        activeGenerationSessions += sessionId
        activeGenerationClients[sessionId] = client
        val tasks = List(requestForm.batchCount) { index ->
            GenerationTask(id = UUID.randomUUID().toString(), ordinal = index + 1, batchNo = batchNo)
        }
        // 新任务先占位（图片N 等待下载），置于预览区最前，旧槽位顺延
        previewSlots = tasks.map { PreviewSlot.Pending(it.id) as PreviewSlot } + previewSlots
        capPreviewSlots()
        generationTasks = tasks + generationTasks
        isGenerating = true
        statusMessage = "已提交批次 $batchNo（${tasks.size} 张），等待出图期间可继续提交"

        lateinit var batchJob: Job
        batchJob = viewModelScope.launch {
            try {
                val successfulCount = supervisorScope {
                    tasks.map { task ->
                        async {
                            generatePreview(
                                sessionId = sessionId,
                                task = task,
                                requestForm = requestForm,
                                token = token,
                                client = client,
                                model = model
                            )
                        }
                    }.map { it.await() }.count { it }
                }
                if (activeGenerationSessions.contains(sessionId)) {
                    refreshBalance()
                    statusMessage = when (successfulCount) {
                        tasks.size -> "批次 $batchNo 已生成 $successfulCount 张预览图"
                        0 -> "批次 $batchNo 生成任务全部失败，请检查网络或参数后重试"
                        else -> "批次 $batchNo 已生成 $successfulCount / ${tasks.size} 张预览图"
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } finally {
                activeGenerationSessions.remove(sessionId)
                activeGenerationClients.remove(sessionId)
                generationBatchJobs.remove(batchJob)
                isGenerating = activeGenerationSessions.isNotEmpty()
            }
        }
        generationBatchJobs += batchJob
    }

    /** 取消全部在途生成任务（含等待中的占位） */
    fun cancelGeneration() {
        if (!isGenerating) return
        activeGenerationSessionId++ // 使所有在途会话失效
        activeGenerationSessions.clear()
        generationBatchJobs.forEach { it.cancel() }
        generationBatchJobs.clear()
        activeGenerationClients.values.forEach { it.cancelActiveRequests() }
        activeGenerationClients.clear()
        generationTasks = generationTasks.map { task ->
            if (task.isTerminal()) task else task.copy(state = GenerationTaskState.CANCELLED)
        }
        // 移除所有等待中的占位槽
        previewSlots = previewSlots.filterNot { it is PreviewSlot.Pending }
        isGenerating = false
        statusMessage = "已取消全部生成任务"
    }

    fun selectGeneratedImage(id: String) {
        selectedGeneratedImageId = id
    }

    fun isGeneratedImageArchived(image: ImageRecord): Boolean = image.id in archivedGeneratedImageIds

    fun archiveGeneratedImage(image: ImageRecord) {
        if (isGeneratedImageActionRunning) return
        if (isGeneratedImageArchived(image)) {
            statusMessage = "这张预览图已归档到应用图库"
            return
        }
        viewModelScope.launch {
            isGeneratedImageActionRunning = true
            statusMessage = "正在归档到应用图库……"
            var galleryUri: Uri? = null
            var archivedPersisted = false
            try {
                val copiedUri = imageStorage.copyGenerationPreviewToAppGallery(
                    source = Uri.parse(image.localUri),
                    displayName = "nai_${image.id}.png"
                )
                galleryUri = copiedUri
                val archived = image.copy(localUri = copiedUri.toString())
                withContext(Dispatchers.IO) { database.insertImage(archived) }
                archivedPersisted = true
                imageStorage.deleteGenerationPreview(Uri.parse(image.localUri))
                previewSlots = previewSlots.map { slot ->
                    if (slot is PreviewSlot.Ready && slot.image.id == image.id) {
                        PreviewSlot.Ready(archived)
                    } else {
                        slot
                    }
                }
                archivedGeneratedImageIds += image.id
                loadGallery()
                statusMessage = "已归档到应用图库"
            } catch (error: Throwable) {
                if (!archivedPersisted) {
                    galleryUri?.let { imageStorage.deleteFromAppGallery(it) }
                }
                statusMessage = "归档到应用图库失败：${error.message.orEmpty()}"
            } finally {
                isGeneratedImageActionRunning = false
            }
        }
    }

    fun saveGeneratedImageToDevice(image: ImageRecord) {
        if (isGeneratedImageActionRunning) return
        viewModelScope.launch {
            isGeneratedImageActionRunning = true
            statusMessage = "正在导出到系统图库……"
            runCatching {
                imageStorage.exportToSystemGallery(
                    source = Uri.parse(image.localUri),
                    displayName = "nai_${image.id}_${image.exportCount + 1}.png"
                )
                val updated = image.copy(savedToDevice = true, exportCount = image.exportCount + 1)
                previewSlots = previewSlots.map { slot ->
                    if (slot is PreviewSlot.Ready && slot.image.id == image.id) {
                        PreviewSlot.Ready(updated)
                    } else {
                        slot
                    }
                }
                if (isGeneratedImageArchived(image)) {
                    withContext(Dispatchers.IO) { database.recordExport(image.id) }
                    loadGallery()
                }
                updated.exportCount
            }.onSuccess { count ->
                statusMessage = "已导出到系统图库，这是第 $count 次导出"
            }.onFailure {
                statusMessage = "导出到系统图库失败：${it.message.orEmpty()}"
            }
            isGeneratedImageActionRunning = false
        }
    }

    private suspend fun generatePreview(
        sessionId: Long,
        task: GenerationTask,
        requestForm: GenerationForm,
        token: String,
        client: NaiApiClient,
        model: String
    ): Boolean {
        return try {
            val payload = requestForm.toJobPayload(token = token, model = model)
            val initial = client.submitJob(payload)
            val completed = client.waitForCompletion(initial, token) { job ->
                updateGenerationTask(sessionId, task.id) { current ->
                    when (job.status) {
                        JobStatus.QUEUED -> current.copy(
                            state = GenerationTaskState.QUEUED,
                            message = if (job.queuePosition > 0) {
                                "排队：${job.queuePosition} / ${job.queuedCount.coerceAtLeast(1)}"
                            } else {
                                "等待可用账号"
                            }
                        )
                        JobStatus.RUNNING -> current.copy(
                            state = GenerationTaskState.RUNNING,
                            progress = job.progress.percent.coerceIn(0, 100)
                        )
                        JobStatus.DONE -> current.copy(state = GenerationTaskState.DOWNLOADING)
                        JobStatus.FAILED -> current.copy(
                            state = GenerationTaskState.FAILED,
                            message = job.error
                        )
                        JobStatus.UNKNOWN -> current
                    }
                }
            }
            if (completed.imageUrl.isBlank()) throw NaiApiException("服务未返回图片地址")

            updateGenerationTask(sessionId, task.id) {
                it.copy(state = GenerationTaskState.DOWNLOADING)
            }
            val imageId = UUID.randomUUID().toString()
            val previewUri = imageStorage.saveRemoteImageToGenerationPreview(
                client = client,
                imageUrl = completed.imageUrl,
                token = token,
                displayName = "nai_${timestampForFileName()}_${imageId.take(8)}.png"
            )
            // 会话已被取消全部，或占位槽已被驱逐（超过上限）：清理文件后放弃
            if (!activeGenerationSessions.contains(sessionId)) {
                imageStorage.deleteGenerationPreview(previewUri)
                return false
            }
            if (previewSlots.none { it is PreviewSlot.Pending && it.taskId == task.id }) {
                imageStorage.deleteGenerationPreview(previewUri)
                return false
            }

            val record = ImageRecord(
                id = imageId,
                localUri = previewUri.toString(),
                createdAt = System.currentTimeMillis(),
                prompt = requestForm.combinedPrompt().trim(),
                archiveTags = defaultArchiveTags(requestForm),
                artist = requestForm.artist.trim(),
                negativePrompt = requestForm.negativePrompt.trim(),
                presetName = requestForm.presetName,
                favorite = false,
                generation = requestForm.toGenerationMetadata(model),
                characterTags = requestForm.characterTags.trim(),
                clothingTags = requestForm.clothingTags.trim(),
                actionTags = requestForm.actionTags.trim(),
                expressionTags = requestForm.expressionTags.trim(),
                compositionTags = requestForm.compositionTags.trim()
            )
            // 占位 → 图片：原位替换，保持槽位顺序
            previewSlots = previewSlots.map { slot ->
                if (slot is PreviewSlot.Pending && slot.taskId == task.id) {
                    PreviewSlot.Ready(record)
                } else {
                    slot
                }
            }
            capPreviewSlots()
            selectedGeneratedImageId = record.id
            updateGenerationTask(sessionId, task.id) {
                it.copy(state = GenerationTaskState.COMPLETED, progress = 100)
            }
            true
        } catch (error: CancellationException) {
            updateGenerationTask(sessionId, task.id) {
                it.copy(state = GenerationTaskState.CANCELLED)
            }
            throw error
        } catch (error: Throwable) {
            // 失败：移除该任务的占位槽
            previewSlots = previewSlots.filterNot { it is PreviewSlot.Pending && it.taskId == task.id }
            updateGenerationTask(sessionId, task.id) {
                it.copy(state = GenerationTaskState.FAILED, message = error.message.orEmpty())
            }
            false
        }
    }

    /** 预览槽位上限：超出 [MAX_GENERATION_PREVIEWS] 时从最旧开始驱逐（Ready 删文件，Pending 等其完成时自清理） */
    private fun capPreviewSlots() {
        if (previewSlots.size <= MAX_GENERATION_PREVIEWS) return
        val evicted = previewSlots.drop(MAX_GENERATION_PREVIEWS)
        previewSlots = previewSlots.take(MAX_GENERATION_PREVIEWS)
        evicted.forEach { slot ->
            if (slot is PreviewSlot.Ready) {
                imageStorage.deleteGenerationPreview(Uri.parse(slot.image.localUri))
            }
        }
    }

    private fun updateGenerationTask(
        sessionId: Long,
        taskId: String,
        transform: (GenerationTask) -> GenerationTask
    ) {
        if (!activeGenerationSessions.contains(sessionId)) return
        generationTasks = generationTasks.map { task ->
            if (task.id == taskId) transform(task) else task
        }
    }

    fun refreshGallery() {
        viewModelScope.launch { loadGallery() }
    }

    fun updateSortOrder(value: SortOrder) {
        sortOrder = value
        applyGalleryFilters()
    }

    fun updateFavoriteOnly(value: Boolean) {
        favoriteOnly = value
        applyGalleryFilters()
    }

    fun setArchiveTagFilter(value: String?) {
        selectedArchiveTag = value
        applyGalleryFilters()
    }

    fun updateIdQuery(value: String) {
        idQuery = value
        applyGalleryFilters()
    }

    fun enterGallerySelectionMode() {
        gallerySelectionMode = true
    }

    fun exitGallerySelectionMode() {
        gallerySelectionMode = false
        gallerySelection = GallerySelection()
    }

    fun toggleGallerySelection(image: ImageRecord) {
        gallerySelection = gallerySelection.toggle(image.id)
    }

    fun selectAllVisibleGalleryImages() {
        gallerySelection = gallerySelection.selectAll(galleryImages)
    }

    fun clearGallerySelection() {
        gallerySelection = GallerySelection()
    }

    fun exportSelectedGalleryImages() {
        val selected = selectedGalleryImages()
        if (selected.isEmpty() || isGalleryActionRunning) {
            if (selected.isEmpty()) statusMessage = "请先选择要导出的图片"
            return
        }
        isGalleryActionRunning = true
        statusMessage = "正在批量导出图片……"
        viewModelScope.launch {
            try {
                var exportedCount = 0
                var failedCount = 0
                val exportedIds = mutableSetOf<String>()
                selected.forEach { image ->
                    runCatching {
                        imageStorage.exportToSystemGallery(
                            source = Uri.parse(image.localUri),
                            displayName = "nai_${image.id}_${image.exportCount + 1}.png"
                        )
                    }.onSuccess {
                        exportedIds += image.id
                        exportedCount++
                    }.onFailure {
                        failedCount++
                    }
                }
                withContext(Dispatchers.IO) { database.recordExports(exportedIds) }
                loadGallery()
                gallerySelection = GallerySelection()
                gallerySelectionMode = false
                statusMessage = when {
                    failedCount > 0 -> "已导出 $exportedCount 张，$failedCount 张失败"
                    else -> "已批量导出 $exportedCount 张图片到系统相册"
                }
            } catch (error: Throwable) {
                statusMessage = "批量导出失败：${error.message.orEmpty()}"
            } finally {
                isGalleryActionRunning = false
            }
        }
    }

    fun deleteSelectedGalleryImages() {
        val selected = selectedGalleryImages()
        if (selected.isEmpty() || isGalleryActionRunning) {
            if (selected.isEmpty()) statusMessage = "请先选择要删除的图片"
            return
        }
        isGalleryActionRunning = true
        statusMessage = "正在删除所选图片……"
        viewModelScope.launch {
            try {
                val selectedIds = selected.mapTo(mutableSetOf()) { it.id }
                withContext(Dispatchers.IO) {
                    selected.forEach { imageStorage.deleteFromAppGallery(Uri.parse(it.localUri)) }
                    database.deleteImages(selectedIds)
                }
                gallerySelection = GallerySelection()
                gallerySelectionMode = false
                loadGallery()
                statusMessage = "已从应用图库删除 ${selected.size} 张图片；系统相册中的导出副本不会被删除"
            } catch (error: Throwable) {
                statusMessage = "批量删除失败：${error.message.orEmpty()}"
            } finally {
                isGalleryActionRunning = false
            }
        }
    }

    fun toggleFavorite(image: ImageRecord) {
        val next = !image.favorite
        viewModelScope.launch {
            withContext(Dispatchers.IO) { database.setFavorite(image.id, next) }
            loadGallery()
        }
    }

    fun reuseInCreation(image: ImageRecord) {
        // 新记录：恢复五块；老记录：整段放角色块
        if (image.hasBlockTags()) {
            form = form.copy(
                characterTags = image.characterTags,
                clothingTags = image.clothingTags,
                actionTags = image.actionTags,
                expressionTags = image.expressionTags,
                compositionTags = image.compositionTags,
                archiveTags = image.archiveTags.joinToString(", "),
                artist = image.artist,
                negativePrompt = image.negativePrompt,
                presetName = ""
            )
        } else {
            form = form.copy(
                characterTags = image.prompt,
                clothingTags = "",
                actionTags = "",
                compositionTags = "",
                archiveTags = image.archiveTags.joinToString(", "),
                artist = image.artist,
                negativePrompt = image.negativePrompt,
                presetName = ""
            )
        }
        // 回填生成参数
        if (!image.generation.isEmpty()) {
            form = form.copy(
                size = image.generation.size.ifBlank { form.size },
                steps = if (image.generation.steps > 0) image.generation.steps else form.steps,
                scale = if (image.generation.scale > 0) image.generation.scale else form.scale,
                cfg = image.generation.cfg,
                sampler = image.generation.sampler.ifBlank { form.sampler }
            )
        }
        screen = AppScreen.CREATE
        statusMessage = "已将提示词、归档tag和生成参数复用到创作页"
    }

    fun loadStyleLibrary() {
        if (isStyleLibraryLoading) return
        viewModelScope.launch {
            isStyleLibraryLoading = true
            val context = getApplication<Application>()
            val removedIds = withContext(Dispatchers.IO) {
                StyleLibraryClient.loadManuallyRemovedIds(context)
            }
            val local = withContext(Dispatchers.IO) { StyleLibraryClient.loadFromLocal(context) }
                .filter { it.id !in removedIds }
            if (local.isNotEmpty()) stylePresets = local

            val remote = StyleLibraryClient.fetchStyles()
            if (remote.isNotEmpty()) {
                val remoteIds = remote.map { it.id }.toSet()
                // 原网页已删除：本地缓存中仍有、远端列表已不含（保留展示并标记，可手动移除）
                styleIdsMissingOnRemote = local.map { it.id }.toSet() - remoteIds

                // 新增高亮：远端有、上次刷新基线（seen）里没有的。seen 为空说明还没有基线
                // （全新安装或老版本升级后首次启动），本次不高亮，从下次启动开始记录增量
                val seenIds = withContext(Dispatchers.IO) { StyleLibraryClient.loadSeenStyleIds(context) }
                newlyAddedStyleIds = if (seenIds.isEmpty()) {
                    emptySet()
                } else {
                    remoteIds - seenIds
                }
                withContext(Dispatchers.IO) { StyleLibraryClient.saveSeenStyleIds(context, remoteIds) }
                if (newlyAddedStyleIds.isNotEmpty()) {
                    statusMessage = "风格库新增 ${newlyAddedStyleIds.size} 个风格，已在首页高亮"
                }

                // 合并：保持本地顺序（旧在前），追加远端新风格；手动删除过的不复活
                val localIds = local.map { it.id }.toSet()
                val merged = local + remote.filter { it.id !in localIds && it.id !in removedIds }
                stylePresets = merged
                withContext(Dispatchers.IO) { StyleLibraryClient.saveToLocal(context, merged) }
            }
            isStyleLibraryLoading = false
        }
    }

    /** 手动从风格库移除某个风格：本地缓存删除并记录 id，之后同步不会再加回 */
    fun removeStylePreset(style: StylePreset) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            val remaining = stylePresets.filterNot { it.id == style.id }
            stylePresets = remaining
            styleIdsMissingOnRemote = styleIdsMissingOnRemote - style.id
            newlyAddedStyleIds = newlyAddedStyleIds - style.id
            withContext(Dispatchers.IO) {
                StyleLibraryClient.addManuallyRemovedId(context, style.id)
                StyleLibraryClient.saveToLocal(context, remaining)
            }
            statusMessage = "已从风格库移除「${style.name}」，刷新后不会自动恢复"
        }
    }

    fun applyStylePreset(style: StylePreset) {
        form = form.copy(
            artist = style.artistPrompt,
            negativePrompt = style.negativePrompt,
            steps = style.steps,
            scale = style.scale,
            cfg = style.cfg,
            sampler = style.sampler,
            presetName = ""
        )
        if (style.positivePrompt.isNotBlank() && style.positivePrompt != "随便") {
            form = form.copy(characterTags = style.positivePrompt)
        }
        statusMessage = "已套用风格：${style.name}"
    }

    /** 切换首页生图模型（持久化；空串表示恢复跟随服务端默认） */
    fun selectModel(model: String) {
        selectedModel = model
        settingsStore.selectedModel = model
        val displayName = NAI_MODELS.firstOrNull { it.first == model }?.second
            ?: serviceSettings?.defaultModel?.takeIf { it == model }
            ?: model
        statusMessage = if (model.isBlank()) {
            "已恢复使用服务端默认模型"
        } else {
            "已切换模型：$displayName（单张 ${generationCostForModel(model)} 点起）"
        }
    }

    fun updateImageTags(image: ImageRecord, rawTags: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                database.updateArchiveTags(image.id, normalizeArchiveTags(rawTags))
            }
            loadGallery()
        }
    }

    fun saveImageToDevice(image: ImageRecord) {
        viewModelScope.launch {
            statusMessage = "正在保存到系统图库……"
            runCatching {
                imageStorage.exportToSystemGallery(
                    source = Uri.parse(image.localUri),
                    displayName = "nai_${image.id}_${image.exportCount + 1}.png"
                )
                withContext(Dispatchers.IO) { database.recordExport(image.id) }
                loadGallery()
            }.onSuccess {
                statusMessage = "已保存到系统图库，这是第 ${image.exportCount + 1} 次导出"
            }.onFailure {
                statusMessage = "保存到系统图库失败：${it.message.orEmpty()}"
            }
        }
    }

    fun refreshPresets() {
        viewModelScope.launch {
            presets = withContext(Dispatchers.IO) { database.listPresets() }
        }
    }

    fun savePreset(preset: Preset) {
        if (preset.name.isBlank()) {
            statusMessage = "预设名称不能为空"
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { database.upsertPreset(preset.copy(name = preset.name.trim())) }
            refreshPresets()
            statusMessage = "预设已保存"
        }
    }

    fun deletePreset(preset: Preset) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { database.deletePreset(preset.id) }
            refreshPresets()
            statusMessage = "预设已删除"
        }
    }

    fun newPreset(): Preset {
        val now = System.currentTimeMillis()
        return Preset(
            id = UUID.randomUUID().toString(),
            name = "",
            tag = "",
            artist = "",
            negativePrompt = "",
            createdAt = now,
            updatedAt = now
        )
    }

    var isDataTransferRunning by mutableStateOf(false)
        private set

    fun exportAllData(outputUri: Uri) {
        viewModelScope.launch {
            isDataTransferRunning = true
            try {
                withContext(Dispatchers.IO) { database.checkpointForExport() }
                val context = getApplication<Application>()
                val result = context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    DataTransfer.exportAll(context, out)
                } ?: "无法创建输出文件"
                statusMessage = result
            } catch (e: Exception) {
                statusMessage = "导出失败：${e.message.orEmpty()}"
            } finally {
                isDataTransferRunning = false
            }
        }
    }

    fun importAllData(inputUri: Uri) {
        viewModelScope.launch {
            isDataTransferRunning = true
            try {
                val context = getApplication<Application>()
                // 先关闭数据库连接
                withContext(Dispatchers.IO) { database.closeForImport() }
                val result = context.contentResolver.openInputStream(inputUri)?.use { input ->
                    DataTransfer.importAll(context, input)
                } ?: "无法读取文件"
                // 重新加载数据
                loadLocalData()
                statusMessage = result
            } catch (e: Exception) {
                statusMessage = "导入失败：${e.message.orEmpty()}"
            } finally {
                isDataTransferRunning = false
            }
        }
    }

    // === LLM 改图助手：供应商管理 ===

    val llmActiveProvider: LlmProvider?
        get() = llmProviders.find { it.id == llmActiveProviderId }

    /** 当前激活模型的能力（能力按模型配置；找不到时返回 null，调用方回退保守默认） */
    val llmActiveCapabilities: LlmModel?
        get() = llmActiveProvider?.models?.find { it.name == llmActiveProvider?.activeModel }

    fun saveLlmProvider(id: String?, name: String, baseUrl: String, apiKey: String) {
        val normalizedId = id ?: UUID.randomUUID().toString()
        val existing = llmProviders.firstOrNull { it.id == normalizedId }
        val provider = LlmProvider(
            id = normalizedId,
            name = name.trim().ifBlank { "未命名" },
            baseUrl = baseUrl.trim().trimEnd('/').ifBlank { "https://api.deepseek.com" },
            apiKey = apiKey.trim(),
            models = existing?.models ?: emptyList(),
            activeModel = existing?.activeModel ?: ""
        )
        llmProviders = if (existing != null) {
            llmProviders.map { if (it.id == normalizedId) provider else it }
        } else {
            llmProviders + provider
        }
        if (llmActiveProviderId.isBlank()) llmActiveProviderId = normalizedId
        saveLlmProviders()
        statusMessage = "LLM 供应商已保存：${provider.name}"
    }

    fun deleteLlmProvider(id: String) {
        llmProviders = llmProviders.filter { it.id != id }
        if (llmActiveProviderId == id) {
            llmActiveProviderId = llmProviders.firstOrNull()?.id ?: ""
        }
        saveLlmProviders()
    }

    fun switchLlmProvider(id: String) {
        llmActiveProviderId = id
        saveLlmProviders()
    }

    fun fetchLlmModels(providerId: String = llmActiveProviderId) {
        val provider = llmProviders.find { it.id == providerId } ?: return
        if (provider.apiKey.isBlank()) {
            statusMessage = "请先填写该供应商的 API Key"
            return
        }
        viewModelScope.launch {
            runCatching { LlmApiClient.fetchModels(provider) }
                .onSuccess { ids ->
                    if (ids.isEmpty()) {
                        statusMessage = "接口未返回模型列表，请手动添加"
                        return@onSuccess
                    }
                    updateLlmProvider(provider.id) { current ->
                        // 合并：已存在的模型保留原能力配置，新模型用默认能力
                        val merged = ids.map { id ->
                            current.models.firstOrNull { it.name == id } ?: LlmModel(name = id)
                        }
                        current.copy(models = merged, activeModel = current.activeModel.ifBlank { ids.first() })
                    }
                    statusMessage = "已拉取 ${ids.size} 个模型，可在模型管理中按模型配置能力"
                }
                .onFailure { statusMessage = "拉取模型失败：${it.message.orEmpty()}" }
        }
    }

    fun addLlmModel(providerId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val provider = llmProviders.find { it.id == providerId } ?: return
        updateLlmProvider(provider.id) { current ->
            val existing = current.models.firstOrNull { it.name == trimmed }
            val models = if (existing != null) current.models else current.models + LlmModel(name = trimmed)
            current.copy(models = models, activeModel = current.activeModel.ifBlank { trimmed })
        }
    }

    fun selectLlmModel(providerId: String, model: String) {
        val provider = llmProviders.find { it.id == providerId } ?: return
        updateLlmProvider(provider.id) { it.copy(activeModel = model) }
    }

    /** 编辑指定模型的能力开关（按模型配置） */
    fun updateLlmModelCapabilities(
        providerId: String,
        modelName: String,
        supportsThinking: Boolean,
        hasReasoningContent: Boolean,
        supportsTools: Boolean,
        supportsVision: Boolean
    ) {
        updateLlmProvider(providerId) { provider ->
            provider.copy(models = provider.models.map { model ->
                if (model.name == modelName) {
                    model.copy(
                        supportsThinking = supportsThinking,
                        hasReasoningContent = hasReasoningContent,
                        supportsTools = supportsTools,
                        supportsVision = supportsVision
                    )
                } else {
                    model
                }
            })
        }
    }

    // === LLM 改图助手：对话 ===

    fun updateLlmThinking(enabled: Boolean, effort: String) {
        llmThinkingEnabled = enabled
        llmReasoningEffort = effort
        llmPrefs.edit().putBoolean("thinking_enabled", enabled).putString("reasoning_effort", effort).apply()
    }

    fun updateLlmContextRounds(rounds: Int?) {
        llmContextRounds = rounds
        llmPrefs.edit().putInt("context_rounds", rounds ?: -1).apply()
    }

    fun updateLlmSystemPrompt(text: String) {
        llmCustomSystemPrompt = text.trim()
        llmPrefs.edit().putString("system_prompt", llmCustomSystemPrompt).apply()
    }

    /** 内置默认人设与规则（未自定义时使用；设置页编辑入口预填用） */
    fun defaultLlmSystemHead(): String = DEFAULT_LLM_SYSTEM_PROMPT

    fun clearLlmHistory() {
        // 清空即保存当前对话并开启新对话（历史可在「历史对话」中查看）
        if (llmHistory.isNotEmpty()) {
            viewModelScope.launch {
                saveLlmConversation()
                refreshLlmConversations()
            }
        }
        llmHistory = emptyList()
        llmToolStatus = ""
        llmSessionStats = LlmUsage()
        llmAttachedImages = emptyList()
        startNewLlmConversation()
    }

    /** 新建对话：保存当前 + 清空 + 重置会话标识 */
    fun newLlmConversation() = clearLlmHistory()

    /** 载入历史对话（先保存当前对话），图片按 previewPath 重新编码 dataUri */
    fun loadLlmConversation(id: String) {
        viewModelScope.launch {
            if (llmHistory.isNotEmpty()) saveLlmConversation()
            val conversation = llmHistoryStorage.loadConversation(id) ?: return@launch
            // 会话归属的供应商仍存在时自动切换过去
            if (conversation.providerId.isNotBlank() &&
                llmProviders.any { it.id == conversation.providerId }
            ) {
                switchLlmProvider(conversation.providerId)
            }
            val messages = withContext(Dispatchers.IO) {
                conversation.messages.map { message ->
                    if (message.images.isEmpty()) {
                        message
                    } else {
                        // 重编码失败（文件被删等）保留占位：气泡仍显示、发送时自动跳过空 dataUri
                        message.copy(images = message.images.map { attachment ->
                            encodeLlmImageFromPath(attachment.previewPath) ?: attachment
                        })
                    }
                }
            }
            llmHistory = messages
            llmConversationId = conversation.id
            llmConversationTitle = conversation.title
            llmConversationCreatedAt = conversation.createdAt
            llmSessionStats = LlmUsage()
            llmAttachedImages = emptyList()
            statusMessage = "已载入历史对话：${conversation.title.ifBlank { "未命名对话" }}"
        }
    }

    fun deleteLlmConversation(id: String) {
        viewModelScope.launch {
            llmHistoryStorage.deleteConversation(id)
            llmConversations = llmHistoryStorage.listConversations()
        }
    }

    fun refreshLlmConversations() {
        viewModelScope.launch {
            llmConversations = llmHistoryStorage.listConversations()
        }
    }

    private fun startNewLlmConversation() {
        llmConversationId = null
        llmConversationTitle = ""
        llmConversationCreatedAt = 0L
    }

    /** 当前对话落盘（无对话或空历史时跳过） */
    private suspend fun saveLlmConversation() {
        val id = llmConversationId ?: return
        if (llmHistory.isEmpty()) return
        val provider = llmActiveProvider
        llmHistoryStorage.saveConversation(
            LlmConversation(
                id = id,
                title = llmConversationTitle.ifBlank { "未命名对话" },
                providerId = llmActiveProviderId,
                providerName = provider?.name ?: "",
                model = provider?.activeModel ?: "",
                createdAt = llmConversationCreatedAt,
                updatedAt = System.currentTimeMillis(),
                messages = llmHistory
            )
        )
    }

    /** 从图库附加图片到对话（仅当前激活模型开启视觉时允许） */
    fun attachLlmImage(record: ImageRecord) {
        if (llmActiveCapabilities?.supportsVision != true) {
            statusMessage = "当前模型未启用视觉能力，无法附加图片（可在模型管理中开启）"
            return
        }
        if (llmAttachedImages.size >= MAX_LLM_ATTACHED_IMAGES) {
            statusMessage = "最多附加 $MAX_LLM_ATTACHED_IMAGES 张图片"
            return
        }
        if (llmAttachedImages.any { it.previewPath == record.localUri }) {
            statusMessage = "这张图片已在附件中"
            return
        }
        viewModelScope.launch {
            val attachment = withContext(Dispatchers.IO) { encodeLlmImageFromPath(record.localUri) }
            if (attachment != null) {
                llmAttachedImages = llmAttachedImages + attachment
            } else {
                statusMessage = "图片读取失败"
            }
        }
    }

    fun removeLlmImage(previewPath: String) {
        llmAttachedImages = llmAttachedImages.filterNot { it.previewPath == previewPath }
    }

    /** 图片路径 → 最长边 1024px JPEG base64 data URI（控制多模态 token 成本） */
    private fun encodeLlmImageFromPath(path: String): LlmImageAttachment? = runCatching {
        val uri = Uri.parse(path)
        val resolver = getApplication<Application>().contentResolver
        val bitmap = decodeGalleryBitmap(uri, resolver, maxDimension = LLM_IMAGE_MAX_DIMENSION)
            ?: return null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        LlmImageAttachment(dataUri = dataUri, previewPath = path)
    }.getOrNull()

    fun sendLlmMessage(text: String) {
        val provider = llmActiveProvider
        if (text.isBlank() && llmAttachedImages.isEmpty()) return
        if (llmIsSending) return
        if (provider == null || provider.apiKey.isBlank() || provider.activeModel.isBlank()) {
            statusMessage = "请先在设置页配置 LLM 供应商（接口地址、API Key、模型）"
            screen = AppScreen.SETTINGS
            return
        }
        // 硬性守卫：不支持视觉的模型永远不会收到图片
        val caps = llmActiveCapabilities
        if (llmAttachedImages.isNotEmpty() && caps?.supportsVision != true) {
            statusMessage = "当前模型不支持图片输入，请移除附件或更换支持视觉的模型"
            return
        }
        llmSendJob = viewModelScope.launch {
            llmIsSending = true
            try {
                // 懒连接尚未连接的 MCP 服务器（连接失败的不重复尝试）
                mcpServers
                    .filter {
                        it.enabled &&
                            mcpStatus[it.id]?.state != McpState.FAILED &&
                            mcpToolsByServer[it.id].isNullOrEmpty()
                    }
                    .forEach { ensureMcpSession(it) }

                val images = llmAttachedImages
                if (llmConversationId == null) {
                    // 首次发送：创建会话（标题取首条消息）
                    llmConversationId = UUID.randomUUID().toString()
                    llmConversationTitle = text.trim().take(24)
                    llmConversationCreatedAt = System.currentTimeMillis()
                }
                llmHistory = llmHistory + LlmMessage(role = "user", content = text.trim(), images = images)
                llmAttachedImages = emptyList()
                var requestMessages = buildLlmRequestMessages()
                var toolRounds = 0
                while (true) {
                    // 流式输出：onDelta 实时更新 llmStreamingMessage 做增量渲染
                    val streamed = LlmApiClient.chatStream(
                        provider = provider,
                        model = caps ?: LlmModel(name = provider.activeModel),
                        thinkingEnabled = llmThinkingEnabled,
                        reasoningEffort = llmReasoningEffort,
                        messages = requestMessages,
                        tools = buildLlmToolDefinitions(),
                        onDelta = { content, reasoning, toolCalls ->
                            llmStreamingMessage = LlmMessage(
                                role = "assistant",
                                content = content,
                                toolCalls = toolCalls,
                                reasoningContent = reasoning
                            )
                        }
                    )
                    llmStreamingMessage = null
                    llmSessionStats = llmSessionStats + streamed.usage
                    val assistant = LlmMessage(
                        role = "assistant",
                        content = streamed.content,
                        toolCalls = streamed.toolCalls,
                        reasoningContent = streamed.reasoningContent
                    )
                    llmHistory = llmHistory + assistant
                    requestMessages = requestMessages + assistant
                    if (streamed.toolCalls.isEmpty()) break
                    if (++toolRounds > MAX_LLM_TOOL_ROUNDS) {
                        llmHistory = llmHistory + LlmMessage(
                            role = "assistant",
                            content = "⚠️ 工具调用轮数超过上限，已停止"
                        )
                        break
                    }
                    llmToolStatus = "正在执行：${streamed.toolCalls.joinToString("、") { it.name }}"
                    streamed.toolCalls.forEach { call ->
                        val resultJson = executeLlmTool(call)
                        val toolMessage = LlmMessage(role = "tool", content = resultJson, toolCallId = call.id)
                        llmHistory = llmHistory + toolMessage
                        requestMessages = requestMessages + toolMessage
                    }
                }
            } catch (error: CancellationException) {
                // 用户手动取消：留一条提示（会被 finally 一并落盘）
                llmHistory = llmHistory + LlmMessage(role = "assistant", content = "⏹ 已取消生成")
                throw error
            } catch (error: Throwable) {
                llmHistory = llmHistory + LlmMessage(role = "assistant", content = "⚠️ ${error.message.orEmpty()}")
            } finally {
                llmIsSending = false
                llmToolStatus = ""
                llmStreamingMessage = null
                // 每轮对话结束自动落盘（含工具多轮），供历史查看与续聊
                saveLlmConversation()
            }
        }
    }

    /** 取消当前 LLM 生成（协程在挂起点退出，界面状态由 finally 复位） */
    fun cancelLlmGeneration() {
        llmSendJob?.cancel()
    }

    private fun buildLlmRequestMessages(): List<LlmMessage> {
        val rounds = llmContextRounds
        val history = if (rounds == null) {
            llmHistory
        } else {
            // 从用户消息边界裁剪：保留最近 N 轮，绝不切断工具调用对
            val userIndices = llmHistory.mapIndexedNotNull { index, message ->
                index.takeIf { message.role == "user" }
            }
            if (userIndices.size <= rounds) {
                llmHistory
            } else {
                llmHistory.subList(userIndices[userIndices.size - rounds], llmHistory.size)
            }
        }
        return listOf(LlmMessage(role = "system", content = llmSystemPrompt())) + history
    }

    private fun llmSystemPrompt(): String {
        val mcpToolNames = mcpToolsByServer.values.flatten().map { it.name }.distinct()
        val skillNames = skills.map { it.name }
        // 头部（人设 + 规则）：自定义优先，留空用内置默认；动态上下文始终由应用自动附加
        val head = llmCustomSystemPrompt.ifBlank { DEFAULT_LLM_SYSTEM_PROMPT }.trim()
        return buildString {
            append(head)
            append("\n\n当前生图表单以 get_generation_form 工具返回为准（修改用 update_generation_form），生图前建议先调用 get_generation_form 确认当前配置。\n")
            append("\n可用内置工具：get_generation_form（查当前表单）、update_generation_form（改表单）、generate_images（按当前表单生图）、list_gallery_images（列图库，分页）、get_gallery_image（按 id 读单张图完整信息）、set_archive_tags（改已有图片的归档 tag）、list_presets（列预设）、list_styles（列样式库）、get_style（读单个样式完整参数）、get_generation_status（查生成任务进度）、list_skills（列技能）、read_skill（读技能内容）。\n")
            append("\n归档 tag 规则：归档 tag 仅用于图库内部分类，不影响生图参数。复刻/原样重绘某张图时，调用 generate_images 前必须把归档 tag 设为被复刻图的归档 tag（同系列方便分类）；除此之外（常规生图、参考某图做修改等）不得自主修改归档 tag。修改已有图片的归档 tag（set_archive_tags）仅限用户明确指示。\n")
            if (skillNames.isNotEmpty()) {
                append("技能库（${skillNames.joinToString("、")}）：结合当前任务，用 read_skill 按需读取相关技能后执行（多文件技能可用 read_skill 的 path 参数读取子文件）。\n")
            }
            if (mcpToolNames.isNotEmpty()) {
                append("外部 MCP 工具（名称带 mcp_ 前缀）：${mcpToolNames.joinToString(", ")}，用途见工具描述。\n")
            }
            if (llmActiveCapabilities?.supportsVision == true) {
                append("用户可以附加图库图片到消息中（image_url 输入），请结合图片分析画面、优化提示词或建议归档 tag。")
            }
        }
    }

    // === LLM 改图助手：工具实现 ===

    private fun buildLlmToolDefinitions(): List<LlmToolDefinition> {
        // 激活模型未启用工具调用时不注入任何工具（内置 + MCP 都不发）
        if (llmActiveCapabilities?.supportsTools == false) return emptyList()
        val tools = mutableListOf<LlmToolDefinition>()
        tools += LLM_BUILTIN_TOOLS
        mcpToolsByServer.forEach { (serverId, mcpTools) ->
            val prefix = mcpToolPrefix(serverId)
            mcpTools.forEach { tool ->
                tools += LlmToolDefinition(
                    name = "$prefix${tool.name}",
                    description = tool.description.ifBlank { "MCP 工具 ${tool.name}" },
                    parameters = tool.inputSchema
                )
            }
        }
        return tools
    }

    private suspend fun executeLlmTool(call: LlmToolCall): String {
        llmToolStatus = "正在执行：${call.name}"
        return try {
            val args = runCatching { JSONObject(call.arguments) }.getOrDefault(JSONObject())
            when {
                call.name == "update_generation_form" -> executeUpdateForm(args)
                call.name == "generate_images" -> executeGenerateImages(args)
                call.name == "list_gallery_images" -> executeListGalleryImages(args)
                call.name == "get_gallery_image" -> executeGetGalleryImage(args)
                call.name == "set_archive_tags" -> executeSetArchiveTags(args)
                call.name == "list_skills" -> executeListSkills()
                call.name == "read_skill" -> executeReadSkill(args)
                call.name == "get_generation_form" -> executeGetGenerationForm()
                call.name == "list_presets" -> executeListPresets()
                call.name == "list_styles" -> executeListStyles()
                call.name == "get_style" -> executeGetStyle(args)
                call.name == "get_generation_status" -> executeGetGenerationStatus()
                call.name.startsWith("mcp_") -> executeMcpTool(call.name, args)
                else -> """{"error": "未知工具 ${call.name}"}"""
            }
        } catch (error: Throwable) {
            """{"error": "${error.message.orEmpty()}"}"""
        }
    }

    private fun executeUpdateForm(args: JSONObject): String {
        form = form.copy(
            characterTags = args.optString("characterTags", form.characterTags),
            clothingTags = args.optString("clothingTags", form.clothingTags),
            actionTags = args.optString("actionTags", form.actionTags),
            expressionTags = args.optString("expressionTags", form.expressionTags),
            compositionTags = args.optString("compositionTags", form.compositionTags),
            artist = args.optString("artist", form.artist),
            negativePrompt = args.optString("negativePrompt", form.negativePrompt),
            archiveTags = args.optString("archiveTags", form.archiveTags),
            size = args.optString("size", form.size),
            steps = if (args.has("steps")) args.optInt("steps") else form.steps,
            scale = if (args.has("scale")) args.optDouble("scale") else form.scale,
            cfg = if (args.has("cfg")) args.optDouble("cfg") else form.cfg,
            sampler = args.optString("sampler", form.sampler),
            batchCount = if (args.has("batchCount")) args.optInt("batchCount") else form.batchCount
        )
        // 返回更新后的完整表单，模型无需再调用 get_generation_form 确认新状态
        return JSONObject()
            .put("ok", true)
            .put("message", "生图表单已更新")
            .put("form", formToToolJson())
            .toString()
    }

    private fun executeGenerateImages(args: JSONObject): String {
        if (accessToken.isBlank()) {
            return """{"error": "未设置 STA1N 访问密钥，无法生图"}"""
        }
        // 提交前写归档 tag：模型传了就用，没传保留表单现有值
        val archiveTag = args.optString("archiveTags", "").trim()
        form = form.copy(
            batchCount = if (args.has("count")) {
                args.optInt("count").coerceIn(1, MAX_CONCURRENT_GENERATIONS)
            } else {
                form.batchCount
            },
            archiveTags = if (archiveTag.isNotEmpty()) archiveTag else form.archiveTags
        )
        generate()
        return """{"ok": true, "message": "已按当前表单开始生成 ${form.normalizedBatchCount()} 张图片${if (archiveTag.isNotEmpty()) "，归档 tag：$archiveTag" else ""}"}"""
    }

    private fun executeListGalleryImages(args: JSONObject): String {
        // 分页：limit 1-200（默认 50），offset 翻页 —— 图库可能数百张，不能让模型只能看到最新一页
        val limit = if (args.has("limit")) args.optInt("limit").coerceIn(1, 200) else 50
        val offset = if (args.has("offset")) args.optInt("offset").coerceAtLeast(0) else 0
        val tag = args.optString("tag", "").trim()
        val filtered = allGalleryImages
            .filter { tag.isEmpty() || it.matchesArchiveTag(tag) }
            .sortedByDescending { it.createdAt }
        val page = filtered.drop(offset).take(limit)
        val arr = JSONArray()
        page.forEach { image -> arr.put(imageToToolJson(image)) }
        return JSONObject()
            .put("images", arr)
            .put("total", filtered.size)
            .put("offset", offset)
            .put("returned", arr.length())
            .toString()
    }

    /** 按 id 读取任意一张图的完整信息（含旧图；用户给出 id 时用这个工具） */
    private fun executeGetGalleryImage(args: JSONObject): String {
        val imageId = args.optString("imageId", "").trim()
        if (imageId.isBlank()) return """{"error": "缺少 imageId"}"""
        val image = allGalleryImages.firstOrNull { it.id == imageId }
            ?: return """{"error": "找不到 id 为 $imageId 的图片"}"""
        return imageToToolJson(image, full = true).toString()
    }

    private fun imageToToolJson(image: ImageRecord, full: Boolean = false): JSONObject {
        val json = JSONObject()
            .put("id", image.id)
            .put("createdAt", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(image.createdAt)))
            // 完整 tag 数据：不得截断 —— 此前 prompt.take(120) 会切掉长提示词尾部的动作/构图块
            .put("prompt", image.prompt)
            .put("characterTags", image.characterTags)
            .put("clothingTags", image.clothingTags)
            .put("actionTags", image.actionTags)
            .put("compositionTags", image.compositionTags)
            .put("archiveTags", JSONArray(image.archiveTags))
            .put("favorite", image.favorite)
            .put("size", image.generation.size)
            .put("exported", image.exportCount > 0)
            .put("exportCount", image.exportCount)
            .put("savedToDevice", image.savedToDevice)
            .put("presetName", image.presetName)
            .put("model", image.generation.model)
        if (full) {
            json.put("artist", image.artist)
                .put("negativePrompt", image.negativePrompt)
                .put("steps", image.generation.steps)
                .put("scale", image.generation.scale)
                .put("cfg", image.generation.cfg)
                .put("sampler", image.generation.sampler)
                .put("cost", image.generation.cost)
                .put("noiseSchedule", image.generation.noiseSchedule)
        }
        return json
    }

    private fun executeSetArchiveTags(args: JSONObject): String {
        val imageId = args.optString("imageId", "").trim()
        if (imageId.isBlank()) return """{"error": "缺少 imageId"}"""
        val raw = when {
            args.has("tags") -> {
                val value = args.opt("tags")
                if (value is JSONArray) {
                    (0 until value.length()).mapNotNull {
                        value.optString(it).takeIf(String::isNotBlank)
                    }.joinToString(", ")
                } else {
                    value?.toString().orEmpty()
                }
            }
            else -> ""
        }
        if (raw.isBlank()) return """{"error": "缺少 tags"}"""
        val image = allGalleryImages.firstOrNull { it.id == imageId }
            ?: return """{"error": "找不到 id 为 $imageId 的图片"}"""
        updateImageTags(image, raw)
        return """{"ok": true, "message": "已把图片的归档 tag 更新为：${normalizeArchiveTags(raw).joinToString(", ")}"}"""
    }

    private suspend fun executeReadSkill(args: JSONObject): String {
        val name = args.optString("name", "").trim()
        if (name.isBlank()) return """{"error": "缺少技能名称"}"""
        val path = args.optString("path", "").trim().ifBlank { null }
        val content = skillStorage.readSkill(name, path)
            ?: return """{"error": "技能不存在：$name${path?.let { "/$it" } ?: ""}（可用 list_skills 查看）"}"""
        return JSONObject()
            .put("name", name)
            .put("path", path ?: "SKILL.md")
            .put("content", content.take(MAX_SKILL_READ_CHARS))
            .toString()
    }

    private fun executeListSkills(): String {
        val arr = JSONArray()
        skills.forEach { skill ->
            arr.put(JSONObject()
                .put("name", skill.name)
                .put("size", skill.size)
                .put("description", skill.description ?: JSONObject.NULL)
                .put("has_sub_files", skill.hasSubFiles))
        }
        return JSONObject().put("skills", arr).put("total", arr.length()).toString()
    }

    /** 生图表单 → 工具 JSON（get_generation_form / update_generation_form 返回共用） */
    private fun formToToolJson(): JSONObject = JSONObject()
        .put("characterTags", form.characterTags)
        .put("clothingTags", form.clothingTags)
        .put("actionTags", form.actionTags)
        .put("expressionTags", form.expressionTags)
        .put("compositionTags", form.compositionTags)
        .put("archiveTags", form.archiveTags)
        .put("artist", form.artist)
        .put("negativePrompt", form.negativePrompt)
        .put("size", form.size)
        .put("steps", form.steps)
        .put("scale", form.scale)
        .put("cfg", form.cfg)
        .put("sampler", form.sampler)
        .put("batchCount", form.normalizedBatchCount())
        .put("presetName", form.presetName)

    private fun executeGetGenerationForm(): String = formToToolJson().toString()

    private fun executeListPresets(): String {
        val arr = JSONArray()
        presets.forEach { preset ->
            arr.put(JSONObject()
                .put("id", preset.id)
                .put("name", preset.name)
                .put("tag", preset.tag)
                .put("characterTags", preset.characterTags)
                .put("clothingTags", preset.clothingTags)
                .put("actionTags", preset.actionTags)
                .put("expressionTags", preset.expressionTags)
                .put("compositionTags", preset.compositionTags)
                .put("artist", preset.artist)
                .put("negativePrompt", preset.negativePrompt))
        }
        return JSONObject().put("presets", arr).put("total", arr.length()).toString()
    }

    private fun executeListStyles(): String {
        val arr = JSONArray()
        stylePresets.forEach { style ->
            arr.put(JSONObject().put("id", style.id).put("name", style.name))
        }
        return JSONObject().put("styles", arr).put("total", arr.length()).toString()
    }

    private fun executeGetStyle(args: JSONObject): String {
        if (!args.has("styleId")) return """{"error": "缺少 styleId"}"""
        val styleId = args.optInt("styleId", -1)
        val style = stylePresets.firstOrNull { it.id == styleId }
            ?: return """{"error": "找不到 id 为 $styleId 的样式（可用 list_styles 查看）"}"""
        return JSONObject()
            .put("id", style.id)
            .put("name", style.name)
            .put("artistPrompt", style.artistPrompt)
            .put("positivePrompt", style.positivePrompt)
            .put("negativePrompt", style.negativePrompt)
            .put("steps", style.steps)
            .put("scale", style.scale)
            .put("cfg", style.cfg)
            .put("sampler", style.sampler)
            .put("tags", JSONObject().apply {
                style.tags.forEach { (key, values) -> put(key, JSONArray(values)) }
            })
            .toString()
    }

    private fun executeGetGenerationStatus(): String {
        val arr = JSONArray()
        generationTasks.forEach { task ->
            arr.put(JSONObject()
                .put("id", task.id)
                .put("ordinal", task.ordinal)
                .put("batchNo", task.batchNo)
                .put("state", task.state.name)
                .put("progress", task.progress)
                .put("message", task.message))
        }
        return JSONObject().put("tasks", arr).put("total", arr.length()).toString()
    }

    // === 技能库管理 ===

    fun importSkill(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val context = getApplication<Application>()
                val displayName = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.ifBlank { null }
                    ?: "skill_${System.currentTimeMillis()}"
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    // 探测 zip（PK 魔数），zip 走批量导入，否则按单文件导入
                    val pushback = PushbackInputStream(raw, 4)
                    val head = ByteArray(4)
                    val read = pushback.read(head)
                    if (read > 0) pushback.unread(head, 0, read)
                    val isZip = (read >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) ||
                        displayName.endsWith(".zip", ignoreCase = true)
                    if (isZip) {
                        skillStorage.importSkillZip(pushback)
                    } else {
                        listOf(skillStorage.importSkill(displayName, pushback))
                    }
                } ?: error("无法读取文件")
            }.onSuccess { names ->
                refreshSkills()
                statusMessage = if (names.size > 1) {
                    "已从压缩包导入 ${names.size} 个技能"
                } else {
                    "技能已导入，可在对话中让助手读取"
                }
            }.onFailure {
                statusMessage = "技能导入失败：${it.message.orEmpty()}"
            }
        }
    }

    fun deleteSkill(name: String) {
        viewModelScope.launch {
            skillStorage.deleteSkill(name)
            refreshSkills()
        }
    }

    fun refreshSkills() {
        skills = skillStorage.listSkills()
    }

    private suspend fun executeMcpTool(fullName: String, args: JSONObject): String {
        val found = findMcpTool(fullName)
            ?: return """{"error": "MCP 工具不存在：$fullName"}"""
        val server = found.first
        val tool = found.second
        val session = mcpSessions[server.id] ?: ensureMcpSession(server)
            ?: return """{"error": "MCP 服务器未连接：${server.name}"}"""
        return try {
            val result = McpClient.callTool(server, session, tool.name, args)
            JSONObject().put("ok", !result.isError).put("content", result.text).toString()
        } catch (error: Throwable) {
            // 会话可能失效：重连一次再试
            mcpSessions.remove(server.id)
            val newSession = ensureMcpSession(server)
                ?: return """{"error": "MCP 调用失败：${error.message.orEmpty()}"}"""
            val retried = runCatching { McpClient.callTool(server, newSession, tool.name, args) }
            if (retried.isSuccess) {
                val result = retried.getOrThrow()
                JSONObject().put("ok", !result.isError).put("content", result.text).toString()
            } else {
                """{"error": "MCP 调用失败：${retried.exceptionOrNull()?.message.orEmpty()}"}"""
            }
        }
    }

    private fun findMcpTool(fullName: String): Pair<McpServerConfig, McpTool>? {
        for ((serverId, tools) in mcpToolsByServer) {
            val prefix = mcpToolPrefix(serverId)
            if (fullName.startsWith(prefix)) {
                val toolName = fullName.removePrefix(prefix)
                val tool = tools.firstOrNull { it.name == toolName }
                if (tool != null) {
                    val server = mcpServers.firstOrNull { it.id == serverId }
                    if (server != null) return server to tool
                }
            }
        }
        return null
    }

    private fun mcpToolPrefix(serverId: String): String = "mcp_${serverId.take(8)}_"

    // === MCP 服务器管理 ===

    fun saveMcpServer(id: String?, name: String, url: String, token: String, enabled: Boolean) {
        val normalizedId = id ?: UUID.randomUUID().toString()
        val existing = mcpServers.firstOrNull { it.id == normalizedId }
        val server = McpServerConfig(
            id = normalizedId,
            name = name.trim().ifBlank { "未命名" },
            url = url.trim().trimEnd('/'),
            token = token.trim(),
            enabled = enabled
        )
        mcpServers = if (existing != null) {
            mcpServers.map { if (it.id == normalizedId) server else it }
        } else {
            mcpServers + server
        }
        saveMcpServers()
        mcpSessions.remove(normalizedId)
        if (enabled) {
            connectMcpServer(server)
        } else {
            mcpToolsByServer = mcpToolsByServer - normalizedId
            mcpStatus = mcpStatus + (normalizedId to McpServerStatus(McpState.DISCONNECTED, "已停用", 0))
        }
    }

    fun deleteMcpServer(id: String) {
        mcpServers = mcpServers.filter { it.id != id }
        mcpSessions.remove(id)
        mcpToolsByServer = mcpToolsByServer - id
        mcpStatus = mcpStatus - id
        saveMcpServers()
    }

    fun connectMcpServer(server: McpServerConfig) {
        if (mcpStatus[server.id]?.state == McpState.CONNECTING) return
        viewModelScope.launch {
            mcpStatus = mcpStatus + (server.id to McpServerStatus(McpState.CONNECTING, "连接中…", 0))
            try {
                val session = McpClient.initialize(server)
                val tools = McpClient.listTools(server, session)
                mcpSessions[server.id] = session
                mcpToolsByServer = mcpToolsByServer + (server.id to tools)
                mcpStatus = mcpStatus + (server.id to McpServerStatus(McpState.CONNECTED, "已连接", tools.size))
                statusMessage = "MCP「${server.name}」已连接，发现 ${tools.size} 个工具"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                mcpSessions.remove(server.id)
                mcpStatus = mcpStatus + (server.id to McpServerStatus(McpState.FAILED, error.message.orEmpty(), 0))
                statusMessage = "MCP「${server.name}」连接失败：${error.message.orEmpty()}"
            }
        }
    }

    fun connectAllMcpServers() {
        mcpServers.filter { it.enabled }.forEach { connectMcpServer(it) }
    }

    /** 聊天前懒连接：挂起等待连接完成，失败返回 null */
    private suspend fun ensureMcpSession(server: McpServerConfig): McpSession? {
        mcpSessions[server.id]?.let { return it }
        return try {
            val session = McpClient.initialize(server)
            val tools = McpClient.listTools(server, session)
            mcpSessions[server.id] = session
            mcpToolsByServer = mcpToolsByServer + (server.id to tools)
            mcpStatus = mcpStatus + (server.id to McpServerStatus(McpState.CONNECTED, "已连接", tools.size))
            session
        } catch (error: Throwable) {
            mcpStatus = mcpStatus + (server.id to McpServerStatus(McpState.FAILED, error.message.orEmpty(), 0))
            null
        }
    }

    // === LLM / MCP 持久化 ===

    private fun updateLlmProvider(id: String, transform: (LlmProvider) -> LlmProvider) {
        llmProviders = llmProviders.map { if (it.id == id) transform(it) else it }
        saveLlmProviders()
    }

    private fun saveLlmProviders() {
        val arr = JSONArray()
        llmProviders.forEach { provider ->
            arr.put(JSONObject().apply {
                put("id", provider.id)
                put("name", provider.name)
                put("baseUrl", provider.baseUrl)
                put("apiKey", provider.apiKey)
                put("models", JSONArray().apply {
                    provider.models.forEach { model ->
                        put(JSONObject().apply {
                            put("name", model.name)
                            put("supportsThinking", model.supportsThinking)
                            put("hasReasoningContent", model.hasReasoningContent)
                            put("supportsTools", model.supportsTools)
                            put("supportsVision", model.supportsVision)
                        })
                    }
                })
                put("activeModel", provider.activeModel)
            })
        }
        llmPrefs.edit()
            .putString("providers", arr.toString())
            .putString("active_provider", llmActiveProviderId)
            .apply()
    }

    private fun loadLlmProviders(): List<LlmProvider> {
        val raw = llmPrefs.getString("providers", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                // 老格式迁移：供应商级能力作为新模型列表的默认能力
                val legacyFlags = LlmModel(
                    name = "",
                    supportsThinking = obj.optBoolean("supportsThinking", true),
                    hasReasoningContent = obj.optBoolean("hasReasoningContent", true),
                    supportsTools = obj.optBoolean("supportsTools", true),
                    supportsVision = obj.optBoolean("supportsVision", false)
                )
                val models = obj.optJSONArray("models")?.let { modelsArr ->
                    (0 until modelsArr.length()).mapNotNull { j ->
                        val item = modelsArr.opt(j)
                        when (item) {
                            is JSONObject -> {
                                val name = item.optString("name")
                                name.takeIf(String::isNotBlank)?.let {
                                    LlmModel(
                                        name = it,
                                        supportsThinking = item.optBoolean("supportsThinking", legacyFlags.supportsThinking),
                                        hasReasoningContent = item.optBoolean("hasReasoningContent", legacyFlags.hasReasoningContent),
                                        supportsTools = item.optBoolean("supportsTools", legacyFlags.supportsTools),
                                        supportsVision = item.optBoolean("supportsVision", legacyFlags.supportsVision)
                                    )
                                }
                            }
                            is String -> item.takeIf(String::isNotBlank)?.let { legacyFlags.copy(name = it) }
                            else -> null
                        }
                    }
                } ?: emptyList()
                LlmProvider(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    baseUrl = obj.optString("baseUrl"),
                    apiKey = obj.optString("apiKey"),
                    models = models,
                    activeModel = obj.optString("activeModel")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveMcpServers() {
        val arr = JSONArray()
        mcpServers.forEach { server ->
            arr.put(JSONObject().apply {
                put("id", server.id)
                put("name", server.name)
                put("url", server.url)
                put("token", server.token)
                put("enabled", server.enabled)
            })
        }
        mcpPrefs.edit().putString("servers", arr.toString()).apply()
    }

    private fun loadMcpServers(): List<McpServerConfig> {
        val raw = mcpPrefs.getString("servers", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                McpServerConfig(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    url = obj.optString("url"),
                    token = obj.optString("token"),
                    enabled = obj.optBoolean("enabled", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun loadLocalData() {
        presets = withContext(Dispatchers.IO) { database.listPresets() }
        loadGallery()
    }

    private suspend fun loadGallery() {
        allGalleryImages = withContext(Dispatchers.IO) { database.listImages() }
        val availableIds = allGalleryImages.mapTo(mutableSetOf()) { it.id }
        gallerySelection = GallerySelection(gallerySelection.ids.intersect(availableIds))
        availableArchiveTags = sortArchiveTags(
            allGalleryImages
                .flatMap { it.archiveTags }
                .distinctBy { it.lowercase(Locale.ROOT) }
        )
        applyGalleryFilters()
    }

    private fun applyGalleryFilters() {
        val query = idQuery.trim()
        galleryImages = sortImages(
            allGalleryImages.filter { image ->
                (!favoriteOnly || image.favorite) &&
                    (selectedArchiveTag == null || image.matchesArchiveTag(selectedArchiveTag!!)) &&
                    (query.isBlank() || image.id.contains(query, ignoreCase = true))
            },
            sortOrder
        )
        prefetchGalleryThumbnails(galleryImages)
    }

    /**
     * 后台预解码前若干张缩略图到缓存:切到图库 tab 时网格直接命中缓存,
     * 避免首次展示成批解码、主线程集中接收位图造成的切页卡顿
     */
    private fun prefetchGalleryThumbnails(images: List<ImageRecord>) {
        if (images.isEmpty()) return
        viewModelScope.launch {
            images.take(GALLERY_THUMBNAIL_PREFETCH_COUNT).forEach { image ->
                if (GalleryThumbnailCache.get(image.localUri) == null) {
                    withContext(galleryImageDecodeDispatcher) {
                        runCatching {
                            decodeGalleryBitmap(
                                uri = Uri.parse(image.localUri),
                                resolver = getApplication<Application>().contentResolver,
                                maxDimension = GALLERY_THUMBNAIL_MAX_DIMENSION
                            )
                        }.getOrNull()?.let { GalleryThumbnailCache.put(image.localUri, it) }
                    }
                }
            }
        }
    }

    private fun selectedGalleryImages(): List<ImageRecord> = allGalleryImages.filter {
        it.id in gallerySelection.ids
    }

    private fun timestampForFileName(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    override fun onCleared() {
        generationBatchJobs.forEach { it.cancel() }
        activeGenerationClients.values.forEach { it.cancelActiveRequests() }
        imageStorage.clearGenerationPreviews()
        // 退出前保存当前 LLM 对话（文件小，同步写可接受）
        runCatching { kotlinx.coroutines.runBlocking { saveLlmConversation() } }
        notificationChannel.close()
        database.closeDatabase()
        super.onCleared()
    }
}

private const val MAX_LLM_TOOL_ROUNDS = 10

/** 内置默认 system prompt 头部（人设 + 规则）；用户自定义为空时使用，动态上下文单独附加 */
private const val DEFAULT_LLM_SYSTEM_PROMPT = """你是 Nai2Android 应用内置的"改图助手"，帮助用户修改生图配置、调用生图和管理应用图库。用简体中文回答，保持简洁。

规则：归档 tag 仅用于图库内部分类，不影响生图——只有复刻/原样重绘某张图时，才把归档 tag 改为被复刻图的归档 tag（同系列方便分类），其他情况不得自主修改；用户明确指示时可用 set_archive_tags 修改已有图片的归档分类。反向提示词留空或填"默认"时，提交会自动使用服务端默认反向提示词。修改图库信息前，若用户未指明具体图片，先调用 list_gallery_images 列出图片请用户确认；用户给出图片 id 时用 get_gallery_image 读取该图；查看/修改表单用 get_generation_form / update_generation_form，确认配置后再调用 generate_images。"""

/** 读取单个技能内容的最大字符数（防止工具结果过大） */
private const val MAX_SKILL_READ_CHARS = 60_000

/** 单次对话最多附加的图库图片数 */
private const val MAX_LLM_ATTACHED_IMAGES = 4

/** 附加图片发送前缩放的最长边（控制 token 成本） */
private const val LLM_IMAGE_MAX_DIMENSION = 1024

/** 内置工具：改表单 / 生图 / 列图库 / 改归档 tag（schema 与 Domain.kt 字段对齐） */
private val LLM_BUILTIN_TOOLS = listOf(
    LlmToolDefinition(
        name = "update_generation_form",
        description = "修改生图表单字段（只传需要修改的字段）。角色/服饰/动作/神态/构图为 tag 文本，多个 tag 用逗号分隔；size 取值：竖图/横图/方图/2K竖图/2K横图/2K方图/4K竖图/4K横图/4K方图；sampler 取值：k_dpmpp_2m_sde/k_dpmpp_2m/k_dpmpp_sde/k_dpmpp_2s_ancestral/k_euler_ancestral/k_euler。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("characterTags", JSONObject().put("type", "string").put("description", "角色tag"))
                put("clothingTags", JSONObject().put("type", "string").put("description", "服饰tag"))
                put("actionTags", JSONObject().put("type", "string").put("description", "动作tag"))
                put("expressionTags", JSONObject().put("type", "string").put("description", "神态tag"))
                put("compositionTags", JSONObject().put("type", "string").put("description", "构图tag"))
                put("artist", JSONObject().put("type", "string").put("description", "artist/质量前缀"))
                put("negativePrompt", JSONObject().put("type", "string").put("description", "反向提示词"))
                put("archiveTags", JSONObject().put("type", "string").put("description", "图库归档tag，仅应用内分类"))
                put("size", JSONObject().put("type", "string").put("description", "画幅"))
                put("steps", JSONObject().put("type", "integer").put("description", "步数 1-28"))
                put("scale", JSONObject().put("type", "number").put("description", "Scale 1-20"))
                put("cfg", JSONObject().put("type", "number").put("description", "CFG 0-1"))
                put("sampler", JSONObject().put("type", "string").put("description", "采样器"))
                put("batchCount", JSONObject().put("type", "integer").put("description", "并发张数 1-4"))
            })
            put("required", JSONArray())
        }
    ),
    LlmToolDefinition(
        name = "generate_images",
        description = "按当前生图表单开始生成图片。可选 count 覆盖并发张数（1-4）；archiveTags 为生成前写入的图库归档 tag（按画面内容概括，如「夜景赛博」）。生成后图片会显示在创作页预览区。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("count", JSONObject().put("type", "integer").put("description", "并发张数 1-4"))
                put("archiveTags", JSONObject().put("type", "string").put("description", "图库归档 tag，生成前写入"))
            })
            put("required", JSONArray())
        }
    ),
    LlmToolDefinition(
        name = "list_gallery_images",
        description = "列出应用图库中的图片（按时间倒序，分页返回 id、时间、完整 prompt、角色/服饰/动作/构图分块 tag、归档tag、收藏等）。total 为总数，offset 用于翻页；可按归档 tag 过滤。图库可能数百张，需要时翻页浏览。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("limit", JSONObject().put("type", "integer").put("description", "最多返回数量 1-200，默认50"))
                put("offset", JSONObject().put("type", "integer").put("description", "跳过前 N 张用于翻页，默认0"))
                put("tag", JSONObject().put("type", "string").put("description", "按归档tag过滤，可选"))
            })
            put("required", JSONArray())
        }
    ),
    LlmToolDefinition(
        name = "get_gallery_image",
        description = "按图片 id 读取单张图片的完整信息（含角色/服饰/动作/构图分块 tag、完整 prompt、artist、反向提示词、步数/Scale/CFG/采样器）。用户提到某张图的 id 时，或需要图片完整参数时使用。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("imageId", JSONObject().put("type", "string").put("description", "图片 id"))
            })
            put("required", JSONArray().put("imageId"))
        }
    ),
    LlmToolDefinition(
        name = "set_archive_tags",
        description = "修改应用图库中指定图片的归档 tag（仅影响应用内分类，不影响生图）。修改前请先用 list_gallery_images 确认图片。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("imageId", JSONObject().put("type", "string").put("description", "图片 id"))
                put("tags", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("description", "归档 tag 列表"))
            })
            put("required", JSONArray().put("imageId").put("tags"))
        }
    ),
    LlmToolDefinition(
        name = "list_skills",
        description = "列出当前可用的技能库（Agent Skills），返回技能名称、说明、大小与是否含子文件。执行需要技能知识的任务前先调用本工具。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject())
            put("required", JSONArray())
        }
    ),
    LlmToolDefinition(
        name = "read_skill",
        description = "读取指定技能的内容（最多60000字符）。多文件技能：name 为技能名，path 可选指定要读取的子文件（相对技能目录的路径，如 tags-body.md、adult/acts.md），不带 path 时读取入口文件 SKILL.md；扁平单文件技能直接传 name 即可。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("name", JSONObject().put("type", "string").put("description", "技能名称"))
                put("path", JSONObject().put("type", "string").put("description", "可选：子文件相对路径，缺省读取 SKILL.md"))
            })
            put("required", JSONArray().put("name"))
        }
    ),
    LlmToolDefinition(
        name = "get_generation_form",
        description = "读取当前生图表单的全部字段（角色/服饰/动作/神态/构图 tag、artist、反向提示词、画幅、步数、Scale、CFG、采样器、并发数、归档 tag）。表单状态请以本工具返回为准，生图前建议先调用确认当前配置。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject())
            put("required", JSONArray())
        }
    ),
    LlmToolDefinition(
        name = "list_presets",
        description = "列出应用内全部预设（用户保存的角色配置），返回 id、名称、tag 与五块 tag、artist、反向提示词。需要套用预设、或用户提到预设名时使用。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject())
            put("required", JSONArray())
        }
    ),
    LlmToolDefinition(
        name = "list_styles",
        description = "列出样式库的摘要（id 与名称，不含详细参数）。样式库可能上百条，先列摘要，需要具体某个样式的完整参数时用 get_style。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject())
            put("required", JSONArray())
        }
    ),
    LlmToolDefinition(
        name = "get_style",
        description = "按 id 读取单个样式的完整内容（artistPrompt、positivePrompt、negativePrompt、步数、Scale、CFG、采样器、tags）。用户提到某个样式时，用 list_styles 找到 id 后调用本工具获取参数，再通过 update_generation_form 套用到表单。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("styleId", JSONObject().put("type", "integer").put("description", "样式 id（来自 list_styles）"))
            })
            put("required", JSONArray().put("styleId"))
        }
    ),
    LlmToolDefinition(
        name = "get_generation_status",
        description = "读取当前生成任务队列的状态（每张图的提交/排队/生成中/下载中/完成/失败/取消状态、进度百分比、批次）。调用 generate_images 后可用本工具查询生成进度。",
        parameters = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject())
            put("required", JSONArray())
        }
    )
)
