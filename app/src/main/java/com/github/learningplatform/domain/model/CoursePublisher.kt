package com.github.learningplatform.domain.model

/**
 * 课程发布者（后端 `GET /api/v1/user/publicProfile?userId=` + `/api/v1/course/list?authorId=` 的 total）。
 *
 * 全部字段来自后端公开资料，客户端不再写死「平台讲师团」这类演示数据。
 */
data class CoursePublisher(
    val userId: Long = 0,
    /** 昵称（publicProfile.userName，兜底用课程详情里的 authorName） */
    val name: String = "",
    /** 头像地址（可能为空，UI 回退首字母） */
    val avatarUrl: String = "",
    /** 个人简介 */
    val bio: String = "",
    val fansCount: Int = 0,
    /** 该作者已发布且审核通过的课程数（course/list?authorId= 的 total） */
    val courseCount: Int = 0,
    val isFollowing: Boolean = false,
    /** 发布者是不是当前登录用户（是则不显示关注按钮） */
    val isSelf: Boolean = false
)
