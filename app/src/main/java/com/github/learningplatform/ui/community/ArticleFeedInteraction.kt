package com.github.learningplatform.ui.community

import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.data.remote.dto.ArticleDto
import com.github.learningplatform.data.repository.ActiveStates
import com.github.learningplatform.data.repository.InteractionRepository

/**
 * 社区信息流的「已赞 / 已藏」状态同步器（社区流与话题页共用）。
 *
 * 背景：`GET /post/list` 只返回 likeCount / favoriteCount，**不返回当前用户
 * 是否点过赞、收过藏**，所以列表卡片只能拿到计数。之前卡片不管点没点过都是
 * 空心图标，用户必须点进帖子才知道自己赞过/收藏过；而详情页是靠
 * `/interaction/status` 补出来的。这里把同样的兜底搬到列表：
 *
 *  - 列表加载完（首屏 / 翻页）后批量补一次，图标立刻有状态；
 *  - 从详情页返回时再补一次（用户可能刚在详情里点了赞/收藏），并顺手把
 *    计数按状态翻转 ±1，免得「爱心亮了、数字还是旧的」。
 *
 * 计数为什么要区分两批人：[ArticleDto] 里只有布尔值，无法区分「服务端说没点过」
 * 和「还没查过」。首屏那次补状态时，列表返回的计数**已经包含**当前用户的赞藏，
 * 再按布尔差值 +1 会平白多一个；只有「本地布尔早已是服务端确认过的旧值」这种
 * 场景（即回到本页的补刷）才允许修正。所以这里记一份 [syncedIds]。
 *
 * 用法：先 [countAdjustableIds] 拿到允许修正计数的 id 快照，再 [query]，
 * 最后把结果 [mergeActiveStates] 到**最新**的那份列表上（查询期间可能刚翻页）。
 */
class ArticleFeedInteractionSync(
    private val interactionRepository: InteractionRepository
) {

    /** 布尔值已被服务端确认过、允许按状态翻转修正计数的文章 id */
    private val syncedIds = mutableSetOf<Long>()

    /** 重新拉第一页 / 切换分类后调用：列表计数回到服务端权威值，之前的记录作废 */
    fun reset() {
        syncedIds.clear()
    }

    /**
     * 这批文章里允许按状态翻转修正计数的 id。
     *
     * 必须在 [query] **之前**取：本次查到的文章，计数和布尔是同时拿到的，
     * 还不存在「服务端确认过的旧布尔」，不能拿来算差值。
     *
     * @param adjustCounts false（首屏 / 翻页）时返回空集，只改布尔不动数字。
     */
    fun countAdjustableIds(adjustCounts: Boolean): Set<Long> =
        if (adjustCounts) syncedIds.toSet() else emptySet()

    /**
     * 批量查这些文章的已赞 / 已藏。
     *
     * @return 查询结果；接口失败返回 null，调用方**保持原样**，
     *         别把已经点亮的图标熄灭。成功后这批 id 记为「服务端确认过」。
     */
    suspend fun query(articles: List<ArticleDto>): ActiveStates? {
        val ids = articles.map { it.articleId }
        if (ids.isEmpty()) return ActiveStates.EMPTY
        val states = interactionRepository.getActiveStates(Constants.TARGET_ARTICLE, ids)
            ?: return null
        syncedIds += ids
        return states
    }
}

/**
 * 把批量查到的「已赞 / 已藏」id 合进文章列表。
 *
 * @param countAdjustableIds 状态翻转时允许 ±1 修正计数的文章 id；
 *        首屏数据不要把服务端已经算进去的那一次再加一遍（见
 *        [ArticleFeedInteractionSync] 的说明）。
 */
internal fun List<ArticleDto>.mergeActiveStates(
    likedIds: Set<Long>,
    favoritedIds: Set<Long>,
    countAdjustableIds: Set<Long> = emptySet()
): List<ArticleDto> = map { article ->
    val liked = article.articleId in likedIds
    val favorited = article.articleId in favoritedIds
    if (article.isLiked == liked && article.isFavorited == favorited) {
        article
    } else {
        val adjustable = article.articleId in countAdjustableIds
        article.copy(
            isLiked = liked,
            isFavorited = favorited,
            likeCount = adjustedCount(article.likeCount, article.isLiked, liked, adjustable),
            favoriteCount = adjustedCount(
                article.favoriteCount,
                article.isFavorited,
                favorited,
                adjustable
            )
        )
    }
}

/** 状态翻转时按 ±1 估算新计数；不允许修正或状态没变时原样返回 */
private fun adjustedCount(count: Int, before: Boolean, after: Boolean, adjustable: Boolean): Int =
    if (adjustable && before != after) {
        (count + if (after) 1 else -1).coerceAtLeast(0)
    } else {
        count
    }
