package com.github.learningplatform.ui.mine

import com.github.learningplatform.data.remote.dto.CourseOrderDto
import java.util.Locale

/**
 * 课程订单（UI 模型）。
 *
 * 数据来源：后端 `GET /api/v1/mall/course/order/list`（统一订单表 learning_shop_order），
 * 只返回当前登录用户的订单。前端不再造演示订单，没有订单就显示空态。
 */
data class CourseOrder(
    val orderId: Long,
    val courseId: Long,
    val title: String,
    val coverUrl: String,
    /** 卖家（课程作者）昵称 */
    val sellerName: String,
    val orderNo: String,
    val createdAt: String,
    val paymentMethod: String,
    val amount: String,
    /** 后端原始状态：PAID / PENDING_PAYMENT / CANCELLED / COMPLETED */
    val status: String,
    /** 多课合并结算批次号；单课旧订单为空 */
    val payBatchNo: String,
    /** 已付款 / 待付款 / 已取消 */
    val statusText: String
) {
    val isPendingPayment: Boolean
        get() = status.equals("PENDING_PAYMENT", ignoreCase = true)
    val isBatchOrder: Boolean get() = payBatchNo.isNotBlank()
}

/** 后端订单 → UI 模型 */
internal fun CourseOrderDto.toCourseOrder(): CourseOrder = CourseOrder(
    orderId = orderId,
    courseId = courseId,
    title = title.ifBlank { "课程 #$courseId" },
    coverUrl = coverUrl,
    sellerName = sellerName,
    orderNo = orderNo,
    createdAt = createdAt,
    paymentMethod = paymentLabel(paymentMethod),
    amount = String.format(Locale.CHINA, "¥%.2f", payAmount),
    status = status,
    payBatchNo = payBatchNo,
    statusText = statusText.ifBlank {
        when (status.uppercase(Locale.ROOT)) {
            "PAID" -> "已付款"
            "PENDING_PAYMENT" -> "待付款"
            "CANCELLED" -> "已取消"
            "COMPLETED" -> "已完成"
            else -> "—"
        }
    }
)

/** 后端支付方式编码 → 展示文案（后端目前只有 MOCK，留好扩展位） */
private fun paymentLabel(method: String): String = when (method.uppercase(Locale.ROOT)) {
    "MOCK" -> "模拟支付"
    "WECHAT" -> "微信支付"
    "ALIPAY" -> "支付宝"
    "BALANCE" -> "余额支付"
    "" -> "—"
    else -> method
}
