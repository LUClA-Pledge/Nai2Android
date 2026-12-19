package cn.sta1n.nai2android

import java.text.Collator
import java.util.Locale

data class ImageRecord(
    val id: String,
    val localUri: String,
    val createdAt: Long,
    val prompt: String,
    val archiveTags: List<String>,
    val artist: String,
    val negativePrompt: String,
    val presetName: String,
    val favorite: Boolean,
    val savedToDevice: Boolean = false,
    val exportCount: Int = 0,
    val generation: GenerationMetadata = GenerationMetadata(),
    val characterTags: String = "",
    val clothingTags: String = "",
    val actionTags: String = "",
    val expressionTags: String = "",
    val compositionTags: String = ""
) {
    fun matchesArchiveTag(tag: String): Boolean = archiveTags.any {
        it.trim().equals(tag.trim(), ignoreCase = true)
    }

    fun isSavedToSystemGallery(): Boolean =
        exportCount > 0 || savedToDevice || localUri.startsWith("content://")

    /** 是否有分块tag数据（新记录才有） */
    fun hasBlockTags(): Boolean = characterTags.isNotBlank() || clothingTags.isNotBlank() ||
        actionTags.isNotBlank() || expressionTags.isNotBlank() || compositionTags.isNotBlank()
}

data class GenerationMetadata(
    val model: String = "",
    val size: String = "",
    val steps: Int = 0,
    val scale: Double = 0.0,
    val cfg: Double = 0.0,
    val sampler: String = "",
    val cost: Int = 0,
    val nocache: String = "",
    val noiseSchedule: String = ""
) {
    fun isEmpty(): Boolean = model.isBlank() && size.isBlank() && sampler.isBlank()
}

enum class GenerationTaskState {
    SUBMITTING,
    QUEUED,
    RUNNING,
    DOWNLOADING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class GenerationTask(
    val id: String,
    val ordinal: Int,
    val batchNo: Int = 1,
    val state: GenerationTaskState = GenerationTaskState.SUBMITTING,
    val progress: Int = 0,
    val message: String = ""
) {
    fun isTerminal(): Boolean = state in setOf(
        GenerationTaskState.COMPLETED,
        GenerationTaskState.FAILED,
        GenerationTaskState.CANCELLED
    )
}

/**
 * 创作页预览槽位：新提交的任务先占位（等待下载），完成后原位替换为图片。
 * 列表顺序即展示顺序（新提交在前，图片 1 最新），最多 [MAX_GENERATION_PREVIEWS] 个。
 */
sealed interface PreviewSlot {
    /** 任务已提交、图片尚未下载完成 */
    data class Pending(val taskId: String) : PreviewSlot

    /** 已完成下载的预览图 */
    data class Ready(val image: ImageRecord) : PreviewSlot
}

data class Preset(
    val id: String,
    val name: String,
    val tag: String = "",
    val characterTags: String = "",
    val clothingTags: String = "",
    val actionTags: String = "",
    val expressionTags: String = "",
    val compositionTags: String = "",
    val artist: String,
    val negativePrompt: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    /** 兼容老预设：如果五块都为空但tag有值，说明是老预设 */
    fun isLegacy(): Boolean = characterTags.isBlank() && clothingTags.isBlank() &&
        actionTags.isBlank() && expressionTags.isBlank() && compositionTags.isBlank() && tag.isNotBlank()

    /** 获取有效的角色块内容（老预设fallback到tag） */
    fun effectiveCharacterTags(): String = characterTags.ifBlank { if (isLegacy()) tag else "" }

    /** 拼接五块为完整tag（用于发送和显示） */
    fun combinedTag(): String = listOf(
        effectiveCharacterTags(), clothingTags, actionTags, expressionTags, compositionTags
    ).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
}

data class GenerationForm(
    val characterTags: String = "",
    val clothingTags: String = "",
    val actionTags: String = "",
    val expressionTags: String = "",
    val compositionTags: String = "",
    val archiveTags: String = "",
    val artist: String = "",
    val negativePrompt: String = "",
    val size: String = "竖图",
    val steps: Int = 28,
    val scale: Double = 6.0,
    val cfg: Double = 0.0,
    val sampler: String = "k_dpmpp_2m_sde",
    val batchCount: Int = 1,
    val presetName: String = ""
) {
    /** 拼接五个分块为最终提示词，跳过空块 */
    fun combinedPrompt(): String = listOf(characterTags, clothingTags, actionTags, expressionTags, compositionTags)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(", ")
}

data class JobPayload(
    val token: String,
    val tag: String,
    val model: String,
    val artist: String,
    val size: String,
    val cost: Int,
    val steps: Int,
    val scale: Double,
    val cfg: Double,
    val sampler: String,
    val negative: String,
    val nocache: String = "1",
    val noiseSchedule: String = "karras"
)

enum class SortOrder {
    NEWEST_FIRST,
    OLDEST_FIRST
}

data class GallerySelection(val ids: Set<String> = emptySet()) {
    fun toggle(id: String): GallerySelection = copy(
        ids = if (id in ids) ids - id else ids + id
    )

    fun selectAll(images: List<ImageRecord>): GallerySelection = copy(
        ids = images.mapTo(linkedSetOf()) { it.id }
    )

    fun remove(idsToRemove: Set<String>): GallerySelection = copy(
        ids = ids - idsToRemove
    )
}

fun normalizeArchiveTags(raw: String): List<String> {
    return raw
        .split(',', '\n', '，', ';', '；')
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinctBy { it.lowercase(Locale.ROOT) }
}

fun archiveTagsText(tags: List<String>): String = tags.joinToString(", ")

fun ImageRecord.withArchiveTags(raw: String): ImageRecord = copy(
    archiveTags = normalizeArchiveTags(raw)
)

fun sortImages(images: List<ImageRecord>, order: SortOrder): List<ImageRecord> {
    val comparator = compareBy<ImageRecord> { it.createdAt }
    return when (order) {
        SortOrder.NEWEST_FIRST -> images.sortedWith(comparator.reversed())
        SortOrder.OLDEST_FIRST -> images.sortedWith(comparator)
    }
}

/** 是否为汉字（CJK 统一表意文字及扩展区 A/兼容区） */
private fun Char.isHan(): Boolean = this in '\u4E00'..'\u9FFF' ||
    this in '\u3400'..'\u4DBF' ||
    this in '\uF900'..'\uFAFF'

/**
 * 归档 tag 排序：汉字开头的按拼音（首字字母序）排前，英文/数字/符号开头的按大小写不敏感字母序排后。
 * 拼音规则来自 zh 区域设置的 Collator（Android 与 JVM 均由 ICU/CLDR 提供，顺序一致）。
 */
fun sortArchiveTags(tags: List<String>): List<String> {
    val pinyinCollator = Collator.getInstance(Locale.CHINA)
    val (chinese, others) = tags.partition { it.firstOrNull()?.isHan() == true }
    return chinese.sortedWith(pinyinCollator) + others.sortedWith(String.CASE_INSENSITIVE_ORDER)
}

fun generationCostForSize(size: String, model: String = "nai-diffusion-4-5-full"): Int {
    val sizeCost = when (size) {
        "2K竖图", "2K横图", "2K方图" -> 15
        "4K竖图", "4K横图", "4K方图" -> 25
        else -> 1
    }
    // 与网站一致：V5 模型单张最低 5 点
    return maxOf(sizeCost, generationCostForModel(model))
}

fun generationCostForModel(model: String): Int = if (model == V5_MODEL) 5 else 1

/** 服务端可选的生图模型（与网页端下拉框一致），pair 为 (接口值, 显示名) */
const val V4_5_MODEL = "nai-diffusion-4-5-full"
const val V5_MODEL = "nai-diffusion-5-full"
val NAI_MODELS = listOf(V4_5_MODEL to "V4.5 完整版", V5_MODEL to "V5 完整版")

fun naiModelDisplayName(model: String): String =
    NAI_MODELS.firstOrNull { it.first == model }?.second ?: model

fun GenerationForm.normalizedBatchCount(): Int = batchCount.coerceIn(1, MAX_CONCURRENT_GENERATIONS)

fun GenerationForm.applyPreset(preset: Preset): GenerationForm = copy(
    characterTags = preset.effectiveCharacterTags(),
    clothingTags = preset.clothingTags,
    actionTags = preset.actionTags,
    expressionTags = preset.expressionTags,
    compositionTags = preset.compositionTags,
    archiveTags = preset.name,
    artist = preset.artist,
    negativePrompt = preset.negativePrompt,
    presetName = preset.name
)

fun GenerationForm.toGenerationMetadata(model: String): GenerationMetadata = GenerationMetadata(
    model = model.trim(),
    size = size,
    steps = steps.coerceIn(1, 28),
    scale = scale.coerceIn(1.0, 20.0),
    cfg = cfg.coerceIn(0.0, 1.0),
    sampler = sampler,
    cost = generationCostForSize(size, model),
    nocache = "1",
    noiseSchedule = "karras"
)

fun GenerationForm.toJobPayload(
    token: String,
    model: String = "nai-diffusion-4-5-full"
): JobPayload {
    val metadata = toGenerationMetadata(model)
    return JobPayload(
        token = token,
        tag = combinedPrompt().trim(),
        model = metadata.model,
        artist = artist.trim(),
        size = metadata.size,
        cost = metadata.cost,
        steps = metadata.steps,
        scale = metadata.scale,
        cfg = metadata.cfg,
        sampler = metadata.sampler,
        negative = negativePrompt.trim(),
        nocache = metadata.nocache,
        noiseSchedule = metadata.noiseSchedule
    )
}

fun defaultArchiveTags(form: GenerationForm): List<String> {
    val explicit = normalizeArchiveTags(form.archiveTags)
    if (explicit.isNotEmpty()) return explicit
    val presetTag = normalizeArchiveTags(form.combinedPrompt()).firstOrNull()
    return listOfNotNull(form.presetName.trim().takeIf(String::isNotEmpty), presetTag)
        .distinctBy { it.lowercase(Locale.ROOT) }
}

const val MAX_CONCURRENT_GENERATIONS = 4

/** 创作页预览区最多保留的生成结果张数：新图在前、编号小，超过后从最旧的开始覆盖 */
const val MAX_GENERATION_PREVIEWS = 12

/** 原有 GPT 生图历史合并到总图库时统一使用的归档 tag */
const val GPT_ARCHIVE_TAG = "GPT生成"

/** 记录本次运行期间发送给 NAI 的所有请求体（内存存储，进程结束后自动清除） */
data class RequestLogEntry(
    val timestamp: Long,
    val body: String
)

object RequestLogger {
    private val _logs = mutableListOf<RequestLogEntry>()
    val logs: List<RequestLogEntry> get() = _logs.toList()

    fun log(jsonBody: String) {
        _logs.add(0, RequestLogEntry(timestamp = System.currentTimeMillis(), body = jsonBody))
    }

    fun clear() {
        _logs.clear()
    }
}

/** 根据当前表单即时生成将要发送的请求体 JSON（用于预览，token 由调用方传入） */
fun GenerationForm.buildRequestPreview(
    token: String,
    model: String = "nai-diffusion-4-5-full"
): String {
    val payload = toJobPayload(token = token, model = model)
    return org.json.JSONObject()
        .put("token", payload.token)
        .put("tag", payload.tag)
        .put("model", payload.model)
        .put("artist", payload.artist)
        .put("size", payload.size)
        .put("cost", payload.cost)
        .put("steps", payload.steps)
        .put("scale", payload.scale)
        .put("cfg", payload.cfg)
        .put("sampler", payload.sampler)
        .put("negative", payload.negative)
        .put("nocache", payload.nocache)
        .put("noise_schedule", payload.noiseSchedule)
        .toString(2)
}
