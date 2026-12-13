package com.github.learningplatform.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.github.learningplatform.data.ad.TakuAds
import com.github.learningplatform.domain.model.ReportTarget
import com.github.learningplatform.ui.ad.TakuNativeAdCard
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.report.ReportDialog
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

/**
 * 社区 Tab（接口文档 7.1 - 7.8）。
 *
 * 排序：1最新 2最热 3精华；分类来自 4.1 category/tree?type=1。
 * 发布入口调用 7.3 创建文章（草稿或直接提交审核）。
 *
 * 版面对齐参考稿：顶部「社区 + 搜索 + 发布」扁平栏、分类文字胶囊、
 * 「最新 / 最热 / 精华 + 话题广场」工具行，下面是白底信息流：
 * 标题 + 右封面、摘要、作者/日期、赞/藏/评计数，条目间用细线分隔。
 */
@Composable
fun CommunityScreen(
    onOpenArticle: (Long) -> Unit,
    onOpenPublish: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenTopics: () -> Unit,
    viewModel: CommunityViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 社区信息流里直接举报帖子：弹窗目标为空时不显示
    var reportTarget by remember { mutableStateOf<ReportTarget?>(null) }

    // 从文章详情返回（或切回社区 Tab）时补一次「已赞 / 已藏」：
    // 用户可能在详情里点了赞/收藏，列表卡片要跟着亮起来。
    // 不整页重拉，避免丢滚动位置。
    // 用 repeatOnLifecycle 而不是挂 ON_RESUME 观察者：NavHost 返回时页面可能
    // 重新组合时已经处于 RESUMED，那样就永远收不到 ON_RESUME（HomeScreen 踩过）。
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
        CommunityTopBar(onOpenPublish = onOpenPublish, onOpenSearch = onOpenSearch)

        CommunityCategoryTabs(
            items = listOf(null to "全部") + uiState.categories,
            selectedId = uiState.selectedCategoryId,
            onSelect = viewModel::selectCategory,
            // 分类数据回来之前先铺两个骨架胶囊，避免首帧只显示孤零零一个「全部」
            placeholderCount = if (uiState.categoriesLoaded) 0 else 2
        )

        CommunitySortBar(
            selected = uiState.sort,
            onSelect = viewModel::selectSort,
            onOpenTopics = onOpenTopics
        )

        when {
            uiState.isLoading && uiState.articles.isEmpty() -> LoadingState()
            uiState.error != null && uiState.articles.isEmpty() ->
                ErrorState(message = uiState.error.orEmpty(), onRetry = viewModel::refresh)
            uiState.articles.isEmpty() -> EmptyState(message = "还没有文章，来写第一篇吧")
            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = uiState.isLoading && uiState.articles.isNotEmpty(),
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize()
            ) {
                val nativeSlot = TakuAds.config.communityNative
                val nativePosition = nativeSlot?.policy?.position?.coerceAtLeast(1) ?: 3
                // 进页面就预取，否则广告 item 在第 4 条之后，用户滑到才开始请求，必然慢。
                val context = LocalContext.current
                LaunchedEffect(nativeSlot?.takuPlacementId) {
                    val slot = nativeSlot ?: return@LaunchedEffect
                    TakuAds.prefetchNative(context, slot.takuPlacementId, slot.policy.heightDp)
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp)
                ) {
                    items(uiState.articles.take(nativePosition), key = { it.articleId }) { article ->
                        ArticleFeedItem(
                            article = article,
                            onClick = { onOpenArticle(article.articleId) },
                            onReport = {
                                reportTarget = ReportTarget.post(article.articleId, article.title)
                            }
                        )
                    }

                    // 社区信息流原生广告位：是否展示、placement、卡片高度都来自后端配置
                    if (nativeSlot != null) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                TakuNativeAdCard(
                                    placementId = nativeSlot.takuPlacementId,
                                    heightDp = nativeSlot.policy.heightDp
                                )
                            }
                        }
                    }

                    items(uiState.articles.drop(nativePosition), key = { it.articleId }) { article ->
                        ArticleFeedItem(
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
                            } else if (uiState.articles.isNotEmpty()) {
                                Text(
                                    text = "没有更多了",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextHint
                                )
                            }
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

/**
 * 顶部栏：标题 + 搜索 + 发布。
 *
 * 参考稿的搜索是「图标 + 占位文字」的扁平入口，没有实心搜索框；
 * 点击后仍然进入文章搜索页（type=1）。
 */
@Composable
private fun CommunityTopBar(onOpenPublish: () -> Unit, onOpenSearch: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "社区",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.width(10.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onOpenSearch)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                NavIcons.Search,
                contentDescription = "搜索",
                tint = Primary,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "搜索文章",
                fontSize = 14.sp,
                color = TextHint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onOpenPublish, modifier = Modifier.size(40.dp)) {
            Icon(NavIcons.Add, contentDescription = "发布", tint = Primary, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * 分类行：选中项是淡蓝底 + 细蓝边的胶囊，未选中项只留灰色文字。
 *
 * 与通用 [com.github.learningplatform.ui.common.CategoryTabs] 的区别就在这里 ——
 * 通用组件每个分类都有描边胶囊，参考稿则是「一个选中胶囊 + 一排纯文字」。
 */
@Composable
private fun CommunityCategoryTabs(
    items: List<Pair<Long?, String>>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    placeholderCount: Int = 0
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(items, key = { it.first ?: -1L }) { (id, name) ->
            val selected = id == selectedId
            val shape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .then(
                        if (selected) {
                            Modifier
                                .background(Primary.copy(alpha = 0.07f))
                                .border(1.dp, Primary.copy(alpha = 0.38f), shape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(id) }
                    .padding(
                        horizontal = if (selected) 16.dp else 10.dp,
                        vertical = 6.dp
                    )
            ) {
                Text(
                    text = name,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) Primary else TextSecondary,
                    maxLines = 1
                )
            }
        }
        if (placeholderCount > 0) {
            items(count = placeholderCount, key = { "community_category_placeholder_$it" }) { index ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 6.dp, vertical = 7.dp)
                        .width(if (index % 2 == 0) 42.dp else 58.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Divider)
                )
            }
        }
    }
}

/** 排序行：最新 / 最热 / 精华（选中项短蓝线），右侧是话题广场入口 */
@Composable
private fun CommunitySortBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    onOpenTopics: () -> Unit
) {
    val options = listOf(1 to "最新", 2 to "最热", 3 to "精华")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (value, label) ->
            val isSelected = selected == value
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelect(value) }
                    .padding(horizontal = 2.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) TextPrimary else TextSecondary
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(if (isSelected) 16.dp else 0.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(if (isSelected) Primary else Color.Transparent)
                )
            }
            Spacer(Modifier.width(24.dp))
        }

        Spacer(Modifier.weight(1f))

        Text(
            text = "# 话题广场",
            fontSize = 13.sp,
            color = Primary,
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onOpenTopics)
                .padding(horizontal = 4.dp, vertical = 4.dp)
        )
    }
}
