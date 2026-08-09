package cn.sta1n.nai2android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.widget.Toast
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GalleryScreen(viewModel: NaiViewModel, modifier: Modifier = Modifier) {
    var selectedIndex by remember { mutableIntStateOf(-1) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var fullScreenIndex by remember { mutableIntStateOf(-1) }
    var columnCount by remember { mutableIntStateOf(2) }
    val resolver = LocalContext.current.contentResolver
    val images = viewModel.galleryImages

    LazyVerticalGrid(
        columns = GridCells.Fixed(columnCount),
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (columnCount <= 2) 14.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (columnCount <= 2) 12.dp else 6.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                ScreenHeader(
                    modifier = Modifier.weight(1f),
                    kicker = "LIBRARY / LOCAL FIRST",
                    title = "应用图库",
                    subtitle = "生成结果先在这里整理，再决定哪些导出到系统相册。"
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            viewModel.galleryImages.size.toString(),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "张图片",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = viewModel.sortOrder == SortOrder.NEWEST_FIRST,
                            onClick = { viewModel.updateSortOrder(SortOrder.NEWEST_FIRST) },
                            label = { Text("最新在前") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = viewModel.sortOrder == SortOrder.OLDEST_FIRST,
                            onClick = { viewModel.updateSortOrder(SortOrder.OLDEST_FIRST) },
                            label = { Text("最早在前") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = viewModel.favoriteOnly,
                            onClick = { viewModel.updateFavoriteOnly(!viewModel.favoriteOnly) },
                            leadingIcon = {
                                Icon(
                                    if (viewModel.favoriteOnly) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = null
                                )
                            },
                            label = { Text("只看收藏") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = viewModel.gallerySelectionMode,
                            onClick = {
                                if (viewModel.gallerySelectionMode) {
                                    viewModel.exitGallerySelectionMode()
                                } else {
                                    viewModel.enterGallerySelectionMode()
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.SelectAll, contentDescription = null)
                            },
                            label = { Text("选择图片") }
                        )
                    }
                }
                // 列数调节
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { columnCount = (columnCount - 1).coerceAtLeast(2) },
                            modifier = Modifier.size(28.dp),
                            enabled = columnCount > 2
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "减少列数", modifier = Modifier.size(16.dp))
                        }
                        Text(
                            "$columnCount 列",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = { columnCount = (columnCount + 1).coerceAtMost(10) },
                            modifier = Modifier.size(28.dp),
                            enabled = columnCount < 10
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "增加列数", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                value = viewModel.idQuery,
                onValueChange = viewModel::updateIdQuery,
                label = { Text("按图片 ID 定位") },
                placeholder = { Text("输入图片 ID 片段，可与归档 tag 筛选叠加") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = if (viewModel.idQuery.isNotBlank()) {
                    {
                        IconButton(onClick = { viewModel.updateIdQuery("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "清除")
                        }
                    }
                } else {
                    null
                },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (viewModel.gallerySelectionMode) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                GallerySelectionBar(
                    selectedCount = viewModel.gallerySelection.ids.size,
                    allVisibleSelected = viewModel.galleryImages.isNotEmpty() &&
                        viewModel.galleryImages.all { it.id in viewModel.gallerySelection.ids },
                    actionRunning = viewModel.isGalleryActionRunning,
                    onToggleSelectAll = {
                        if (viewModel.galleryImages.isNotEmpty() &&
                            viewModel.galleryImages.all { it.id in viewModel.gallerySelection.ids }
                        ) {
                            viewModel.clearGallerySelection()
                        } else {
                            viewModel.selectAllVisibleGalleryImages()
                        }
                    },
                    onExport = viewModel::exportSelectedGalleryImages,
                    onDelete = { showDeleteConfirmation = true },
                    onExit = viewModel::exitGallerySelectionMode
                )
            }
        }

        if (viewModel.availableArchiveTags.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "按归档 tag 浏览",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = viewModel.selectedArchiveTag == null,
                                onClick = { viewModel.setArchiveTagFilter(null) },
                                label = { Text("全部") }
                            )
                        }
                        items(viewModel.availableArchiveTags) { tag ->
                            FilterChip(
                                selected = viewModel.selectedArchiveTag.equals(tag, ignoreCase = true),
                                onClick = { viewModel.setArchiveTagFilter(tag) },
                                label = { Text(tag) }
                            )
                        }
                    }
                }
            }
        }

        if (viewModel.galleryImages.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyGalleryState()
                }
            }
        } else {
            gridItems(images, key = { it.id }) { image ->
                val index = images.indexOf(image)
                GalleryTile(
                    image = image,
                    resolver = resolver,
                    selectionMode = viewModel.gallerySelectionMode,
                    selected = image.id in viewModel.gallerySelection.ids,
                    compact = columnCount >= 3,
                    // 4 列及以上只显示缩略图，隐藏下方归档 tag 等文字
                    hideText = columnCount >= 4,
                    tileHeight = when {
                        columnCount <= 2 -> 190.dp
                        columnCount == 3 -> 140.dp
                        columnCount == 4 -> 110.dp
                        columnCount <= 6 -> 90.dp
                        else -> 64.dp
                    },
                    onClick = { selectedIndex = index },
                    onToggleSelection = { viewModel.toggleGallerySelection(image) },
                    onLongPress = {
                        if (!viewModel.gallerySelectionMode) viewModel.enterGallerySelectionMode()
                        if (image.id !in viewModel.gallerySelection.ids) viewModel.toggleGallerySelection(image)
                    },
                    onToggleFavorite = { viewModel.toggleFavorite(image) }
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
    }

    if (selectedIndex in images.indices) {
        ImageDetailDialog(
            image = images[selectedIndex],
            images = images,
            currentIndex = selectedIndex,
            resolver = resolver,
            onDismiss = { selectedIndex = -1 },
            onNavigate = { selectedIndex = it },
            onToggleFavorite = { viewModel.toggleFavorite(images[selectedIndex]) },
            onSaveTags = { rawTags -> viewModel.updateImageTags(images[selectedIndex], rawTags) },
            onSaveToDevice = {
                viewModel.saveImageToDevice(images[selectedIndex])
                selectedIndex = -1
            },
            onReuseInCreation = {
                viewModel.reuseInCreation(images[selectedIndex])
                selectedIndex = -1
            },
            onFullScreen = { fullScreenIndex = selectedIndex; selectedIndex = -1 }
        )
    }

    if (fullScreenIndex in images.indices) {
        FullScreenImageViewer(
            images = images,
            initialIndex = fullScreenIndex,
            resolver = resolver,
            onDismiss = { selectedIndex = fullScreenIndex; fullScreenIndex = -1 },
            onIndexChange = { fullScreenIndex = it }
        )
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("删除所选图片？") },
            text = {
                Text(
                    "将从应用图库删除 ${viewModel.gallerySelection.ids.size} 张图片。已经导出到系统相册的副本不会被删除。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        viewModel.deleteSelectedGalleryImages()
                    },
                    enabled = !viewModel.isGalleryActionRunning
                ) {
                    Text("确认删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun GallerySelectionBar(
    selectedCount: Int,
    allVisibleSelected: Boolean,
    actionRunning: Boolean,
    onToggleSelectAll: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onExit: () -> Unit
) {
    StudioCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (selectedCount == 0) "选择图片" else "已选择 $selectedCount 张",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "点按图片即可加入或移出批量操作",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 12.sp
                )
            }
            TextButton(onClick = onExit, enabled = !actionRunning) { Text("退出") }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onToggleSelectAll, enabled = !actionRunning) {
                Icon(Icons.Filled.SelectAll, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text(if (allVisibleSelected) "取消全选" else "全选当前")
            }
            Button(onClick = onExport, enabled = selectedCount > 0 && !actionRunning) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("批量导出")
            }
            OutlinedButton(onClick = onDelete, enabled = selectedCount > 0 && !actionRunning) {
                Icon(Icons.Filled.Delete, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("批量删除")
            }
        }
    }
}

@Composable
private fun EmptyGalleryState() {
    StudioCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.size(54.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Collections,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Text("图库还没有图片", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(
                "完成一次生成后，图片会先进入应用图库。打开详情，可以单独收藏、补充 tag 或导出到系统相册。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryTile(
    image: ImageRecord,
    resolver: ContentResolver,
    selectionMode: Boolean,
    selected: Boolean,
    compact: Boolean = false,
    hideText: Boolean = false,
    tileHeight: androidx.compose.ui.unit.Dp = 190.dp,
    onClick: () -> Unit,
    onToggleSelection: () -> Unit,
    onLongPress: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = if (selectionMode) onToggleSelection else onClick,
                onLongClick = onLongPress
            ),
        shape = RoundedCornerShape(if (compact) 12.dp else 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tileHeight)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                LocalImage(
                    uri = image.localUri,
                    resolver = resolver,
                    modifier = Modifier.fillMaxSize()
                )
                if (selectionMode) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        shape = CircleShape,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.background.copy(alpha = 0.82f)
                        }
                    ) {
                        IconButton(onClick = onToggleSelection) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = if (selected) "取消选择" else "选择",
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
                if (!compact) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.82f)
                    ) {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                if (image.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = if (image.favorite) "取消收藏" else "收藏",
                                tint = if (image.favorite) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            }
            if (!hideText) {
                Column(
                    modifier = Modifier.padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 6.dp else 11.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)
                ) {
                    Text(
                        image.archiveTags.firstOrNull() ?: "未分类",
                        maxLines = 1,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (compact) 12.sp else 14.sp
                    )
                    if (!compact) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (image.isSavedToSystemGallery()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                if (image.isSavedToSystemGallery()) {
                                    "已导出 ${image.exportCount.coerceAtLeast(1)} 次"
                                } else {
                                    "仅存应用图库"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LocalImage(
    uri: String,
    resolver: ContentResolver,
    modifier: Modifier = Modifier,
    preserveAspectRatio: Boolean = false
) {
    val thumbnail = !preserveAspectRatio
    val cacheKey = if (thumbnail) "thumbnail:$uri" else "full:$uri"
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = cacheKey) {
        val cached = if (thumbnail) GalleryThumbnailCache.get(uri) else null
        value = cached ?: withContext(galleryImageDecodeDispatcher) {
            runCatching {
                decodeGalleryBitmap(
                    uri = Uri.parse(uri),
                    resolver = resolver,
                    maxDimension = GALLERY_THUMBNAIL_MAX_DIMENSION.takeIf { thumbnail }
                )
            }.getOrNull()
        }.also { decoded ->
            if (thumbnail && decoded != null) {
                GalleryThumbnailCache.put(uri, decoded)
            }
        }
    }
    if (bitmap != null) {
        if (preserveAspectRatio) {
            BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
                val ratio = bitmap!!.width.toFloat() / bitmap!!.height.coerceAtLeast(1)
                val imageHeight = (maxWidth / ratio).coerceIn(160.dp, 420.dp)
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "生成图片",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(imageHeight)
                )
            }
        } else {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "生成图片",
                contentScale = ContentScale.Fit,
                modifier = modifier
            )
        }
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text("读取中…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ImageDetailDialog(
    image: ImageRecord,
    images: List<ImageRecord>,
    currentIndex: Int,
    resolver: ContentResolver,
    onDismiss: () -> Unit,
    onNavigate: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onSaveTags: (String) -> Unit,
    onSaveToDevice: () -> Unit,
    onReuseInCreation: () -> Unit,
    onFullScreen: () -> Unit
) {
    var tags by remember(image.id) { mutableStateOf(archiveTagsText(image.archiveTags)) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 图片区横向翻页器：左右滑动切换图片（跟手 + 回弹动画），停稳后同步父级 selectedIndex
    val pageCount by rememberUpdatedState(images.size)
    val pagerState = rememberPagerState(
        initialPage = currentIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { pageCount }
    )
    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage != currentIndex) onNavigate(pagerState.settledPage)
    }
    val pagerPage = pagerState.currentPage
    val hasPrev = pagerPage > 0
    val hasNext = pagerPage < images.size - 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("图片详情", fontWeight = FontWeight.Bold)
                    if (image.favorite) {
                        Icon(
                            Icons.Filled.Favorite,
                            contentDescription = "已收藏",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
                Text(
                    "${currentIndex + 1} / ${images.size}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 图片：可左右滑动切换，点图进全屏
                Box(modifier = Modifier.fillMaxWidth()) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                    ) { page ->
                        val pageImage = images[page]
                        LocalImage(
                            uri = pageImage.localUri,
                            resolver = resolver,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onFullScreen() },
                            preserveAspectRatio = true
                        )
                    }
                    if (hasPrev) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(4.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f)
                        ) {
                            // 箭头点击：立即切换（无滑动动画）；滑动手势仍带跟手动画
                            IconButton(onClick = {
                                scope.launch { pagerState.scrollToPage(pagerPage - 1) }
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "上一张")
                            }
                        }
                    }
                    if (hasNext) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(4.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f)
                        ) {
                            IconButton(onClick = {
                                scope.launch { pagerState.scrollToPage(pagerPage + 1) }
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "下一张")
                            }
                        }
                    }
                }
                if (image.isSavedToSystemGallery()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "已导出 ${image.exportCount.coerceAtLeast(1)} 次到系统相册",
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSaveToDevice,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text(if (image.exportCount > 0) "再次导出" else "导出")
                    }
                    OutlinedButton(
                        onClick = onReuseInCreation,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("复用到创作")
                    }
                }
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("归档 tag") },
                    placeholder = { Text("多个 tag 用逗号分隔") },
                    minLines = 2,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "图片 ID",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("图片ID", image.id))
                            Toast.makeText(context, "图片 ID 已复制", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = "复制图片 ID",
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SelectionContainer {
                    Text(
                        image.id,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (image.hasBlockTags()) {
                    if (image.characterTags.isNotBlank()) TagBlockCapsule("角色", image.characterTags, context)
                    if (image.clothingTags.isNotBlank()) TagBlockCapsule("服饰", image.clothingTags, context)
                    if (image.actionTags.isNotBlank()) TagBlockCapsule("动作", image.actionTags, context)
                    if (image.expressionTags.isNotBlank()) TagBlockCapsule("神态", image.expressionTags, context)
                    if (image.compositionTags.isNotBlank()) TagBlockCapsule("构图", image.compositionTags, context)
                } else {
                    TagBlockCapsule("Prompt", image.prompt, context)
                }
                if (image.presetName.isNotBlank()) DetailText("预设", image.presetName)
                if (image.artist.isNotBlank()) TagBlockCapsule("Artist", image.artist, context)
                if (image.negativePrompt.isNotBlank()) TagBlockCapsule("反向提示词", image.negativePrompt, context)
                if (!image.generation.isEmpty()) {
                    DetailText("模型", image.generation.model)
                    DetailText("画幅", image.generation.size)
                    DetailText("步数", image.generation.steps.toString())
                    DetailText("Scale", image.generation.scale.toString())
                    DetailText("CFG", image.generation.cfg.toString())
                    DetailText("采样器", image.generation.sampler)
                    DetailText("消耗", "${image.generation.cost} 点")
                    if (image.generation.nocache.isNotBlank()) {
                        DetailText("缓存", if (image.generation.nocache == "1") "不使用缓存" else image.generation.nocache)
                    }
                    if (image.generation.noiseSchedule.isNotBlank()) {
                        DetailText("噪声调度", image.generation.noiseSchedule)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaveTags(tags); onDismiss() }) { Text("保存 tag") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onToggleFavorite) {
                    Text(if (image.favorite) "取消收藏" else "收藏")
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )
}

@Composable
private fun DetailText(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        SelectionContainer {
            Text(value, fontSize = 13.sp)
        }
    }
}

/**
 * 生图分块：整块值（整段角色 tag / Artist / 反向提示词等）渲染为一个胶囊，
 * 点按即复制整块内容（无需长按选择）
 */
@Composable
private fun TagBlockCapsule(label: String, text: String, context: Context) {
    val value = text.trim()
    if (value.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Surface(
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
                Toast.makeText(context, "已复制：$label", Toast.LENGTH_SHORT).show()
            },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                value,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun FullScreenImageViewer(
    images: List<ImageRecord>,
    initialIndex: Int,
    resolver: ContentResolver,
    onDismiss: () -> Unit,
    onIndexChange: (Int) -> Unit
) {
    var currentIndex by remember { mutableIntStateOf(initialIndex) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showControls by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val pageCount by rememberUpdatedState(images.size)
    // 横向翻页器：左右滑动切换图片（跟手 + 回弹 + 惯性动画），替代原来的"拖过阈值直接跳图"
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { pageCount }
    )

    fun resetTransform() {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
    }

    // 滑动停稳后：记录当前页、重置缩放并通知父级
    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage != currentIndex) {
            currentIndex = pagerState.settledPage
            resetTransform()
            onIndexChange(pagerState.settledPage)
        }
    }

    // Auto-hide controls after 3s
    LaunchedEffect(showControls, currentIndex) {
        if (showControls) {
            delay(3000)
            showControls = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black)
                .pointerInput(pagerState.currentPage) {
                    // 缩放/平移手势：只在双指（捏合）或已放大时消费事件，
                    // 单指横向拖动让给 Pager 做翻页，避免两个手势互抢
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var gestureZoom = 1f
                        var gesturePan = Offset.Zero
                        var handled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            val multiTouch = event.changes.count { it.pressed } > 1
                            if (multiTouch || scale > 1f) {
                                gestureZoom *= event.calculateZoom()
                                gesturePan += event.calculatePan()
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                handled = true
                            }
                        }
                        if (handled) {
                            scale = (scale * gestureZoom).coerceIn(1f, 5f)
                            if (scale > 1f) {
                                offsetX += gesturePan.x
                                offsetY += gesturePan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showControls = !showControls }
        ) {
            // 图片页：缩放时禁用翻页，退出缩放后恢复左右滑
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = scale <= 1f,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val image = images[page]
                val bitmap by produceState<Bitmap?>(initialValue = null, key1 = image.localUri) {
                    value = withContext(galleryImageDecodeDispatcher) {
                        runCatching {
                            decodeGalleryBitmap(Uri.parse(image.localUri), resolver)
                        }.getOrNull()
                    }
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap!!.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
            }

            // Top bar (auto-hide)
            if (showControls) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${currentIndex + 1} / ${images.size}",
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "关闭",
                            tint = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }

                // Left arrow
                if (currentIndex > 0) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(8.dp),
                        shape = CircleShape,
                        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)
                    ) {
                        IconButton(onClick = {
                            // 箭头点击：立即切换（无滑动动画）；滑动手势仍带跟手动画
                            scope.launch { pagerState.scrollToPage(currentIndex - 1) }
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "上一张",
                                tint = androidx.compose.ui.graphics.Color.White
                            )
                        }
                    }
                }

                // Right arrow
                if (currentIndex < images.size - 1) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(8.dp),
                        shape = CircleShape,
                        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)
                    ) {
                        IconButton(onClick = {
                            // 箭头点击：立即切换（无滑动动画）；滑动手势仍带跟手动画
                            scope.launch { pagerState.scrollToPage(currentIndex + 1) }
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "下一张",
                                tint = androidx.compose.ui.graphics.Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
