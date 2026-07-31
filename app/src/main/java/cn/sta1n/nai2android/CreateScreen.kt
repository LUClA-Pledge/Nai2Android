package cn.sta1n.nai2android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import coil.compose.AsyncImage
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val CREATE_MULTILINE_FIELD_MAX_LINES = 4

internal fun createMultilineFieldMaxLines(minLines: Int): Int =
    maxOf(minLines, CREATE_MULTILINE_FIELD_MAX_LINES)

@Composable
fun CreateScreen(viewModel: NaiViewModel, modifier: Modifier = Modifier) {
    val form = viewModel.form
    val resolver = LocalContext.current.contentResolver
    var showRequestPreview by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier.imePadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenHeader(
            kicker = "CREATE / NAI2 API",
            title = "创作一张图",
            subtitle = "把想法交给模型，细节可以在生成前继续调整。"
            )
        }

        if (viewModel.presets.isNotEmpty()) {
            item {
                StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("我的快捷预设", fontWeight = FontWeight.Bold)
                        Text(
                            "一键带入常用的 tag、artist 和反向提示词",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        "${viewModel.presets.size} 个",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    viewModel.presets.forEach { preset ->
                        FilterChip(
                            selected = form.presetName == preset.name,
                            onClick = { viewModel.applyPreset(preset) },
                            label = { Text(preset.name) }
                        )
                    }
                }
                }
            }
        }

        if (viewModel.stylePresets.isNotEmpty()) {
            item {
                StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("风格库", fontWeight = FontWeight.Bold)
                        Text(
                            "来自 luoheyan.xyz 的社区风格预设，点击一键套用",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        "${viewModel.stylePresets.size} 个",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    viewModel.stylePresets.forEach { style ->
                        Column(
                            modifier = Modifier
                                .width(100.dp)
                                .clickable { viewModel.applyStylePreset(style) },
                            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AsyncImage(
                                model = style.imageUrl,
                                contentDescription = style.name,
                                modifier = Modifier
                                    .size(100.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Text(
                                style.name,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                }
            }
        } else if (viewModel.isStyleLibraryLoading) {
            item {
                StudioCard {
                    Text("正在加载风格库…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }

        item {
            StudioCard {
            StudioSectionHeader("01", "画面描述", "分块填写 tag，发送时自动拼接")
            TagBlockField(
                label = "角色",
                value = form.characterTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(characterTags = value) } },
                placeholder = "1girl, silver hair, red eyes"
            )
            TagBlockField(
                label = "服饰",
                value = form.clothingTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(clothingTags = value) } },
                placeholder = "dress, ribbon, high heels"
            )
            TagBlockField(
                label = "动作",
                value = form.actionTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(actionTags = value) } },
                placeholder = "standing, looking at viewer, wind"
            )
            TagBlockField(
                label = "构图（可选）",
                value = form.compositionTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(compositionTags = value) } },
                placeholder = "close-up, from above, depth of field"
            )
            FieldHint("发送时会把非空块用逗号拼接。空块会被自动跳过。")
            MultilineField(
                label = "图库归档 tag",
                value = form.archiveTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(archiveTags = value) } },
                placeholder = "雨夜, 银发, 赛博街道",
                minLines = 2
            )
            FieldHint("只用于 App 内分类和筛选，不会改变生图提示词。")
            Spacer(Modifier.height(2.dp))
            Text(
                "▶ 查看即将发送的请求体",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable { showRequestPreview = true }
            )
            }
        }

        item {
            StudioCard {
            StudioSectionHeader("02", "风格控制", "选择一个起点，也可以继续手改")
            MultilineField(
                label = "Artist / 质量前缀",
                value = form.artist,
                onValueChange = { value -> viewModel.updateForm { it.copy(artist = value) } },
                placeholder = "artist、质量词和风格词",
                minLines = 3
            )
            Text(
                "网站 artist 预设",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WEBSITE_ARTIST_PRESETS.forEach { preset ->
                    val selected = findWebsiteArtistPreset(form.artist)?.id == preset.id
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.applyArtistPreset(preset) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        label = { Text(preset.label) }
                    )
                }
            }
            MultilineField(
                label = "反向提示词",
                value = form.negativePrompt,
                onValueChange = { value -> viewModel.updateForm { it.copy(negativePrompt = value) } },
                placeholder = "bad hands, blurry, watermark ...",
                minLines = 3
            )
            }
        }

        item {
            StudioCard {
            StudioSectionHeader("03", "生成参数", "画幅越大，消耗的额度越高")
            DropdownField(
                label = "画幅 / 分辨率",
                value = form.size,
                options = listOf("竖图", "横图", "方图", "2K竖图", "2K横图", "2K方图", "4K竖图", "4K横图", "4K方图"),
                onValueChange = { value -> viewModel.updateForm { it.copy(size = value) } }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(
                    label = "步数",
                    value = form.steps.toString(),
                    onValueChange = { value -> viewModel.updateForm { it.copy(steps = value.toIntOrNull() ?: it.steps) } },
                    modifier = Modifier.weight(1f)
                )
                NumberField(
                    label = "Scale",
                    value = form.scale.toString(),
                    onValueChange = { value -> viewModel.updateForm { it.copy(scale = value.toDoubleOrNull() ?: it.scale) } },
                    modifier = Modifier.weight(1f)
                )
                NumberField(
                    label = "CFG",
                    value = form.cfg.toString(),
                    onValueChange = { value -> viewModel.updateForm { it.copy(cfg = value.toDoubleOrNull() ?: it.cfg) } },
                    modifier = Modifier.weight(1f)
                )
            }
            DropdownField(
                label = "采样器",
                value = form.sampler,
                options = listOf(
                    "k_dpmpp_2m_sde",
                    "k_dpmpp_2m",
                    "k_dpmpp_sde",
                    "k_dpmpp_2s_ancestral",
                    "k_euler_ancestral",
                    "k_euler"
                ),
                onValueChange = { value -> viewModel.updateForm { it.copy(sampler = value) } }
            )
            ConcurrentCountSlider(
                count = form.normalizedBatchCount(),
                onCountChange = { value ->
                    viewModel.updateForm { it.copy(batchCount = value) }
                }
            )
            }
        }

        if (viewModel.generationTasks.isNotEmpty()) {
            item {
                GenerationTaskStatusCard(viewModel.generationTasks)
            }
        }

        viewModel.currentGeneratedImage?.let { image ->
            item {
                CurrentGenerationPreview(
                    image = image,
                    images = viewModel.currentBatchImages,
                    archived = viewModel.isGeneratedImageArchived(image),
                    actionRunning = viewModel.isGeneratedImageActionRunning,
                    resolver = resolver,
                    onSelect = viewModel::selectGeneratedImage,
                    onArchive = { viewModel.archiveGeneratedImage(image) },
                    onExport = { viewModel.saveGeneratedImageToDevice(image) }
                )
            }
        }

        item {
            if (viewModel.isGenerating) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("正在生成……", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = viewModel::cancelGeneration,
                        modifier = Modifier.height(56.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("取消")
                    }
                }
            } else {
                Button(
                    onClick = viewModel::generate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "生成 ${form.normalizedBatchCount()} 张 · ${generationCostForSize(form.size) * form.normalizedBatchCount()} 点",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    if (showRequestPreview) {
        val previewJson = remember(form, viewModel.accessToken, viewModel.serviceSettings) {
            form.buildRequestPreview(
                token = viewModel.accessToken.ifBlank { "（未设置密钥）" },
                model = viewModel.serviceSettings?.defaultModel ?: "nai-diffusion-4-5-full"
            )
        }
        AlertDialog(
            onDismissRequest = { showRequestPreview = false },
            confirmButton = {
                OutlinedButton(onClick = { showRequestPreview = false }) { Text("关闭") }
            },
            title = { Text("请求体预览", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        previewJson,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
}

@Composable
private fun ConcurrentCountSlider(
    count: Int,
    onCountChange: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text("并发数量", fontWeight = FontWeight.SemiBold)
            Text("$count 张", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = count.toFloat(),
            onValueChange = { onCountChange(it.toInt()) },
            valueRange = 1f..MAX_CONCURRENT_GENERATIONS.toFloat(),
            steps = MAX_CONCURRENT_GENERATIONS - 2,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun GenerationTaskStatusCard(tasks: List<GenerationTask>) {
    StudioCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
        Text("生成任务", fontWeight = FontWeight.Bold)
        tasks.forEach { task ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text("第 ${task.ordinal} 张", fontSize = 13.sp)
                Text(
                    generationTaskStatusText(task),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun CurrentGenerationPreview(
    image: ImageRecord,
    images: List<ImageRecord>,
    archived: Boolean,
    actionRunning: Boolean,
    resolver: ContentResolver,
    onSelect: (String) -> Unit,
    onArchive: () -> Unit,
    onExport: () -> Unit
) {
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("当前生成结果", fontWeight = FontWeight.Bold)
                Text(
                    if (archived) "已归档到应用图库" else "预览尚未进入应用图库",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Text(
                "已导出 ${image.exportCount} 次",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (images.size > 1) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                images.reversed().forEachIndexed { index, candidate ->
                    FilterChip(
                        selected = candidate.id == image.id,
                        onClick = { onSelect(candidate.id) },
                        label = { Text("结果 ${index + 1}") }
                    )
                }
            }
        }
        LocalImage(
            uri = image.localUri,
            resolver = resolver,
            modifier = Modifier.fillMaxWidth(),
            preserveAspectRatio = true
        )
        Text(
            listOfNotNull(
                image.generation.size.takeIf(String::isNotBlank),
                "${image.generation.steps} steps".takeIf { image.generation.steps > 0 },
                image.generation.sampler.takeIf(String::isNotBlank)
            ).joinToString(" · "),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!archived) {
                Button(onClick = onArchive, enabled = !actionRunning) {
                    Icon(Icons.Filled.Collections, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("归档到图库")
                }
            }
            OutlinedButton(onClick = onExport, enabled = !actionRunning) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (image.exportCount > 0) "再次导出" else "导出到系统相册")
            }
        }
    }
}

private fun generationTaskStatusText(task: GenerationTask): String = when (task.state) {
    GenerationTaskState.SUBMITTING -> "正在提交"
    GenerationTaskState.QUEUED -> task.message.ifBlank { "排队中" }
    GenerationTaskState.RUNNING -> "正在生成 ${task.progress}%"
    GenerationTaskState.DOWNLOADING -> "正在下载"
    GenerationTaskState.COMPLETED -> "已完成"
    GenerationTaskState.FAILED -> task.message.ifBlank { "生成失败" }
    GenerationTaskState.CANCELLED -> "已取消"
}

@Composable
private fun MultilineField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    minLines: Int
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        minLines = minLines,
        maxLines = createMultilineFieldMaxLines(minLines),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun FieldHint(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp
    )
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    )
}

@Composable
private fun DropdownField(
    label: String,
    value: String,
    options: List<String>,
    onValueChange: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            ) {
                Text(value, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "展开选项")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onValueChange(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

/**
 * 带全选/复制/粘贴按钮的 tag 分块输入组件
 */
@Composable
private fun TagBlockField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    val context = LocalContext.current
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = value))
    }
    // 仅当外部强制改变value时（如套用预设/复用配置）才同步，不影响用户输入光标
    var lastEmittedValue by remember { mutableStateOf(value) }
    if (value != lastEmittedValue) {
        lastEmittedValue = value
        textFieldValue = TextFieldValue(text = value, selection = TextRange(value.length))
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = {
                        textFieldValue = TextFieldValue(text = "")
                        onValueChange("")
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "清空",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText(label, textFieldValue.text))
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "复制",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = clipboard.primaryClip
                        val pasted = clip?.getItemAt(0)?.text?.toString() ?: ""
                        textFieldValue = TextFieldValue(text = pasted, selection = TextRange(pasted.length))
                        onValueChange(pasted)
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Filled.ContentPaste,
                        contentDescription = "粘贴（替换）",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        OutlinedTextField(
            value = textFieldValue,
            onValueChange = { newValue ->
                textFieldValue = newValue
                lastEmittedValue = newValue.text
                onValueChange(newValue.text)
            },
            placeholder = { Text(placeholder) },
            minLines = 2,
            maxLines = CREATE_MULTILINE_FIELD_MAX_LINES,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
