package com.github.learningplatform.data.remote

import com.github.learningplatform.data.remote.dto.ReportCommentRequest
import com.github.learningplatform.data.remote.dto.ReportPostRequest
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/**
 * 举报接口（对齐当前后端的 `ApiV1ReportController`）。
 *
 * 实际接口（2026-12 测试服 OpenAPI）：
 *  - `GET  /api/v1/report/reasons`  举报原因字典，需登录；原因平铺在顶层 `reasons`
 *  - `POST /api/v1/report/post`     举报帖子；Body `{postId, reasonCode, detail}`
 *  - `POST /api/v1/report/comment`  举报评论；Body `{commentId, reasonCode, detail}`
 *
 * 与设计文档 8.6 / 8.12 的 `/articles/{id}/report`、`/comments/{id}/report` 不同：
 * 以当前后端真实路径为准。重复举报时后端返回 `code=500` 和
 * 「你已举报过该内容，请等待处理结果」，由 [com.github.learningplatform.core.network.okBody] 抛业务异常。
 */
interface ReportApi {

    /** 举报原因字典（登录后可用） */
    @GET("api/v1/report/reasons")
    suspend fun getReasons(): Response<JsonObject>

    /** 举报帖子 */
    @POST("api/v1/report/post")
    suspend fun reportPost(
        @Body body: ReportPostRequest
    ): Response<JsonObject>

    /** 举报评论 */
    @POST("api/v1/report/comment")
    suspend fun reportComment(
        @Body body: ReportCommentRequest
    ): Response<JsonObject>
}
