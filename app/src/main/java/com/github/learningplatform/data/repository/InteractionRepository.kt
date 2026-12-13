package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.AuthInterceptor
import com.github.learningplatform.core.network.RawTableData
import com.github.learningplatform.core.network.bool
import com.github.learningplatform.core.network.int
import com.github.learningplatform.core.network.long
import com.github.learningplatform.core.network.longList
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.okTable
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.remote.ApiTargetType
import com.github.learningplatform.data.remote.InteractionApi
import com.github.learningplatform.data.remote.dto.CommentDto
import com.github.learningplatform.data.remote.dto.CreateCommentRequest
import com.github.learningplatform.data.remote.dto.CreateCommentResponse
import com.github.learningplatform.data.remote.dto.CursorPage
import com.github.learningplatform.data.remote.dto.FavoriteToggleResultDto
import com.github.learningplatform.data.remote.dto.HotReplyDto
import com.github.learningplatform.data.remote.dto.LikeToggleResultDto
import com.github.learningplatform.data.remote.dto.ReplyDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 一批内容里「当前用户已赞 / 已藏」的 id 集合。
 *
 * 列表接口不返回互动状态时的兜底结果（见 [InteractionRepository.getActiveStates]）。
 */
data class ActiveStates(
    val likedIds: Set<Long> = emptySet(),
    val favoritedIds: Set<Long> = emptySet()
) {
    companion object {
        /** 游客 / 空列表：什么都没点亮 */
        val EMPTY = ActiveStates()
    }
}

/**
 * 统一互动仓库（对接后端 ApiV1 接口）。
 *
 * 后端把业务字段**平铺**在 `AjaxResult` 顶层（`{code,msg,active,count}`），
 * 因此统一走 [okBody] + [payload] 解析，不再按 `data` 取。
 */
@Singleton
class InteractionRepository @Inject constructor(
    private val interactionApi: InteractionApi,
    private val userAvatarRepository: UserAvatarRepository,
    /** 只用来判断有没有登录态：游客不该为「是否已赞」去撞 401 */
    private val authInterceptor: AuthInterceptor
) {

    // ---- 点赞/收藏 ----

    /** 统一点赞切换：targetType 1文章 2视频/课程 3评论 */
    suspend fun toggleLike(targetType: Int, targetId: Long): LikeToggleResultDto {
        val data = interactionApi.toggle(
            targetType = ApiTargetType.ofNumeric(targetType) ?: "1",
            targetId = targetId,
            type = "1" // 1=点赞
        ).okBody().payload()
        return LikeToggleResultDto(
            isLiked = data.bool("active"),
            likeCount = data.int("count")
        )
    }

    /** 统一收藏切换：targetType 1文章 2视频/课程 */
    suspend fun toggleFavorite(targetType: Int, targetId: Long): FavoriteToggleResultDto {
        val data = interactionApi.toggle(
            targetType = ApiTargetType.ofNumeric(targetType) ?: "1",
            targetId = targetId,
            type = "2" // 2=收藏
        ).okBody().payload()
        return FavoriteToggleResultDto(
            isFavorited = data.bool("active"),
            favoriteCount = data.int("count")
        )
    }

    /** 查询当前用户在一批目标上是否已点赞/收藏 */
    suspend fun getActiveIds(targetType: Int, type: Int, targetIds: List<Long>): List<Long> {
        if (targetIds.isEmpty()) return emptyList()
        val body = interactionApi.getStatus(
            targetType = ApiTargetType.ofNumeric(targetType) ?: "1",
            type = type.toString(),
            targetIds = targetIds.joinToString(",")
        ).okBody()
        return body.longList("ids").ifEmpty { body.payload().longList("ids") }
    }

    /**
     * 批量查「当前用户是否已赞 / 已藏」，点赞、收藏两路并发。
     *
     * 用于列表页：`/post/list`、短视频列表都不返回这两个状态，不批量补一次，
     * 列表上的爱心 / 星标永远是空心，只有点进详情才亮（社区流、话题页、视频流都踩过）。
     *
     * @return 查询结果；**接口失败返回 null**，调用方应保持原有状态 ——
     *         网络抖动时把已经点亮的图标熄灭，比不刷新更糟。
     *         未登录直接返回 [ActiveStates.EMPTY]（游客本来就没有赞藏）。
     */
    suspend fun getActiveStates(targetType: Int, targetIds: List<Long>): ActiveStates? {
        if (targetIds.isEmpty()) return ActiveStates.EMPTY
        // 游客没有登录态：`/interaction/status` 需要登录，硬查会拿到 401 并被
        // SessionExpiryInterceptor 当成掉线踢回登录页。没有账号就没有赞藏，按空处理。
        if (!authInterceptor.hasToken()) return ActiveStates.EMPTY
        return try {
            coroutineScope {
                val liked = async { getActiveIds(targetType, 1, targetIds) }
                val favorited = async { getActiveIds(targetType, 2, targetIds) }
                ActiveStates(
                    likedIds = liked.await().toSet(),
                    favoritedIds = favorited.await().toSet()
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    /** 查某个目标的真实互动数 */
    suspend fun getInteractionCount(targetType: Int, targetId: Long, type: Int): Int =
        interactionApi.getCount(
            targetType = ApiTargetType.ofNumeric(targetType) ?: "1",
            targetId = targetId,
            type = type.toString()
        ).okBody().payload().int("count")

    // ---- 评论 ----

    /** @param sort 1时间倒序 2最热（后端当前按时间，忽略 sort） */
    suspend fun getComments(
        targetType: Int,
        targetId: Long,
        cursor: String? = null,
        size: Int = 20,
        sort: Int? = null
    ): CursorPage<CommentDto> {
        val pageNum = if (cursor.isNullOrBlank()) 1 else (cursor.toIntOrNull() ?: 1)
        val table = interactionApi.getCommentList(
            targetType = ApiTargetType.ofNumeric(targetType) ?: "1",
            targetId = targetId,
            pageNum = pageNum,
            pageSize = size
        ).okTable()

        val list = table.rows.map { it.toComment() }
        val hasMore = table.total > pageNum.toLong() * size

        return CursorPage(
            hasMore = hasMore,
            nextCursor = if (hasMore) (pageNum + 1).toString() else "",
            list = list
        )
    }

    /**
     * 给评论补全作者头像。
     *
     * 后端 `/api/v1/comment/list` 的行里不带头像字段（只有 userId/userName），
     * 评论区直接渲染 [CommentDto.userAvatar] 永远是空。这里按 userId 去公开资料
     * 接口取头像；调用方应在评论列表先展示后，用后台协程调用本方法再回填，
     * 避免头像请求拖慢评论首屏。
     */
    suspend fun withUserAvatars(comments: List<CommentDto>): List<CommentDto> {
        val missing = comments.filter { it.userAvatar.isBlank() && it.userId > 0 }
        if (missing.isEmpty()) return comments
        val avatars = userAvatarRepository.avatarsFor(missing.map { it.userId })
        if (avatars.isEmpty()) return comments
        return comments.map { comment ->
            val avatar = avatars[comment.userId]
            if (comment.userAvatar.isBlank() && !avatar.isNullOrBlank()) {
                comment.copy(userAvatar = avatar)
            } else {
                comment
            }
        }
    }

    /** 后端评论接口未提供单独的回复列表，先返回空 */
    suspend fun getReplies(rootId: Long, cursor: String? = null, size: Int = 20): CursorPage<ReplyDto> =
        CursorPage(hasMore = false, nextCursor = "", list = emptyList())

    /** 盖新楼：rootId/parentId 传 0 */
    suspend fun createComment(request: CreateCommentRequest): CreateCommentResponse {
        val data = interactionApi.addComment(
            targetType = ApiTargetType.ofNumeric(request.targetType) ?: "1",
            targetId = request.targetId,
            content = request.content,
            parentId = if (request.parentId > 0) request.parentId else null
        ).okBody().payload()
        return CreateCommentResponse(
            commentId = data.long("commentId"),
            // 后端命中违禁词时返回 status=0（评论进入审核，不立刻展示），正常返回 1
            status = if (data["status"] != null) data.int("status") else 1,
            createTime = data.str("createTime")
        )
    }

    suspend fun deleteComment(commentId: Long) {
        interactionApi.removeComment(commentId).okBody()
    }

    /**
     * 评论定位结果（对齐后端 `GET /api/v1/comment/locate`）。
     *
     * @param targetType 1文章 2课程 3短视频，以后端权威归属为准（纠偏通知表字段错位）
     * @param targetId 归属内容 id
     * @param rootId 一级评论 id；回复项指向其根评论
     * @param rootIndex 根评论在列表中的序号（0 起），供高亮定位
     * @param pageNum 目标评论所在页码（1 起）
     * @param deleted 评论是否已被软删
     */
    data class CommentLocateResult(
        val commentId: Long,
        val targetType: String,
        val targetId: Long,
        val rootId: Long,
        val rootIndex: Int,
        val pageNum: Int,
        val deleted: Boolean
    )

    /**
     * 按评论 id 反查定位。请求失败 / 评论不存在时返回 null，调用方回退到通知表自带字段跳转。
     */
    suspend fun locateComment(commentId: Long): CommentLocateResult? {
        if (commentId <= 0L) return null
        return try {
            val data = interactionApi.locateComment(commentId).okBody().payload()
            CommentLocateResult(
                commentId = data.long("commentId"),
                targetType = data.str("targetType"),
                targetId = data.long("targetId"),
                rootId = data.long("rootId"),
                rootIndex = data.int("rootIndex"),
                pageNum = data.int("pageNum").coerceAtLeast(1),
                deleted = data.bool("deleted")
            )
        } catch (_: Throwable) {
            null
        }
    }

    // 评论点赞 / 转发表：后端 comment 与 share 接口均未提供，按“不实现”处理。
    // 帖子/评论举报已由 ReportRepository 对接 `/api/v1/report/post|comment`，不在本仓库。
}

/**
 * 后端 Comment 行 -> 客户端 CommentDto。
 *
 * 后端把二级回复挂在根评论的 `children` 数组里（不再单独提供回复列表接口），
 * 而且**不返回 `replyCount`**——之前这里没解析 children，导致：
 *  - 真正的二级回复永远显示不出来
 *  - replyCount 恒为 0，UI 上的「查看 N 条回复」永远不出现
 * 现在把 children 解析成 hotReplies，并用其长度兜底 replyCount。
 */
private fun JsonObject.toComment(): CommentDto {
    val children = (this["children"] as? JsonArray) ?: JsonArray(emptyList())
    val replies = children.mapNotNull { it as? JsonObject }.map { child ->
        HotReplyDto(
            commentId = child.long("commentId"),
            userId = child.long("userId"),
            userName = child.str("userName"),
            replyToName = child.str("replyUserName").ifBlank { null },
            content = child.str("content")
        )
    }
    val backendCount = int("replyCount")
    return CommentDto(
        commentId = long("commentId"),
        userId = long("userId"),
        userName = str("userName"),
        userAvatar = str("userAvatar").ifEmpty { str("avatar") },
        content = str("content"),
        likeCount = int("likeCount"),
        replyCount = if (backendCount > 0) backendCount else replies.size,
        isLiked = bool("isLiked"),
        createTime = str("createTime"),
        hotReplies = replies
    )
}
