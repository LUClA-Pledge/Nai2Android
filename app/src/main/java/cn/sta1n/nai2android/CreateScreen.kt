package cn.sta1n.nai2android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal const val CREATE_MULTILINE_FIELD_MAX_LINES = 4

internal fun createMultilineFieldMaxLines(minLines: Int): Int =
    maxOf(minLines, CREATE_MULTILINE_FIELD_MAX_LINES)

@Composable
fun CreateScreen(viewModel: NaiViewModel, modifier: Modifier = Modifier) {
    val form = viewModel.form
    val resolver = LocalContext.current.contentResolver
    var showRequestPreview by remember { mutableStateOf(false) }
    var showLlmChat by remember { mutableStateOf(false) }
    // 风格库二级页面：开关可保存（旋转后保持打开）
    var showStyleLibraryPage by rememberSaveable { mutableStateOf(false) }
    // 网格滚动位置在 CreateScreen 这一层持有，关掉二级页面再打开仍停在原位置
    val styleGridState = rememberLazyGridState()
    var styleToRemove by remember { mutableStateOf<StylePreset?>(null) }
    // 预览图全屏查看：-1 关闭，否则为当前浏览图在 previewImages 中的下标
    var fullScreenInitialIndex by remember { mutableStateOf(-1) }
    Box(modifier = modifier) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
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

        if (viewModel.stylePresets.isNotEmpty() || viewModel.isStyleLibraryLoading) {
            item(key = "style_library_header") {
                StyleLibraryHeaderCard(
                    styles = viewModel.stylePresets,
                    loading = viewModel.isStyleLibraryLoading,
                    newlyAddedIds = viewModel.newlyAddedStyleIds,
                    missingIds = viewModel.styleIdsMissingOnRemote,
                    onOpen = { showStyleLibraryPage = true },
                    onApply = viewModel::applyStylePreset,
                    onLongPress = { styleToRemove = it }
                )
            }
        }

        item {
            StudioCard {
            StudioSectionHeader("01", "画面描述", "分块填写 tag，发送时自动拼接")
            TagBlockField(
                label = "角色",
                value = form.characterTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(characterTags = value) } }
            )
            TagBlockField(
                label = "服饰",
                value = form.clothingTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(clothingTags = value) } }
            )
            TagBlockField(
                label = "动作",
                value = form.actionTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(actionTags = value) } }
            )
            TagBlockField(
                label = "神态",
                value = form.expressionTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(expressionTags = value) } }
            )
            TagBlockField(
                label = "构图",
                value = form.compositionTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(compositionTags = value) } }
            )
            FieldHint("发送时会把非空块用逗号拼接。空块会被自动跳过。")
            MultilineField(
                label = "图库归档 tag",
                value = form.archiveTags,
                onValueChange = { value -> viewModel.updateForm { it.copy(archiveTags = value) } },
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
                minLines = 3
            )
            }
        }

        item {
            StudioCard {
            StudioSectionHeader("03", "生成参数", "画幅越大，消耗的额度越高")
            DropdownField(
                label = "模型",
                value = naiModelDisplayName(viewModel.effectiveModel),
                options = NAI_MODELS.map { it.second },
                onValueChange = { display ->
                    NAI_MODELS.firstOrNull { it.second == display }?.first?.let(viewModel::selectModel)
                }
            )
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

            if (viewModel.previewSlots.isNotEmpty()) {
            item {
                CurrentGenerationPreview(
                    slots = viewModel.previewSlots,
                    selectedImage = viewModel.currentGeneratedImage,
                    archived = viewModel.currentGeneratedImage?.let { viewModel.isGeneratedImageArchived(it) } == true,
                    actionRunning = viewModel.isGeneratedImageActionRunning,
                    resolver = resolver,
                    onSelect = viewModel::selectGeneratedImage,
                    onArchive = {
                        viewModel.currentGeneratedImage?.let { viewModel.archiveGeneratedImage(it) }
                    },
                    onExport = {
                        viewModel.currentGeneratedImage?.let { viewModel.saveGeneratedImageToDevice(it) }
                    },
                    onOpenFullScreen = { image ->
                        val index = viewModel.previewImages.indexOfFirst { it.id == image.id }
                        if (index >= 0) fullScreenInitialIndex = index
                    }
                )
            }
        }

        item {
            if (viewModel.isGenerating) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // 等图期间仍可继续提交新批次
                    Button(
                        onClick = viewModel::generate,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "继续提交（在途 ${viewModel.generationTasks.count { !it.isTerminal() }} 个）",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = viewModel::cancelGeneration,
                        modifier = Modifier.height(56.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("取消全部")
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
                        "生成 ${form.normalizedBatchCount()} 张 · ${generationCostForSize(form.size, viewModel.effectiveModel) * form.normalizedBatchCount()} 点",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    // LLM 入口悬浮球：屏幕右侧，点击打开全屏对话
    LlmFloatingButton(
        onClick = { showLlmChat = true },
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .padding(end = 10.dp)
    )
    }

    if (showLlmChat) {
        LlmChatScreen(viewModel = viewModel, onDismiss = { showLlmChat = false })
    }

    if (showStyleLibraryPage) {
        StyleLibraryPage(
            styles = viewModel.stylePresets,
            loading = viewModel.isStyleLibraryLoading,
            newlyAddedIds = viewModel.newlyAddedStyleIds,
            missingIds = viewModel.styleIdsMissingOnRemote,
            gridState = styleGridState,
            onApply = viewModel::applyStylePreset,
            onLongPress = { styleToRemove = it },
            onRetry = viewModel::loadStyleLibrary,
            onDismiss = { showStyleLibraryPage = false }
        )
    }

    if (showRequestPreview) {
        val previewJson = remember(form, viewModel.accessToken, viewModel.serviceSettings, viewModel.effectiveModel) {
            // 与提交一致：反向提示词为空/"默认"时展示服务端默认值
            viewModel.submissionForm().buildRequestPreview(
                token = viewModel.accessToken.ifBlank { "（未设置密钥）" },
                model = viewModel.effectiveModel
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

    styleToRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { styleToRemove = null },
            title = { Text("移除风格", fontWeight = FontWeight.Bold) },
            text = {
                Text("确定从风格库移除「${target.name}」吗？之后刷新风格库也不会自动恢复。")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.removeStylePreset(target)
                    styleToRemove = null
                }) { Text("移除") }
            },
            dismissButton = {
                OutlinedButton(onClick = { styleToRemove = null }) { Text("取消") }
            }
        )
    }

    // 预览图全屏查看（与图库同一查看器：翻页 / 捏合 / 双击缩放）
    if (fullScreenInitialIndex >= 0 && viewModel.previewImages.isNotEmpty()) {
        FullScreenImageViewer(
            images = viewModel.previewImages,
            initialIndex = fullScreenInitialIndex.coerceIn(0, viewModel.previewImages.size - 1),
            resolver = resolver,
            onDismiss = {
                // 关闭时把预览区选中同步到当前浏览的图（与图库关闭后定位一致）
                viewModel.previewImages.getOrNull(fullScreenInitialIndex)?.let {
                    viewModel.selectGeneratedImage(it.id)
                }
                fullScreenInitialIndex = -1
            },
            onIndexChange = { fullScreenInitialIndex = it }
        )
    }
}

/** 风格库展开网格的列数 */
private const val STYLE_LIBRARY_GRID_COLUMNS = 3

/** 收起状态下横向预览的风格数量 */
private const val STYLE_LIBRARY_COLLAPSED_PREVIEW = 12

@Composable
private fun StyleLibraryHeaderCard(
    styles: List<StylePreset>,
    loading: Boolean,
    newlyAddedIds: Set<Int>,
    missingIds: Set<Int>,
    onOpen: () -> Unit,
    onApply: (StylePreset) -> Unit,
    onLongPress: (StylePreset) -> Unit
) {
    StudioCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("风格库", fontWeight = FontWeight.Bold)
                Text(
                    "来自 luoheyan.xyz 的社区风格预设，点击进入挑选，长按移除",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "查看全部",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "打开风格库",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        StyleLibraryBadges(newlyAddedIds, missingIds)
        if (loading && styles.isEmpty()) {
            Text("正在加载风格库…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        } else {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                styles.take(STYLE_LIBRARY_COLLAPSED_PREVIEW).forEach { style ->
                    StyleLibraryCell(
                        style = style,
                        isNew = style.id in newlyAddedIds,
                        isMissing = style.id in missingIds,
                        onApply = { onApply(style) },
                        onLongPress = { onLongPress(style) },
                        modifier = Modifier.width(100.dp)
                    )
                }
            }
            Text(
                buildString {
                    append("共 ").append(styles.size).append(" 个风格")
                    if (newlyAddedIds.isNotEmpty()) {
                        append(" · 本次新增 ").append(newlyAddedIds.size).append(" 个")
                    }
                    append("，点击这里查看全部")
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                modifier = Modifier.clickable(onClick = onOpen)
            )
        }
    }
}

/** 新增 / 已下架统计标签：首页卡片与二级页面共用 */
@Composable
private fun StyleLibraryBadges(newlyAddedIds: Set<Int>, missingIds: Set<Int>) {
    if (newlyAddedIds.isEmpty() && missingIds.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (newlyAddedIds.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    "本次新增 ${newlyAddedIds.size}",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        if (missingIds.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    "原网页已删除 ${missingIds.size}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/**
 * 风格库二级页面：全屏 Dialog + 三列网格，替代原先首页内的展开收起。
 * 网格滚动位置由外部传入的 [gridState] 持有，因此关闭后重新打开仍在原位置。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StyleLibraryPage(
    styles: List<StylePreset>,
    loading: Boolean,
    newlyAddedIds: Set<Int>,
    missingIds: Set<Int>,
    gridState: LazyGridState,
    onApply: (StylePreset) -> Unit,
    onLongPress: (StylePreset) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    // 页面内的套用反馈：套用后不自动关闭，方便连续挑选，返回创作页时才看到表单变化
    var appliedStyleName by remember { mutableStateOf("") }
    // 远端条目缺 id 时会解析成同一个 id，而 Grid 的 key 必须唯一，这里先按 id 去重
    val uniqueStyles = remember(styles) { styles.distinctBy { it.id } }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        ),
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Filled.Close, contentDescription = "返回")
                            }
                        },
                        title = {
                            Column {
                                Text("风格库", maxLines = 1, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "共 ${styles.size} 个风格 · 点击套用，长按移除",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    )
                },
                // 关闭 ime 传导：本页没有输入框，内容区自行处理导航栏内边距
                contentWindowInsets = WindowInsets(0.dp),
                containerColor = androidx.compose.ui.graphics.Color.Transparent
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (appliedStyleName.isNotBlank()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "已套用「$appliedStyleName」，返回创作页可继续调整",
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    if (newlyAddedIds.isNotEmpty() || missingIds.isNotEmpty()) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            StyleLibraryBadges(newlyAddedIds, missingIds)
                        }
                    }
                    when {
                        styles.isEmpty() && loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(26.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                    Text(
                                        "正在加载风格库…",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        styles.isEmpty() -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "风格库暂无数据，可能是网络不可用",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                    OutlinedButton(onClick = onRetry) { Text("重新加载") }
                                }
                            }
                        }
                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(STYLE_LIBRARY_GRID_COLUMNS),
                                state = gridState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(WindowInsets.navigationBars),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 8.dp,
                                    bottom = 24.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                gridItems(items = uniqueStyles, key = { it.id }) { style ->
                                    StyleLibraryCell(
                                        style = style,
                                        isNew = style.id in newlyAddedIds,
                                        isMissing = style.id in missingIds,
                                        onApply = {
                                            onApply(style)
                                            appliedStyleName = style.name
                                        },
                                        onLongPress = { onLongPress(style) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 风格卡片：新增高亮 + NEW 角标；远端已下架置灰 + 标记；长按弹出移除确认 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StyleLibraryCell(
    style: StylePreset,
    isNew: Boolean,
    isMissing: Boolean,
    onApply: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.combinedClickable(
            onClick = onApply,
            onLongClick = onLongPress
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box {
            AsyncImage(
                model = style.imageUrl,
                contentDescription = style.name,
                contentScale = ContentScale.Crop,
                alpha = if (isMissing) 0.4f else 1f,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (isNew) {
                            Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(10.dp)
                            )
                        } else {
                            Modifier
                        }
                    )
            )
            if (isNew) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        "NEW",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            if (isMissing) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        "已下架",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Text(
            style.name,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium
        )
        if (isMissing) {
            Text(
                "原网页已删除",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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
    // 默认只展示最新的 4 条，多余折叠；展开后高度放宽到屏幕 40%，仍可滚动
    val showAll = rememberSaveable { mutableStateOf(false) }
    val visible = if (showAll.value || tasks.size <= 4) tasks else tasks.take(4)
    StudioCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("生成任务", fontWeight = FontWeight.Bold)
            if (tasks.size > 4) {
                TextButton(onClick = { showAll.value = !showAll.value }) {
                    Text(if (showAll.value) "收起" else "展开全部（${tasks.size}）")
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(
                    max = if (showAll.value) {
                        LocalConfiguration.current.screenHeightDp.dp * 0.4f
                    } else {
                        24.dp * 4
                    }
                )
                .verticalScroll(rememberScrollState())
        ) {
            visible.forEach { task ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("批次${task.batchNo} · 第 ${task.ordinal} 张", fontSize = 13.sp)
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
}

@Composable
private fun CurrentGenerationPreview(
    slots: List<PreviewSlot>,
    selectedImage: ImageRecord?,
    archived: Boolean,
    actionRunning: Boolean,
    resolver: ContentResolver,
    onSelect: (String) -> Unit,
    onArchive: () -> Unit,
    onExport: () -> Unit,
    onOpenFullScreen: (ImageRecord) -> Unit = {}
) {
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("当前生成结果", fontWeight = FontWeight.Bold)
                Text(
                    when {
                        slots.none { it is PreviewSlot.Ready } -> "图片生成中，完成后自动显示"
                        archived -> "已归档到应用图库"
                        else -> "预览尚未进入应用图库"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            if (selectedImage != null) {
                Text(
                    "已导出 ${selectedImage.exportCount} 次",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (slots.size > 1) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 新图在前：图片 1 最新；等待中的任务显示占位 chip
                slots.forEachIndexed { index, slot ->
                    when (slot) {
                        is PreviewSlot.Pending -> FilterChip(
                            selected = false,
                            enabled = false,
                            onClick = {},
                            label = { Text("图片 ${index + 1}（等待下载）") }
                        )
                        is PreviewSlot.Ready -> FilterChip(
                            selected = slot.image.id == selectedImage?.id,
                            onClick = { onSelect(slot.image.id) },
                            label = { Text("图片 ${index + 1}") }
                        )
                    }
                }
            }
        }
        if (selectedImage != null) {
            LocalImage(
                uri = selectedImage.localUri,
                resolver = resolver,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenFullScreen(selectedImage) },
                preserveAspectRatio = true
            )
            Text(
                listOfNotNull(
                    selectedImage.generation.size.takeIf(String::isNotBlank),
                    "${selectedImage.generation.steps} steps".takeIf { selectedImage.generation.steps > 0 },
                    selectedImage.generation.sampler.takeIf(String::isNotBlank)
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
                    Text(if (selectedImage.exportCount > 0) "再次导出" else "导出到系统相册")
                }
            }
        } else {
            // 全部槽位都在等待下载：占位提示
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    Text(
                        "图片生成中，完成后自动显示…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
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
    placeholder: String = "",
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
    // 本地文本状态：允许清空 / 自由编辑，输入过程不被表单值回写打断。
    // 表单值只在外部改动（预设 / LLM 工具）且本地文本无法解析或数值不一致时同步。
    var text by rememberSaveable(label) { mutableStateOf(value) }
    LaunchedEffect(value) {
        val parsed = text.toDoubleOrNull()
        if (parsed == null || parsed != value.toDoubleOrNull()) {
            text = value
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { newText ->
            text = newText
            onValueChange(newText)
        },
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
    placeholder: String = ""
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
