package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.core.network.ImageUrl
import com.github.learningplatform.core.network.bool
import com.github.learningplatform.core.network.double
import com.github.learningplatform.core.network.int
import com.github.learningplatform.core.network.long
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.okTable
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.local.CacheKeys
import com.github.learningplatform.data.local.CacheStore
import com.github.learningplatform.data.local.CacheTtl
import com.github.learningplatform.data.local.cachedObject
import com.github.learningplatform.data.remote.CourseApi
import com.github.learningplatform.data.remote.dto.CourseChapterDto
import com.github.learningplatform.data.remote.dto.CourseDetailDto
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.data.remote.dto.CourseLessonDto
import com.github.learningplatform.data.remote.dto.CourseOrderDto
import com.github.learningplatform.data.remote.dto.PageData
import com.github.learningplatform.data.remote.dto.PlayInfoDto
import com.github.learningplatform.data.remote.dto.TableDataInfo
import com.github.learningplatform.domain.model.CartCheckout
import com.github.learningplatform.domain.model.CartCheckoutOrder
import com.github.learningplatform.domain.model.CartConfirm
import com.github.learningplatform.domain.model.CartConfirmItem
import com.github.learningplatform.domain.model.CartPaymentMethod
import com.github.learningplatform.domain.model.CartPaymentResult
import com.github.learningplatform.domain.model.CourseCart
import com.github.learningplatform.domain.model.CourseCartItem
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/** 课程仓库（对接后端 ApiV1 接口） */
@Singleton
class CourseRepository @Inject constructor(
    private val courseApi: CourseApi,
    private val cache: CacheStore
) {

    /**
     * 课程列表
     * @param categoryId 分类ID
     * @param authorId 课程作者用户ID（后端 author_id），「我的课程」按它过滤
     * @param videoType 视频类型（兼容旧参数，后端暂不支持）
     * @param sort 排序（兼容旧参数：1最新 2最热 3评分，后端用 sortBy）
     * @param sortBy 排序：likeCount / createTime / avgScore
     * @param forceRefresh 下拉刷新传 true
     */
    suspend fun getCourses(
        pageNum: Int = 1,
        pageSize: Int = 20,
        categoryId: Long? = null,
        authorId: Long? = null,
        videoType: Int? = null,
        sort: Int? = null,
        sortBy: String? = null,
        forceRefresh: Boolean = false
    ): PageData<CourseDto> {
        // 兼容旧参数：把 sort（1最新 2最热 3评分）转成 sortBy
        val actualSortBy = sortBy ?: when (sort) {
            2 -> "likeCount"
            3 -> "avgScore"
            else -> "createTime"
        }

        // 只缓存第 1 页；翻页直接走网络
        if (pageNum != 1) {
            return fetchCourseList(pageNum, pageSize, categoryId, authorId, actualSortBy)
        }

        if (forceRefresh) cache.invalidateModule(MODULE)

        val key = CacheKeys.page(
            module = MODULE,
            "categoryId" to categoryId,
            "authorId" to authorId,
            "sortBy" to actualSortBy,
            "size" to pageSize
        )

        return cache.cachedObject(
            key = key,
            ttlMillis = CacheTtl.MEDIUM
        ) {
            fetchCourseList(pageNum, pageSize, categoryId, authorId, actualSortBy)
        }
    }

    private suspend fun fetchCourseList(
        pageNum: Int,
        pageSize: Int,
        categoryId: Long?,
        authorId: Long?,
        sortBy: String?
    ): PageData<CourseDto> {
        val response = courseApi.getCourseList(
            pageNum = pageNum,
            pageSize = pageSize,
            categoryId = categoryId,
            authorId = authorId,
            sortBy = sortBy
        )
        if (!response.isSuccessful) {
            throw ApiException(response.code(), "HTTP错误: ${response.code()} ${response.message()}")
        }
        val body = response.body() ?: throw ApiException(-1, "响应体为空")
        if (body.code != 0) {
            throw ApiException(body.code, body.msg)
        }
        return PageData(total = body.total, list = body.rows)
    }

    /**
     * 我的课程订单（后端 `GET /api/v1/mall/course/order/list`，Token 认证）。
     *
     * 后端只返回当前登录用户的订单，这里把统一订单表字段映射成 [CourseOrderDto]。
     * 订单为空是正常状态（新账号没买过课），不抛异常。
     */
    suspend fun getCourseOrders(
        pageNum: Int = 1,
        pageSize: Int = 50
    ): PageData<CourseOrderDto> {
        val table = courseApi.getCourseOrders(pageNum, pageSize).okTable()
        return PageData(
            total = table.total,
            list = table.rows.map { it.toCourseOrderDto() }
        )
    }

    /** 单笔订单详情：老订单列表若没回 payBatchNo，用它补齐批次号。 */
    suspend fun getCourseOrderDetail(orderId: Long): CourseOrderDto {
        if (orderId <= 0) throw ApiException(-1, "订单ID不合法")
        return courseApi.getCourseOrderDetail(orderId).okBody().payload().toCourseOrderDto()
    }

    private fun JsonObject.toCourseOrderDto(): CourseOrderDto = CourseOrderDto(
        orderId = long("orderId"),
        orderNo = str("orderNo"),
        courseId = long("productId").takeIf { it > 0 } ?: long("courseId"),
        title = str("productName").ifBlank { str("courseName") },
        coverUrl = str("coverUrl"),
        sellerName = str("sellerName"),
        payAmount = double("payAmount"),
        paymentMethod = str("paymentMethod"),
        payBatchNo = str("payBatchNo"),
        createdAt = str("createTime"),
        status = str("orderStatus"),
        statusText = str("orderStatusText")
    )

    /** 免费课程加入（后端 `POST /api/v1/course/{courseId}/join`），付费课程由后端返回「请先下单」 */
    suspend fun joinCourse(courseId: Long) {
        courseApi.joinCourse(courseId).okBody()
    }

    /**
     * 我的课程（已购/已加入）：`GET /api/v1/course/my`。
     *
     * 与 [getCourses] 的「按作者查我发布的课」是两回事，这里是买过/加过的课。
     */
    suspend fun getMyLearningCourses(
        pageNum: Int = 1,
        pageSize: Int = 50
    ): PageData<CourseDto> {
        val table = courseApi.getMyCourses(pageNum, pageSize).okTable()
        return PageData(
            total = table.total,
            list = table.rows.map { row ->
                CourseDto(
                    courseId = row.long("courseId"),
                    courseName = row.str("courseName"),
                    categoryId = row.long("categoryId"),
                    coverUrl = row.str("coverUrl"),
                    intro = row.str("intro"),
                    categoryName = row.str("categoryName"),
                    ratingCount = row.int("ratingCount"),
                    status = row.str("status"),
                    createTime = row.str("createTime"),
                    authorId = row.long("authorId"),
                    authorName = row.str("authorName"),
                    price = row.double("price"),
                    isFree = row.int("isFree"),
                    viewCount = row.int("viewCount")
                )
            }
        )
    }

    /** 下单结果：后端 `create` 返回的 orderId / orderNo / payAmount */
    data class PurchaseResult(
        val orderId: Long,
        val orderNo: String,
        val payAmount: Double
    )

    /**
     * 购买课程：先 `order/create` 下单，再 `order/mock-pay` 走模拟支付。
     *
     * 后端支付通道目前只有 MOCK（`mall.pay.mode=mock`），真实支付接入后这里换成收银台即可。
     * 下单/支付失败直接抛 [ApiException]，由页面提示（例如免费课程会返回「免费课程请直接加入」）。
     */
    suspend fun purchaseCourse(courseId: Long): PurchaseResult {
        val created = courseApi.createCourseOrder(
            buildJsonObject { put("courseId", courseId) }
        ).okBody()
        val orderId = created.long("orderId")
        val orderNo = created.str("orderNo")
        val payAmount = created.double("payAmount")
        if (orderId <= 0) throw ApiException(-1, "下单失败，请稍后重试")

        // 模拟支付：后端把订单置为 PAID 并写入选课关系（之后详情 isJoined=true）
        courseApi.mockPayCourseOrder(
            buildJsonObject { put("orderId", orderId) }
        ).okBody()

        return PurchaseResult(orderId = orderId, orderNo = orderNo, payAmount = payAmount)
    }

    /**
     * 解锁课程：后端把免费课与付费课分成两个接口，客户端按课程真实标识分流。
     *
     *  - 免费课（isFree=1 或 price<=0）→ `course/{id}/join`
     *  - 付费课 → [purchaseCourse]（下单 + 模拟支付）
     *
     * @return 付费课返回订单信息；免费课返回 null
     */
    suspend fun unlockCourse(courseId: Long, isFree: Boolean): PurchaseResult? =
        if (isFree) {
            joinCourse(courseId)
            null
        } else {
            purchaseCourse(courseId)
        }

    /** 取消未支付订单 */
    suspend fun cancelCourseOrder(orderId: Long) {
        courseApi.cancelCourseOrder(
            buildJsonObject { put("orderId", orderId) }
        ).okBody()
    }

    /** 单课待支付订单支付；重复支付由后端按幂等返回。 */
    suspend fun payCourseOrder(orderId: Long) {
        if (orderId <= 0) throw ApiException(-1, "订单ID不合法")
        courseApi.mockPayCourseOrder(
            buildJsonObject { put("orderId", orderId) }
        ).okBody()
    }

    // ---------------------------------------------------------------- 购物车

    /** 购物车列表；字段缺失按「有效」兜底，避免一个字段改动整页报错。 */
    suspend fun getCourseCart(): CourseCart {
        val data = courseApi.getCourseCart().okBody().payload()
        val items = (data["items"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.map { row ->
                CourseCartItem(
                    courseId = row.long("courseId"),
                    title = row.str("courseName").ifBlank { row.str("title") },
                    coverUrl = row.str("coverUrl").ifBlank { row.str("cover") },
                    price = row.double("price"),
                    valid = row.bool("valid", row.bool("available", true)),
                    invalidReason = row.str("invalidReason").ifBlank { row.str("reason") }
                )
            }
            .orEmpty()
        val total = data.double("totalAmount")
            .takeIf { it > 0 || items.none { item -> item.valid } }
            ?: items.filter { it.valid }.sumOf { it.price }
        return CourseCart(
            items = items,
            count = data.int("count", items.size),
            validCount = data.int("validCount", items.count { it.valid }),
            totalAmount = total
        )
    }

    /** 加入购物车；后端对重复加购幂等。 */
    suspend fun addCourseToCart(courseId: Long) {
        courseApi.addCourseToCart(
            buildJsonObject { put("courseId", courseId) }
        ).okBody()
    }

    /** 移出购物车；后端幂等，不存在也返回成功。 */
    suspend fun removeCourseFromCart(courseId: Long) {
        courseApi.removeCourseFromCart(
            buildJsonObject { put("courseId", courseId) }
        ).okBody()
    }

    /**
     * 支付成功后把已购课程移出购物车。
     *
     * 后端 `cart/mock-pay`（以及单课 `order/mock-pay`）目前只发课程权益，
     * 不保证删除购物车条目，导致「付完钱回到购物车课程还在」。所以客户端主动
     * 逐门调用 `cart/remove`（后端幂等）：
     *  - 单门失败只影响它自己，购物车页加载时还会按失效原因再兜底清理一次；
     *  - 清理失败不能反过来影响已经成功的支付，异常在这里吞掉。
     */
    suspend fun removeCoursesFromCart(courseIds: List<Long>) {
        courseIds.filter { it > 0 }.distinct().forEach { courseId ->
            try {
                removeCourseFromCart(courseId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 忽略：购物车残留不影响支付结果
            }
        }
    }

    suspend fun clearCourseCart() {
        courseApi.clearCourseCart().okBody()
    }

    /**
     * 订单确认页数据：`POST /mall/course/cart/confirm`。
     *
     * 只校验课程当前是否可购买并计算金额，不生成订单；课程下架、未审核、
     * 免费课、本人课程、已拥有都会由后端直接返回业务错误。
     */
    suspend fun confirmCourseCart(courseIds: List<Long>): CartConfirm {
        val ids = courseIds.distinct()
        if (ids.isEmpty()) throw ApiException(-1, "请选择课程")
        val data = courseApi.confirmCourseCart(
            buildJsonObject {
                put("courseIds", JsonArray(ids.map { JsonPrimitive(it) }))
            }
        ).okBody().payload()

        val items = (data["items"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.map { row ->
                CartConfirmItem(
                    courseId = row.long("courseId"),
                    title = row.str("courseName").ifBlank {
                        row.str("title").ifBlank { "课程 #${row.long("courseId")}" }
                    },
                    coverUrl = row.str("coverUrl"),
                    price = row.double("price"),
                    authorId = row.long("authorId"),
                    authorName = row.str("authorName")
                )
            }
            .orEmpty()

        val methods = (data["paymentMethods"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.map { row ->
                CartPaymentMethod(
                    code = row.str("code"),
                    name = row.str("name").ifBlank { row.str("code") },
                    enabled = row.bool("enabled", true),
                    description = row.str("description")
                )
            }
            .orEmpty()

        return CartConfirm(
            orderType = data.str("orderType"),
            currency = data.str("currency").ifBlank { "CNY" },
            items = items,
            count = data.int("count", items.size),
            totalAmount = data.double("totalAmount"),
            discountAmount = data.double("discountAmount"),
            payAmount = data.double("payAmount").takeIf { data.containsKey("payAmount") }
                ?: data.double("totalAmount"),
            hasPendingOrder = data.bool("hasPendingOrder"),
            pendingOrderCount = data.int("pendingOrderCount"),
            payMode = data.str("payMode"),
            mockPayEnabled = data.bool("mockPayEnabled", data.str("payMode") == "mock"),
            paymentMethods = methods
        )
    }

    /** 批量结算：只创建订单，不支付。 */
    suspend fun checkoutCourseCart(courseIds: List<Long>): CartCheckout {
        val ids = courseIds.distinct()
        if (ids.isEmpty()) throw ApiException(-1, "请选择课程")
        val data = courseApi.checkoutCourseCart(
            buildJsonObject {
                put("courseIds", JsonArray(ids.map { JsonPrimitive(it) }))
            }
        ).okBody().payload()
        return CartCheckout(
            payBatchNo = data.str("payBatchNo").ifBlank { data.str("batchNo") },
            totalAmount = data.double("totalAmount"),
            orders = parseCheckoutOrders(data)
        )
    }

    /** 批次模拟支付：服务端整批置 PAID、逐课发权益。 */
    suspend fun payCourseCart(payBatchNo: String): CartPaymentResult {
        if (payBatchNo.isBlank()) throw ApiException(-1, "结算批次不存在")
        val data = courseApi.mockPayCourseCart(
            buildJsonObject { put("payBatchNo", payBatchNo) }
        ).okBody().payload()
        return CartPaymentResult(
            payBatchNo = data.str("payBatchNo").ifBlank { payBatchNo },
            alreadyPaid = data.bool("alreadyPaid"),
            orders = parseCheckoutOrders(data)
        )
    }

    private fun parseCheckoutOrders(data: JsonObject): List<CartCheckoutOrder> =
        ((data["orders"] ?: data["orderList"]) as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.map { row ->
                val id = row.long("courseId")
                CartCheckoutOrder(
                    orderId = row.long("orderId").takeIf { it > 0 } ?: row.long("id"),
                    orderNo = row.str("orderNo"),
                    courseId = id,
                    title = row.str("courseName").ifBlank {
                        row.str("productName").ifBlank { if (id > 0) "课程 #$id" else "课程" }
                    },
                    payAmount = row.double("payAmount")
                )
            }
            .orEmpty()

    /** 退出免费/已加入课程；付费已购课后端会拒绝。 */
    suspend fun quitCourse(courseId: Long) {
        courseApi.quitCourse(courseId).okBody()
    }

    /**
     * 课程详情（后端 `GET /api/v1/course/{courseId}`）。
     *
     * 后端返回 `{code, msg, data:{ course, chapters:[{...,videos:[]}], videos:[] }}`，
     * 这里映射成 UI 使用的 [CourseDetailDto]：
     *  - course      → 标题 / 封面 / 简介 / 各类计数
     *  - chapters    → 章节，每章的视频作为 lessons
     *  - data.videos → 不属于任何章节的课时，单独放进 lessons
     *
     * 失败时直接抛给上层（详情页有 ErrorState + 重试），不再静默用样例数据。
     */
    suspend fun getCourseDetail(
        courseId: Long,
        forceRefresh: Boolean = false
    ): CourseDetailDto {
        val data = courseApi.getCourseDetail(courseId).okBody().payload()
        val course = data["course"] as? JsonObject
            ?: throw ApiException(-1, "课程不存在或已下架")

        fun JsonObject.toLesson(): CourseLessonDto = CourseLessonDto(
            lessonId = long("videoId"),
            title = str("videoTitle"),
            // 后端 learning_course_video 没有 duration 字段，暂时取 0，UI 显示「--:--」
            duration = int("duration"),
            // 播放地址随详情一起下发（后端没实现 6.3 play-info）。
            // 存的是 OSS 直链时原样返回，是 /profile/upload/... 时按 BASE_URL 补全。
            videoUrl = ImageUrl.resolve(str("videoUrl"))
        )

        val chapters = (data["chapters"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.map { chapter ->
                CourseChapterDto(
                    chapterId = chapter.long("chapterId"),
                    title = chapter.str("chapterTitle"),
                    lessons = (chapter["videos"] as? JsonArray)
                        ?.mapNotNull { it as? JsonObject }
                        ?.map { it.toLesson() }
                        .orEmpty()
                )
            }
            .orEmpty()

        val looseLessons = (data["videos"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.map { it.toLesson() }
            .orEmpty()

        return CourseDetailDto(
            courseId = course.long("courseId"),
            title = course.str("courseName"),
            coverUrl = course.str("coverUrl"),
            // 有章节或独立课时都按「长视频课程」处理，否则视为短视频
            videoType = if (chapters.isEmpty() && looseLessons.isEmpty()) 1 else 2,
            description = course.str("intro"),
            totalLessons = chapters.sumOf { it.lessons.size } + looseLessons.size,
            averageScore = course.double("avgScore"),
            ratingCount = course.int("ratingCount"),
            viewCount = course.int("viewCount"),
            likeCount = course.int("likeCount"),
            favoriteCount = course.int("favoriteCount"),
            commentCount = course.int("commentCount"),
            categoryName = course.str("categoryName"),
            // 价格与免费标识一律取后端：前端不再按 courseId 猜价格
            isFree = course.int("isFree"),
            price = course.double("price"),
            // 发布者：authorId 取公开资料，authorName 作为兜底展示
            authorId = course.long("authorId"),
            authorName = course.str("authorName"),
            isJoined = course.bool("isJoined"),
            // 详情接口已返回 course.inCart（当前用户是否已加购）。
            // 保留 null 兼容老后端：没有该字段时由 ViewModel 回读 cart/list 兜底。
            inCart = (course["inCart"] as? JsonPrimitive)?.booleanOrNull,
            // 老后端可能没有该字段：保留 null，让 UI 走旧判断；新后端 true/false 为准
            videoLocked = course["videoLocked"]?.let {
                (it as? JsonPrimitive)?.booleanOrNull
            },
            chapters = chapters,
            lessons = looseLessons
        )
    }

    /**
     * 课程播放地址（文档 6.3 的播放凭证）。
     *
     * 后端**没有**实现 `GET /api/v1/courses/{courseId}/play-info`，但课程视频的真实
     * 地址一直随 6.2 详情下发（`chapters[].videos[].videoUrl`，来自
     * `learning_course_video.video_url`）。所以这里不调独立接口，直接把详情里的
     * [CourseLessonDto.videoUrl] 组装成 [PlayInfoDto]，和短视频模块「地址就在列表
     * 数据里」的做法保持一致。
     *
     * 之前这里返回写死的样例数据（一条公开测试流），源站下线后**整门课都播不了**：
     * 与用户选哪门课、哪一节无关，播放器一律报 404。不要再回退到任何假地址。
     *
     * 视频是 OSS 直链（实测 206 + Range，可拖动进度条）；签名 URL / 动态水印等 VOD
     * 能力等后端补上 6.3 后，只需替换本方法的实现，UI 与 DTO 都不用动。
     */
    suspend fun getPlayInfo(courseId: Long, lessonId: Long? = null): PlayInfoDto =
        playInfoOf(getCourseDetail(courseId), lessonId)

    /**
     * 从**已经取到的**课程详情里挑出目标课时的播放地址。
     *
     * 播放页本来就要拉详情拿标题，用这个重载可以避免为了一个地址再请求一遍。
     *
     * @param lessonId 长视频传小节 ID；短视频课程（无章节）传 null，取第一条有地址的课时
     * @throws ApiException 课时不存在、或后端没给该课时传视频 —— 宁可报错也不播别的
     */
    fun playInfoOf(detail: CourseDetailDto, lessonId: Long?): PlayInfoDto {
        val lessons = detail.chapters.flatMap { it.lessons } + detail.lessons
        val target = if (lessonId != null) {
            lessons.firstOrNull { it.lessonId == lessonId }
                ?: throw ApiException(-1, "课时不存在或已删除")
        } else {
            lessons.firstOrNull { it.videoUrl.isNotBlank() }
                ?: throw ApiException(-1, "该课程暂未上传视频")
        }
        if (target.videoUrl.isBlank()) {
            throw ApiException(-1, "「${target.title.ifBlank { "该课时" }}」还没有上传视频")
        }
        return PlayInfoDto(
            courseId = detail.courseId,
            lessonId = target.lessonId,
            playUrl = target.videoUrl,
            // 直链没有有效期，也不做动态水印；字段保留，等 6.3 接 VOD 后填真实值
            expireTime = 0,
            watermarkText = "",
            duration = target.duration
        )
    }

    private companion object {
        const val MODULE = "course_list"
    }
}
