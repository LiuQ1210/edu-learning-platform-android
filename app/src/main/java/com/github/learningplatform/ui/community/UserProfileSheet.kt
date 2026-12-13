package com.github.learningplatform.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.data.remote.dto.ArticleDto
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.ui.common.Avatar
import com.github.learningplatform.ui.common.formatCount
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

/**
 * 评论者主页上拉框。
 *
 * 评论列表里点某人头像就弹这个框：头像 / 昵称 / 简介 / 性别 + 关注、粉丝、获赞，
 * 再给几条 TA 的文章与课程做预览；内容不够时点「查看完整主页」进社区主页。
 * 本人头像不显示「关注」，只保留进自己主页的入口。
 *
 * 文章详情评论区与短视频评论区共用；[onOpenFullProfile] / [onOpenArticle] /
 * [onOpenCourse] 由调用方接导航，弹框本身不持有 NavController。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserProfileSheet(
    userId: Long,
    onDismiss: () -> Unit,
    onOpenFullProfile: (Long) -> Unit,
    onOpenArticle: (Long) -> Unit,
    onOpenCourse: (Long) -> Unit,
    viewModel: UserProfileSheetViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(userId) { viewModel.load(userId) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        // 状态还停留在上一个用户身上时按 loading 处理，避免闪一下别人的昵称
        val loaded = state.userId == userId && !state.loading
        val name = state.nickname.ifBlank { if (state.isSelf) "我" else "用户 $userId" }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                // 给「半屏预览 + 上拉展开」留出高度上限，内容再长也不会盖满整屏
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            when {
                !loaded && state.error == null -> item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }

                state.error != null && !state.hasProfile -> item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp, bottom = 8.dp)
                    ) {
                        Text(
                            text = state.error.orEmpty(),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { viewModel.load(userId) }) { Text("重试") }
                            TextButton(onClick = { onOpenFullProfile(userId) }) { Text("查看完整主页") }
                        }
                    }
                }

                else -> {
                    item { ProfileHeader(state = state, name = name, onToggleFollow = viewModel::toggleFollow) }
                    item { ProfileStats(state = state) }

                    if (!state.error.isNullOrBlank()) {
                        item {
                            Text(
                                text = state.error.orEmpty(),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }

                    item {
                        SectionTitle(
                            if (state.isSelf) "我的文章" else "TA 的文章",
                            count = state.articleCount
                        )
                    }
                    if (state.articles.isEmpty()) {
                        item { EmptyRow(if (state.isSelf) "还没有发布文章" else "TA 还没有发布文章") }
                    } else {
                        items(state.articles, key = { "article-${it.articleId}" }) { article ->
                            ArticleRow(item = article, onClick = { onOpenArticle(article.articleId) })
                            RowDivider()
                        }
                    }

                    item {
                        SectionTitle(if (state.isSelf) "我的课程" else "TA 的课程")
                    }
                    if (state.courses.isEmpty()) {
                        item { EmptyRow(if (state.isSelf) "还没有发布课程" else "TA 还没有发布课程") }
                    } else {
                        items(state.courses, key = { "course-${it.courseId}" }) { course ->
                            CourseRow(item = course, onClick = { onOpenCourse(course.courseId) })
                            RowDivider()
                        }
                    }

                    item {
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { onOpenFullProfile(userId) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (state.isSelf) "进入我的主页" else "查看完整主页",
                                color = Primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(
    state: UserProfileSheetUiState,
    name: String,
    onToggleFollow: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(url = state.avatar, name = name, size = 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.sexLabel.isNotBlank()) {
                    Text(
                        text = state.sexLabel,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
                if (state.bio.isNotBlank()) {
                    if (state.sexLabel.isNotBlank()) Spacer(Modifier.width(6.dp))
                    Text(
                        text = state.bio,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (!state.isSelf) {
            Spacer(Modifier.width(10.dp))
            OutlinedButton(
                onClick = onToggleFollow,
                enabled = !state.submitting,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Text(
                    text = when {
                        state.submitting -> if (state.isFollowing) "取消中..." else "关注中..."
                        state.isFollowing -> "已关注"
                        else -> "关注"
                    },
                    color = if (state.isFollowing) TextSecondary else Primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ProfileStats(state: UserProfileSheetUiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        StatColumn(formatCount(state.followCount), "关注")
        StatColumn(formatCount(state.fansCount), "粉丝")
        StatColumn(formatCount(state.likeReceivedCount), "获赞")
    }
}

@Composable
private fun StatColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Text(label, fontSize = 11.sp, color = TextSecondary)
    }
}

@Composable
private fun SectionTitle(title: String, count: Int? = null) {
    Text(
        text = if (count != null && count > 0) "$title（$count）" else title,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = TextPrimary,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp)
    )
}

@Composable
private fun EmptyRow(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = TextHint,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 14.dp)
    )
}

@Composable
private fun ArticleRow(item: ArticleDto, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            val meta = buildList {
                add("${formatCount(item.viewCount)} 阅读")
                add("${formatCount(item.likeCount)} 赞")
                if (item.publishTime.isNotBlank()) add(item.publishTime.take(10))
            }.joinToString(" · ")
            Text(meta, fontSize = 11.sp, color = TextHint)
        }
        Spacer(Modifier.width(8.dp))
        Text("›", fontSize = 16.sp, color = TextHint)
    }
}

@Composable
private fun CourseRow(item: CourseDto, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title.ifBlank { item.courseName },
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            val meta = buildList {
                add(item.categoryName.ifBlank { "课程" })
                item.viewCount?.takeIf { it > 0 }?.let { add("${formatCount(it)} 人观看") }
                if (item.ratingCount > 0) add("${item.ratingCount} 人评价")
            }.joinToString(" · ")
            Text(meta, fontSize = 11.sp, color = TextHint)
        }
        Spacer(Modifier.width(8.dp))
        Text("›", fontSize = 16.sp, color = TextHint)
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(color = Divider, thickness = 1.dp)
}
