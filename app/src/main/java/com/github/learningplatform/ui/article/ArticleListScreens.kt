package com.github.learningplatform.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.github.learningplatform.data.remote.dto.ArticleDto
import com.github.learningplatform.domain.model.ReportTarget
import com.github.learningplatform.ui.common.BackTopBar
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.MetaText
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.common.formatCount
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.report.ReportDialog
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.pageGradientBrush
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.Success
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

/** 我的发布状态：0已发布 1草稿 2已下架 3待审核 4已驳回（见后端 Post.java） */
private val myArticleTabs = listOf(
    null to "全部",
    0 to "已发布",
    3 to "待审核",
    1 to "草稿",
    4 to "已驳回"
)

/** 状态标签与其颜色（TextHint 是 @Composable getter，本函数也得是） */
@androidx.compose.runtime.Composable
private fun statusLabel(status: Int): Pair<String, Color> = when (status) {
    0 -> "已发布" to Success
    1 -> "草稿" to TextHint
    2 -> "已下架" to TextHint
    3 -> "审核中" to Color(0xFFF57C00)
    else -> "未通过" to Color(0xFFE53935)
}

/**
 * 我的发布（接口文档 7.6 / 7.7 / 7.4 / DELETE 7.5）。
 *
 * 状态由服务端筛选（status 参数），客户端只负责分页累加。
 */
@Composable
fun MyArticlesScreen(
    onBack: () -> Unit,
    onOpenArticle: (Long) -> Unit,
    onPublish: () -> Unit,
    onEditArticle: (Long) -> Unit,
    viewModel: MyArticlesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<ArticleDto?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // 从编辑页返回时刷新：编辑保存成功会推进 ArticleEvents 版本号，
    // 版本号记在 ViewModel 里，列表页重新组合也不会丢。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        // 返回时页面可能是重新组合出来的，先主动检查一次再挂 observer
        viewModel.refreshIfEdited()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshIfEdited()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 删除失败等都会写 message，必须展示
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageGradientBrush(strong = false))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            BackTopBar(title = "我的发布", onBack = onBack)

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(myArticleTabs, key = { it.second }) { (status, label) ->
                    val selected = uiState.status == status
                    androidx.compose.material3.Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) Primary else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.clickable { viewModel.selectStatus(status) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) Color.White else TextSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            when {
                uiState.isLoading && uiState.articles.isEmpty() -> LoadingState()
                uiState.error != null && uiState.articles.isEmpty() ->
                    ErrorState(message = uiState.error.orEmpty(), onRetry = viewModel::refresh)
                uiState.articles.isEmpty() -> EmptyState(message = "还没有内容")
                else -> LazyColumn(
modifier = Modifier
    .fillMaxSize()
    .background(pageGradientBrush(strong = true)),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(uiState.articles, key = { it.articleId }) { article ->
                        MyArticleRow(
                            article = article,
                            onClick = { onOpenArticle(article.articleId) },
                            onEdit = { onEditArticle(article.articleId) },
                            onDelete = { pendingDelete = article }
                        )
                        Box(
                            modifier = Modifier
                                .padding(start = 16.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Divider)
                        )
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (uiState.isLoadingMore) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else if (uiState.hasMore) {
                                Text(
                                    text = "点击加载更多",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Primary,
                                    modifier = Modifier.clickable { viewModel.loadMore() }
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onPublish,
            containerColor = Primary,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Icon(NavIcons.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("写文章")
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    pendingDelete?.let { article ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除文章") },
            text = { Text("确定删除《${article.title}》吗？该操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(article.articleId)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun MyArticleRow(
    article: ArticleDto,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val (label, color) = statusLabel(article.status)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick)
        ) {
            Text(
                text = article.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label + " · " + article.categoryName.ifBlank { "未分类" },
                    style = MaterialTheme.typography.labelSmall,
                    color = color
                )
                Spacer(Modifier.width(10.dp))
                MetaText("${formatCount(article.viewCount)} 阅读")
                Spacer(Modifier.width(8.dp))
                MetaText("${formatCount(article.likeCount)} 赞")
            }
        }

        Spacer(Modifier.width(10.dp))

        if (article.coverUrl.isNotBlank()) {
            NetImage(
                url = article.coverUrl,
                modifier = Modifier
                    .width(72.dp)
                    .height(52.dp),
                radius = 8.dp
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // 编辑走 POST /post/edit，保存后服务端会重新置为待审核
            Text(
                text = "编辑",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
            Text(
                text = "删除",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * 按标签浏览文章（接口 7.1 tagId 参数）。
 * 与社区流共用 ArticleDto，但只按标签筛选、不做分类切换。
 *
 * 版面对齐社区信息流：话题信息头 + 白底列表 + 「作者 · 日期 + 赞/藏/评」行。
 */
@Composable
fun TagArticlesScreen(
    tagId: Long,
    onBack: () -> Unit,
    onOpenArticle: (Long) -> Unit,
    viewModel: TagArticlesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var reportTarget by remember { mutableStateOf<ReportTarget?>(null) }
    LaunchedEffect(tagId) { viewModel.load(tagId) }

    // 从文章详情返回时补一次「已赞 / 已藏」：用户可能在详情里点了赞/收藏，
    // 本页卡片要和社区流一样跟着亮起来；repeatOnLifecycle 保证返回时
    // 即使页面已经处于 RESUMED 也会执行（详见 CommunityScreen 的说明）
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.refreshInteractionStates()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        BackTopBar(title = "话题", onBack = onBack)

        if (uiState.tagName.isNotBlank() || uiState.tagDesc.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp)
            ) {
                if (uiState.tagName.isNotBlank()) {
                    Text(
                        text = "# ${uiState.tagName}",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (uiState.tagDesc.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = uiState.tagDesc,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = TextSecondary
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${formatCount(uiState.postCount)} 篇文章",
                    fontSize = 12.sp,
                    color = TextHint
                )
            }
        }

        when {
            uiState.isLoading -> LoadingState()
            uiState.error != null -> ErrorState(message = uiState.error.orEmpty(), onRetry = { viewModel.load(tagId, force = true) })
            uiState.articles.isEmpty() -> EmptyState(message = "该话题下暂无文章")
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(uiState.articles, key = { it.articleId }) { article ->
                    com.github.learningplatform.ui.community.ArticleFeedItem(
                        article = article,
                        onClick = { onOpenArticle(article.articleId) },
                        onReport = {
                            reportTarget = ReportTarget.post(article.articleId, article.title)
                        }
                    )
                }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (uiState.isLoadingMore) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else if (uiState.hasMore) {
                            Text(
                                text = "点击加载更多",
                                style = MaterialTheme.typography.bodySmall,
                                color = Primary,
                                modifier = Modifier.clickable { viewModel.loadMore() }
                            )
                        }
                    }
                }
            }
        }
    }

    reportTarget?.let { target ->
        ReportDialog(target = target, onDismiss = { reportTarget = null })
    }
}
