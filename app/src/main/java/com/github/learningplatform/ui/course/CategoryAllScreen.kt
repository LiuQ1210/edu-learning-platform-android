package com.github.learningplatform.ui.course

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.data.remote.dto.CategoryNodeDto
import com.github.learningplatform.ui.common.BackTopBar
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary
import com.github.learningplatform.ui.theme.pageGradientBrush
import com.github.learningplatform.ui.theme.surfaceWashBrush

/**
 * 全部分类（首页左上角菜单进入）。
 *
 * 后端 2026-12 起课程分类为三级目录：
 *   一级 信息技术
 *     └ 二级 编程开发 / 数据与存储 / 后端与架构 / 网络与运维
 *         └ 三级 Java / MySQL / Redis / 消息队列 …
 *
 * 页面按「一级卡片 → 二级分组 → 三级胶囊」展示，任一级都可点击；
 * 课程列表接口对 categoryId 会匹配整棵子树，因此点一级或二级
 * 都能看到其下所有三级分类的课程。
 */
@Composable
fun CategoryAllScreen(
    onBack: () -> Unit,
    /** 选中的分类 -> 进入按该分类筛选的内容列表（带 categoryId 的搜索页） */
    onOpenCategory: (Long) -> Unit,
    viewModel: CategoryAllViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageGradientBrush(strong = true))
    ) {
        BackTopBar(title = "全部课程分类", onBack = onBack)

        when {
            uiState.isLoading -> LoadingState()
            uiState.error != null -> ErrorState(message = uiState.error.orEmpty(), onRetry = viewModel::load)
            uiState.tree.isEmpty() -> EmptyState(message = "暂无分类")
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "按一级、二级、三级逐层查看，点击任一级查看该分类下的课程",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                items(uiState.tree, key = { it.categoryId }) { node ->
                    CategoryGroupCard(node = node, onOpenCategory = onOpenCategory)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryGroupCard(node: CategoryNodeDto, onOpenCategory: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(surfaceWashBrush())
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenCategory(node.categoryId) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Primary)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = node.categoryName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (node.children.isEmpty()) "查看课程" else "${node.children.size} 个方向",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        if (node.children.isEmpty()) {
            Text(
                text = "暂无子分类，点击查看该分类课程",
                style = MaterialTheme.typography.bodySmall,
                color = Divider,
                modifier = Modifier.padding(start = 11.dp, top = 8.dp)
            )
            return@Column
        }

        node.children.forEach { second ->
            Column(modifier = Modifier.padding(top = 12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenCategory(second.categoryId) }
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Text(
                        text = second.categoryName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(Modifier.weight(1f))
                    if (second.children.isNotEmpty()) {
                        Text(
                            text = "${second.children.size} 个分类",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                if (second.children.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 11.dp, top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        second.children.forEach { third ->
                            ThirdLevelChip(node = third, onOpenCategory = onOpenCategory)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThirdLevelChip(node: CategoryNodeDto, onOpenCategory: (Long) -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, Divider, shape)
            .clickable { onOpenCategory(node.categoryId) }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = node.categoryName,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}
