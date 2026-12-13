package com.github.learningplatform.ui.course

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.data.remote.dto.ContentItemDto
import com.github.learningplatform.ui.theme.softBlueGradient
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.common.SectionHeader
import com.github.learningplatform.ui.common.TagChip
import com.github.learningplatform.ui.common.formatCount
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.pageGradientBrush
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.Success
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

/**
 * 搜索页（接口文档 5.1 / 5.2）。
 *
 * 页面不再提供「文章 / 视频课程」Tab，但搜索域仍由入口决定：
 *  - 课程首页进入：只搜课程视频
 *  - 社区进入：只搜文章帖子
 * 结果项用 ContentItemDto（4.1 分类内容项与 5.1 搜索结果共用同一结构）。
 * 关键词为空时展示「搜索历史」+「热门搜索」（当前搜索域的点赞前 10）。
 */
@Composable
fun SearchScreen(
    initialKeyword: String,
    onBack: () -> Unit,
    onOpenCourse: (Long) -> Unit,
    onOpenArticle: (Long) -> Unit,
    /** 1-文章 2-视频课程：由入口决定，页面不展示切换 Tab */
    initialType: Int = 2,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(initialKeyword, initialType) {
        viewModel.init(initialKeyword, initialType)
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageGradientBrush(strong = true))
    ) {
        // ---- 搜索栏 ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(NavIcons.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }

            /*
             * 用 BasicTextField + Row 自己排版，而不是 M3 的 TextField。
             *
             * 原因：M3 TextField 有内建的 contentPadding，一旦用 .height(48.dp) 压高度，
             * 它不会为压缩后的高度重算 padding，提示文字会被顶到输入框顶部
             * （实测输入框 y 40..136，文字在 y 96..128，明显偏上、没有垂直居中）。
             *
             * BasicTextField 没有这些内建留白，外层 Row 的 verticalAlignment = CenterVertically
             * 就能把文字和图标都摆正 —— 和首页搜索框同一套结构，两处观感一致。
             */
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(softBlueGradient())
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (uiState.keyword.isEmpty()) {
                        Text(
                            text = "您想学习什么？",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextHint,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = uiState.keyword,
                        onValueChange = viewModel::onKeywordChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                        cursorBrush = SolidColor(Primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboard?.hide()
                            viewModel.search()
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }

                if (uiState.keyword.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        NavIcons.Close,
                        contentDescription = "清空",
                        tint = TextHint,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { viewModel.onKeywordChange("") }
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Text(
                text = "搜索",
                style = MaterialTheme.typography.bodyMedium,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    keyboard?.hide()
                    viewModel.search()
                }
            )
        }

        when {
            uiState.isLoading -> LoadingState()
            uiState.error != null -> ErrorState(
                message = uiState.error.orEmpty(),
                onRetry = viewModel::search
            )
            uiState.searched && uiState.results.isEmpty() ->
                EmptyState(message = "没有找到相关内容")
            uiState.searched -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(pageGradientBrush(strong = true)),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    SectionHeader(title = "共 ${uiState.total} 条结果")
                }
                // key 用下标而不是 "${'$'}{type}-${'$'}{id}"：4.2/5.1 只约定返回「分页列表」，
                // 没有定义 ContentItemDto 的字段名。若后端实际返回 courseId/articleId，
                // 所有元素 id 都会解析成 0，用 id 做 key 会直接抛重复 key 异常。
                itemsIndexed(uiState.results) { index, item ->
                    SearchResultRow(
                        item = item,
                        onClick = {
                            // id 解析不出来时不要跳转到 id=0 的详情页
                            if (item.id <= 0L) return@SearchResultRow
                            if (item.isArticle) onOpenArticle(item.id) else onOpenCourse(item.id)
                        }
                    )
                    Box(
                        modifier = Modifier
                            .padding(start = 16.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Divider)
                    )
                }
                if (uiState.hasMore) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (uiState.isLoadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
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
            else -> SearchLanding(
                history = uiState.history,
                type = uiState.type,
                hotItems = uiState.hotItems,
                isHotLoading = uiState.isHotLoading,
                onPickHistory = { word ->
                    viewModel.onKeywordChange(word)
                    keyboard?.hide()
                    viewModel.search()
                },
                onDeleteHistory = viewModel::removeHistory,
                onClearHistory = viewModel::clearHistory,
                onOpenHotItem = { item ->
                    if (item.id > 0L) {
                        // 点热门项也算一次搜索：先写历史，再跳详情
                        viewModel.onHotItemOpened(item.title)
                        if (item.isArticle) onOpenArticle(item.id) else onOpenCourse(item.id)
                    }
                }
            )
        }
    }
}

/**
 * 未搜索时的落地页：搜索历史在上，热门搜索（当前搜索域的点赞前 10）在下。
 *
 * 用 LazyColumn 而不是 Column：热门内容有 10 条，小屏 / 大字号下需要能滚动。
 */
@Composable
private fun SearchLanding(
    history: List<String>,
    type: Int,
    hotItems: List<ContentItemDto>,
    isHotLoading: Boolean,
    onPickHistory: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenHotItem: (ContentItemDto) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(pageGradientBrush(strong = true)),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        if (history.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "搜索历史",
                    actionText = "清空",
                    onAction = onClearHistory
                )
            }
            item {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    // 最多四行，超出部分裁掉，避免历史把热门搜索挤到屏外
                    maxLines = 4
                ) {
                    history.forEach { word ->
                        HistoryChip(
                            word = word,
                            onClick = { onPickHistory(word) },
                            onDelete = { onDeleteHistory(word) }
                        )
                    }
                }
            }
        }

        item { SectionHeader(title = "热门搜索") }
        when {
            isHotLoading -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
            hotItems.isEmpty() -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (type == ContentItemDto.TARGET_TYPE_ARTICLE) {
                            "暂无热门文章"
                        } else {
                            "暂无热门课程"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextHint
                    )
                }
            }
            else -> itemsIndexed(hotItems) { index, item ->
                HotItemRow(
                    rank = index + 1,
                    item = item,
                    onClick = { onOpenHotItem(item) }
                )
                Box(
                    modifier = Modifier
                        .padding(start = 16.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Divider)
                )
            }
        }
    }
}

/**
 * 搜索历史关键词胶囊。
 *
 * 右上角叠一个独立的小叉叉：点胶囊本身发起搜索，点叉叉只删除这一条。
 * 叉叉用独立 Box 覆盖在胶囊上方，避免两个点击区域互相干扰。
 */
@Composable
private fun HistoryChip(
    word: String,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Box {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                // 给右上角的叉叉留出位置
                .padding(top = 6.dp, end = 6.dp)
                .clickable(onClick = onClick)
        ) {
            Text(
                text = word,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // 右侧留白，避免文字被叉叉压住
                modifier = Modifier.padding(start = 12.dp, end = 24.dp, top = 7.dp, bottom = 7.dp)
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(18.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = NavIcons.Close,
                contentDescription = "删除搜索历史",
                tint = TextHint,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

/** 热门搜索行：一行展示序号 + 标题 + 点赞量，不显示封面（课程 / 文章共用） */
@Composable
private fun HotItemRow(
    rank: Int,
    item: ContentItemDto,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (rank <= 3) Primary else TextHint,
            modifier = Modifier.width(24.dp)
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "${formatCount(item.likeCount)} 赞",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun SearchResultRow(item: ContentItemDto, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            NetImage(
                url = item.coverUrl,
                modifier = Modifier
                    .width(110.dp)
                    .height(66.dp),
                radius = 10.dp
            )
            // 类型角标：v3.1 增补要求 ContentItemDto 必须回传 type，
            // 列表里标出来可以避免用户点进去才发现是另一种内容
            Box(modifier = Modifier.padding(4.dp)) {
                TagChip(
                    text = if (item.isArticle) "文章" else "视频",
                    color = if (item.isArticle) Primary else Success
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = buildString {
                    if (item.authorName.isNotBlank()) {
                        append(item.authorName)
                        append(" · ")
                    }
                    append(formatCount(item.viewCount))
                    append(" 阅读 · ")
                    append(formatCount(item.likeCount))
                    append(" 赞")
                    if (item.duration > 0) {
                        append(" · ")
                        append(item.duration / 60)
                        append(" 分钟")
                    } else if (item.score > 0) {
                        append(" · ")
                        append(item.score)
                        append(" 分")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}
