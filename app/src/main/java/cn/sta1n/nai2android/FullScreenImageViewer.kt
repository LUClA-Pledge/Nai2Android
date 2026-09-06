package cn.sta1n.nai2android

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 全屏查看器最大缩放倍数 */
internal const val MAX_FULLSCREEN_SCALE = 5f

/** 双击放大的目标倍数 */
private const val DOUBLE_TAP_SCALE = 2.5f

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
    var currentIndex by remember { mutableIntStateOf(initialIndex) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showControls by remember { mutableStateOf(true) }
    var zoomAnimJob by remember { mutableStateOf<Job?>(null) }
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

    // 双击缩放动画：起始状态捕获后逐帧插值，目标 offset 已按平移范围收敛
    fun animateZoomTo(targetScale: Float, targetOffsetX: Float, targetOffsetY: Float) {
        zoomAnimJob?.cancel()
        zoomAnimJob = scope.launch {
            val startScale = scale
            val startX = offsetX
            val startY = offsetY
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220)
            ) { progress, _ ->
                scale = startScale + (targetScale - startScale) * progress
                offsetX = startX + (targetOffsetX - startX) * progress
                offsetY = startY + (targetOffsetY - startY) * progress
            }
        }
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
                    // 单指横向拖动让给 Pager 做翻页，避免两个手势互抢。
                    // 每个事件即时写入 scale/offset，缩放平移实时跟手，而不是抬手才生效
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        // 手指按下即中断双击缩放动画，改由手势接管，避免互相覆盖状态
                        zoomAnimJob?.cancel()
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            val multiTouch = event.changes.count { it.pressed } > 1
                            if (multiTouch || scale > 1f) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val newScale = (scale * zoomChange).coerceIn(1f, MAX_FULLSCREEN_SCALE)
                                    if (newScale > 1f) {
                                        // 以双指中心为锚点缩放：手指下的图像位置保持不动
                                        val ratio = newScale / scale
                                        val centerX = size.width.toFloat() / 2f
                                        val centerY = size.height.toFloat() / 2f
                                        val centroid = event.calculateCentroid()
                                        offsetX = (centroid.x - centerX) * (1f - ratio) + offsetX * ratio
                                        offsetY = (centroid.y - centerY) * (1f - ratio) + offsetY * ratio
                                        offsetX += panChange.x
                                        offsetY += panChange.y
                                        scale = newScale
                                        // 限制平移范围：放大后图像始终盖满屏幕，不会把图片拖出视野
                                        offsetX = offsetX.coerceIn(
                                            -size.width.toFloat() * (scale - 1f) / 2f,
                                            size.width.toFloat() * (scale - 1f) / 2f
                                        )
                                        offsetY = offsetY.coerceIn(
                                            -size.height.toFloat() * (scale - 1f) / 2f,
                                            size.height.toFloat() * (scale - 1f) / 2f
                                        )
                                    } else {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    // 单击切换控制条；双击在 1:1 与 2.5x 之间切换（以双击位置为锚点放大）
                    detectTapGestures(
                        onTap = { showControls = !showControls },
                        onDoubleTap = { tap ->
                            if (scale > 1f) {
                                animateZoomTo(1f, 0f, 0f)
                            } else {
                                val centerX = size.width.toFloat() / 2f
                                val centerY = size.height.toFloat() / 2f
                                val ratio = DOUBLE_TAP_SCALE / scale
                                val boundsX = size.width.toFloat() * (DOUBLE_TAP_SCALE - 1f) / 2f
                                val boundsY = size.height.toFloat() * (DOUBLE_TAP_SCALE - 1f) / 2f
                                val targetX = ((tap.x - centerX) * (1f - ratio)).coerceIn(-boundsX, boundsX)
                                val targetY = ((tap.y - centerY) * (1f - ratio)).coerceIn(-boundsY, boundsY)
                                animateZoomTo(DOUBLE_TAP_SCALE, targetX, targetY)
                            }
                        }
                    )
                }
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
