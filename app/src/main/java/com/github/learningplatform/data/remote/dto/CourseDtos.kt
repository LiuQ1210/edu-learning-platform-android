package com.github.learningplatform.data.remote.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

// ---------------------------------------------------------------------------
// 课程视频模块 DTO（接口文档 v3.0 第六章）
// 注意：v3 为 course + course_chapter + course_lesson 三层结构
// ---------------------------------------------------------------------------

/** 课程列表项（对应后端 learning_course 表） */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class CourseDto(
    // 后端实际字段
    val courseId: Long = 0,
    val courseName: String = "",
    val categoryId: Long = 0,
    val coverUrl: String = "",
    val intro: String = "",
    val likeCount: Int = 0,
    val favoriteCount: Int = 0,
    val commentCount: Int = 0,
    val ratingCount: Int = 0,
    val ratingScore: Int = 0,
    val status: String = "0",
    val categoryName: String = "",
    val avgScore: Double? = null,
    /** 后端 createTime：yyyy-MM-dd HH:mm:ss，「最新」排序与卡片日期都用它 */
    val createTime: String = "",
    /** 管理端发布人（RuoYi create_by），仅作展示兜底，不能用来判断归属 */
    val createBy: String = "",
    /**
     * 课程作者用户ID（后端 learning_course.author_id）。
     *
     * 「我的课程」以它为准：/api/v1/course/list?authorId= 由后端过滤，
     * 比按 createBy 比登录名可靠（createBy 只是创建人账号，老课程全是 admin）。
     */
    val authorId: Long = 0,
    /** 课程作者昵称（后端子查询 sys_user.user_name） */
    val authorName: String = "",
    /** 课程价格（后端 learning_course.price，单位元）；0 表示不收钱 */
    val price: Double = 0.0,
    /** 是否免费：1 是 0 否（后端 learning_course.is_free） */
    val isFree: Int = 0,
    /** 后端 updateTime：yyyy-MM-dd HH:mm:ss */
    val updateTime: String = "",
    // 前端兼容字段（UI 还在用，后续慢慢替换）
    val title: String = courseName,
    val videoType: Int = 1,
    val duration: Int = 0,
    val instructorName: String = "",
    val averageScore: Double = avgScore ?: 0.0,
    val studentCount: Int = 0,
    /**
     * 观看人数。
     *
     * 用可空类型区分两种状态：
     *  - null  = 后端根本没返回这个字段（别在 UI 上硬写「0 人观看」）
     *  - 0     = 后端返回了，确实是 0
     *
     * 字段名后端还没最终确定，[JsonNames] 让 viewCount / studentCount / learnCount / playCount
     * 都能反序列化到这一个属性上，避免接口命名一变客户端就显示不出来。
     */
    @JsonNames("studentCount", "learnCount", "playCount")
    val viewCount: Int? = null,
    val shareCount: Int = 0
)

/**
 * 课程订单（后端 `GET /api/v1/mall/course/order/list`，统一订单表 learning_shop_order）。
 *
 * 后端只返回当前登录用户的订单，字段与 [com.ruoyi.shopping.domain.ShopOrder] 对应。
 */
@Serializable
data class CourseOrderDto(
    val orderId: Long = 0,
    val orderNo: String = "",
    val courseId: Long = 0,
    val title: String = "",
    val coverUrl: String = "",
    /** 课程作者昵称（下单时写入 seller_name，来自 learning_course.author_name） */
    val sellerName: String = "",
    /** 后端 payAmount（decimal），0 表示免费课 */
    val payAmount: Double = 0.0,
    /** MOCK / WECHAT / ALIPAY 等，后端目前只有 MOCK */
    val paymentMethod: String = "",
    /** 多课合并结算批次号；单课旧订单为 null/空 */
    val payBatchNo: String = "",
    val createdAt: String = "",
    /** PAID / PENDING_PAYMENT / CANCELLED / COMPLETED */
    val status: String = "",
    val statusText: String = ""
)

/** 6.2 课程详情（后端 GET /api/v1/course/{courseId} 映射结果） */@Serializable
data class CourseDetailDto(
    val courseId: Long,
    val title: String = "",
    val coverUrl: String = "",
    val videoType: Int = 1,
    val description: String = "",
    val instructorName: String = "",
    val duration: Int = 0,
    val totalLessons: Int = 0,
    val averageScore: Double = 0.0,
    val ratingCount: Int = 0,
    /** 学习中的人数：后端暂无该字段，保留兼容 */
    val studentCount: Int = 0,
    val viewCount: Int = 0,
    val likeCount: Int = 0,
    val favoriteCount: Int = 0,
    val commentCount: Int = 0,
    /** 分类名，例如 redis / java */
    val categoryName: String = "",
    /** 是否免费：1是 0否 */
    val isFree: Int = 0,
    /** 课程价格（后端 learning_course.price，单位元） */
    val price: Double = 0.0,
    /** 课程作者用户ID（后端 author_id），发布者卡片按它取公开资料 */
    val authorId: Long = 0,
    /** 课程作者昵称（后端 author_name 子查询） */
    val authorName: String = "",
    val isJoined: Boolean = false,
    /**
     * 当前用户是否已把该课程加入购物车（后端 `course.inCart`）。
     *
     * null = 老后端没返回该字段，此时由 ViewModel 回读购物车列表兜底；
     * false/true = 新后端明确给出的加购态，详情页直接使用，不再多发一次请求。
     */
    val inCart: Boolean? = null,
    /**
     * 后端计算出的全课锁定态。
     *
     * null = 老后端没返回该字段，UI 回退到「免费/已加入」判断；
     * true = 付费未购买，后端已把全部章节的 videoUrl 置空；
     * false = 免费、已购/已加入、作者或管理员，可看全部视频。
     */
    val videoLocked: Boolean? = null,
    val chapters: List<CourseChapterDto> = emptyList(),
    /** 不属于任何章节的课时（后端 data.videos），与 chapters 合并展示 */
    val lessons: List<CourseLessonDto> = emptyList()
)

@Serializable
data class CourseChapterDto(
    val chapterId: Long,
    val title: String = "",
    val lessons: List<CourseLessonDto> = emptyList()
)

@Serializable
data class CourseLessonDto(
    val lessonId: Long,
    val title: String = "",
    val duration: Int = 0,
    /**
     * 播放地址（后端 `learning_course_video.video_url`）。
     *
     * 文档 6.3 的播放凭证接口后端没有实现，课程视频的真实地址就随 6.2 详情下发，
     * 可能是 OSS 直链，也可能是 `/profile/upload/xxx.mp4` 这种相对路径，
     * 统一在 Repository 里用 [com.github.learningplatform.core.network.ImageUrl] 补全。
     */
    val videoUrl: String = "",
    val isFree: Int = 0,
    /** 转码状态：1成功 */
    val transcodeStatus: Int = 1,
    val progressSeconds: Int = 0,
    val isFinished: Int = 0
)

/** 6.3 播放凭证（VOD 限时签名 URL + 动态水印） */
@Serializable
data class PlayInfoDto(
    val courseId: Long = 0,
    val lessonId: Long = 0,
    val playUrl: String = "",
    val expireTime: Long = 0,
    val watermarkText: String = "",
    val duration: Int = 0
)

/** 6.5 课程评分提交结果（0.5-5.0 分由后端四舍五入为整数星级） */
@Serializable
data class RatingResultDto(
    val averageScore: Double = 0.0,
    val ratingCount: Int = 0
)

/** 6.5 课程评分列表项 */
@Serializable
data class RatingDto(
    val userId: Long = 0,
    val userName: String = "",
    val userAvatar: String = "",
    val score: Double = 0.0,
    val comment: String = "",
    val createTime: String = ""
)