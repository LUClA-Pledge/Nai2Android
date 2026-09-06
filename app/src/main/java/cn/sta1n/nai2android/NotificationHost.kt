package cn.sta1n.nai2android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 一条应用内通知:visible=false 后播放退场动画,动画结束才从列表移除 */
class InAppNotification(val id: Long, val message: String) {
    var visible by mutableStateOf(true)
}

/**
 * 顶部通知状态:新通知插到最前(顶部),旧通知向后堆叠;超过上限时最旧的先退场。
 * 每条通知自动驻留 [autoDismissMillis] 后淡出,也可通过右上角 × 手动关闭。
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
        _notifications.add(0, item) // 新的在最前
        // 超出上限:最旧的先退场。dismiss 只是标记 visible=false,真正移除要等退场动画,
        // 所以已在退场中的条目直接移除,否则 while 条件永远不满足会卡死主线程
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

    private companion object {
        const val EXIT_ANIMATION_MILLIS = 260L
    }
}

@Composable
fun rememberNotificationHostState(): NotificationHostState {
    val scope = rememberCoroutineScope()
    return remember { NotificationHostState(scope) }
}

/** 单张卡片统一高度与堆叠露出高度:保证书页堆叠时每张卡片的边缘整齐对齐 */
private val CARD_HEIGHT = 72.dp
private val PEEK_HEIGHT = 16.dp

/**
 * 屏幕顶部通知层:书页式堆叠——新通知压在最前(最上、完全可见),
 * 旧通知被往后挤:向下露出、轻微缩小、变淡,形成一叠书页的景深。
 */
@Composable
fun NotificationHost(
    state: NotificationHostState,
    modifier: Modifier = Modifier
) {
    val notifications = state.notifications
    val stackHeight: Dp = CARD_HEIGHT + PEEK_HEIGHT * (notifications.size - 1).coerceAtLeast(0)
    val animatedStackHeight by animateDpAsState(stackHeight, tween(240), label = "notificationStackHeight")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(animatedStackHeight)
    ) {
        notifications.forEachIndexed { index, item ->
            // 按 id 固定组合槽位:新通知独立进场,旧通知的位移/缩放动画在索引变化时延续
            key(item.id) {
                // 深度 = 离最前(索引 0)的层数,决定下移距离、缩小比例与透明度
                // 用有界 tween 而非弹簧:通知连续到来时多个动画叠加,弹簧带回弹且时长远超 tween,
                // 会持续占用帧预算造成卡顿
                val depth by animateFloatAsState(
                    targetValue = index.toFloat(),
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    label = "notificationDepth"
                )
                AnimatedVisibility(
                    visible = item.visible,
                    enter = slideInVertically(
                        initialOffsetY = { -it },
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    ) + fadeIn(tween(220)),
                    exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.8f, animationSpec = tween(220)),
                    modifier = Modifier
                        .fillMaxWidth()
                        // 越靠前的卡片 zIndex 越高,保证新通知压在最上面
                        .zIndex((notifications.size - index).toFloat())
                ) {
                    NotificationCard(
                        message = item.message,
                        onDismiss = { state.dismiss(item.id) },
                        modifier = Modifier.graphicsLayer {
                            translationY = depth * PEEK_HEIGHT.toPx()
                            val depthScale = 1f - depth * 0.035f
                            scaleX = depthScale
                            scaleY = depthScale
                            alpha = 1f - depth * 0.13f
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
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(CARD_HEIGHT),
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        shadowElevation = 8.dp,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.surfaceVariant
                        )
                    ),
                    RoundedCornerShape(20.dp)
                )
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 14.dp, end = 44.dp, bottom = 12.dp)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "关闭通知",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
