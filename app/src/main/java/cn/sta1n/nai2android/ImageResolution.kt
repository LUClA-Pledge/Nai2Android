package cn.sta1n.nai2android

import android.graphics.BitmapFactory
import java.io.File

/**
 * 图片的实际像素尺寸。
 * GPT 类供应商不一定会按请求的 size 返回，因此展示时以文件本身的尺寸为准。
 */
internal data class ImageResolution(val width: Int, val height: Int) {
    /** 展示用文本，例如 1024×1024 */
    val text: String get() = "${width}×${height}"
}

/**
 * 只解析图片文件头读取真实尺寸，不做整图解码；文件缺失或格式不支持时返回 null。
 * 调用开销与文件大小无关，因此可以在历史列表里逐条探测。
 */
internal fun detectImageResolution(path: String): ImageResolution? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    return try {
        BitmapFactory.decodeFile(path, options)
        if (options.outWidth > 0 && options.outHeight > 0) {
            ImageResolution(options.outWidth, options.outHeight)
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}

/** 把 "2048x2048" 之类的请求尺寸解析成宽高；"auto" 等无法解析的值返回 null */
internal fun parseRequestedSize(raw: String): Pair<Int, Int>? {
    val parts = raw.trim().split('x', 'X', '×')
    if (parts.size != 2) return null
    val width = parts[0].trim().toIntOrNull() ?: return null
    val height = parts[1].trim().toIntOrNull() ?: return null
    if (width <= 0 || height <= 0) return null
    return width to height
}

/** 实际尺寸是否与请求一致；无法比较时（auto / 解析失败 / 探测失败）视为一致 */
internal fun resolutionMatchesRequest(requested: String, actual: ImageResolution?): Boolean {
    val parsed = parseRequestedSize(requested) ?: return true
    if (actual == null) return true
    return parsed.first == actual.width && parsed.second == actual.height
}

/** 请求尺寸的展示文本：统一用 × 分隔，无法解析时原样返回 */
internal fun formatRequestedSize(raw: String): String =
    parseRequestedSize(raw)?.let { (width, height) -> "${width}×${height}" } ?: raw

/**
 * 保存到系统相册时使用的图片格式。
 * 历史文件一律以 .png 命名（内容可能是 jpeg/webp），因此导出扩展名与 MIME 必须按内容判定。
 */
internal enum class ImageFileFormat(val extension: String, val mimeType: String) {
    PNG("png", "image/png"),
    JPEG("jpg", "image/jpeg"),
    WEBP("webp", "image/webp")
}

/**
 * 只读文件头嗅探真实图片格式（PNG / JPEG / WebP），与文件扩展名无关。
 * 文件缺失、损坏或格式未知时回退 PNG：与历史文件的命名保持一致，不引入新的失败分支。
 */
internal fun detectImageFormat(path: String): ImageFileFormat {
    val header = ByteArray(12)
    val read = try {
        File(path).inputStream().use { stream -> stream.read(header) }
    } catch (_: Exception) {
        return ImageFileFormat.PNG
    }
    if (read >= PNG_SIGNATURE.size && header.headerMatches(0, PNG_SIGNATURE)) return ImageFileFormat.PNG
    if (read >= JPEG_SIGNATURE.size && header.headerMatches(0, JPEG_SIGNATURE)) return ImageFileFormat.JPEG
    if (read >= 12 && header.headerMatches(0, RIFF_SIGNATURE) && header.headerMatches(8, WEBP_SIGNATURE)) {
        return ImageFileFormat.WEBP
    }
    return ImageFileFormat.PNG
}

private val PNG_SIGNATURE = intArrayOf(0x89, 0x50, 0x4E, 0x47)
private val JPEG_SIGNATURE = intArrayOf(0xFF, 0xD8, 0xFF)
private val RIFF_SIGNATURE = intArrayOf(0x52, 0x49, 0x46, 0x46)
private val WEBP_SIGNATURE = intArrayOf(0x57, 0x45, 0x42, 0x50)

private fun ByteArray.headerMatches(offset: Int, signature: IntArray): Boolean {
    if (offset + signature.size > size) return false
    for (index in signature.indices) {
        if ((this[offset + index].toInt() and 0xFF) != signature[index]) return false
    }
    return true
}
