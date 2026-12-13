package com.github.learningplatform.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.learningplatform.data.remote.dto.ArticleDto
import com.github.learningplatform.ui.common.Avatar
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.common.formatCount
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

/**
 * 社区信息流单条内容（对齐参考稿）：
 *
 * ```
 * 标题（最多两行）                          [封面]
 * 摘要（最多两行）
 * 头像 作者 · 2026年11月19日
 * ♡ 12        ☆ 3        ▢ 5
 * ─────────────────────────────
 * ```
 *
 * 卡片本身不再套圆角描边容器 —— 参考稿是一整块白底列表，
 * 条目之间只用一条比正文更靠左的细分隔线切开。
 */
@Composable
fun ArticleFeedItem(
    article: ArticleDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = true,
    /** 传入后条目右下角出现「更多」菜单；为空时不显示，避免未接入举报的列表出现空入口 */
    onReport: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
    ) {
        // 标题 + 摘要占左侧一列，封面固定右上角：摘要在左列里换行，
        // 不会被封面挤成「先宽后窄」的怪形状（参考稿就是这个排版）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = article.title,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (article.summary.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = article.summary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (article.coverUrl.isNotBlank()) {
                Spacer(Modifier.width(12.dp))
                NetImage(
                    url = article.coverUrl,
                    modifier = Modifier.size(76.dp),
                    radius = 8.dp
                )
            }
        }

        val date = formatPublishDate(article.publishTime)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(url = article.authorAvatar, name = article.authorName, size = 20.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = buildString {
                    append(article.authorName.ifBlank { "匿名" })
                    if (date.isNotBlank()) append(" · ").append(date)
                },
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 已赞 / 已藏用实心图标 + 高亮色：列表接口不返回这两个状态，
            // 由 ViewModel 用 /interaction/status 批量补进 ArticleDto
            FeedMetric(
                icon = NavIcons.FavoriteOutline,
                count = article.likeCount,
                label = "点赞",
                active = article.isLiked,
                activeIcon = NavIcons.Favorite,
                activeColor = LikedColor
            )
            FeedMetric(
                icon = NavIcons.StarOutline,
                count = article.favoriteCount,
                label = "收藏",
                active = article.isFavorited,
                activeIcon = NavIcons.Star,
                activeColor = Primary
            )
            FeedMetric(NavIcons.CommentOutline, article.commentCount, "评论")
            if (onReport != null) {
                Spacer(Modifier.weight(1f))
                Box {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { menuExpanded = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = NavIcons.MoreVert,
                            contentDescription = "更多操作",
                            tint = TextHint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("举报") },
                            onClick = {
                                menuExpanded = false
                                onReport()
                            }
                        )
                    }
                }
            }
        }

        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp)
                    .height(0.5.dp)
                    .background(Divider)
            )
        }
    }
}

/** 计数位：默认空心图标 + 数字，轻到不抢标题，但一眼能扫到互动量；
 *  已赞/已藏时换成实心图标并着色，和详情页的底部操作栏保持同一套语义。 */
@Composable
private fun FeedMetric(
    icon: ImageVector,
    count: Int,
    label: String,
    active: Boolean = false,
    activeIcon: ImageVector = icon,
    activeColor: Color = TextHint
) {
    val tint = if (active) activeColor else TextHint
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (active) activeIcon else icon,
            contentDescription = if (active) "已$label" else label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = formatCount(count),
            fontSize = 12.sp,
            color = tint,
            maxLines = 1
        )
    }
}

/** 已点赞的爱心：与文章详情、课程详情的高亮红一致 */
private val LikedColor = Color(0xFFFF4D6A)

private val publishDateRegex = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")

/**
 * 后端时间 → 参考稿的「2026年11月19日」。
 *
 * 后端 createTime 形如 `2026-11-19 10:30:00`（也可能是 ISO 带 T），
 * 这里只取日期部分重排；解析不出来时退回原串的前 10 个字符，
 * 不为了一个日期把整条卡片变成异常。
 */
internal fun formatPublishDate(raw: String): String {
    val text = raw.trim()
    if (text.isBlank()) return ""
    val match = publishDateRegex.find(text) ?: return text.take(10)
    val (year, month, day) = match.destructured
    return "${year}年${month.toIntOrNull() ?: month}月${day.toIntOrNull() ?: day}日"
}
