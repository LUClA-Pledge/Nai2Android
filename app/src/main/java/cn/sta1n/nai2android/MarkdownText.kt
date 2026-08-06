package cn.sta1n.nai2android

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.m3.Markdown

/**
 * Markdown 渲染（mikepenz multiplatform-markdown-renderer，Compose 原生）。
 * 用于 LLM 助手消息：标题/加粗/斜体/代码/列表/引用/链接/表格等。
 * 配色自动跟随当前 MaterialTheme（浅/深色一致）。
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp
) {
    Markdown(
        content = markdown,
        modifier = modifier
    )
}
