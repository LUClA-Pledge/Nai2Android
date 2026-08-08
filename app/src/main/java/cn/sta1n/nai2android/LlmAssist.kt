package cn.sta1n.nai2android

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class LlmThinkingOption(
    val label: String,
    val enabled: Boolean,
    val effort: String,
    val description: String
)

private val LLM_THINKING_OPTIONS = listOf(
    LlmThinkingOption("关闭", false, "high", "直接回答，不进行思考"),
    LlmThinkingOption("低", true, "low", "轻量思考，速度更快"),
    LlmThinkingOption("高", true, "high", "标准思考（默认）"),
    LlmThinkingOption("最高", true, "max", "深度思考，质量最高但更慢")
)

private val LLM_ROUNDS_OPTIONS = listOf(
    "1" to 1, "2" to 2, "3" to 3, "5" to 5, "10" to 10, "无限" to null
)

private fun formatTokenCount(value: Int): String = String.format(Locale.US, "%,d", value)

/**
 * LLM 入口悬浮球：屏幕右侧小圆球，点击打开全屏对话界面
 */
@Composable
fun LlmFloatingButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(44.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 4.dp,
        tonalElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Filled.SmartToy,
                contentDescription = "LLM 改图助手",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * 全屏 LLM 对话界面（rikkahub 风格）：
 * 顶栏（标题 + 供应商/模型小字 + 操作）→ 消息列表 → 底部常驻输入栏
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmChatScreen(viewModel: NaiViewModel, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        // decorFitsSystemWindows=false：对话框窗口同样走 edge-to-edge，
        // IME insets 正常派发，底部输入栏 imePadding 只生效一次
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // 对话框窗口同样在 API 30+ 禁止系统缩放，避免与输入栏 imePadding 双重上推
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(dialogWindow) {
            if (Build.VERSION.SDK_INT >= 30) {
                dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            }
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            if (viewModel.llmActiveProvider == null) {
                LlmNoProviderView(
                    onGoSettings = {
                        onDismiss()
                        viewModel.selectScreen(AppScreen.SETTINGS)
                    }
                )
            } else {
                Scaffold(
                    topBar = { LlmChatTopBar(viewModel, onDismiss) },
                    bottomBar = { LlmChatInputBar(viewModel) },
                    // 关闭 ime 传导：底部输入栏已自行 imePadding，避免键盘上方空白翻倍
                    contentWindowInsets = WindowInsets(0.dp),
                    containerColor = Color.Transparent
                ) { innerPadding ->
                    LlmChatList(viewModel, Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
private fun LlmNoProviderView(onGoSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Filled.SmartToy,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text("尚未配置 LLM 供应商", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            "请在设置页添加供应商（接口地址 / API Key），拉取或手动添加模型后即可对话",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onGoSettings) {
            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("前往设置页配置")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LlmChatTopBar(viewModel: NaiViewModel, onDismiss: () -> Unit) {
    var showThinking by remember { mutableStateOf(false) }
    var showRounds by remember { mutableStateOf(false) }
    var showConversations by remember { mutableStateOf(false) }
    val provider = viewModel.llmActiveProvider
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        ),
        navigationIcon = {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "关闭")
            }
        },
        title = {
            Column {
                Text("LLM 改图助手", maxLines = 1, fontWeight = FontWeight.SemiBold)
                Text(
                    provider?.let {
                        "${it.name} / ${it.activeModel.ifBlank { "未选模型" }}"
                    } ?: "未配置供应商",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    fontSize = 8.sp
                )
            }
        },
        actions = {
            IconButton(onClick = { showConversations = true }) {
                Icon(Icons.Filled.MenuBook, contentDescription = "历史对话")
            }
            IconButton(onClick = { showThinking = true }) {
                Icon(Icons.Filled.Lightbulb, contentDescription = "思考等级")
            }
            IconButton(onClick = { showRounds = true }) {
                Icon(Icons.Filled.History, contentDescription = "上下文轮数")
            }
            IconButton(onClick = viewModel::clearLlmHistory) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "清空对话")
            }
        }
    )
    if (showConversations) {
        LlmConversationsSheet(viewModel) { showConversations = false }
    }
    if (showThinking) {
        LlmThinkingSheet(viewModel) { showThinking = false }
    }
    if (showRounds) {
        LlmRoundsSheet(viewModel) { showRounds = false }
    }
}

// ======================== 历史对话 ========================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LlmConversationsSheet(viewModel: NaiViewModel, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { viewModel.refreshLlmConversations() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("历史对话", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = {
                    viewModel.newLlmConversation()
                    onDismiss()
                }) { Text("新建对话", fontSize = 12.sp) }
            }
            if (viewModel.llmConversations.isEmpty()) {
                Text(
                    "暂无历史对话",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(viewModel.llmConversations, key = { it.id }) { conversation ->
                        val timeText = remember(conversation.updatedAt) {
                            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(conversation.updatedAt))
                        }
                        Surface(
                            onClick = {
                                viewModel.loadLlmConversation(conversation.id)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        conversation.title.ifBlank { "未命名对话" },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${conversation.providerName} / ${conversation.model} · " +
                                            "${conversation.messageCount} 条 · $timeText",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteLlmConversation(conversation.id) }) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "删除对话",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp)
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

// ======================== 消息列表 ========================

@Composable
private fun LlmChatList(viewModel: NaiViewModel, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    // 打开界面时默认滚动到最新消息
    LaunchedEffect(Unit) {
        snapshotFlow { listState.layoutInfo.totalItemsCount }
            .first { it > 0 }
            .let { listState.scrollToItem(it - 1) }
    }
    // 新消息 / 流式增量时自动滚到底部（用户在底部附近时才滚动，不打扰回看）
    LaunchedEffect(
        viewModel.llmHistory.size,
        viewModel.llmIsSending,
        viewModel.llmStreamingMessage?.content?.length
    ) {
        val total = listState.layoutInfo.totalItemsCount
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (total == 0 || lastVisible >= total - 3) {
            listState.animateScrollToItem((total - 1).coerceAtLeast(0))
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val visibleMessages = viewModel.llmHistory.filter { it.role == "user" || it.role == "assistant" }
        if (visibleMessages.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        "可以这样问：把画幅改成2K竖图生成2张 / 把昨晚那张图的归档tag改成 夜景",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
        itemsIndexed(visibleMessages) { index, message ->
            LlmChatBubble(message)
        }
        // 流式输出中的消息（思考中显示进度，有内容则增量渲染）
        viewModel.llmStreamingMessage?.let { streaming ->
            item {
                if (streaming.content.isBlank() && streaming.reasoningContent.isBlank() && streaming.toolCalls.isEmpty()) {
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text("正在思考…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                } else {
                    LlmChatBubble(streaming, streaming = true)
                }
            }
        }
        // 连接 / 等待首包阶段（流式消息尚未开始）：同样显示转圈
        if (viewModel.llmIsSending && viewModel.llmStreamingMessage == null) {
            item {
                Row(
                    modifier = Modifier.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text("正在连接 LLM…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun LlmChatBubble(message: LlmMessage, streaming: Boolean = false) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        if (isUser) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (message.images.isNotEmpty()) {
                        LlmBubbleImages(message.images)
                    }
                    if (message.content.isNotBlank()) {
                        Text(message.content, fontSize = 14.sp)
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 思考与工具：折叠卡片（流式输出时默认展开，实时可见思考过程）
                if (message.reasoningContent.isNotBlank() || message.toolCalls.isNotEmpty()) {
                    LlmThoughtCard(message, startExpanded = streaming)
                }
                if (message.content.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        if (streaming) {
                            // 流式中：纯文本 + 光标，避免每块重渲染 Markdown 开销
                            Text(
                                message.content + "▍",
                                fontSize = 14.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        } else {
                            MarkdownText(
                                markdown = message.content,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LlmBubbleImages(images: List<LlmImageAttachment>) {
    val resolver = LocalContext.current.contentResolver
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        images.forEach { image ->
            LocalImage(
                uri = image.previewPath,
                resolver = resolver,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        }
    }
}

@Composable
private fun LlmThoughtCard(message: LlmMessage, startExpanded: Boolean = false) {
    var expanded by remember { mutableStateOf(startExpanded) }
    val stepCount = message.toolCalls.size + if (message.reasoningContent.isNotBlank()) 1 else 0
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { expanded = !expanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    if (expanded) "收起思考与工具" else "思考与工具（$stepCount）",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier.padding(start = 24.dp, top = 2.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (message.reasoningContent.isNotBlank()) {
                        Text(
                            "💭 思考过程",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            message.reasoningContent,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    message.toolCalls.forEach { call ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text("调用 ${call.name}", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// ======================== 底部输入栏 ========================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LlmChatInputBar(viewModel: NaiViewModel) {
    val resolver = LocalContext.current.contentResolver
    var input by remember { mutableStateOf("") }
    var showImagePicker by remember { mutableStateOf(false) }
    val caps = viewModel.llmActiveCapabilities

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 键盘与导航栏统一取较大者：键盘弹出时避开键盘，收起时补导航栏高度。
            // 不再依赖 isImeVisible 条件切换——Dialog 多窗口（如图片选择器）下该状态
            // 会滞后/误判，导致键盘或导航栏把输入栏埋出屏幕
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 附件缩略图
        if (viewModel.llmAttachedImages.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                viewModel.llmAttachedImages.forEach { attachment ->
                    Box {
                        LocalImage(
                            uri = attachment.previewPath,
                            resolver = resolver,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        IconButton(
                            onClick = { viewModel.removeLlmImage(attachment.previewPath) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(18.dp)
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "移除附件",
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // 本次对话 token 统计（紧凑单行）
        val stats = viewModel.llmSessionStats
        if (stats.totalTokens > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "↑${formatTokenCount(stats.promptTokens)} · 缓存 ${formatTokenCount(stats.promptCacheHitTokens)} · " +
                        "↓${formatTokenCount(stats.completionTokens)} · 合计 ${formatTokenCount(stats.totalTokens)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
                Text(
                    "缓存命中率 ${stats.cacheHitPercent()}%",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (viewModel.llmToolStatus.isNotBlank()) {
            Text(
                viewModel.llmToolStatus,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp
            )
        }

        // 输入行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            IconButton(
                onClick = { showImagePicker = true },
                enabled = caps?.supportsVision == true && !viewModel.llmIsSending
            ) {
                Icon(
                    Icons.Filled.AddPhotoAlternate,
                    contentDescription = "附加图库图片",
                    tint = if (caps?.supportsVision == true) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("输入指令…") },
                maxLines = 4,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    if (viewModel.llmIsSending) {
                        viewModel.cancelLlmGeneration()
                    } else {
                        viewModel.sendLlmMessage(input)
                        input = ""
                    }
                }
            ) {
                Icon(
                    if (viewModel.llmIsSending) Icons.Filled.Stop else Icons.Filled.Send,
                    contentDescription = if (viewModel.llmIsSending) "停止生成" else "发送",
                    tint = if (viewModel.llmIsSending) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
        }

        if (caps?.supportsVision != true) {
            Text(
                "当前模型不支持图片输入（未开启视觉能力）",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp
            )
        }
    }

    if (showImagePicker) {
        AlertDialog(
            onDismissRequest = { showImagePicker = false },
            title = { Text("从图库选择图片", fontWeight = FontWeight.Bold) },
            text = {
                if (viewModel.galleryImages.isEmpty()) {
                    Text(
                        "图库暂无图片",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.height(320.dp),
                        contentPadding = PaddingValues(4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        gridItems(viewModel.galleryImages.take(60), key = { it.id }) { image ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.attachLlmImage(image) }
                            ) {
                                LocalImage(
                                    uri = image.localUri,
                                    resolver = resolver,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showImagePicker = false }) { Text("关闭") }
            }
        )
    }
}

// ======================== 底部弹层（rikkahub ReasoningPicker 风格） ========================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LlmThinkingSheet(viewModel: NaiViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("思考等级", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LLM_THINKING_OPTIONS.forEach { (label, enabled, effort, description) ->
                LlmOptionCard(
                    selected = viewModel.llmThinkingEnabled == enabled && viewModel.llmReasoningEffort == effort,
                    icon = {
                        Icon(
                            if (effort == "max") Icons.Filled.Bolt else Icons.Filled.Lightbulb,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    title = label,
                    description = description,
                    onClick = {
                        viewModel.updateLlmThinking(enabled, effort)
                        onDismiss()
                    }
                )
            }
            if (viewModel.llmActiveCapabilities?.supportsThinking == false) {
                Text(
                    "当前模型未启用思考参数，以上设置不会发送给接口",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LlmRoundsSheet(viewModel: NaiViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("上下文轮数", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "每次请求携带最近 N 轮对话；历史越长 token 消耗越大",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
            LLM_ROUNDS_OPTIONS.forEach { (label, rounds) ->
                LlmOptionCard(
                    selected = viewModel.llmContextRounds == rounds,
                    icon = {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    title = label,
                    description = if (rounds == null) "携带全部对话历史" else "携带最近 $label 轮对话",
                    onClick = {
                        viewModel.updateLlmContextRounds(rounds)
                        onDismiss()
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LlmOptionCard(
    selected: Boolean,
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    val containerColor by animateColorAsState(
        if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        }
    )
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    description,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
