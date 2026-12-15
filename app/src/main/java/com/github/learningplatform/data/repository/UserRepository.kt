package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.bool
import com.github.learningplatform.core.network.int
import com.github.learningplatform.core.network.long
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.okTable
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.remote.ApiTargetType
import com.github.learningplatform.data.remote.UserApi
import com.github.learningplatform.data.remote.dto.BlogHomeDto
import com.github.learningplatform.data.remote.dto.MyCourseDto
import com.github.learningplatform.data.remote.dto.PageData
import com.github.learningplatform.data.remote.dto.UpdateProfileRequest
import com.github.learningplatform.data.remote.dto.UserHomeDto
import com.github.learningplatform.data.remote.dto.UserProfileDto
import com.github.learningplatform.data.remote.dto.UserTargetItemDto
import com.github.learningplatform.data.remote.dto.ViewHistoryItemDto
import com.github.learningplatform.domain.model.CoursePublisher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 用户中心仓库。
 *
 * 已与后端对齐：个人资料（读/写）、我的收藏、我的点赞、观看历史（列表/清空）、
 * 我的课程、他人博客主页。退出课程后端没有对应接口，明确报错而不是假装成功。
 */
@Singleton
class UserRepository @Inject constructor(
    private val userApi: UserApi,
    private val articleRepository: ArticleRepository,
    private val courseRepository: CourseRepository
) {

    suspend fun getProfile(): UserProfileDto {
        val d = userApi.getProfile().okBody().payload()
        return UserProfileDto(
            userId = d.long("userId"),
            username = d.str("userName"),
            nickname = d.str("userName"),
            avatar = d.str("avatar"),
            bio = d.str("bio"),
            // 后端 sex：0男 1女 2不公开；客户端 gender：1男 2女 0未知
            gender = when (d.int("sex", 2)) {
                0 -> 1
                1 -> 2
                else -> 0
            }
        )
    }

    /**
     * 我的主页聚合数据：资料 + 关注数 / 粉丝数 / 获赞数。
     *
     * 后端 `GET /api/v1/user/home` 平铺返回这些字段，只针对**当前登录用户**。
     */
    suspend fun getUserHome(): UserHomeDto {
        val d = userApi.getUserHome().okBody().payload()
        return UserHomeDto(
            userId = d.long("userId"),
            userName = d.str("userName"),
            avatar = d.str("avatar"),
            sex = d.int("sex", 2),
            sexLabel = d.str("sexLabel"),
            bio = d.str("bio"),
            followCount = d.int("followCount"),
            fansCount = d.int("fansCount"),
            likeReceivedCount = d.int("likeReceivedCount")
        )
    }

    suspend fun updateProfile(request: UpdateProfileRequest) {
        // 客户端 gender：1男 2女 0未知 -> 后端 sex：0男 1女 2不公开
        val sex = when (request.gender) {
            1 -> "0"
            2 -> "1"
            0 -> "2"
            else -> null
        }
        userApi.updateProfile(
            userName = request.nickname,
            avatar = request.avatar,
            sex = sex,
            bio = request.bio
        ).okBody()
    }

    /**
     * 他人主页：`GET /api/v1/user/publicProfile?userId=` 取公开资料，
     * 文章列表复用 `GET /api/v1/post/list?userId=xxx`。
     */
    suspend fun getBlogHome(userId: Long, pageNum: Int = 1, pageSize: Int = 20): BlogHomeDto {
        val profile = userApi.getPublicProfile(userId).okBody().payload()
        val articles = articleRepository.getArticles(
            pageNum = pageNum,
            pageSize = pageSize,
            authorId = userId
        )
        return BlogHomeDto(
            userId = profile.long("userId"),
            nickname = profile.str("userName"),
            avatar = profile.str("avatar"),
            bio = profile.str("bio"),
            sexLabel = profile.str("sexLabel"),
            articleCount = articles.total.toInt(),
            followCount = profile.int("followCount"),
            fansCount = profile.int("fansCount"),
            likeReceivedCount = profile.int("likeReceivedCount"),
            isSelf = profile.bool("isSelf"),
            isFollowing = profile.bool("isFollowing"),
            articles = articles
        )
    }

    /** 我的课程（已购/已加入）：后端 `GET /api/v1/course/my` */
    suspend fun getMyCourses(
        pageNum: Int = 1,
        pageSize: Int = 20,
        keyword: String? = null
    ): PageData<MyCourseDto> {
        val page = courseRepository.getMyLearningCourses(pageNum, pageSize)
        return PageData(
            total = page.total,
            list = page.list
                .filter { keyword.isNullOrBlank() || it.courseName.contains(keyword, ignoreCase = true) }
                .map {
                    MyCourseDto(
                        courseId = it.courseId,
                        title = it.courseName,
                        coverUrl = it.coverUrl,
                        instructorName = it.authorName,
                        // 后端暂未回传学习进度与最近学习时间，留 0 / 空，不做假数据
                        studyProgress = 0,
                        lastStudyTime = ""
                    )
                }
        )
    }

    /** 退出课程：后端没有对应接口，明确报错而不是假装成功 */
    suspend fun quitCourse(courseId: Long) {
        throw com.github.learningplatform.core.network.ApiException(-1, "课程暂不支持退出")
    }

    /**
     * 课程发布者卡片：后端公开资料 + 该作者的课程数。
     *
     * - 资料：`GET /api/v1/user/publicProfile?userId=`（昵称/头像/简介/粉丝数/是否已关注）
     * - 课程数：`GET /api/v1/course/list?authorId=&pageSize=1` 的 total（后端已按作者过滤）
     *
     * 任一步失败返回 null，详情页回退到课程自带的 authorName，不编造数据。
     */
    suspend fun getCoursePublisher(userId: Long): CoursePublisher? {
        if (userId <= 0) return null
        val profile = runCatching {
            userApi.getPublicProfile(userId).okBody().payload()
        }.getOrNull() ?: return null
        val courseTotal = runCatching {
            courseRepository.getCourses(pageNum = 1, pageSize = 1, authorId = userId).total
        }.getOrDefault(0)
        return CoursePublisher(
            userId = profile.long("userId"),
            name = profile.str("userName"),
            avatarUrl = profile.str("avatar"),
            bio = profile.str("bio"),
            fansCount = profile.int("fansCount"),
            courseCount = courseTotal.toInt(),
            isFollowing = profile.bool("isFollowing"),
            isSelf = profile.bool("isSelf")
        )
    }

    /** @param targetType 1文章 2视频 */
    suspend fun getFavorites(
        pageNum: Int = 1,
        pageSize: Int = 20,
        targetType: Int? = null
    ): PageData<UserTargetItemDto> {
        val table = userApi.getFavorites(ApiTargetType.of(targetType), pageNum, pageSize).okTable()
        val rows = table.rows
        val list = rows.map {
            UserTargetItemDto(
                targetType = ApiTargetType.toInt(it.str("targetType")),
                targetId = it.long("targetId"),
                title = it.str("title"),
                // 文档 3.7 的字段名是 cover；兼容早期后端返回的 coverUrl
                cover = it.str("cover").ifBlank { it.str("coverUrl") },
                // 作者昵称：文章类后端返回 author，课程/视频为 null
                author = it.str("author"),
                // 文档字段是 collectTime；兼容老后端返回的 createTime
                collectTime = it.str("collectTime").ifBlank { it.str("createTime") }
            )
        }
        return PageData(total = table.total, list = list)
    }

    suspend fun getLikes(
        pageNum: Int = 1,
        pageSize: Int = 20,
        targetType: Int? = null
    ): PageData<UserTargetItemDto> {
        val table = userApi.getLikes(ApiTargetType.of(targetType), pageNum, pageSize).okTable()
        val rows = table.rows
        val list = rows.map {
            UserTargetItemDto(
                targetType = ApiTargetType.toInt(it.str("targetType")),
                targetId = it.long("targetId"),
                title = it.str("title"),
                // 文档 3.8 的字段名是 cover；兼容早期后端返回的 coverUrl
                cover = it.str("cover").ifBlank { it.str("coverUrl") },
                // 作者昵称：文章类后端返回 author，课程/视频为 null
                author = it.str("author"),
                // 文档字段是 collectTime；兼容老后端返回的 createTime
                collectTime = it.str("collectTime").ifBlank { it.str("createTime") }
            )
        }
        return PageData(total = table.total, list = list)
    }

    suspend fun getViewHistory(
        pageNum: Int = 1,
        pageSize: Int = 20,
        targetType: Int? = null
    ): PageData<ViewHistoryItemDto> {
        val table = userApi.getViewHistory(ApiTargetType.of(targetType), pageNum, pageSize).okTable()
        val rows = table.rows
        val list = rows.map {
            ViewHistoryItemDto(
                targetType = ApiTargetType.toInt(it.str("targetType")),
                targetId = it.long("targetId"),
                title = it.str("title"),
                // 文档 3.9 的字段名是 cover；兼容早期后端返回的 coverUrl
                cover = it.str("cover").ifBlank { it.str("coverUrl") },
                progressSeconds = it.int("position"),
                lastViewTime = it.str("lastViewTime"),
                // 后端目前不返回作者，保留映射以便字段补齐后自动生效
                author = it.str("author")
            )
        }
        return PageData(total = table.total, list = list)
    }

    /**
     * 清空观看历史。
     *
     * 后端 `/api/v1/history/clear` **必须指定 targetType**，不提供「清空全部」，
     * 所以 targetType 为 null（UI 的「全部」）时按 post / course / shortVideo 依次清。
     */
    suspend fun clearViewHistory(targetType: Int? = null) {
        val types = ApiTargetType.of(targetType)?.let { listOf(it) } ?: ApiTargetType.ALL
        types.forEach { userApi.clearViewHistory(it).okBody() }
    }

    /**
     * 上报观看历史。进短视频/课程播放时调一次；之后可周期性带 position 续报进度。
     * 客户端 targetType 数字 -> 后端字符串。失败不阻塞播放。
     *
     * @return 后端是否判定为「首次观看」（firstTime=true 时播放数才 +1）。
     *         已看过的视频只更新时间，返回 false，页面不应再加播放数。
     */
    suspend fun reportView(targetType: Int, targetId: Long, position: Int? = null, duration: Int? = null): Boolean {
        val type = ApiTargetType.of(targetType) ?: return false
        return try {
            userApi.reportView(type, targetId, null, position, duration)
                .okBody().payload().bool("firstTime")
        } catch (_: Exception) {
            false
        }
    }

    /** 查断点续播位置，返回 position（秒），没有记录返回 0 */
    suspend fun getViewProgress(targetType: Int, targetId: Long): Int {
        val type = ApiTargetType.of(targetType) ?: return 0
        return try {
            userApi.getViewProgress(type, targetId).okBody().payload().int("position")
        } catch (_: Exception) { 0 }
    }

    /** 删除单条观看历史 */
    suspend fun removeViewHistory(historyId: Long) {
        try { userApi.removeViewHistory(historyId).okBody() } catch (_: Exception) { }
    }
}
