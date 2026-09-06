package cn.sta1n.nai2android

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
            item { HistorySection(gptViewModel) }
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
    StudioCard {
        Text("生成结果", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            vm.resultImages.forEachIndexed { index, path ->
                val file = File(path)
                if (file.exists()) {
                    val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(180.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { vm.openDetail(path, vm.history.firstOrNull()) },
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySection(vm: GptViewModel) {
    if (vm.history.isEmpty()) return
    var gptColumns by rememberSaveable { mutableIntStateOf(1) }
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("历史记录 (${vm.history.size})", fontWeight = FontWeight.Bold)
            }
            // 列数调节
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { gptColumns = (gptColumns - 1).coerceAtLeast(1) },
                        modifier = Modifier.size(24.dp),
                        enabled = gptColumns > 1
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "减少列数", modifier = Modifier.size(14.dp))
                    }
                    Text(
                        if (gptColumns == 1) "列表" else "$gptColumns 列",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(
                        onClick = { gptColumns = (gptColumns + 1).coerceAtMost(5) },
                        modifier = Modifier.size(24.dp),
                        enabled = gptColumns < 5
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "增加列数", modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (gptColumns <= 1) {
            // 列表模式
            vm.history.take(20).forEach { record ->
                HistoryItem(record, vm)
                Spacer(Modifier.height(8.dp))
            }
        } else {
            // 网格模式
            val compact = gptColumns >= 3
            val tileHeight = if (gptColumns == 2) 160.dp else if (gptColumns == 3) 120.dp else if (gptColumns == 4) 95.dp else 80.dp
            vm.history.chunked(gptColumns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowItems.forEach { record ->
                        GptHistoryGridTile(
                            record = record,
                            vm = vm,
                            compact = compact,
                            tileHeight = tileHeight,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // 填充空位保持对齐
                    repeat(gptColumns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun GptHistoryGridTile(
    record: GptTaskRecord,
    vm: GptViewModel,
    compact: Boolean,
    tileHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val thumbPath = record.imagePaths.firstOrNull()
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(tileHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable {
                    if (thumbPath != null) vm.openDetail(thumbPath, record)
                }
        ) {
            if (thumbPath != null && File(thumbPath).exists()) {
                val bitmap = remember(thumbPath) {
                    val opts = BitmapFactory.Options().apply { inSampleSize = if (compact) 6 else 4 }
                    BitmapFactory.decodeFile(thumbPath, opts)
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
            // 图片数量角标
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
        if (!compact) {
            Spacer(Modifier.height(4.dp))
            Text(
                record.prompt,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
                "${timeFormat.format(Date(record.createdAt))} · ${record.size} · ${record.quality} · ${record.imagePaths.size}张",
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

    Dialog(
        onDismissRequest = { vm.closeDetail() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 图片
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val images = record?.imagePaths ?: vm.resultImages
                            val idx = images.indexOf(path).coerceAtLeast(0)
                            vm.openFullScreen(images, idx)
                        },
                    contentScale = ContentScale.Fit
                )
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

            // 操作按钮 - 第一行
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        val images = record?.imagePaths ?: vm.resultImages
                        val idx = images.indexOf(path).coerceAtLeast(0)
                        vm.openFullScreen(images, idx)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("全屏", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { vm.saveImageToDevice(path) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("保存", fontSize = 12.sp)
                }
            }
            // 操作按钮 - 第二行
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { vm.useAsInputImage(path) },
                    modifier = Modifier.weight(1f)
                ) {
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
            TextButton(
                onClick = { vm.closeDetail() },
                modifier = Modifier.align(Alignment.End)
            ) { Text("关闭") }
        }
    }
}

@Composable
private fun GptFullScreenViewer(vm: GptViewModel) {
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }

    fun resetTransform() { scale = 1f; offsetX = 0f; offsetY = 0f }

    Dialog(
        onDismissRequest = { vm.closeFullScreen() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) { vm.closeFullScreen() }
        ) {
            val path = vm.fullScreenImages.getOrNull(vm.fullScreenIndex)
            if (path != null) {
                val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            }
                            .pointerInput(path) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f)
                                    if (scale > 1f) {
                                        offsetX += pan.x
                                        offsetY += pan.y
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            },
                        contentScale = ContentScale.Fit
                    )
                }
            }

            // 顶部栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${vm.fullScreenIndex + 1} / ${vm.fullScreenImages.size}",
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = { vm.closeFullScreen() }) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = androidx.compose.ui.graphics.Color.White)
                }
            }

            // 左右箭头
            if (vm.fullScreenIndex > 0) {
                IconButton(
                    onClick = {
                        vm.fullScreenIndex--
                        vm.fullScreenImagePath = vm.fullScreenImages[vm.fullScreenIndex]
                        resetTransform()
                    },
                    modifier = Modifier.align(Alignment.CenterStart).padding(8.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "上一张", tint = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.size(32.dp).graphicsLayer { rotationZ = 180f })
                }
            }
            if (vm.fullScreenIndex < vm.fullScreenImages.size - 1) {
                IconButton(
                    onClick = {
                        vm.fullScreenIndex++
                        vm.fullScreenImagePath = vm.fullScreenImages[vm.fullScreenIndex]
                        resetTransform()
                    },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(8.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "下一张", tint = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.size(32.dp).graphicsLayer { rotationZ = 180f })
                }
            }
        }
    }
}
