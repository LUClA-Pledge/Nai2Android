package cn.sta1n.nai2android

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 全屏查看器的一页：key 用于解码缓存与状态重置，uri 是实际图片地址 */
internal data class ViewerImage(val key: String, val uri: Uri)

/**
 * 全屏图片查看器（图库 / 创作页预览共用）：
 * 左右滑动翻页、双指捏合缩放、放大后单指拖动、双击在 1:1 与 2.5x 间切换（带动画）。
 */
@Composable
internal fun FullScreenImageViewer(
    images: List<ImageRecord>,
    initialIndex: Int,
    resolver: ContentResolver,
    onDismiss: () -> Unit,
    onIndexChange: (Int) -> Unit
) {
    val viewerImages = remember(images) {
        images.map { ViewerImage(key = it.id, uri = Uri.parse(it.localUri)) }
    }
    ZoomableFullScreenViewer(
        images = viewerImages,
        initialIndex = initialIndex,
        resolver = resolver,
        onDismiss = onDismiss,
        onIndexChange = onIndexChange
    )
}

/**
 * 按本地文件路径打开的全屏查看器（GPT 生图页用）：与图库共用同一套翻页与缩放手势。
 * [indexSubtitle] 在页码下方补充说明（例如实际分辨率），不需要时保持默认空实现。
 */
@Composable
internal fun FullScreenPathViewer(
    paths: List<String>,
    initialIndex: Int,
    resolver: ContentResolver,
    onDismiss: () -> Unit,
    onIndexChange: (Int) -> Unit,
    onSave: ((Int) -> Unit)? = null,
    indexSubtitle: (Int) -> String? = { null }
) {
    val viewerImages = remember(paths) {
        paths.map { ViewerImage(key = it, uri = Uri.fromFile(File(it))) }
    }
    ZoomableFullScreenViewer(
        images = viewerImages,
        initialIndex = initialIndex,
        resolver = resolver,
        onDismiss = onDismiss,
        onIndexChange = onIndexChange,
        onSave = onSave,
        indexSubtitle = indexSubtitle
    )
}

@Composable
private fun ZoomableFullScreenViewer(
    images: List<ViewerImage>,
    initialIndex: Int,
    resolver: ContentResolver,
    onDismiss: () -> Unit,
    onIndexChange: (Int) -> Unit,
    onSave: ((Int) -> Unit)? = null,
    indexSubtitle: (Int) -> String? = { null }
) {
    var currentIndex by remember { mutableIntStateOf(initialIndex) }
    // 缩放 / 平移状态与手势：与详情页图片共用 ZoomableImage.kt 里的同一套实现
    val zoom = remember { ZoomTransformState() }
    // 只有跨过 1x 才需要切换翻页开关：用 derivedStateOf 订阅，缩放过程中不重组整个查看器
    val zoomed by remember { derivedStateOf { zoom.isZoomed } }
    var showControls by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val pageCount by rememberUpdatedState(images.size)
    // 横向翻页器：左右滑动切换图片（跟手 + 回弹 + 惯性动画）
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { pageCount }
    )

    // 滑动停稳后：记录当前页、重置缩放并通知父级
    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage != currentIndex) {
            currentIndex = pagerState.settledPage
            zoom.reset()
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
                // 双击放大 / 还原、单击切换控制条。
                // 缩放与平移挂在页面内容上（见页面内的 zoomTransformGestures）：
                // Main 阶段子节点先拿到事件，捏合才不会被翻页器先吃掉几帧
                .zoomTapGestures(state = zoom, onTap = { showControls = !showControls })
        ) {
            // 图片页：缩放时禁用翻页，退出缩放后恢复左右滑
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val image = images[page]
                val bitmap by produceState<Bitmap?>(initialValue = null, key1 = image.key) {
                    value = withContext(galleryImageDecodeDispatcher) {
                        runCatching {
                            decodeGalleryBitmap(image.uri, resolver)
                        }.getOrNull()
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 缩放手势比翻页器更深：捏合、放大后拖动都优先于翻页
                        .zoomTransformGestures(state = zoom, gestureKey = image.key)
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                // lambda 形式：缩放状态在绘制阶段读取，拖动时只重绘、不重组
                                .graphicsLayer {
                                    scaleX = zoom.scale
                                    scaleY = zoom.scale
                                    translationX = zoom.offsetX
                                    translationY = zoom.offsetY
                                }
                        )
                    }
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
                    Column {
                        Text(
                            "${currentIndex + 1} / ${images.size}",
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        indexSubtitle(currentIndex)?.let { subtitle ->
                            Text(
                                subtitle,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.75f),
                                fontSize = 11.sp
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                    if (onSave != null) {
                        IconButton(onClick = { onSave(currentIndex) }) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = "保存",
                                tint = androidx.compose.ui.graphics.Color.White
                            )
                        }
                    }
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
