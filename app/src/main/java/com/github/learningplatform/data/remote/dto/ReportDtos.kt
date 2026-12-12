package com.github.learningplatform.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * 举报原因（后端 `GET /api/v1/report/reasons` 的 `reasons` 项）。
 *
 * 后端把原因字典作为**字典项**下发，客户端不硬编码原因文案：
 * 以后台新增/调整原因时，App 不需要跟着发版。
 */
@Serializable
data class ReportReasonDto(
    val code: String = "",
    val label: String = ""
)

/**
 * 举报帖子请求体（后端 `POST /api/v1/report/post`）。
 *
 * 注意：后端 Controller 用 `Map<String, String>` 接收，因此 id 也按字符串发送，
 * 与真实接口联调结果保持一致（OpenAPI 上标注的 query 参数不会被该接口读取）。
 */
@Serializable
data class ReportPostRequest(
    val postId: String,
    val reasonCode: String,
    val detail: String
)

/** 举报评论请求体（后端 `POST /api/v1/report/comment`），字段与帖子举报同构。 */
@Serializable
data class ReportCommentRequest(
    val commentId: String,
    val reasonCode: String,
    val detail: String
)
