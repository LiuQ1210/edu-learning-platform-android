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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.domain.model.CourseCartItem
import com.github.learningplatform.ui.common.BackTopBar
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary
import com.github.learningplatform.ui.theme.pageGradientBrush

/** 价格与结算强调色，与课程详情保持一致 */
private val CartPink = Color(0xFFF05B78)

/**
 * 购物车（后端 /api/v1/mall/course/cart 系列接口）。
 *
 * 一次结算支持多门付费课程：勾选 → checkout 生成一批订单 → mock-pay 整批支付。
 * 失效条目（已拥有/已下架/免费课）只展示原因，不可勾选，避免结算时才被后端打回。
 */
@Composable
fun CourseCartScreen(
    onBack: () -> Unit,
    onOpenCourse: (Long) -> Unit,
    onOpenOrders: () -> Unit,
    viewModel: CourseCartViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.message) {
        val text = uiState.message ?: return@LaunchedEffect
        viewModel.consumeMessage()
        snackbarHostState.showSnackbar(text)
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { BackTopBar(title = "购物车", onBack = onBack) },
        bottomBar = {
            if (uiState.cart.items.isNotEmpty()) {
                CartCheckoutBar(
                    allSelected = uiState.allSelected,
                    selectedCount = uiState.selectedItems.size,
                    total = uiState.selectedTotal,
                    submitting = uiState.submitting,
                    onToggleAll = viewModel::toggleAll,
                    onCheckout = viewModel::checkoutAndPay
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(pageGradientBrush(strong = true))
        ) {
            when {
                uiState.loading -> LoadingState(Modifier.fillMaxSize())
                uiState.error != null && uiState.cart.items.isEmpty() -> ErrorState(
                    message = uiState.error.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    onRetry = { viewModel.load() }
                )
                uiState.cart.items.isEmpty() -> EmptyState(
                    message = "购物车还是空的，去课程页挑一门吧",
                    modifier = Modifier.fillMaxSize()
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.cart.items, key = { it.courseId }) { item ->
                        CartItemRow(
                            item = item,
                            checked = item.courseId in uiState.selected,
                            removing = item.courseId in uiState.removing,
                            onCheckedChange = { viewModel.toggle(item.courseId) },
                            onOpen = { if (item.valid) onOpenCourse(item.courseId) },
                            onRemove = { viewModel.remove(item.courseId) }
                        )
                    }
                    item {
                        Text(
                            text = "课程为虚拟内容，支付后立即解锁；已购课程不支持退款。",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextHint,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }

    uiState.paid?.let { paid ->
        AlertDialog(
            onDismissRequest = { viewModel.consumePaid() },
            title = { Text("支付成功") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("已解锁 ${paid.orders.size} 门课程，共 ¥${formatCoursePrice(uiState.paidTotal)}")
                    paid.orders.take(5).forEach {
                        Text(
                            text = "· ${it.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.consumePaid()
                    onOpenOrders()
                }) { Text("查看订单") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.consumePaid() }) { Text("完成") }
            }
        )
    }
}

@Composable
private fun CartItemRow(
    item: CourseCartItem,
    checked: Boolean,
    removing: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked && item.valid,
                onCheckedChange = { onCheckedChange(it) },
                enabled = item.valid,
                colors = CheckboxDefaults.colors(checkedColor = Primary)
            )
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .alpha(if (item.valid) 1f else 0.5f)
                    .clickable(enabled = item.valid, onClick = onOpen)
            ) {
                NetImage(url = item.coverUrl, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = item.valid, onClick = onOpen),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title.ifBlank { "课程 #${item.courseId}" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.valid) TextPrimary else TextHint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.valid) {
                    Text(
                        text = "¥${formatCoursePrice(item.price)}",
                        color = CartPink,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = TextHint.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = item.invalidText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextHint,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            TextButton(onClick = onRemove, enabled = !removing) {
                Text(if (removing) "移除中" else "移除", color = TextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun CartCheckoutBar(
    allSelected: Boolean,
    selectedCount: Int,
    total: Double,
    submitting: Boolean,
    onToggleAll: () -> Unit,
    onCheckout: () -> Unit
) {
    Surface(shadowElevation = 8.dp) {
        Column {
            HorizontalDivider(color = Divider.copy(alpha = 0.3f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(onClick = onToggleAll)
                ) {
                    Checkbox(
                        checked = allSelected,
                        onCheckedChange = { onToggleAll() },
                        colors = CheckboxDefaults.colors(checkedColor = Primary)
                    )
                    Text("全选", color = TextSecondary, fontSize = 13.sp)
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("合计 ", color = TextSecondary, fontSize = 12.sp)
                        Text(
                            text = "¥${formatCoursePrice(total)}",
                            color = CartPink,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                    Text(
                        text = "已选 $selectedCount 门",
                        color = TextHint,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = onCheckout,
                    enabled = selectedCount > 0 && !submitting,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = CartPink),
                    modifier = Modifier.height(42.dp)
                ) {
                    Text(if (submitting) "支付中..." else "结算($selectedCount)")
                }
            }
        }
    }
}
