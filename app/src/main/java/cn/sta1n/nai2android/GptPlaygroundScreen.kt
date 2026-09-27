package cn.sta1n.nai2android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GptPlaygroundScreen(gptViewModel: GptViewModel, modifier: Modifier = Modifier) {
    var showHistoryLibrary by rememberSaveable { mutableStateOf(false) }
    // 完整图库列数：进出弹窗时保持（与「图库」页同样是 2..6 列）
    var libraryColumns by rememberSaveable { mutableIntStateOf(GPT_LIBRARY_DEFAULT_COLUMNS) }

    Box(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { ConfigSection(gptViewModel) }
            item { InputSection(gptViewModel) }
            item { ParamsSection(gptViewModel) }
            item { GenerateButton(gptViewModel) }
            if (gptViewModel.generationState == GptGenerationState.LOADING) {
                item { LoadingIndicator() }
            }
            if (gptViewModel.generationState == GptGenerationState.ERROR) {
                item { ErrorDisplay(gptViewModel.errorMessage) }
            }
            if (gptViewModel.resultImages.isNotEmpty()) {
                item { ResultSection(gptViewModel) }
            }
            item { HistorySection(gptViewModel, onOpenLibrary = { showHistoryLibrary = true }) }
        }

        if (showHistoryLibrary) {
            GptHistoryLibrary(
                vm = gptViewModel,
                columns = libraryColumns,
                onColumnsChange = { value ->
                    libraryColumns = value.coerceIn(GPT_LIBRARY_MIN_COLUMNS, GPT_LIBRARY_MAX_COLUMNS)
                },
                onDismiss = { showHistoryLibrary = false }
            )
        }

        // 详情弹窗
        if (gptViewModel.detailImagePath != null) {
            ImageDetailDialog(gptViewModel)
        }
        // 全屏查看器
        if (gptViewModel.fullScreenImagePath != null) {
            GptFullScreenViewer(gptViewModel)
        }
        // 编辑供应商弹窗
        if (gptViewModel.isEditingProvider) {
            ProviderEditDialog(gptViewModel)
        }
    }
}

@Composable
private fun ConfigSection(vm: GptViewModel) {
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { vm.isConfigExpanded = !vm.isConfigExpanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("供应商配置", fontWeight = FontWeight.Bold)
            }
            Text(
                vm.activeProvider?.name ?: "未配置",
                fontSize = 12.sp,
                color = if (vm.apiKey.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
        if (vm.isConfigExpanded) {
            Spacer(Modifier.height(10.dp))
            // 供应商列表
            if (vm.providers.isNotEmpty()) {
                vm.providers.forEach { provider ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = provider.id == vm.activeProviderId,
                            onClick = { vm.switchProvider(provider.id) },
                            label = { Text(provider.name, fontSize = 12.sp) }
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(onClick = { vm.startEditProvider(provider) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.size(14.dp))
                        }
                        IconButton(onClick = { vm.deleteProvider(provider.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { vm.startAddProvider() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("添加供应商")
            }
        }
    }
}

@Composable
private fun ProviderEditDialog(vm: GptViewModel) {
    AlertDialog(
        onDismissRequest = { vm.isEditingProvider = false },
        title = { Text(if (vm.editingProviderId == null) "添加供应商" else "编辑供应商") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = vm.editingProviderName,
                    onValueChange = { vm.editingProviderName = it },
                    label = { Text("名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = vm.editingProviderUrl,
                    onValueChange = { vm.editingProviderUrl = it },
                    label = { Text("API 地址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = vm.editingProviderKey,
                    onValueChange = { vm.editingProviderKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = vm.editingProviderModel,
                    onValueChange = { vm.editingProviderModel = it },
                    label = { Text("模型") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.saveProvider() }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = { vm.isEditingProvider = false }) { Text("取消") }
        }
    )
}

@Composable
private fun InputSection(vm: GptViewModel) {
    StudioCard {
        Text("提示词", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = vm.prompt,
            onValueChange = { vm.prompt = it },
            placeholder = { Text("描述你想生成的图片...") },
            minLines = 3,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Text("参考图（可选，上传后变为图生图模式）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            vm.inputImageUris.forEach { uri ->
                Box {
                    AsyncImageThumb(uri = uri, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)))
                    IconButton(
                        onClick = { vm.removeInputImage(uri) },
                        modifier = Modifier.align(Alignment.TopEnd).size(20.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "移除", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (vm.inputImageUris.size < 4) {
                val launcher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri -> uri?.let { vm.addInputImage(it) } }
                OutlinedButton(onClick = {
                    launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("添加", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun AsyncImageThumb(uri: android.net.Uri, modifier: Modifier) {
    coil.compose.AsyncImage(
        model = uri,
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Crop
    )
}

@Composable
private fun ParamsSection(vm: GptViewModel) {
    StudioCard {
        Text("参数", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        Text("设置图像尺寸", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("当前：${vm.effectiveSize}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))

        // 模式切换
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            listOf("auto" to "自动", "ratio" to "按比例", "custom" to "自定义宽高").forEach { (key, label) ->
                FilterChip(
                    selected = vm.sizeMode == key,
                    onClick = { vm.sizeMode = key; vm.updateSize() },
                    label = { Text(label, fontSize = 12.sp) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (vm.sizeMode == "ratio") {
            Spacer(Modifier.height(10.dp))
            Text("基准分辨率", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GptViewModel.RESOLUTIONS.forEach { res ->
                    FilterChip(
                        selected = vm.selectedResolution == res,
                        onClick = { vm.selectedResolution = res; vm.updateSize() },
                        label = { Text(res, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("图像比例", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            // 4x2 grid
            val ratios = GptViewModel.RATIOS
            for (row in 0..1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (col in 0..3) {
                        val idx = row * 4 + col
                        if (idx < ratios.size) {
                            val ratio = ratios[idx]
                            FilterChip(
                                selected = vm.selectedRatio == ratio,
                                onClick = { vm.selectedRatio = ratio; vm.updateSize() },
                                label = { Text(ratio, fontSize = 12.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (row == 0) Spacer(Modifier.height(6.dp))
            }
        } else if (vm.sizeMode == "custom") {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = vm.customWidth.toString(),
                    onValueChange = { vm.customWidth = it.toIntOrNull() ?: 1024; vm.updateSize() },
                    label = { Text("宽") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Text("×", fontSize = 16.sp)
                OutlinedTextField(
                    value = vm.customHeight.toString(),
                    onValueChange = { vm.customHeight = it.toIntOrNull() ?: 1024; vm.updateSize() },
                    label = { Text("高") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("约束：16的倍数 / 最大3840 / 比例≤3:1 / 像素655360~8294400", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            vm.customSizeError?.let { err ->
                Text(err, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
            }
        }

        Spacer(Modifier.height(6.dp))
        Text("将使用：${vm.effectiveSize}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)

        Spacer(Modifier.height(8.dp))
        Text("质量", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("auto", "low", "medium", "high").forEach { q ->
                FilterChip(
                    selected = vm.selectedQuality == q,
                    onClick = { vm.selectedQuality = q },
                    label = { Text(q, fontSize = 11.sp) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("输出格式", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("png", "jpeg", "webp").forEach { fmt ->
                FilterChip(
                    selected = vm.selectedFormat == fmt,
                    onClick = {
                        vm.selectedFormat = fmt
                        if (fmt == "png") vm.outputCompression = null
                        else if (vm.outputCompression == null) vm.outputCompression = 100
                    },
                    label = { Text(fmt, fontSize = 11.sp) }
                )
            }
        }

        if (vm.selectedFormat != "png") {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("压缩率", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text("${vm.outputCompression ?: 100}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = (vm.outputCompression ?: 100).toFloat(),
                onValueChange = { vm.outputCompression = it.toInt() },
                valueRange = 10f..100f,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(8.dp))
        Text("审核等级", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("auto", "low").forEach { m ->
                FilterChip(
                    selected = vm.selectedModeration == m,
                    onClick = { vm.selectedModeration = m },
                    label = { Text(m, fontSize = 11.sp) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("数量", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text("${vm.imageCount} 张", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = vm.imageCount.toFloat(),
            onValueChange = { vm.imageCount = it.toInt() },
            valueRange = 1f..4f,
            steps = 2,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { vm.transparentOutput = !vm.transparentOutput }
        ) {
            androidx.compose.material3.Checkbox(
                checked = vm.transparentOutput,
                onCheckedChange = { vm.transparentOutput = it }
            )
            Text("透明背景输出", fontSize = 12.sp)
        }
    }
}

@Composable
private fun GenerateButton(vm: GptViewModel) {
    val isLoading = vm.generationState == GptGenerationState.LOADING
    Button(
        onClick = { if (isLoading) vm.cancelGeneration() else vm.generate() },
        modifier = Modifier.fillMaxWidth().height(50.dp),
        enabled = true
    ) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("生成中… 点击取消")
        } else {
            Text("生成 ${vm.imageCount} 张图片", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LoadingIndicator() {
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text("正在生成，请稍候…（可能需要 30 秒以上）", fontSize = 13.sp)
        }
    }
}

@Composable
private fun ErrorDisplay(message: String) {
    StudioCard {
        Text(message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
    }
}

@Composable
private fun ResultSection(vm: GptViewModel) {
    // 当前结果对应的历史记录：用于对比「请求尺寸」与供应商实际返回的尺寸
    val sourceRecord = remember(vm.history, vm.resultImages) {
        vm.history.firstOrNull { record -> vm.resultImages.any { it in record.imagePaths } }
    }
    // 生成完成即按文件头探测真实分辨率（供应商未必按请求的 size 返回）
    val results = remember(vm.resultImages) {
        vm.resultImages
            .filter { File(it).exists() }
            .map { path -> path to detectImageResolution(path) }
    }
    val requestedSize = sourceRecord?.size.orEmpty()
    val sizeMismatch = results.any { (_, actual) ->
        actual != null && !resolutionMatchesRequest(requestedSize, actual)
    }
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("生成结果", fontWeight = FontWeight.Bold)
            if (sizeMismatch) {
                Text(
                    "实际尺寸与请求不一致",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            results.forEach { (path, actual) ->
                val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
                if (bitmap != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(180.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { vm.openDetail(path, sourceRecord) },
                            contentScale = ContentScale.Crop
                        )
                        Text(
                            actual?.let { "实际 ${it.text}" } ?: "分辨率读取失败",
                            fontSize = 10.sp,
                            color = if (actual != null && !resolutionMatchesRequest(requestedSize, actual)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

private const val GPT_HISTORY_PREVIEW_COUNT = 10

@Composable
private fun HistorySection(vm: GptViewModel, onOpenLibrary: () -> Unit) {
    if (vm.history.isEmpty()) return
    // 存储层已按 createdAt 倒序；预览只取最近 10 条，避免整份历史挤在创作页里
    val recent = vm.history.take(GPT_HISTORY_PREVIEW_COUNT)
    StudioCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("最近 ${recent.size} 张", fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "共 ${vm.history.size}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))
        recent.forEach { record ->
            HistoryItem(record, vm)
            Spacer(Modifier.height(8.dp))
        }
        if (vm.history.size > recent.size) {
            OutlinedButton(onClick = onOpenLibrary, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Collections, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("查看完整图库（${vm.history.size}）")
            }
        }
    }
}

/**
 * GPT 历史的完整图库。记录按生成时间从新到旧（与 [GptHistoryStorage.loadHistory] 一致），
 * 网格懒加载，缩略图走后台解码和内存缓存，避免一次解完上百张原图。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GptHistoryLibrary(
    vm: GptViewModel,
    columns: Int,
    onColumnsChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val resolver = LocalContext.current.contentResolver
    val records = remember(vm.history) { vm.history.sortedByDescending { it.createdAt } }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.statusBars),
            topBar = {
                TopAppBar(
                    title = { Text("完整图库（${records.size}）") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        GptLibraryColumnStepper(columns = columns, onColumnsChange = onColumnsChange)
                    }
                )
            }
        ) { padding ->
            if (records.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text("还没有历史图片", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (columns <= 2) 10.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (columns <= 2) 10.dp else 8.dp)
                ) {
                    items(records, key = { it.id }) { record ->
                        GptLibraryTile(
                            record = record,
                            resolver = resolver,
                            tileHeight = gptLibraryTileHeight(columns),
                            onClick = { path -> vm.openDetail(path, record) }
                        )
                    }
                }
            }
        }
    }
}

/** 完整图库列数范围：2 列看细节，6 列快速浏览 */
private const val GPT_LIBRARY_MIN_COLUMNS = 2
private const val GPT_LIBRARY_MAX_COLUMNS = 6
private const val GPT_LIBRARY_DEFAULT_COLUMNS = 3

/** 完整图库格子高度：列数越多格子越小，整屏可见数量保持稳定 */
private fun gptLibraryTileHeight(columns: Int): Dp = when {
    columns <= 2 -> 160.dp
    columns == 3 -> 120.dp
    columns == 4 -> 96.dp
    columns == 5 -> 84.dp
    else -> 72.dp
}

/** 完整图库列数调节：与图库页同一套交互（2..6 列） */
@Composable
private fun GptLibraryColumnStepper(columns: Int, onColumnsChange: (Int) -> Unit) {
    Surface(
        modifier = Modifier.padding(end = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = { onColumnsChange(columns - 1) },
                modifier = Modifier.size(28.dp),
                enabled = columns > GPT_LIBRARY_MIN_COLUMNS
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "减少列数", modifier = Modifier.size(16.dp))
            }
            Text(
                "$columns 列",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(
                onClick = { onColumnsChange(columns + 1) },
                modifier = Modifier.size(28.dp),
                enabled = columns < GPT_LIBRARY_MAX_COLUMNS
            ) {
                Icon(Icons.Filled.Add, contentDescription = "增加列数", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun GptLibraryTile(
    record: GptTaskRecord,
    resolver: android.content.ContentResolver,
    onClick: (String) -> Unit,
    tileHeight: Dp
) {
    val thumbPath = record.imagePaths.firstOrNull()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(tileHeight)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = thumbPath != null) {
                if (thumbPath != null) onClick(thumbPath)
            }
    ) {
        if (thumbPath != null) {
            val uri = remember(thumbPath) { Uri.fromFile(File(thumbPath)).toString() }
            val bitmap by produceState<Bitmap?>(initialValue = GalleryThumbnailCache.get(uri), key1 = uri) {
                value = GalleryThumbnailCache.get(uri) ?: withContext(galleryImageDecodeDispatcher) {
                    runCatching {
                        decodeGalleryBitmap(
                            uri = Uri.parse(uri),
                            resolver = resolver,
                            maxDimension = GALLERY_THUMBNAIL_MAX_DIMENSION
                        )
                    }.getOrNull()
                }.also { decoded ->
                    if (decoded != null) GalleryThumbnailCache.put(uri, decoded)
                }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = record.prompt,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
        if (record.imagePaths.size > 1) {
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            ) {
                Text(
                    "${record.imagePaths.size}",
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable

private fun HistoryItem(record: GptTaskRecord, vm: GptViewModel) {
    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val thumbPath = record.imagePaths.firstOrNull()
        // 历史记录里的实际分辨率同样按文件头探测：不写入历史 JSON，保持文件格式完全兼容
        val actualResolutions = remember(record.imagePaths) {
            record.imagePaths.mapNotNull { path -> detectImageResolution(path) }.distinct()
        }
        if (thumbPath != null && File(thumbPath).exists()) {
            val bitmap = remember(thumbPath) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(thumbPath, opts)
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { vm.openDetail(thumbPath, record) },
                    contentScale = ContentScale.Crop
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f).clickable { vm.reusePrompt(record) }
        ) {
            Text(record.prompt, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(timeFormat.format(Date(record.createdAt)))
                    append(" · 请求 ").append(formatRequestedSize(record.size))
                    if (actualResolutions.isNotEmpty()) {
                        append(" · 实际 ").append(actualResolutions.joinToString(" / ") { it.text })
                    }
                    append(" · ").append(record.quality)
                    append(" · ").append(record.imagePaths.size).append("张")
                },
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = { vm.deleteHistoryRecord(record) }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ImageDetailDialog(vm: GptViewModel) {
    val path = vm.detailImagePath ?: return
    val record = vm.detailRecord
    val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
    // 图片缩放 / 平移状态：与全屏查看器共用 ZoomableImage.kt 的同一套手势
    val zoom = remember(path) { ZoomTransformState() }
    // 卡片最高占屏幕 86%：内容（提示词可能很长）在内部滚动，操作按钮固定可见
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    // 删除确认弹窗开关（只删当前这一张）
    var showDeleteConfirm by remember { mutableStateOf(false) }
    fun openFullScreen() {
        val images = record?.imagePaths ?: vm.resultImages
        val idx = images.indexOf(path).coerceAtLeast(0)
        vm.openFullScreen(images, idx)
    }

    Dialog(
        onDismissRequest = { vm.closeDetail() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(max = maxCardHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            // 可滚动区域：图片 + 信息。提示词很长时上下滑动即可看全
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GptDetailScrollContent(
                    bitmap = bitmap,
                    zoom = zoom,
                    record = record,
                    path = path,
                    onOpenFullScreen = { openFullScreen() },
                    onNavigate = { target -> vm.openDetail(target, record) }
                )
            }

            GptDetailActions(
                vm = vm,
                path = path,
                record = record,
                onOpenFullScreen = { openFullScreen() },
                onDelete = { showDeleteConfirm = true }
            )
        }
    }

    // 删除确认：只影响当前这一张；记录里的最后一张被删时整条记录一起移除
    if (showDeleteConfirm && record != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这张图片？") },
            text = {
                Text(
                    if (record.imagePaths.size > 1) {
                        "只会从这条记录里删除这一张，记录中其余 ${record.imagePaths.size - 1} 张不受影响。已导出到系统相册的副本不会被删除。"
                    } else {
                        "这是该记录的最后一张图片，删除后整条记录会一并移除。已导出到系统相册的副本不会被删除。"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        vm.deleteImageFromRecord(record, path)
                    }
                ) { Text("确认删除") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}

/** GPT 详情弹窗的可滚动内容：图片（可缩放）+ 提示词 + 尺寸信息 */
@Composable
private fun GptDetailScrollContent(
    bitmap: android.graphics.Bitmap?,
    zoom: ZoomTransformState,
    record: GptTaskRecord?,
    path: String,
    onOpenFullScreen: () -> Unit,
    onNavigate: (String) -> Unit
) {
    // 图片：单击进全屏，双击放大，双指可继续缩放；放大后单指拖动看细节
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .zoomable(state = zoom, onTap = onOpenFullScreen)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offsetX
                        translationY = zoom.offsetY
                    }
            )
        }
    }
    Text(
        "单击进全屏 · 双击放大 · 双指缩放",
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // 同一条记录的多张图片：直接在这里左右切换，不必先进全屏
    val recordImages = record?.imagePaths.orEmpty()
    val recordIndex = recordImages.indexOf(path)
    if (recordImages.size > 1 && recordIndex >= 0) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onNavigate(recordImages[recordIndex - 1]) },
                enabled = recordIndex > 0,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "上一张",
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                "第 ${recordIndex + 1} / ${recordImages.size} 张",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            IconButton(
                onClick = { onNavigate(recordImages[recordIndex + 1]) },
                enabled = recordIndex < recordImages.size - 1,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "下一张",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    // 信息
    if (record != null) {
        Text("提示词", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Text(record.prompt, fontSize = 12.sp)
        Text(
            "尺寸: ${record.size}  质量: ${record.quality}  格式: ${record.format}",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // 实际分辨率：按图片文件头探测，历史记录里的图片同样适用
    val actualResolution = remember(path) { detectImageResolution(path) }
    if (actualResolution != null) {
        val requestedSize = record?.takeIf { path in it.imagePaths }?.size
        val sizeMatched = requestedSize == null ||
            resolutionMatchesRequest(requestedSize, actualResolution)
        Text(
            if (sizeMatched) {
                "实际分辨率: ${actualResolution.text}"
            } else {
                "实际分辨率: ${actualResolution.text}（请求 ${formatRequestedSize(requestedSize)}）"
            },
            fontSize = 11.sp,
            color = if (sizeMatched) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            }
        )
    }
}

/** GPT 详情弹窗底部操作区：固定在卡片底部，不随提示词一起滚动 */
@Composable
private fun GptDetailActions(
    vm: GptViewModel,
    path: String,
    record: GptTaskRecord?,
    onOpenFullScreen: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(onClick = onOpenFullScreen, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("全屏", fontSize = 12.sp)
            }
            OutlinedButton(onClick = { vm.saveImageToDevice(path) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("保存", fontSize = 12.sp)
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(onClick = { vm.useAsInputImage(path) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("用作参考图", fontSize = 12.sp)
            }
            if (record != null) {
                OutlinedButton(
                    onClick = {
                        vm.reusePrompt(record)
                        vm.closeDetail()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("复用配置", fontSize = 12.sp)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (record != null) {
                TextButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("删除这张", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.closeDetail() }) { Text("关闭") }
        }
    }
}

@Composable
private fun GptFullScreenViewer(vm: GptViewModel) {
    // 与图库共用同一套全屏查看器：左右滑翻页、双指捏合、放大后跟手拖动、双击放大 / 还原
    FullScreenPathViewer(
        paths = vm.fullScreenImages,
        initialIndex = vm.fullScreenIndex,
        resolver = LocalContext.current.contentResolver,
        onDismiss = { vm.closeFullScreen() },
        onIndexChange = { index ->
            vm.fullScreenIndex = index
            vm.fullScreenImagePath = vm.fullScreenImages.getOrNull(index)
        },
        onSave = { index ->
            vm.fullScreenImages.getOrNull(index)?.let { target -> vm.saveImageToDevice(target) }
        },
        indexSubtitle = { index ->
            vm.fullScreenImages.getOrNull(index)
                ?.let { detectImageResolution(it) }
                ?.let { "实际 ${it.text}" }
        }
    )
}
