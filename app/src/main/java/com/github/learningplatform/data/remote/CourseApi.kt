package com.github.learningplatform.data.remote

import com.github.learningplatform.core.network.RawTableData
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.data.remote.dto.TableDataInfo
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 课程模块 APP 端 ApiV1 接口。
 */
interface CourseApi {

    /**
     * 课程列表（分页）
     * @param courseName 课程名称（模糊搜索）
     * @param categoryId 分类ID
     * @param authorId 课程作者用户ID（后端 learning_course.author_id），「我的课程」用它过滤
     * @param sortBy 排序：likeCount / createTime / avgScore
     * @param pageNum 页码
     * @param pageSize 每页数量
     */
    @GET("api/v1/course/list")
    suspend fun getCourseList(
        @Query("courseName") courseName: String? = null,
        @Query("categoryId") categoryId: Long? = null,
        @Query("authorId") authorId: Long? = null,
        @Query("sortBy") sortBy: String? = null,
        @Query("pageNum") pageNum: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): Response<TableDataInfo<CourseDto>>

    /**
     * 课程详情（对齐后端 `GET /api/v1/course/{courseId}`）。
     *
     * 返回 `{code, msg, data:{course, chapters:[{...,videos:[]}], videos:[]}}`：
     *  - course  课程本体（含 viewCount / avgScore / likeCount 等计数）
     *  - chapters 章节，每章带自己的 videos
     *  - videos  没有归属章节的课时
     *
     * 用 JsonObject 接而不是固定 DTO：后端给的是带 RuoYi 审计字段的完整实体，
     * 手写映射可以只取需要的字段，避免字段增删直接反序列化失败。
     */
    @GET("api/v1/course/{courseId}")
    suspend fun getCourseDetail(
        @Path("courseId") courseId: Long
    ): Response<JsonObject>

    /**
     * 我的课程订单（对齐后端 `GET /api/v1/mall/course/order/list`，Token 认证）。
     *
     * 后端只返回当前登录用户的课程订单，字段来自统一订单表 learning_shop_order：
     * orderNo / productName / coverUrl / payAmount / paymentMethod / createTime / orderStatus。
     * 用 JsonObject 接，避免后端字段增删导致反序列化失败。
     */
    @GET("api/v1/mall/course/order/list")
    suspend fun getCourseOrders(
        @Query("pageNum") pageNum: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): Response<RawTableData>

    /** 免费课程加入（后端 `POST /api/v1/course/{courseId}/join`），付费课程后端会拒绝 */
    @POST("api/v1/course/{courseId}/join")
    suspend fun joinCourse(
        @Path("courseId") courseId: Long
    ): Response<JsonObject>

    /** 我的课程（已购/已加入）：`GET /api/v1/course/my` */
    @GET("api/v1/course/my")
    suspend fun getMyCourses(
        @Query("pageNum") pageNum: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): Response<RawTableData>

    /** 课程下单：`POST /api/v1/mall/course/order/create`，body `{courseId}`，返回 orderId / payAmount */
    @POST("api/v1/mall/course/order/create")
    suspend fun createCourseOrder(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 模拟支付：`POST /api/v1/mall/course/order/mock-pay`，body `{orderId}` */
    @POST("api/v1/mall/course/order/mock-pay")
    suspend fun mockPayCourseOrder(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 取消订单：`POST /api/v1/mall/course/order/cancel`，body `{orderId}` */
    @POST("api/v1/mall/course/order/cancel")
    suspend fun cancelCourseOrder(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 订单详情：`GET /api/v1/mall/course/order/detail?orderId=` */
    @GET("api/v1/mall/course/order/detail")
    suspend fun getCourseOrderDetail(
        @Query("orderId") orderId: Long
    ): Response<JsonObject>

    // ---------------- 课程购物车 ----------------

    /** 购物车列表：`GET /api/v1/mall/course/cart/list` */
    @GET("api/v1/mall/course/cart/list")
    suspend fun getCourseCart(): Response<JsonObject>

    /** 加入购物车：`POST /api/v1/mall/course/cart/add`，body `{courseId}` */
    @POST("api/v1/mall/course/cart/add")
    suspend fun addCourseToCart(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 移出购物车：`POST /api/v1/mall/course/cart/remove`，body `{courseId}` */
    @POST("api/v1/mall/course/cart/remove")
    suspend fun removeCourseFromCart(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 清空购物车：`POST /api/v1/mall/course/cart/clear` */
    @POST("api/v1/mall/course/cart/clear")
    suspend fun clearCourseCart(): Response<JsonObject>

    /** 订单确认页：`POST /api/v1/mall/course/cart/confirm`，body `{courseIds}`；只校验不写库 */
    @POST("api/v1/mall/course/cart/confirm")
    suspend fun confirmCourseCart(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 批量结算：`POST /api/v1/mall/course/cart/checkout`，body `{courseIds}` */
    @POST("api/v1/mall/course/cart/checkout")
    suspend fun checkoutCourseCart(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 批次模拟支付：`POST /api/v1/mall/course/cart/mock-pay`，body `{payBatchNo}` */
    @POST("api/v1/mall/course/cart/mock-pay")
    suspend fun mockPayCourseCart(
        @Body body: JsonObject
    ): Response<JsonObject>

    /** 退出课程（免费/已加入）：`POST /api/v1/course/{courseId}/quit` */
    @POST("api/v1/course/{courseId}/quit")
    suspend fun quitCourse(
        @Path("courseId") courseId: Long
    ): Response<JsonObject>
}