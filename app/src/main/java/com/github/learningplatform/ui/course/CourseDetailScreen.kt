package com.github.learningplatform.ui.course

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.data.remote.dto.CourseChapterDto
import com.github.learningplatform.data.remote.dto.CourseLessonDto
import com.github.learningplatform.ui.axing.AxingCourseEntryCard
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.MetaText
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.common.SectionHeader
import com.github.learningplatform.ui.common.VideoTypeBadge
import com.github.learningplatform.ui.common.formatCount
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.HighlightWash
import com.github.learningplatform.ui.theme.surfaceWashBrush
import com.github.learningplatform.ui.theme.pageGradientBrush
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary
import java.util.Locale

/**
 * 课程详情（接口文档 6.2 / 6.3 / 6.4 / 6.5 / 6.6）。
 *
 * 交互要点：
 *  - 长视频（videoType=2）展示章节目录，选节播放；短视频（1）直接播放。
 *  - 加入课程（3.4）与收藏（8.9）都需登录，未登录时后端返回 401，由拦截器统一处理。
 *  - 评分提交后覆盖更新，故分段选择器没有「取消评分」入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailScreen(
    courseId: Long,
    onBack: () -> Unit,
    onOpenPlayer: (Long, Long?) -> Unit,
    onOpenAxing: (Long, String) -> Unit,
    viewModel: CourseDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val highlightLessonId = remember { LessonHighlightBus.highlightLessonId.also { LessonHighlightBus.highlightLessonId = null } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(courseId) { viewModel.load(courseId) }

    // 从通知点进来时自动滚动到包含高亮课的章节
    LaunchedEffect(highlightLessonId, uiState.detail) {
        val target = highlightLessonId ?: return@LaunchedEffect
        val detail = uiState.detail ?: return@LaunchedEffect
        // 计算高亮课在第几个章节：前面有多少个非章节 item
        var itemIndex = 0
        var found = false
        for (chapter in detail.chapters) {
            // 每个章节是一个 item
            if (chapter.lessons.any { it.lessonId == target }) {
                found = true
                break
            }
            itemIndex++
        }
        if (found) {
            // 章节前面还有 Header、简介等 item（粗略估计 3 个）
            listState.animateScrollToItem(itemIndex + 3)
        }
    }

    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val m = Modifier
            .padding(padding)
            .fillMaxSize()
            .background(pageGradientBrush(strong = true))

        when {
            uiState.isLoading -> LoadingState(m)
            uiState.error != null -> ErrorState(
                message = uiState.error.orEmpty(),
                modifier = m,
                onRetry = { viewModel.load(courseId) }
            )
            uiState.detail == null -> EmptyState(message = "课程不存在", modifier = m)
            else -> {
                val detail = uiState.detail!!
                // 【任务④：下拉强制回源】内容外层包 Material3 下拉刷新手势：
                // 下拉触发 viewModel.refresh()（forceRefresh=true，跳过缓存直接回源并覆盖缓存）。
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = viewModel::refresh,
                    modifier = m.background(pageGradientBrush(strong = true))
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                    item {
                        Box {
                            NetImage(
                                url = detail.coverUrl,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f),
                                radius = 0.dp
                            )
                            /*
                             * 封面顶部由深到透明的渐变。
                             *
                             * 返回键是纯白图标直接压在封面上：封面一旦是白底或浅色
                             * （比如 MySQL 那门课的白底书封），白色箭头就和背景糊在一起，
                             * 用户看不到返回入口。封面图是后端下发的，颜色不可控，
                             * 所以靠一层固定遮罩给白色图标兜住对比度，而不是给图标换颜色
                             * （深色封面上又会反过来看不见）。
                             */
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(88.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = 0.5f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.padding(4.dp)
                            ) {
                                Icon(
                                    NavIcons.ArrowBack,
                                    contentDescription = "返回",
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    item {
                        CourseHeader(
                            detail = uiState.detail!!,
                            isLiked = uiState.isLiked,
                            isFavorited = uiState.isFavorited,
                            onToggleLike = viewModel::toggleLike,
                            onToggleFavorite = viewModel::toggleFavorite
                        )
                    }

                    // 阿星入口：带着课程上下文进入助手
                    item {
                        AxingCourseEntryCard(
                            onClick = { onOpenAxing(courseId, detail.title) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    item {
                        SectionHeader(title = "课程简介")
                    }
                    item {
                        Text(
                            text = detail.description.ifBlank { "暂无简介" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }

                    // 最近点赞：用真实 likeCount（原来误用了后端并不返回的 studentCount）
                    item { LikeSummary(likeCount = detail.likeCount) }

                    item { CourseTabs(selected = uiState.tab, onSelect = viewModel::selectTab) }

                    when (uiState.tab) {
                        0 -> catalogSection(detail.chapters, highlightLessonId, onOpenPlayer = { lesson ->
                            onOpenPlayer(courseId, lesson.lessonId)
                        })
                        else -> ratingSection(
                            myScore = uiState.myScore,
                            ratings = uiState.ratings,
                            onRate = viewModel::rate,
                            onDelete = viewModel::deleteMyRating
                        )
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseHeader(
    detail: com.github.learningplatform.data.remote.dto.CourseDetailDto,
    isLiked: Boolean,
    isFavorited: Boolean,
    onToggleLike: () -> Unit = {},
    onToggleFavorite: () -> Unit = {}
) {
    var favLocal by remember { mutableStateOf(isFavorited) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(surfaceWashBrush())
            .padding(16.dp)
    ) {
        Text(
            text = detail.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        // 点赞 / 收藏 行：点赞数来自后端 likeCount，点击调 interaction/toggle
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    NavIcons.Favorite, contentDescription = "点赞",
                    tint = if (isLiked) Color(0xFFFF4D6A) else TextSecondary,
                    modifier = Modifier.size(18.dp).clickable { onToggleLike() }
                )
                Spacer(Modifier.width(4.dp))
                Text(formatCount(detail.likeCount), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    NavIcons.Bookmark, contentDescription = "收藏",
                    tint = if (favLocal) Primary else TextSecondary,
                    modifier = Modifier.size(18.dp).clickable {
                        favLocal = !favLocal
                        onToggleFavorite()
                    }
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (favLocal) "已收藏" else "收藏",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoTypeBadge(detail.videoType)
            if (detail.isFree == 1) {
                Text(
                    text = "免费",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        MetaText(
            text = String.format(
                Locale.CHINA,
                "%.1f 分 · %d 人评价 · %s 人观看过",
                detail.averageScore,
                detail.ratingCount,
                // viewCount 来自后端 learning_course.view_count（真实阅读数）
                formatCount(detail.viewCount)
            )
        )
    }
}

@Composable
private fun CourseTabs(selected: Int, onSelect: (Int) -> Unit) {
    TabRow(
        selectedTabIndex = selected,
        containerColor = Color.Transparent,
        contentColor = Primary
    ) {
        listOf("目录", "评价").forEachIndexed { index, title ->
            Tab(
                selected = selected == index,
                onClick = { onSelect(index) },
                text = { Text(title) }
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.catalogSection(
    chapters: List<CourseChapterDto>,
    highlightLessonId: Long? = null,
    onOpenPlayer: (CourseLessonDto) -> Unit
) {
    if (chapters.isEmpty()) {
        item { EmptyState(message = "暂无章节", modifier = Modifier.height(200.dp)) }
        return
    }
    chapters.forEach { chapter ->
        item(key = "chapter-${chapter.chapterId}") {
            ChapterBlock(chapter = chapter, highlightLessonId = highlightLessonId, onOpenPlayer = onOpenPlayer)
        }
    }
}

@Composable
private fun ChapterBlock(
    chapter: CourseChapterDto,
    highlightLessonId: Long? = null,
    onOpenPlayer: (CourseLessonDto) -> Unit
) {
    var expanded by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(surfaceWashBrush())
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${chapter.lessons.size} 节",
                style = MaterialTheme.typography.bodySmall,
                color = TextHint
            )
        }

        if (expanded) {
            chapter.lessons.forEach { lesson ->
                LessonRow(lesson = lesson, highlighted = lesson.lessonId == highlightLessonId, onOpenPlayer = onOpenPlayer)
                HorizontalDivider(color = Divider, modifier = Modifier.padding(start = 16.dp))
            }
        }
    }
}

@Composable
private fun LessonRow(
    lesson: CourseLessonDto,
    highlighted: Boolean = false,
    onOpenPlayer: (CourseLessonDto) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenPlayer(lesson) }
            .background(if (highlighted) HighlightWash else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            NavIcons.Play,
            contentDescription = null,
            tint = if (lesson.isFree == 1) Primary else TextHint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = lesson.title,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (lesson.isFinished == 1) {
            Icon(NavIcons.Check, contentDescription = "已看完", tint = Primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = formatDuration(lesson.duration),
            style = MaterialTheme.typography.bodySmall,
            color = TextHint
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.ratingSection(
    myScore: Double,
    ratings: List<com.github.learningplatform.data.remote.dto.RatingDto>,
    onRate: (Double, String) -> Unit,
    onDelete: () -> Unit
) {
    item {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "我的评价",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            // 评论文字输入（可选）
            var comment by remember { mutableStateOf("") }
            // 点星星只选中，点发布才提交
            var draftScore by remember { mutableStateOf(0) }
            var showDeleteConfirm by remember { mutableStateOf(false) }
            val effectiveScore = if (draftScore > 0) draftScore else myScore.toInt()

            // 删除成功后后端 myScore 归零，清掉本地草稿，避免把旧文字带到下一次评分
            LaunchedEffect(myScore) {
                if (myScore <= 0) {
                    comment = ""
                    draftScore = 0
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // 后端 rating/add|update 的 score 是整数（1-5 星），不再提供 0.5 星档位
                items((1..5).toList(), key = { it }) { score ->
                    val selected = effectiveScore == score
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) Primary else MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (selected) Primary else Divider
                        ),
                        modifier = Modifier.clickable { draftScore = score }
                    ) {
                        Text(
                            text = "$score 星",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) Color.White else TextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.OutlinedTextField(
                    value = comment,
                    onValueChange = { if (it.length <= 500) comment = it },
                    placeholder = { Text("写点评价（可选）") },
                    modifier = Modifier.weight(1f),
                    maxLines = 3
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onRate(effectiveScore.toDouble(), comment) },
                    enabled = effectiveScore > 0,
                    shape = RoundedCornerShape(8.dp)
                ) { Text("发布") }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (myScore > 0) {
                        "已评分 ${myScore.toInt()} 星，点击其他星级可修改"
                    } else {
                        "点击星级提交评分（1-5 星，评价可选）"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextHint,
                    modifier = Modifier.weight(1f)
                )
                if (myScore > 0) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("删除评价", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (showDeleteConfirm) {
                AlertDialog(
                    onDismissRequest = { showDeleteConfirm = false },
                    title = { Text("删除评价") },
                    text = { Text("删除后星级和文字评价会一起消失，课程平均分和评价人数也会更新。确定删除吗？") },
                    confirmButton = {
                        TextButton(onClick = {
                            showDeleteConfirm = false
                            onDelete()
                        }) { Text("删除") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
                    }
                )
            }
        }
    }
    // 评分列表
    if (ratings.isNotEmpty()) {
        item {
            Text(
                text = "全部评价（${ratings.size}）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
            )
        }
        items(ratings, key = { it.userId }) { r ->
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.userName.ifBlank { "匿名" }, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("${r.score.toInt()} 星", style = MaterialTheme.typography.bodySmall, color = Primary)
                }
                if (r.comment.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(r.comment, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                }
                if (r.createTime.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(r.createTime, style = MaterialTheme.typography.bodySmall, color = TextHint)
                }
            }
            androidx.compose.material3.HorizontalDivider(color = Divider.copy(alpha = 0.3f))
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.commentSection(
    comments: List<com.github.learningplatform.data.remote.dto.CommentDto>,
    myUserId: Long,
    onAdd: (String) -> Unit,
    onDelete: (Long) -> Unit
) {
    item {
        var text by remember { mutableStateOf("") }
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "评论（${comments.size}）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 500) text = it },
                    placeholder = { Text("说点什么...") },
                    modifier = Modifier.weight(1f),
                    maxLines = 2
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onAdd(text); text = "" }, enabled = text.isNotBlank()) {
                    Text("发送")
                }
            }
        }
    }
    items(comments, key = { it.commentId }) { c ->
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.userName.ifBlank { "匿名" }, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                Spacer(Modifier.weight(1f))
                if (c.userId == myUserId) {
                    androidx.compose.material3.TextButton(onClick = { onDelete(c.commentId) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("删除", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Text(c.content, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(c.createTime, style = MaterialTheme.typography.bodySmall, color = TextHint)
        }
        androidx.compose.material3.HorizontalDivider(color = Divider.copy(alpha = 0.3f))
    }
}

@Composable
private fun CourseBottomBar(
    joined: Boolean,
    isFree: Boolean,
    busy: Boolean,
    isFavorited: Boolean,
    onJoin: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit
) {
    Surface(shadowElevation = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = onToggleFavorite) {
                Icon(
                    if (isFavorited) NavIcons.Bookmark else NavIcons.Star,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (joined) {
                Button(
                    onClick = onPlay,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("继续学习")
                }
            } else {
                Button(
                    onClick = onJoin,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary)
                ) {
                    Text(if (busy) "处理中..." else if (isFree) "免费加入学习" else "加入学习")
                }
            }
        }
    }
}

/** 秒 -> mm:ss（超过 1 小时显示 h:mm:ss） */
fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "00:00"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.CHINA, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.CHINA, "%02d:%02d", m, s)
}


/**
 * 点赞汇总。
 *
 * 后端只返回 likeCount，没有「最近点赞用户」列表；之前的五个头像
 * （张/李/王/赵/陈）是本地写死的假数据，现已移除，只展示真实计数。
 */
@Composable
private fun LikeSummary(likeCount: Int) {
    if (likeCount <= 0) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            NavIcons.Favorite,
            contentDescription = null,
            tint = Primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "已有 ${formatCount(likeCount)} 人点赞",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}
