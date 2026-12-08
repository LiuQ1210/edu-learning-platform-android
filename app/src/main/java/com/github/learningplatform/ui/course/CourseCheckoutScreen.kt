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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.domain.model.CartConfirm
import com.github.learningplatform.domain.model.CartConfirmItem
import com.github.learningplatform.domain.model.CartPaymentMethod
import com.github.learningplatform.ui.common.AppCard
import com.github.learningplatform.ui.common.BackTopBar
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary
import com.github.learningplatform.ui.theme.pageGradientBrush
import java.util.Locale

private val CheckoutPink = Color(0xFFF05B78)

/**
 * 订单确认页。
 *
 * 只展示 `cart/confirm` 返回的课程、金额与支付方式；点「立即支付」后
 * 才生成待支付订单并走批次模拟支付。
 */
@Composable
fun CourseCheckoutScreen(
    courseIds: List<Long>,
    onBack: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenCourse: (Long) -> Unit,
    viewModel: CourseCheckoutViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(courseIds) { viewModel.load(courseIds) }

    LaunchedEffect(uiState.message) {
        val text = uiState.message ?: return@LaunchedEffect
        viewModel.consumeMessage()
        snackbarHostState.showSnackbar(text)
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { BackTopBar(title = "确认订单", onBack = onBack) },
        bottomBar = {
            uiState.confirm?.let { confirm ->
                CheckoutPayBar(
                    confirm = confirm,
                    paying = uiState.paying,
                    canPay = uiState.canPay,
                    retrying = uiState.pendingBatchNo.isNotBlank(),
                    onPay = viewModel::pay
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
                uiState.error != null -> ErrorState(
                    message = uiState.error.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    onRetry = { viewModel.load(courseIds) }
                )
                uiState.confirm == null -> ErrorState(
                    message = "确认订单数据为空",
                    modifier = Modifier.fillMaxSize(),
                    onRetry = { viewModel.load(courseIds) }
                )
                else -> CheckoutContent(
                    confirm = uiState.confirm!!,
                    onOpenOrders = onOpenOrders,
                    onOpenCourse = onOpenCourse
                )
            }
        }
    }

    uiState.paid?.let { paid ->
        val count = uiState.confirm?.count ?: paid.orders.size
        AlertDialog(
            onDismissRequest = { viewModel.consumePaid() },
            title = { Text("支付成功") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("已解锁 $count 门课程")
                    Text(
                        text = "实付 ¥${formatMoney(uiState.paidTotal)}",
                        fontWeight = FontWeight.Bold,
                        color = CheckoutPink
                    )
                    if (paid.alreadyPaid) {
                        Text(
                            "该批次此前已支付，本次未重复扣款。",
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
                TextButton(onClick = {
                    viewModel.consumePaid()
                    onBack()
                }) { Text("完成") }
            }
        )
    }
}

@Composable
private fun CheckoutContent(
    confirm: CartConfirm,
    onOpenOrders: () -> Unit,
    onOpenCourse: (Long) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (confirm.hasPendingOrder) {
            item {
                PendingOrderNotice(
                    count = confirm.pendingOrderCount.coerceAtLeast(1),
                    onOpenOrders = onOpenOrders
                )
            }
        }

        item {
            SectionTitle("课程清单", "${confirm.count} 门")
        }
        items(confirm.items, key = { it.courseId }) { item ->
            CheckoutCourseCard(item = item, onClick = { onOpenCourse(item.courseId) })
        }

        item { AmountCard(confirm) }

        item { SectionTitle("支付方式", null) }
        item { PaymentMethodCard(confirm.paymentMethods, confirm.mockPayEnabled, confirm.payMode) }

        item {
            Text(
                text = "课程为虚拟内容，支付成功后立即解锁；已购课程不支持退款。",
                style = MaterialTheme.typography.bodySmall,
                color = TextHint,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun PendingOrderNotice(count: Int, onOpenOrders: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFFFF3E6),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "存在 $count 笔待支付订单",
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF9A5A00),
                fontSize = 14.sp
            )
            Text(
                text = "请先在订单列表支付或取消，再回来重新结算。",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF9A5A00).copy(alpha = 0.85f)
            )
            TextButton(
                onClick = onOpenOrders,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Text("去订单列表处理", color = Color(0xFF9A5A00), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, trailing: String?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Spacer(Modifier.weight(1f))
        if (!trailing.isNullOrBlank()) {
            Text(trailing, style = MaterialTheme.typography.bodySmall, color = TextHint)
        }
    }
}

@Composable
private fun CheckoutCourseCard(item: CartConfirmItem, onClick: () -> Unit) {
    AppCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(9.dp))
            ) {
                NetImage(url = item.coverUrl, modifier = Modifier.fillMaxSize(), radius = 9.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.authorName.ifBlank { "平台讲师" },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextHint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "¥${formatMoney(item.price)}",
                color = CheckoutPink,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun AmountCard(confirm: CartConfirm) {
    AppCard {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            AmountRow("课程金额", "¥${formatMoney(confirm.totalAmount)}", TextSecondary)
            if (confirm.discountAmount > 0) {
                AmountRow("优惠", "-¥${formatMoney(confirm.discountAmount)}", CheckoutPink)
            }
            HorizontalDivider(color = Divider.copy(alpha = 0.5f))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("应付", fontSize = 14.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    text = "¥${formatMoney(confirm.payAmount)}",
                    color = CheckoutPink,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun AmountRow(label: String, value: String, valueColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Spacer(Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor)
    }
}

@Composable
private fun PaymentMethodCard(
    methods: List<CartPaymentMethod>,
    mockPayEnabled: Boolean,
    payMode: String
) {
    AppCard {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val enabled = methods.filter { it.enabled }
            if (enabled.isEmpty()) {
                Text(
                    text = if (mockPayEnabled) "模拟支付" else "当前环境未开启支付方式",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
            } else {
                enabled.forEachIndexed { index, method ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (index == 0) CheckoutPink else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            if (index == 0) {
                                Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = method.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            if (method.description.isNotBlank()) {
                                Text(
                                    text = method.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextHint
                                )
                            }
                        }
                    }
                }
            }
            if (payMode.isNotBlank()) {
                Text(
                    text = if (payMode.equals("mock", ignoreCase = true)) {
                        "当前为模拟支付环境，不会产生真实扣款。"
                    } else {
                        "支付通道：$payMode"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextHint
                )
            }
        }
    }
}

@Composable
private fun CheckoutPayBar(
    confirm: CartConfirm,
    paying: Boolean,
    canPay: Boolean,
    retrying: Boolean,
    onPay: () -> Unit
) {
    Surface(shadowElevation = 8.dp) {
        Column {
            HorizontalDivider(color = Divider.copy(alpha = 0.3f))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("实付", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text(
                        text = "¥${formatMoney(confirm.payAmount)}",
                        color = CheckoutPink,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onPay,
                    enabled = canPay && !paying,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = CheckoutPink),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(
                        when {
                            paying -> "支付中..."
                            confirm.hasPendingOrder -> "先处理待支付订单"
                            retrying -> "继续支付"
                            else -> "立即支付"
                        }
                    )
                }
            }
        }
    }
}

private fun formatMoney(value: Double): String =
    String.format(Locale.CHINA, "%.2f", value)
