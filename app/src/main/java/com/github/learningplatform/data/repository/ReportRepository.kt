package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.listOf
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.remote.ReportApi
import com.github.learningplatform.data.remote.dto.ReportCommentRequest
import com.github.learningplatform.data.remote.dto.ReportPostRequest
import com.github.learningplatform.data.remote.dto.ReportReasonDto
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

/** 举报仓库：原因字典 + 帖子/评论举报。 */
@Singleton
class ReportRepository @Inject constructor(
    private val reportApi: ReportApi
) {

    /**
     * 拉取举报原因字典。
     *
     * 后端返回 `{code:0,msg:"操作成功",reasons:[{code,label}]}`，
     * 原因**不在 `data` 下**，不能走 `payload()`。
     */
    suspend fun getReasons(): List<ReportReasonDto> {
        val body = reportApi.getReasons().okBody()
        return body.listOf("reasons")
            .mapNotNull { it as? JsonObject }
            .map { item ->
                ReportReasonDto(
                    code = item.str("code"),
                    label = item.str("label")
                )
            }
            .filter { it.code.isNotBlank() && it.label.isNotBlank() }
    }

    /**
     * 举报帖子。
     *
     * @return 服务端提示文案，成功时通常为「举报已提交，我们会尽快处理」
     */
    suspend fun reportPost(postId: Long, reasonCode: String, detail: String): String {
        val body = reportApi.reportPost(
            ReportPostRequest(
                postId = postId.toString(),
                reasonCode = reasonCode,
                detail = detail
            )
        ).okBody()
        return body.str("msg").ifBlank { "举报已提交" }
    }

    /**
     * 举报评论。
     *
     * @return 服务端提示文案
     */
    suspend fun reportComment(commentId: Long, reasonCode: String, detail: String): String {
        val body = reportApi.reportComment(
            ReportCommentRequest(
                commentId = commentId.toString(),
                reasonCode = reasonCode,
                detail = detail
            )
        ).okBody()
        return body.str("msg").ifBlank { "举报已提交" }
    }
}
