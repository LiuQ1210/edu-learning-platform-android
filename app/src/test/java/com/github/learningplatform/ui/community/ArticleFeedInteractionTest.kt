package com.github.learningplatform.ui.community

import com.github.learningplatform.data.remote.dto.ArticleDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 社区列表卡片「已赞 / 已藏」状态合并回归。
 *
 * 背景：`/post/list` 不返回当前用户是否点过赞、收过藏，卡片上的爱心和星标
 * 只能靠 `/interaction/status` 批量补。这里守住两条口径：
 *  - 首屏补状态只改布尔，不动计数（列表返回的计数已经含当前用户那一次）；
 *  - 从详情页返回的补刷才按状态翻转 ±1，且不能把计数压到负数。
 */
class ArticleFeedInteractionTest {

    private fun article(
        id: Long,
        likeCount: Int = 10,
        favoriteCount: Int = 5
    ) = ArticleDto(
        articleId = id,
        title = "帖子 $id",
        likeCount = likeCount,
        favoriteCount = favoriteCount
    )

    @Test
    fun `first load flips flags without touching counts`() {
        val merged = listOf(article(1), article(2)).mergeActiveStates(
            likedIds = setOf(1L),
            favoritedIds = setOf(2L)
        )

        assertTrue("服务端说已赞，卡片应为已赞", merged[0].isLiked)
        assertFalse("只赞过没收藏", merged[0].isFavorited)
        assertFalse("第 2 篇没赞过", merged[1].isLiked)
        assertTrue("服务端说已收藏", merged[1].isFavorited)

        // 首屏计数是服务端权威值（已包含当前用户这一票），不能被再加一次
        assertEquals(10, merged[0].likeCount)
        assertEquals(5, merged[0].favoriteCount)
        assertEquals(10, merged[1].likeCount)
        assertEquals(5, merged[1].favoriteCount)
    }

    @Test
    fun `resume sync bumps count when state flips on`() {
        val before = article(7, likeCount = 10, favoriteCount = 5)

        val merged = listOf(before).mergeActiveStates(
            likedIds = setOf(7L),
            favoritedIds = setOf(7L),
            countAdjustableIds = setOf(7L)
        )

        assertTrue(merged[0].isLiked)
        assertTrue(merged[0].isFavorited)
        assertEquals("刚在详情页点了赞，列表数字要跟着 +1", 11, merged[0].likeCount)
        assertEquals("刚在详情页收了藏，列表数字要跟着 +1", 6, merged[0].favoriteCount)
    }

    @Test
    fun `resume sync drops count when state flips off and never goes negative`() {
        val before = article(8, likeCount = 1, favoriteCount = 0)
            .copy(isLiked = true, isFavorited = true)

        val merged = listOf(before).mergeActiveStates(
            likedIds = emptySet(),
            favoritedIds = emptySet(),
            countAdjustableIds = setOf(8L)
        )

        assertFalse(merged[0].isLiked)
        assertFalse(merged[0].isFavorited)
        assertEquals("取消点赞后计数 -1", 0, merged[0].likeCount)
        assertEquals("已经是 0 了，不能减成负数", 0, merged[0].favoriteCount)
    }

    @Test
    fun `flipping without count adjustment leaves counts alone`() {
        val before = article(9).copy(isLiked = true, isFavorited = true)

        val merged = listOf(before).mergeActiveStates(
            likedIds = emptySet(),
            favoritedIds = emptySet()
        )

        assertFalse(merged[0].isLiked)
        assertFalse(merged[0].isFavorited)
        assertEquals("没有服务端确认过的旧值，不敢乱减", 10, merged[0].likeCount)
        assertEquals(5, merged[0].favoriteCount)
    }
}
