package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.AuthInterceptor
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.remote.UserApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 按 userId 补全用户头像。
 *
 * 背景：后端评论列表 `/api/v1/comment/list` 的行里**没有头像字段**
 * （只有 `userId / userName / content / createTime / children` 等），
 * 所以短视频评论、社区文章评论直接渲染 `CommentDto.userAvatar` 时永远是空，
 * [com.github.learningplatform.ui.common.Avatar] 只能退化显示昵称首字母。
 *
 * 头像本身在公开资料接口 `/api/v1/user/publicProfile` 里有，这里做一层
 * 「按 userId 拉取 + 内存缓存」的兜底，避免每个评论区重复请求同一个人。
 *
 * 注意：
 *  - 公开资料接口需要登录，游客看评论时直接跳过，避免 401 被会话拦截器踢回登录页；
 *  - 单个用户拉取失败不影响其它评论，失败结果短时缓存，下次进入重试；
 *  - 请求并发数由 OkHttp 默认的 maxRequestsPerHost 限制，不会一次打爆后端。
 */
@Singleton
class UserAvatarRepository @Inject constructor(
    private val userApi: UserApi,
    private val authInterceptor: AuthInterceptor
) {

    private data class Entry(val avatar: String, val at: Long)

    /** userId -> 头像（空串表示该用户确实没设头像，短时缓存避免反复请求） */
    private val cache = ConcurrentHashMap<Long, Entry>()

    /**
     * 批量取头像。返回**只包含有头像**的 userId -> url，没设头像的用户不会出现在结果里。
     */
    suspend fun avatarsFor(userIds: Collection<Long>): Map<Long, String> {
        val ids = userIds.asSequence().filter { it > 0 }.distinct().toList()
        if (ids.isEmpty()) return emptyMap()
        // 评论列表允许匿名浏览；此接口要登录，游客不要为了补头像触发 401
        if (!authInterceptor.hasToken()) return emptyMap()

        val now = System.currentTimeMillis()
        val result = LinkedHashMap<Long, String>(ids.size)
        val pending = ArrayList<Long>()
        ids.forEach { id ->
            val entry = cache[id]
            if (entry != null && now - entry.at <= ttlOf(entry.avatar)) {
                if (entry.avatar.isNotBlank()) result[id] = entry.avatar
            } else {
                pending += id
            }
        }
        if (pending.isEmpty()) return result

        // async 并发拉取；awaitAll 会把每个失败项吞成 null，不影响整体
        val fetched = coroutineScope {
            pending.map { id -> async { id to fetch(id) } }.awaitAll()
        }
        fetched.forEach { (id, avatar) ->
            if (avatar == null) return@forEach
            cache[id] = Entry(avatar, System.currentTimeMillis())
            if (avatar.isNotBlank()) result[id] = avatar
        }
        return result
    }

    /** 用户自己换了头像后清缓存，下次评论列表重新取 */
    fun invalidate(userId: Long) {
        if (userId > 0) cache.remove(userId)
    }

    private suspend fun fetch(userId: Long): String? {
        return try {
            withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                userApi.getPublicProfile(userId)
                    .okBody()
                    .payload()
                    .str("avatar")
                    .trim()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // 单个用户失败不能拖垮整页评论头像，下次进入会重试
            null
        }
    }

    private fun ttlOf(avatar: String): Long =
        if (avatar.isBlank()) MISSING_TTL_MS else HIT_TTL_MS

    private companion object {
        const val FETCH_TIMEOUT_MS = 8_000L

        /** 没头像的用户短时缓存，避免每次翻页都重查 */
        const val MISSING_TTL_MS = 10 * 60 * 1000L

        /** 有头像的用户缓存久一点；本人改头像由 [invalidate] 主动失效 */
        const val HIT_TTL_MS = 60 * 60 * 1000L
    }
}
