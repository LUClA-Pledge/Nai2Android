package cn.sta1n.nai2android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 一条应用内通知：visible = false 后播放退场动画，动画结束才从列表移除。 */
class InAppNotification(val id: Long, val message: String) {
    var visible by mutableStateOf(true)
}

/**
 * 顶部通知状态：书页式堆叠——新通知插到最前，旧通知向后堆叠，支持左右滑动或点击 × 关闭。
 */
class NotificationHostState(
    private val scope: CoroutineScope,
    private val autoDismissMillis: Long = 3500L,
    private val maxNotifications: Int = 4
) {
    private val _notifications = mutableStateListOf<InAppNotification>()
    val notifications: List<InAppNotification> get() = _notifications
    private var nextId = 0L

    fun show(message: String) {
        val item = InAppNotification(nextId++, message)
        _notifications.add(0, item)
        while (_notifications.size > maxNotifications) {
            val oldest = _notifications.last()
            if (oldest.visible) {
                dismiss(oldest.id)
            } else {
                _notifications.removeAt(_notifications.size - 1)
            }
        }
        scope.launch {
            delay(autoDismissMillis)
            dismiss(item.id)
        }
    }

    fun dismiss(id: Long) {
        val item = _notifications.firstOrNull { it.id == id } ?: return
        if (!item.visible) return
        item.visible = false
        scope.launch {
            delay(EXIT_ANIMATION_MILLIS)
            _notifications.removeAll { it.id == id }
        }
    }

    fun removeImmediately(id: Long) {
        _notifications.removeAll { it.id == id }
    }

    private companion object {
        const val EXIT_ANIMATION_MILLIS = 260L
    }
}

@Composable
fun rememberNotificationHostState(): NotificationHostState {
    val scope = rememberCoroutineScope()
    return remember { NotificationHostState(scope) }
}

private val CARD_HEIGHT = 66.dp
private val PEEK_HEIGHT = 14.dp

/**
 * 屏幕顶部通知层：毛玻璃书页式堆叠（对齐 GptImagePlayground）。
 */
@Composable
fun NotificationHost(
    state: NotificationHostState,
    modifier: Modifier = Modifier
) {
    val notifications = state.notifications
    val stackHeight: Dp = CARD_HEIGHT + PEEK_HEIGHT * (notifications.size - 1).coerceAtLeast(0)
    val animatedStackHeight by animateDpAsState(stackHeight, tween(240), label = "notificationStackHeight")
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val swipeOutDistancePx = with(density) { 420.dp.toPx() }
    val scope = rememberCoroutineScope()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(animatedStackHeight)
    ) {
        notifications.forEachIndexed { index, item ->
            key(item.id) {
                val depth by animateFloatAsState(
                    targetValue = index.toFloat(),
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    label = "notificationDepth"
                )
                val offsetX = remember { Animatable(0f) }

                AnimatedVisibility(
                    visible = item.visible,
                    enter = slideInVertically(
                        initialOffsetY = { -it },
                        animationSpec = tween(280, easing = FastOutSlowInEasing)
                    ) + fadeIn(tween(200)),
                    exit = fadeOut(tween(200)) + scaleOut(targetScale = 0.88f, animationSpec = tween(200)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex((notifications.size - index).toFloat())
                ) {
                    NotificationCard(
                        message = item.message,
                        onDismiss = { state.dismiss(item.id) },
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = offsetX.value
                                translationY = depth * PEEK_HEIGHT.toPx()
                                val depthScale = 1f - depth * 0.035f
                                scaleX = depthScale
                                scaleY = depthScale
                                val swipeFade = (1f - (abs(offsetX.value) / swipeOutDistancePx) * 0.8f).coerceIn(0f, 1f)
                                alpha = (1f - depth * 0.13f) * swipeFade
                            }
                            .pointerInput(item.id) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        if (abs(offsetX.value) > dismissThresholdPx) {
                                            val target = offsetX.value.sign * swipeOutDistancePx
                                            scope.launch {
                                                offsetX.animateTo(target, tween(180))
                                                state.removeImmediately(item.id)
                                            }
                                        } else {
                                            scope.launch { offsetX.animateTo(0f, tween(200)) }
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch { offsetX.animateTo(0f, tween(200)) }
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                                    }
                                )
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CARD_HEIGHT)
            .hazeGlassSurface(shape = shape, elevation = 10.dp)
    ) {
        Text(
            text = message,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 44.dp)
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp)
                .size(34.dp)
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "关闭通知",
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
