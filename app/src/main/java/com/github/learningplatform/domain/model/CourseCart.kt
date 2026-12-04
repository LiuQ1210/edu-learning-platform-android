package com.github.learningplatform.domain.model

/** 购物车条目（后端 /mall/course/cart/list 的 items）。 */
data class CourseCartItem(
    val courseId: Long,
    val title: String,
    val coverUrl: String,
    val price: Double,
    val valid: Boolean,
    val invalidReason: String
) {
    /** 后端失效原因 → 给用户看的短文案。 */
    val invalidText: String
        get() = when (invalidReason.uppercase()) {
            "NOT_FOUND" -> "课程不存在"
            "DELISTED" -> "已下架"
            "NOT_APPROVED" -> "未通过审核"
            "OWNED_BY_SELF" -> "本人发布"
            "ALREADY_ENROLLED" -> "已拥有"
            else -> "暂不可购买"
        }
}

/** 购物车列表。 */
data class CourseCart(
    val items: List<CourseCartItem> = emptyList(),
    val count: Int = 0,
    val validCount: Int = 0,
    val totalAmount: Double = 0.0
) {
    val hasValidItem: Boolean get() = items.any { it.valid }
}

/** 批量结算里的一门课订单。 */
data class CartCheckoutOrder(
    val orderId: Long,
    val orderNo: String,
    val courseId: Long,
    val title: String,
    val payAmount: Double
)

/** checkout 返回：一次结算生成的订单组。 */
data class CartCheckout(
    val payBatchNo: String,
    val totalAmount: Double,
    val orders: List<CartCheckoutOrder>
)

/** 批次模拟支付结果。 */
data class CartPaymentResult(
    val payBatchNo: String,
    val alreadyPaid: Boolean,
    val orders: List<CartCheckoutOrder>
)
