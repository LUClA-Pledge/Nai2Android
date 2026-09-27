package cn.sta1n.nai2android

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 图片最大缩放倍数（全屏查看器与详情页共用） */
internal const val MAX_IMAGE_SCALE = 5f

/** 双击放大的目标倍数 */
internal const val DOUBLE_TAP_ZOOM_SCALE = 2.5f

/** 双击缩放动画时长 */
private const val ZOOM_ANIMATION_MILLIS = 220

/**
 * 图片缩放 / 平移状态。
 * 全屏查看器与详情页图片框共用；读取点在 graphicsLayer 的 lambda 里，
 * 因此缩放过程只触发重绘，不触发重组。
 * 双击动画的 Job 也由状态持有，手势与动画分处两个节点时仍能互相打断。
 */
internal class ZoomTransformState {
    var scale by mutableFloatStateOf(1f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)

    private var animationJob: Job? = null

    /** 是否处于放大状态：未放大时单指拖动要让给外层滚动容器 / 翻页器 */
    val isZoomed: Boolean get() = scale > 1f

    fun cancelAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    fun reset() {
        cancelAnimation()
        scale = 1f
        offsetX = 0f
        offsetY = 0f
    }

    /** 双击缩放动画：起始状态捕获后逐帧插值，目标 offset 已按平移范围收敛 */
    fun animateTo(
        scope: CoroutineScope,
        targetScale: Float,
        targetOffsetX: Float,
        targetOffsetY: Float
    ) {
        cancelAnimation()
        animationJob = scope.launch {
            val startScale = scale
            val startX = offsetX
            val startY = offsetY
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = ZOOM_ANIMATION_MILLIS)
            ) { progress, _ ->
                scale = startScale + (targetScale - startScale) * progress
                offsetX = startX + (targetOffsetX - startX) * progress
                offsetY = startY + (targetOffsetY - startY) * progress
            }
        }
    }
}

/**
 * 缩放 / 平移手势：
 * - 只在双指捏合或已放大时消费事件，未放大时的单指拖动留给外层滚动容器 / 翻页器
 * - 每个事件即时写入状态，缩放平移实时跟手（而不是抬手才生效）
 * - 以双指中心为锚点缩放，手指下的图像位置保持不动
 * - 平移范围收敛到边界，放大后的图片不会被拖出视野
 *
 * 需要和翻页器 / 滚动容器共存时，把它挂到更深的子节点上（Main 阶段子节点先拿到事件），
 * 否则外层容器会先按自己的手势消费掉捏合的头几帧。
 */
internal fun Modifier.zoomTransformGestures(
    state: ZoomTransformState,
    maxScale: Float = MAX_IMAGE_SCALE,
    gestureKey: Any? = Unit
): Modifier = pointerInput(gestureKey, state) {
    // 手势处理器随 state / gestureKey 变化重建：换了图片（新的缩放状态）时不会把事件写到旧状态上
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        // 手指按下即中断双击缩放动画，改由手势接管，避免动画与手势互相覆盖状态
        state.cancelAnimation()
        while (true) {
            val event = awaitPointerEvent()
            if (event.changes.none { it.pressed }) break
            val multiTouch = event.changes.count { it.pressed } > 1
            if (multiTouch || state.isZoomed) {
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                if (zoomChange != 1f || panChange != Offset.Zero) {
                    val newScale = (state.scale * zoomChange).coerceIn(1f, maxScale)
                    if (newScale > 1f) {
                        val ratio = newScale / state.scale
                        val centerX = size.width.toFloat() / 2f
                        val centerY = size.height.toFloat() / 2f
                        val centroid = event.calculateCentroid()
                        val newOffsetX = (centroid.x - centerX) * (1f - ratio) +
                            state.offsetX * ratio + panChange.x
                        val newOffsetY = (centroid.y - centerY) * (1f - ratio) +
                            state.offsetY * ratio + panChange.y
                        val boundX = size.width.toFloat() * (newScale - 1f) / 2f
                        val boundY = size.height.toFloat() * (newScale - 1f) / 2f
                        state.scale = newScale
                        state.offsetX = newOffsetX.coerceIn(-boundX, boundX)
                        state.offsetY = newOffsetY.coerceIn(-boundY, boundY)
                    } else {
                        state.reset()
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
        }
    }
}

/**
 * 单击 / 双击手势：双击以点击位置为锚点在 1:1 与 [doubleTapScale] 之间切换（带动画）。
 * 同时注册单击与双击时，单击会延后一个双击超时才回调（系统标准行为）。
 */
@Composable
internal fun Modifier.zoomTapGestures(
    state: ZoomTransformState,
    onTap: (() -> Unit)? = null,
    doubleTapScale: Float = DOUBLE_TAP_ZOOM_SCALE
): Modifier {
    val scope = rememberCoroutineScope()
    // 单击回调经 rememberUpdatedState 转发：手势处理器只组合一次，仍能调用到最新的 lambda
    val currentOnTap by rememberUpdatedState(onTap)
    return pointerInput(state) {
        detectTapGestures(
            onTap = { currentOnTap?.invoke() },
            onDoubleTap = { tap ->
                if (state.isZoomed) {
                    state.animateTo(scope, 1f, 0f, 0f)
                } else {
                    // 以双击位置为锚点放大：双击处的内容保持在原位
                    val centerX = size.width.toFloat() / 2f
                    val centerY = size.height.toFloat() / 2f
                    val ratio = doubleTapScale / state.scale
                    val boundsX = size.width.toFloat() * (doubleTapScale - 1f) / 2f
                    val boundsY = size.height.toFloat() * (doubleTapScale - 1f) / 2f
                    val targetX = ((tap.x - centerX) * (1f - ratio)).coerceIn(-boundsX, boundsX)
                    val targetY = ((tap.y - centerY) * (1f - ratio)).coerceIn(-boundsY, boundsY)
                    state.animateTo(scope, doubleTapScale, targetX, targetY)
                }
            }
        )
    }
}

/**
 * 缩放与单击 / 双击挂在同一个容器上（例如详情页的图片框）：
 * 未放大时单指拖动不消费事件，外层滚动容器照常工作。
 */
@Composable
internal fun Modifier.zoomable(
    state: ZoomTransformState,
    gestureKey: Any? = Unit,
    maxScale: Float = MAX_IMAGE_SCALE,
    onTap: (() -> Unit)? = null
): Modifier = this
    .zoomTransformGestures(state = state, maxScale = maxScale, gestureKey = gestureKey)
    .zoomTapGestures(state = state, onTap = onTap)
