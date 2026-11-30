package com.github.learningplatform.ui.axing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextPrimary

/**
 * 极简 Markdown 渲染。
 *
 * 后端（尤其执行型智能体）回答里有 `**产物**`、`- 课程：xx`、`### 小节` 这类标记，
 * 之前直接当纯文本画出来，星号和连字符都露在外面。这里只做课程问答实际用得到的子集：
 * 标题、无序 / 有序列表、代码块，以及行内的加粗、斜体、行内代码、链接。
 * 不引入第三方依赖，避免为了几个星号把整包体积和交流成本加上去。
 */
private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Body(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Ordered(val marker: String, val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val BULLET = Regex("^[-*•]\\s+(.*)$")
private val ORDERED = Regex("^(\\d{1,2}[.、)])\\s+(.*)$")

private fun parseMarkdown(text: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val code = StringBuilder()
    var inCode = false
    text.lineSequence().forEach { raw ->
        val line = raw.trimEnd()
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (inCode) {
                blocks += MdBlock.Code(code.toString().trimEnd())
                code.setLength(0)
            }
            inCode = !inCode
            return@forEach
        }
        if (inCode) {
            code.appendLine(line)
            return@forEach
        }
        when {
            trimmed.isEmpty() -> Unit
            trimmed == "---" || trimmed == "***" -> Unit
            HEADING.matches(trimmed) -> {
                val match = HEADING.find(trimmed)!!
                blocks += MdBlock.Heading(
                    level = match.groupValues[1].length,
                    text = match.groupValues[2].trim()
                )
            }
            BULLET.matches(trimmed) -> blocks += MdBlock.Bullet(BULLET.find(trimmed)!!.groupValues[1])
            ORDERED.matches(trimmed) -> {
                val match = ORDERED.find(trimmed)!!
                blocks += MdBlock.Ordered(match.groupValues[1], match.groupValues[2])
            }
            else -> blocks += MdBlock.Body(trimmed)
        }
    }
    if (inCode && code.isNotEmpty()) blocks += MdBlock.Code(code.toString().trimEnd())
    return blocks
}

/** 行内样式：`**粗**`、`*斜*`、`` `代码` ``、`[文字](链接)`（链接只做样式，点击交给系统） */
internal fun markdownAnnotated(text: String, baseBold: Boolean = false): AnnotatedString =
    buildAnnotatedString {
        val buffer = StringBuilder()
        fun flush() {
            if (buffer.isNotEmpty()) {
                append(buffer.toString())
                buffer.setLength(0)
            }
        }

        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end < 0) {
                        buffer.append(text[i]); i++
                    } else {
                        flush()
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(markdownAnnotated(text.substring(i + 2, end)).text)
                        pop()
                        i = end + 2
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end < 0) {
                        buffer.append(text[i]); i++
                    } else {
                        flush()
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = androidx.compose.ui.graphics.Color(0x143B7BF6)
                            )
                        )
                        append(text.substring(i + 1, end))
                        pop()
                        i = end + 1
                    }
                }
                text[i] == '*' && i + 1 < text.length && text[i + 1] != '*' -> {
                    val end = text.indexOf('*', i + 1)
                    if (end < 0) {
                        buffer.append(text[i]); i++
                    } else {
                        flush()
                        pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                        append(text.substring(i + 1, end))
                        pop()
                        i = end + 1
                    }
                }
                text[i] == '[' -> {
                    val close = text.indexOf("](", i)
                    val end = if (close < 0) -1 else text.indexOf(')', close + 2)
                    if (close < 0 || end < 0) {
                        buffer.append(text[i]); i++
                    } else {
                        flush()
                        pushStyle(
                            SpanStyle(
                                color = Primary,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        append(text.substring(i + 1, close))
                        pop()
                        i = end + 1
                    }
                }
                else -> {
                    buffer.append(text[i]); i++
                }
            }
        }
        flush()
        if (baseBold) addStyle(SpanStyle(fontWeight = FontWeight.Bold), 0, length)
    }

@Composable
internal fun AxingMarkdownText(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { parseMarkdown(text) }
    Column(modifier = modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            val gap = when {
                index == 0 -> 0.dp
                block is MdBlock.Heading -> 10.dp
                blocks[index - 1] is MdBlock.Code -> 8.dp
                else -> 7.dp
            }
            if (gap > 0.dp) Box(Modifier.size(gap))
            when (block) {
                is MdBlock.Heading -> Text(
                    text = markdownAnnotated(block.text, baseBold = true),
                    fontSize = when (block.level) {
                        1 -> 20.sp
                        2 -> 18.sp
                        3 -> 16.sp
                        else -> 15.sp
                    },
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                is MdBlock.Body -> Text(
                    text = markdownAnnotated(block.text),
                    fontSize = 15.sp,
                    lineHeight = 24.sp,
                    color = TextPrimary
                )
                is MdBlock.Bullet -> Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .padding(top = 9.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(Primary)
                    )
                    Spacer()
                    Text(
                        text = markdownAnnotated(block.text),
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        color = TextPrimary
                    )
                }
                is MdBlock.Ordered -> Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = block.marker,
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        color = Primary,
                        modifier = Modifier.width(22.dp)
                    )
                    Text(
                        text = markdownAnnotated(block.text),
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        color = TextPrimary
                    )
                }
                is MdBlock.Code -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = block.text,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun Spacer() {
    Box(Modifier.width(8.dp))
}
