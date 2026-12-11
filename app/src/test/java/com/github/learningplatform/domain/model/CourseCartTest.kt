package com.github.learningplatform.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 购物车条目清理规则的纯逻辑测试。
 *
 * 背景：后端 `cart/mock-pay` 支付成功后只发课程权益，不保证删除购物车条目，
 * 于是「付完钱课程还在购物车」。客户端在加载时过滤掉已购/本人发布的条目，
 * 并尽力调用 `cart/remove` 同步服务端。这里锁定判定与过滤规则：
 *  - ALREADY_ENROLLED / OWNED_BY_SELF 视为已拥有，必须清掉；
 *  - 下架 / 未审核等失效态仍要保留，让用户自己看到原因并手动移除；
 *  - 没有已拥有条目时原样返回，避免无意义地改写金额与计数。
 */
class CourseCartTest {

    private fun item(
        courseId: Long,
        valid: Boolean = true,
        reason: String = ""
    ) = CourseCartItem(
        courseId = courseId,
        title = "课程 $courseId",
        coverUrl = "",
        price = 99.0,
        valid = valid,
        invalidReason = reason
    )

    @Test
    fun `owned reasons are recognized case insensitively`() {
        assertTrue(item(1, valid = false, reason = "ALREADY_ENROLLED").isOwned)
        assertTrue(item(2, valid = false, reason = "owned_by_self").isOwned)
        assertFalse(item(3, valid = false, reason = "DELISTED").isOwned)
        assertFalse(item(4, valid = false, reason = "NOT_APPROVED").isOwned)
        assertFalse(item(5, valid = false, reason = "NOT_FOUND").isOwned)
        assertFalse(item(6).isOwned)
        assertFalse(item(7, reason = "").isOwned)
    }

    @Test
    fun `purchased courses are removed from cart`() {
        val cart = CourseCart(
            items = listOf(
                item(1, valid = false, reason = "ALREADY_ENROLLED"),
                item(2),
                item(3, valid = false, reason = "OWNED_BY_SELF")
            ),
            count = 3,
            validCount = 1,
            totalAmount = 99.0
        )

        val cleaned = cart.withoutOwnedItems()

        assertEquals(listOf(2L), cleaned.items.map { it.courseId })
        assertEquals(1, cleaned.count)
        assertEquals(1, cleaned.validCount)
    }

    @Test
    fun `invalid but not owned items stay in cart`() {
        val cart = CourseCart(
            items = listOf(
                item(1, valid = false, reason = "DELISTED"),
                item(2, valid = false, reason = "NOT_APPROVED"),
                item(3)
            ),
            count = 3,
            validCount = 1
        )

        val cleaned = cart.withoutOwnedItems()

        assertEquals(listOf(1L, 2L, 3L), cleaned.items.map { it.courseId })
        assertEquals(3, cleaned.count)
        assertEquals(1, cleaned.validCount)
    }

    @Test
    fun `cart without owned items is returned unchanged`() {
        val cart = CourseCart(items = listOf(item(1), item(2)), count = 2, validCount = 2)

        assertSame(cart, cart.withoutOwnedItems())
    }

    @Test
    fun `clearing only owned items keeps total amount untouched`() {
        val cart = CourseCart(
            items = listOf(item(1, valid = false, reason = "ALREADY_ENROLLED"), item(2)),
            count = 2,
            validCount = 1,
            totalAmount = 88.0
        )

        val cleaned = cart.withoutOwnedItems()

        // 金额只由后端算，客户端过滤条目时不能自己改价
        assertEquals(88.0, cleaned.totalAmount, 0.0)
    }
}
