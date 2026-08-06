package cn.sta1n.nai2android

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** 技能文件信息（文件名为技能名，内容为文本/Markdown） */
data class SkillInfo(
    val name: String,
    val size: Long,
    val modified: Long,
    /** SKILL.md frontmatter 中的 description（可能为空） */
    val description: String? = null,
    /** 是否为多文件技能（目录含 SKILL.md + 子文件） */
    val hasSubFiles: Boolean = false
)

/**
 * Agent Skill 存储：filesDir/skills 目录
 *
 * 支持两种形态（主流 Agent Skills 格式 + 旧版扁平格式）：
 * 1. 目录技能（多文件）：`skills/<技能名>/SKILL.md` 为入口，可含任意子文件与嵌套子目录
 * 2. 扁平技能（兼容旧版）：`skills/<技能名>.md` 单文件
 *
 * LLM 助手通过 list_skills / read_skill 工具按需读取；
 * read_skill 支持 path 参数读取目录技能的子文件。
 */
class SkillStorage(context: Context) {
    private val dir = File(context.filesDir, "skills").apply { mkdirs() }

    /** 解析 SKILL.md 开头 YAML frontmatter 的 name / description（容错，解析失败返回 null） */
    private fun parseFrontmatter(text: String): Pair<String?, String?> {
        if (!text.trimStart().startsWith("---")) return null to null
        var name: String? = null
        var description: String? = null
        for (line in text.lines().drop(1)) {
            val t = line.trim()
            if (t == "---") break
            if (t.startsWith("name:")) {
                name = t.removePrefix("name:").trim().trim('"', '\'')
            } else if (t.startsWith("description:")) {
                description = t.removePrefix("description:").trim().trim('"', '\'')
            }
        }
        return name to description
    }

    /** 同步读取（目录小，列表操作足够快）。同名时目录技能优先于扁平技能。 */
    fun listSkills(): List<SkillInfo> {
        val result = mutableListOf<SkillInfo>()
        val seen = mutableSetOf<String>()
        // 第一遍：目录技能
        dir.listFiles()?.filter { it.isDirectory }?.forEach { f ->
            val skillMd = File(f, "SKILL.md")
            if (skillMd.isFile) {
                seen += f.name
                val (_, desc) = parseFrontmatter(skillMd.readText().take(4096))
                val totalSize = f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                val hasSub = f.listFiles()?.any { it.isFile && !it.name.equals("SKILL.md", true) } == true
                result += SkillInfo(
                    name = f.name,
                    size = totalSize,
                    modified = skillMd.lastModified(),
                    description = desc,
                    hasSubFiles = hasSub
                )
            }
        }
        // 第二遍：扁平技能（兼容旧版，跳过与目录技能同名的）
        dir.listFiles()?.filter { it.isFile && it.extension.equals("md", ignoreCase = true) }?.forEach { f ->
            if (f.nameWithoutExtension in seen) return@forEach
            seen += f.nameWithoutExtension
            val (_, desc) = parseFrontmatter(f.readText().take(4096))
            result += SkillInfo(
                name = f.nameWithoutExtension,
                size = f.length(),
                modified = f.lastModified(),
                description = desc
            )
        }
        return result.sortedBy { it.name }
    }

    /**
     * 读取技能内容。
     * - 目录技能：path 为空读 `SKILL.md`，否则读 `<name>/<path>` 子文件（含嵌套目录）
     * - 扁平技能：path 必须为空
     * - 非法路径（绝对路径 / 包含 `..` 穿越）返回 null
     */
    suspend fun readSkill(name: String, path: String? = null): String? = withContext(Dispatchers.IO) {
        val dirSkill = File(dir, name)
        val flatSkill = File(dir, "$name.md")
        val file = when {
            path.isNullOrBlank() -> {
                if (dirSkill.isDirectory) File(dirSkill, "SKILL.md") else flatSkill
            }
            dirSkill.isDirectory -> resolveSafe(dirSkill, path)
            else -> null
        }
        file?.takeIf { it.isFile }?.readText()
    }

    /** 路径安全解析：只允许技能目录内的相对路径，拒绝绝对路径与 .. 穿越 */
    private fun resolveSafe(root: File, path: String): File? {
        val normalized = path.replace('\\', '/').trim()
        if (normalized.isBlank() || normalized.startsWith("/") || normalized.contains(":")) return null
        if (normalized.split('/').any { it == ".." || it == "." || it.isEmpty() }) return null
        return runCatching {
            val target = File(root, normalized)
            target.takeIf { it.canonicalPath.startsWith(root.canonicalPath + File.separator) }
        }.getOrNull()
    }

    /** 导入单文件技能，返回规范化后的技能名（强制 .md 扩展名） */
    suspend fun importSkill(fileName: String, input: InputStream): String = withContext(Dispatchers.IO) {
        val safeName = fileName
            .substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "skill" }
        val target = File(dir, "$safeName.md")
        input.use { it.copyTo(target.outputStream()) }
        safeName
    }

    /**
     * 从 zip 技能包导入多个技能，返回导入的技能名列表。
     * 规则：
     * - 含 SKILL.md 的技能目录（如 my-skill/SKILL.md + my-skill/子文件.md，支持嵌套）→ 整体导入为目录技能
     * - zip 根目录的 SKILL.md → 整包作为一个目录技能（技能名取 frontmatter name，缺省 "skill"）
     * - 根目录散装 .md → 每个导入为扁平技能（兼容旧版）
     * - 其余非 md 文件（如 __MACOSX、图片、说明文件）→ 忽略
     */
    suspend fun importSkillZip(input: InputStream): List<String> = withContext(Dispatchers.IO) {
        val bytes = input.readBytes()
        // 第一遍：扫描，识别含 SKILL.md 的顶层目录 / 根 SKILL.md
        val skillDirs = mutableSetOf<String>()
        var rootHasSkillMd = false
        runCatching {
            ZipInputStream(bytes.inputStream().buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val n = entry.name.replace('\\', '/')
                        val folder = n.substringBeforeLast('/', "")
                        val file = n.substringAfterLast('/')
                        when {
                            folder.isEmpty() && file.equals("SKILL.md", ignoreCase = true) -> rootHasSkillMd = true
                            folder.isNotEmpty() && file.equals("SKILL.md", ignoreCase = true) ->
                                skillDirs += folder.substringBefore('/')
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }

        val imported = mutableListOf<String>()
        ZipInputStream(bytes.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            // 整包技能：遇到根 SKILL.md 时解析技能名
            var rootSkillName: String? = null
            while (entry != null) {
                if (!entry.isDirectory) {
                    val n = entry.name.replace('\\', '/')
                    val folder = n.substringBeforeLast('/', "")
                    val file = n.substringAfterLast('/')
                    val top = folder.substringBefore('/')
                    val isSkillEntry = rootHasSkillMd ||
                        (folder.isNotEmpty() && skillDirs.contains(top))
                    val safe = n.split('/').none { it == ".." || it.startsWith("__MACOSX") }
                    if (isSkillEntry && safe) {
                        val name = if (rootHasSkillMd) {
                            // 根 SKILL.md：整包作为一个技能
                            if (rootSkillName == null) {
                                val content = zip.readBytes().toString(Charsets.UTF_8)
                                val (fmName, _) = parseFrontmatter(content)
                                rootSkillName = fmName
                                    ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    ?.ifBlank { null }
                                    ?: "skill"
                                val skillDir = File(dir, rootSkillName!!).apply { mkdirs() }
                                File(skillDir, "SKILL.md").writeText(content)
                                if (rootSkillName !in imported) imported += rootSkillName!!
                            } else {
                                val skillDir = File(dir, rootSkillName!!).apply { mkdirs() }
                                val target = resolveSafe(skillDir, n) ?: null
                                if (target != null && n.contains('/')) {
                                    target.parentFile?.mkdirs()
                                    zip.copyTo(target.outputStream())
                                } else if (target != null) {
                                    zip.copyTo(target.outputStream())
                                }
                            }
                            rootSkillName
                        } else {
                            // 目录技能：整体解压到 skills/<top>/ 下（去掉顶层目录段）
                            val skillDir = File(dir, top).apply { mkdirs() }
                            val relative = n.removePrefix("$top/")
                            val target = resolveSafe(skillDir, relative)
                            if (target != null) {
                                target.parentFile?.mkdirs()
                                zip.copyTo(target.outputStream())
                            }
                            top
                        }
                        if (name !in imported) imported += name
                    } else if (folder.isEmpty() && file.endsWith(".md", ignoreCase = true) && !rootHasSkillMd && safe) {
                        // 根目录散装 .md → 扁平技能
                        val safeName = file.substringBeforeLast('.')
                            .replace(Regex("[^A-Za-z0-9._-]"), "_")
                            .ifBlank { "skill" }
                        if (safeName !in imported) {
                            File(dir, "$safeName.md").apply { zip.copyTo(outputStream()) }
                            imported += safeName
                        }
                    } else {
                        zip.closeEntry()
                        entry = zip.nextEntry
                        continue
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        imported
    }

    suspend fun deleteSkill(name: String) = withContext(Dispatchers.IO) {
        val dirSkill = File(dir, name)
        if (dirSkill.isDirectory) {
            dirSkill.deleteRecursively()
        } else {
            File(dir, "$name.md").delete()
        }
    }
}
