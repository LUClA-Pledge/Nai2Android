package cn.sta1n.nai2android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ======================== LLM 供应商 ========================

@Composable
fun LlmProviderSettingsCard(viewModel: NaiViewModel) {
    var showEditor by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<LlmProvider?>(null) }
    var showSystemPromptEditor by remember { mutableStateOf(false) }
    // 只存 ID，每次重组从 viewModel 实时取最新数据（避免快照不刷新）
    var managingProviderId by remember { mutableStateOf<String?>(null) }

    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("LLM 改图助手", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "供应商配置：思考参数 / 思维链 / 工具调用能力按供应商自定义",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }

        if (viewModel.llmProviders.isEmpty()) {
            Text(
                "尚未配置供应商。添加后在创作页即可与 LLM 对话、按指令改图。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        } else {
            viewModel.llmProviders.forEach { provider ->
                val active = provider.id == viewModel.llmActiveProviderId
                val activeCaps = provider.models.find { it.name == provider.activeModel }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.switchLlmProvider(provider.id) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(provider.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                if (active) {
                                    Text(
                                        "当前",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                provider.baseUrl,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "模型：${provider.activeModel.ifBlank { "未选择" }} · 列表 ${provider.models.size} 个",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                            if (activeCaps != null) {
                                Text(
                                    "能力（按模型）：思考${if (activeCaps.supportsThinking) "✓" else "✗"} · " +
                                        "思维链${if (activeCaps.hasReasoningContent) "✓" else "✗"} · " +
                                        "工具${if (activeCaps.supportsTools) "✓" else "✗"} · " +
                                        "视觉${if (activeCaps.supportsVision) "✓" else "✗"}",
                                    color = if (active) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontSize = 10.sp
                                )
                            } else {
                                Text(
                                    "尚未配置模型能力（点击模型管理）",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                        }
                        IconButton(onClick = { editorTarget = provider; showEditor = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = "编辑供应商", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { managingProviderId = provider.id }) {
                            Icon(Icons.Filled.Tune, contentDescription = "管理模型", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.deleteLlmProvider(provider.id) }) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "删除供应商",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = { editorTarget = null; showEditor = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("添加供应商")
        }

        OutlinedButton(
            onClick = { showSystemPromptEditor = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (viewModel.llmCustomSystemPrompt.isNotBlank()) "自定义系统提示词（已启用）" else "自定义系统提示词")
        }
    }

    if (showSystemPromptEditor) {
        LlmSystemPromptDialog(
            initialText = viewModel.llmCustomSystemPrompt.ifBlank { viewModel.defaultLlmSystemHead() },
            onDismiss = { showSystemPromptEditor = false },
            onSave = { text ->
                viewModel.updateLlmSystemPrompt(text)
                showSystemPromptEditor = false
            }
        )
    }

    if (showEditor) {
        LlmProviderEditorDialog(
            target = editorTarget,
            onDismiss = { showEditor = false },
            onSave = { id, name, url, key ->
                viewModel.saveLlmProvider(id, name, url, key)
                showEditor = false
            }
        )
    }

    managingProviderId?.let { providerId ->
        // 实时从 ViewModel 取最新供应商数据，能力修改后对话框内立即刷新
        viewModel.llmProviders.find { it.id == providerId }?.let { provider ->
            LlmModelManageDialog(
                provider = provider,
                viewModel = viewModel,
                onDismiss = { managingProviderId = null }
            )
        }
    }
}

@Composable
private fun LlmSystemPromptDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义系统提示词", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("人设与规则（替换默认部分）") },
                    minLines = 12,
                    maxLines = 20,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "当前生效内容已预填，直接修改即可。留空并点「恢复默认」回到应用内置版本。\n" +
                        "表单快照、工具 / 技能 / MCP 列表等动态上下文不受影响，始终由应用自动附加在提示词末尾。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave("") }) { Text("恢复默认") }
            Button(onClick = { onSave(text) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun LlmProviderEditorDialog(
    target: LlmProvider?,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, String) -> Unit
) {
    var name by remember(target?.id) { mutableStateOf(target?.name ?: "") }
    var url by remember(target?.id) { mutableStateOf(target?.baseUrl ?: "https://api.deepseek.com") }
    var apiKey by remember(target?.id) { mutableStateOf(target?.apiKey ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (target == null) "添加 LLM 供应商" else "编辑供应商", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("接口地址") },
                    placeholder = { Text("https://api.deepseek.com") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "模型能力（思考 / 思维链 / 工具 / 视觉）在「模型管理」中按模型分别配置——同一供应商下不同模型能力可能不同。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(target?.id, name, url, apiKey) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun LlmModelManageDialog(
    provider: LlmProvider,
    viewModel: NaiViewModel,
    onDismiss: () -> Unit
) {
    var newModel by remember { mutableStateOf("") }
    var editingCapabilities by remember { mutableStateOf<LlmModel?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("模型管理：${provider.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (provider.models.isEmpty()) {
                    Text(
                        "暂无模型。点击下方「拉取模型」从接口获取，或手动添加。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                } else {
                    Text(
                        "点按模型名设为当前模型；能力开关按模型分别配置",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                    provider.models.forEach { model ->
                        val active = model.name == provider.activeModel
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { viewModel.selectLlmModel(provider.id, model.name) },
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        model.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (active) {
                                        Text(
                                            "当前",
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    "能力：思考${if (model.supportsThinking) "✓" else "✗"} · " +
                                        "思维链${if (model.hasReasoningContent) "✓" else "✗"} · " +
                                        "工具${if (model.supportsTools) "✓" else "✗"} · " +
                                        "视觉${if (model.supportsVision) "✓" else "✗"}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                            IconButton(onClick = { editingCapabilities = model }) {
                                Icon(Icons.Filled.Tune, contentDescription = "编辑能力", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Button(
                    onClick = { viewModel.fetchLlmModels(provider.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("拉取模型（GET /models）")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newModel,
                        onValueChange = { newModel = it },
                        label = { Text("手动添加模型") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            viewModel.addLlmModel(provider.id, newModel)
                            newModel = ""
                        }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "添加模型")
                    }
                }
                Text(
                    "提示：模型名必须与供应商实际 ID 完全一致（如 deepseek-v4-flash），拉取失败时可手动添加。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )

    editingCapabilities?.let { model ->
        LlmModelCapabilitiesDialog(
            model = model,
            onDismiss = { editingCapabilities = null },
            onSave = { updated ->
                viewModel.updateLlmModelCapabilities(
                    provider.id, updated.name,
                    updated.supportsThinking, updated.hasReasoningContent,
                    updated.supportsTools, updated.supportsVision
                )
                editingCapabilities = null
            }
        )
    }
}

@Composable
private fun LlmModelCapabilitiesDialog(
    model: LlmModel,
    onDismiss: () -> Unit,
    onSave: (LlmModel) -> Unit
) {
    var supportsThinking by remember(model.name) { mutableStateOf(model.supportsThinking) }
    var hasReasoningContent by remember(model.name) { mutableStateOf(model.hasReasoningContent) }
    var supportsTools by remember(model.name) { mutableStateOf(model.supportsTools) }
    var supportsVision by remember(model.name) { mutableStateOf(model.supportsVision) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("模型能力：${model.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CapabilitySwitchRow("思考参数", "发送 thinking / reasoning_effort", supportsThinking) { supportsThinking = it }
                CapabilitySwitchRow("思维链字段", "读取 reasoning_content 并展示思考过程", hasReasoningContent) { hasReasoningContent = it }
                CapabilitySwitchRow("工具调用", "改表单 / 生图 / 管图库 / 调用 MCP 工具", supportsTools) { supportsTools = it }
                CapabilitySwitchRow("视觉 / 多模态", "支持图片输入（image_url），未开启的模型永远不会收到图片", supportsVision) { supportsVision = it }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    model.copy(
                        supportsThinking = supportsThinking,
                        hasReasoningContent = hasReasoningContent,
                        supportsTools = supportsTools,
                        supportsVision = supportsVision
                    )
                )
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun CapabilitySwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp)
            Text(description, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

// ======================== MCP 服务器 ========================

@Composable
fun McpServerSettingsCard(viewModel: NaiViewModel) {
    var showEditor by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<McpServerConfig?>(null) }

    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("MCP 服务器", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "连接外部 MCP 服务器（Streamable HTTP），扩展 LLM 助手能力",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }

        if (viewModel.mcpServers.isEmpty()) {
            Text(
                "尚未添加 MCP 服务器。连接后其工具会自动注入 LLM 助手的工具列表。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        } else {
            viewModel.mcpServers.forEach { server ->
                val status = viewModel.mcpStatus[server.id]
                val statusColor = when (status?.state) {
                    McpState.CONNECTED -> MaterialTheme.colorScheme.primary
                    McpState.FAILED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(server.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                if (!server.enabled) {
                                    Text("已停用", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                            Text(
                                server.url,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                mcpStatusText(status),
                                color = statusColor,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            viewModel.mcpToolsByServer[server.id]?.takeIf { it.isNotEmpty() }?.let { tools ->
                                Text(
                                    tools.joinToString("、") { it.name },
                                    color = statusColor,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.connectMcpServer(server) },
                            enabled = server.enabled
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "连接测试", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { editorTarget = server; showEditor = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = "编辑服务器", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.deleteMcpServer(server.id) }) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "删除服务器",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { editorTarget = null; showEditor = true },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("添加服务器")
            }
            OutlinedButton(
                onClick = viewModel::connectAllMcpServers,
                modifier = Modifier.weight(1f),
                enabled = viewModel.mcpServers.any { it.enabled }
            ) {
                Text("全部连接")
            }
        }
    }

    if (showEditor) {
        McpServerEditorDialog(
            target = editorTarget,
            onDismiss = { showEditor = false },
            onSave = { id, name, url, token, enabled ->
                viewModel.saveMcpServer(id, name, url, token, enabled)
                showEditor = false
            }
        )
    }
}

@Composable
private fun McpServerEditorDialog(
    target: McpServerConfig?,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, String, Boolean) -> Unit
) {
    var name by remember(target?.id) { mutableStateOf(target?.name ?: "") }
    var url by remember(target?.id) { mutableStateOf(target?.url ?: "https://") }
    var token by remember(target?.id) { mutableStateOf(target?.token ?: "") }
    var enabled by remember(target?.id) { mutableStateOf(target?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (target == null) "添加 MCP 服务器" else "编辑服务器", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("服务器地址") },
                    placeholder = { Text("https://example.com/mcp") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("访问 Token（可选）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("启用", fontSize = 13.sp)
                        Text("停用后不连接、不注入工具", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Text(
                    "协议：MCP Streamable HTTP（JSON-RPC 2.0），保存后自动连接并拉取工具列表。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(target?.id, name, url, token, enabled) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

// ======================== 技能库（Agent Skills） ========================

@Composable
fun SkillLibraryCard(viewModel: NaiViewModel) {
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importSkill(uri)
    }
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("技能库（Agent Skills）", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "导入技能文件后，LLM 助手可按需读取（list_skills / read_skill）",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }

        if (viewModel.skills.isEmpty()) {
            Text(
                "暂无技能。导入 .md / 文本技能文件，助手会在需要时自动读取。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        } else {
            viewModel.skills.forEach { skill ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(skill.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            if (!skill.description.isNullOrBlank()) {
                                Text(
                                    skill.description!!,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                if (skill.hasSubFiles) "${skill.size / 1024.0} KB · 多文件" else "${skill.size / 1024.0} KB",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp
                            )
                        }
                        IconButton(onClick = { viewModel.deleteSkill(skill.name) }) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "删除技能",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = {
                importLauncher.launch(
                    arrayOf(
                        "application/zip", "text/markdown", "text/plain",
                        "text/*", "application/octet-stream", "*/*"
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("导入技能文件（.md 或 .zip）")
        }
        Text(
            "提示：支持单个 .md 文本，或 .zip 技能包（技能目录：SKILL.md 入口 + 子文件（可嵌套目录），或散装 .md 自动批量导入）。助手会结合当前任务调用 list_skills 查看、read_skill 按需读取（多文件技能可传 path 读取子文件）。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
    }
}

private fun mcpStatusText(status: McpServerStatus?): String = when (status?.state) {
    McpState.CONNECTING -> "连接中…"
    McpState.CONNECTED -> "已连接 · ${status.toolCount} 个工具"
    McpState.FAILED -> status.message.ifBlank { "连接失败" }
    else -> "未连接"
}
