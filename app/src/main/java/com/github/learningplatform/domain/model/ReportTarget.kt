package com.github.learningplatform.domain.model

/**
 * 一次举报的目标。
 *
 * 帖子与评论共用一套举报弹窗，用 [Type] 区分提交到哪个后端接口；
 * [preview] 只用于弹窗里回显「举报的是哪条内容」，不参与请求。
 */
data class ReportTarget(
    val type: Type,
    val id: Long,
    val preview: String = ""
) {
    enum class Type { POST, COMMENT }

    val typeLabel: String
        get() = when (type) {
            Type.POST -> "帖子"
            Type.COMMENT -> "评论"
        }

    companion object {
        fun post(id: Long, title: String): ReportTarget =
            ReportTarget(Type.POST, id, title.trim())

        fun comment(id: Long, content: String): ReportTarget =
            ReportTarget(Type.COMMENT, id, content.trim())
    }
}
