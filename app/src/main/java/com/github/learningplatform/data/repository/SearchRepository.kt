package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.core.network.double
import com.github.learningplatform.core.network.int
import com.github.learningplatform.core.network.long
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.okTable
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.remote.SearchApi
import com.github.learningplatform.data.remote.dto.ContentItemDto
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.data.remote.dto.HotWordDto
import com.github.learningplatform.data.remote.dto.PageData
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 搜索仓库。
 *
 * 搜索页不展示「文章 / 视频课程」Tab，但按入口区分搜索域：
 *  - 课程首页进入（type=2）：GET /api/v1/search/course，只搜课程视频
 *  - 社区进入（type=1）：GET /api/v1/search/post，只搜文章帖子
 *  - 课程搜索不支持按分类过滤
 *
 * 「热门搜索」也按当前搜索域取点赞榜：
 *  - 课程：GET /api/v1/course/list?sortBy=likeCount
 *  - 文章：GET /api/v1/search/post?sortBy=likeCount（空关键词返回全部）
 */
@Singleton
class SearchRepository @Inject constructor(
    private val searchApi: SearchApi,
    private val courseRepository: CourseRepository
) {

    /**
     * 搜索结果：按当前搜索域只查课程或只查文章，不按分类过滤。
     *
     * @param type 1-文章 2-视频课程；由入口决定，页面不提供切换
     */
    suspend fun searchPage(
        keyword: String?,
        type: Int,
        pageNum: Int = 1,
        pageSize: Int = 20
    ): PageData<ContentItemDto> {
        if (keyword.isNullOrBlank()) {
            return PageData(total = 0, list = emptyList())
        }
        return when (type) {
            ContentItemDto.TARGET_TYPE_ARTICLE -> searchPosts(keyword, pageNum, pageSize)
            else -> searchCourses(keyword, pageNum, pageSize)
        }
    }

    /**
     * 热门搜索（课程）：按点赞量倒序取前 [limit] 门课程。
     *
     * `sortBy=likeCount` 由后端排序；客户端再排一次并截断，保证展示顺序按点赞量倒序。
     */
    suspend fun getHotCourses(limit: Int = 10): List<ContentItemDto> {
        val page = courseRepository.getCourses(
            pageNum = 1,
            pageSize = limit,
            sortBy = "likeCount"
        )
        return page.list
            .map { it.toContentItem() }
            .sortedByDescending { it.likeCount }
            .take(limit)
    }

    /**
     * 热门搜索（文章）：关键词留空，后端会按点赞量倒序返回已发布文章。
     */
    suspend fun getHotPosts(limit: Int = 10): List<ContentItemDto> =
        searchPosts(keyword = null, pageNum = 1, pageSize = limit).list
            .sortedByDescending { it.likeCount }
            .take(limit)

    private suspend fun searchPosts(
        keyword: String?,
        pageNum: Int,
        pageSize: Int
    ): PageData<ContentItemDto> {
        val table = searchApi.searchPosts(keyword, pageNum, pageSize).okTable()
        return PageData(
            total = table.total,
            list = table.rows.map { it.toContentItem(ContentItemDto.TARGET_TYPE_ARTICLE) }
        )
    }

    private suspend fun searchCourses(
        keyword: String?,
        pageNum: Int,
        pageSize: Int
    ): PageData<ContentItemDto> {
        val response = searchApi.searchCourses(keyword, pageNum, pageSize)
        if (!response.isSuccessful) {
            throw ApiException(response.code(), "HTTP错误: " + response.code())
        }
        val body = response.body() ?: throw ApiException(-1, "响应体为空")
        if (body.code != 0) {
            throw ApiException(body.code, body.msg)
        }
        return PageData(total = body.total, list = body.rows.map { it.toContentItem() })
    }

    /**
     * 搜索热词：调后端 `GET /api/v1/search/hot-words`。
     *
     * 搜索页的「热门搜索」已改为课程点赞榜，热词暂不在页面展示；
     * 这里保留解析与空列表兜底，供后续联想词 / 热词入口复用。
     */
    suspend fun getHotWords(size: Int = 10): List<HotWordDto> {
        return try {
            val d = searchApi.getHotWords(size).okBody().payload()
            ((d["hotWordList"] as? JsonArray) ?: JsonArray(emptyList()))
                .mapNotNull { it as? JsonObject }
                .map { HotWordDto(keyword = it.str("keyword"), count = it.long("count")) }
                .filter { it.keyword.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            emptyList()
        }
    }
}

/**
 * 帖子搜索行 -> 统一内容项。
 *
 * 后端 search/post 返回的是 t_post 表的行（postId / postTitle / userName …），
 * 字段名与课程表不同，这里做一次性映射；缺失字段留空，不让 UI 崩。
 */
private fun JsonObject.toContentItem(type: Int): ContentItemDto {
    val id = long("postId").takeIf { it > 0 }
        ?: long("courseId").takeIf { it > 0 }
        ?: long("articleId").takeIf { it > 0 }
        ?: long("id")
    val publishTime = str("createTime").ifBlank { str("publishTime") }
    return ContentItemDto(
        id = id,
        type = int("type", type).takeIf { it == 1 || it == 2 } ?: type,
        title = str("postTitle").ifBlank { str("courseName") }.ifBlank { str("title") },
        summary = str("summary").ifBlank { str("intro") },
        coverUrl = str("coverUrl"),
        categoryId = long("categoryId"),
        categoryName = str("categoryName"),
        authorId = long("userId").takeIf { it > 0 } ?: long("authorId"),
        authorName = str("userName")
            .ifBlank { str("authorName") }
            .ifBlank { str("instructorName") },
        viewCount = int("viewCount").takeIf { it > 0 } ?: int("studentCount"),
        likeCount = int("likeCount"),
        commentCount = int("commentCount"),
        duration = int("duration"),
        score = double("avgScore"),
        createTime = publishTime,
        publishTime = publishTime
    )
}

/** 课程搜索结果 -> 统一内容项（type 固定 2）。 */
private fun CourseDto.toContentItem(): ContentItemDto = ContentItemDto(
    id = courseId,
    type = ContentItemDto.TARGET_TYPE_COURSE,
    title = title,
    summary = intro,
    coverUrl = coverUrl,
    categoryId = categoryId,
    categoryName = categoryName,
    authorName = instructorName,
    viewCount = viewCount ?: 0,
    likeCount = likeCount,
    commentCount = commentCount,
    duration = duration,
    score = averageScore,
    createTime = createTime,
    publishTime = createTime
)
