package com.github.learningplatform.ui.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.ui.common.BackTopBar
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.pageGradientBrush

/** 「我的点赞」分类页签（targetType：1 文章 / 2 课程 / 3 视频） */
private val likeTabs = listOf(
    2 to "课程",
    3 to "视频",
    1 to "文章"
)

/**
 * 我的点赞（接口文档 3.8）。
 *
 * 与「我的收藏」的区别：点赞和收藏是两个独立操作，数据也不同。
 * 页面结构复用收藏页的零件（[TargetTabs] / [TargetRow] / [LoadMoreFooter]），
 * 只换数据源与空态文案。
 */
@Composable
fun LikesScreen(
    onBack: () -> Unit,
    onOpenTarget: (Int, Long) -> Unit,
    viewModel: LikesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageGradientBrush(strong = false))
    ) {
        BackTopBar(title = "我的点赞", onBack = onBack)

        TargetTabs(
            selected = uiState.targetType,
            onSelect = viewModel::selectType,
            tabs = likeTabs
        )

        when {
            uiState.isLoading -> LoadingState()
            uiState.error != null -> ErrorState(
                message = uiState.error.orEmpty(),
                onRetry = viewModel::refresh
            )
            uiState.items.isEmpty() -> EmptyState(message = "还没有点赞内容")
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(pageGradientBrush(strong = true)),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(uiState.items, key = { "${it.targetType}-${it.targetId}" }) { item ->
                    TargetRow(
                        title = item.title,
                        cover = item.cover,
                        subtitle = item.collectTime,
                        author = item.author,
                        onClick = { onOpenTarget(item.targetType, item.targetId) }
                    )
                    Box(
                        modifier = Modifier
                            .padding(start = 16.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Divider)
                    )
                }
                item { LoadMoreFooter(uiState.isLoadingMore, uiState.hasMore, viewModel::loadMore) }
            }
        }
    }
}
