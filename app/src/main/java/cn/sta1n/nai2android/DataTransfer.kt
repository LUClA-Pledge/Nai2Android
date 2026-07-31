package cn.sta1n.nai2android

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 全量数据导出/导入工具
 *
 * ZIP 结构：
 * ```
 * nai2android-backup/
 * ├── nai2android.db          (SQLite数据库：图库记录+预设)
 * ├── gallery/                (应用图库图片文件)
 * │   ├── img1.png
 * │   └── ...
 * └── gpt-history/            (GPT生图历史)
 *     ├── index.json
 *     ├── {id}-0.png
 *     └── ...
 * ```
 */
object DataTransfer {

    private const val ENTRY_DB = "nai2android-backup/nai2android.db"
    private const val PREFIX_GALLERY = "nai2android-backup/gallery/"
    private const val PREFIX_GPT = "nai2android-backup/gpt-history/"

    /**
     * 导出全部数据到指定输出流（ZIP格式）
     */
    suspend fun exportAll(context: Context, outputStream: OutputStream): String =
        withContext(Dispatchers.IO) {
            var fileCount = 0
            ZipOutputStream(outputStream.buffered()).use { zip ->
                // 1. 数据库文件
                val dbFile = context.getDatabasePath("nai2android.db")
                if (dbFile.exists()) {
                    zip.putNextEntry(ZipEntry(ENTRY_DB))
                    dbFile.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    fileCount++
                }

                // 2. 图库图片
                val galleryDir = File(context.filesDir, "gallery")
                if (galleryDir.exists() && galleryDir.isDirectory) {
                    galleryDir.listFiles()?.filter { it.isFile }?.forEach { file ->
                        zip.putNextEntry(ZipEntry("$PREFIX_GALLERY${file.name}"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        fileCount++
                    }
                }

                // 3. GPT历史
                val gptDir = File(context.filesDir, "gpt-history")
                if (gptDir.exists() && gptDir.isDirectory) {
                    gptDir.listFiles()?.filter { it.isFile }?.forEach { file ->
                        zip.putNextEntry(ZipEntry("$PREFIX_GPT${file.name}"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        fileCount++
                    }
                }
            }
            "已导出 $fileCount 个文件"
        }

    /**
     * 从ZIP输入流导入全部数据
     * @return 导入结果描述
     */
    suspend fun importAll(context: Context, inputStream: InputStream): String =
        withContext(Dispatchers.IO) {
            var restoredCount = 0
            val galleryDir = File(context.filesDir, "gallery").apply { mkdirs() }
            val gptDir = File(context.filesDir, "gpt-history").apply { mkdirs() }
            val dbFile = context.getDatabasePath("nai2android.db")
            var hasDb = false

            ZipInputStream(inputStream.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    when {
                        name == ENTRY_DB -> {
                            // 关闭数据库再覆盖
                            dbFile.parentFile?.mkdirs()
                            dbFile.outputStream().use { out -> zip.copyTo(out) }
                            hasDb = true
                            restoredCount++
                        }
                        name.startsWith(PREFIX_GALLERY) && !entry.isDirectory -> {
                            val fileName = name.removePrefix(PREFIX_GALLERY)
                            if (fileName.isNotBlank()) {
                                val target = File(galleryDir, fileName)
                                target.outputStream().use { out -> zip.copyTo(out) }
                                restoredCount++
                            }
                        }
                        name.startsWith(PREFIX_GPT) && !entry.isDirectory -> {
                            val fileName = name.removePrefix(PREFIX_GPT)
                            if (fileName.isNotBlank()) {
                                val target = File(gptDir, fileName)
                                target.outputStream().use { out -> zip.copyTo(out) }
                                restoredCount++
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            // 导入后修复GPT历史中的绝对路径
            if (hasDb) {
                fixGptHistoryPaths(gptDir)
            }

            "已导入 $restoredCount 个文件${if (hasDb) "（含数据库）" else "（未找到数据库）"}"
        }

    /**
     * 修复GPT历史 index.json 中的绝对路径，使其指向当前设备的目录
     */
    private fun fixGptHistoryPaths(gptDir: File) {
        val indexFile = File(gptDir, "index.json")
        if (!indexFile.exists()) return
        try {
            val content = indexFile.readText()
            val arr = org.json.JSONArray(content)
            val gptPath = gptDir.absolutePath
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                // 修复 imagePaths
                val images = obj.optJSONArray("imagePaths")
                if (images != null) {
                    for (j in 0 until images.length()) {
                        val old = images.optString(j)
                        val fileName = File(old).name
                        images.put(j, "$gptPath/$fileName")
                    }
                }
                // 修复 inputImagePaths
                val inputs = obj.optJSONArray("inputImagePaths")
                if (inputs != null) {
                    for (j in 0 until inputs.length()) {
                        val old = inputs.optString(j)
                        val fileName = File(old).name
                        inputs.put(j, "$gptPath/$fileName")
                    }
                }
            }
            indexFile.writeText(arr.toString())
        } catch (_: Exception) {
            // 解析失败不影响主流程
        }
    }
}
