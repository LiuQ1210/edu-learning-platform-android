package com.github.learningplatform.ui.mine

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.ui.common.AppCard
import com.github.learningplatform.ui.common.BackTopBar
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.mall.ExchangeRecordCard
import com.github.learningplatform.ui.mall.ExchangeRecordsSummary
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary
import com.github.learningplatform.ui.theme.pageGradientBrush

/** 我的订单：课程订单 + 积分兑换两类。 */
@Composable
fun MyOrdersScreen(
    onBack: () -> Unit,
    onOpenCourse: (Long) -> Unit,
    viewModel: MyOrdersViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.background(pageGradientBrush(strong = true)),
        topBar = { BackTopBar(title = "我的订单", onBack = onBack) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OrdersTabBar(selected = tab, onSelect = { tab = it })
            when (tab) {
                0 -> CourseOrdersTab(
                    loading = uiState.courseLoading,
                    error = uiState.courseError,
                    orders = uiState.courseOrders,
                    onOpenCourse = onOpenCourse,
                    onRetry = viewModel::load
                )
                else -> ExchangeOrdersTab(
                    loading = uiState.exchangeLoading,
                    error = uiState.exchangeError,
                    orders = uiState.exchangeOrders,
                    onRetry = viewModel::load
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tab
// ---------------------------------------------------------------------------

@Composable
private fun OrdersTabBar(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("课程", "积分兑换")
    Row(modifier = Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(index) }
                    .padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) Primary else TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) Primary else androidx.compose.ui.graphics.Color.Transparent)
                )
            }
        }
    }
    HorizontalDivider(color = Divider.copy(alpha = 0.4f))
}

// ---------------------------------------------------------------------------
// 课程订单
// ---------------------------------------------------------------------------

@Composable
private fun CourseOrdersTab(
    loading: Boolean,
    error: String?,
    orders: List<CourseOrder>,
    onOpenCourse: (Long) -> Unit,
    onRetry: () -> Unit
) {
    when {
        loading -> LoadingState(modifier = Modifier.fillMaxSize())
        error != null -> ErrorState(
            message = error,
            modifier = Modifier.fillMaxSize(),
            onRetry = onRetry
        )
        orders.isEmpty() -> EmptyOrders("还没有课程订单", "购买课程后，订单会显示在这里")
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            item {
                Text(
                    text = "共 ${orders.size} 笔课程订单",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
            items(orders, key = { it.orderId }) { order ->
                CourseOrderCard(order = order, onClick = { onOpenCourse(order.courseId) })
            }
        }
    }
}

@Composable
private fun CourseOrderCard(order: CourseOrder, onClick: () -> Unit) {
    AppCard(modifier = Modifier.clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    if (order.coverUrl.isNotBlank()) {
                        NetImage(
                            url = order.coverUrl,
                            modifier = Modifier.fillMaxSize(),
                            radius = 10.dp
                        )
                    } else {
                        Icon(
                            NavIcons.School,
                            contentDescription = null,
                            tint = Primary.copy(alpha = 0.35f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = order.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        order.sellerName.ifBlank { "平台官方" },
                        fontSize = 10.sp,
                        color = TextHint
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = order.statusText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Primary
                )
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = Divider.copy(alpha = 0.4f))
            Spacer(Modifier.height(5.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "实付款",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = order.amount,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Spacer(Modifier.height(3.dp))
            OrderInfoRow("订单号", order.orderNo)
            OrderInfoRow("下单时间", order.createdAt)
            OrderInfoRow("支付方式", order.paymentMethod)
        }
    }
}

@Composable
private fun OrderInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 11.sp, lineHeight = 13.sp, color = TextHint)
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            color = TextSecondary,
            textAlign = TextAlign.End
        )
    }
}

// ---------------------------------------------------------------------------
// 积分兑换
// ---------------------------------------------------------------------------

@Composable
private fun ExchangeOrdersTab(
    loading: Boolean,
    error: String?,
    orders: List<com.github.learningplatform.data.remote.dto.ShopOrderDto>,
    onRetry: () -> Unit
) {
    when {
        loading -> LoadingState(modifier = Modifier.fillMaxSize())
        error != null -> ErrorState(
            message = error,
            modifier = Modifier.fillMaxSize(),
            onRetry = onRetry
        )
        orders.isEmpty() -> EmptyOrders("还没有兑换记录", "用积分兑换奖品后，记录会保存在这里")
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ExchangeRecordsSummary(orders) }
            items(orders, key = { it.orderId }) { order ->
                ExchangeRecordCard(order)
            }
        }
    }
}

@Composable
private fun EmptyOrders(title: String, hint: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Primary.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                NavIcons.Receipt,
                contentDescription = null,
                tint = Primary,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(hint, fontSize = 12.sp, color = TextSecondary, textAlign = TextAlign.Center)
    }
}
