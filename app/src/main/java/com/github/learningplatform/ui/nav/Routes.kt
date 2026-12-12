package com.github.learningplatform.ui.nav

/**
 * 全局路由表。
 *
 * 结构分三块：
 *  1) 认证流   —— 独立 NavHost 图（AppNavHost 内层）
 *  2) 主框架   —— MainScaffold 内的 graph("main")，含 4 个底部 Tab
 *                 以及「需要保留底部导航」的子页面
 *  3) 全屏页   —— 播放器 / 签到 / 富文本编辑等，必须脱离主框架
 *
 * 说明：底部导航是否显示，由 AppNavHost 按当前 route 判断（见 Routes.barRoutes），
 * 不再使用嵌套 NavHost，避免出现「子页面把底栏顶掉」的问题。
 */
object Routes {
    // ---- 认证流 ----
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val FORGOT_PASSWORD = "forgot_password"

    // ---- 主框架 ----
    const val MAIN = "main"
    const val HOME = "home"
    const val VIDEO = "video"
    const val COMMUNITY = "community"
    const val PROFILE = "profile"

    // ---- 课程 ----
    const val COURSE_DETAIL = "course_detail/{courseId}"
    const val COURSE_CART = "course_cart"
    const val COURSE_CHECKOUT = "course_checkout?courseIds={courseIds}"
    /** 搜索：按关键词检索；type 由入口决定，页面不展示切换 Tab，也不携带分类 */
    const val SEARCH = "search?keyword={keyword}&type={type}"

    // ---- 社区 ----
    const val ARTICLE_DETAIL = "article_detail/{articleId}"
    const val ARTICLE_PUBLISH = "article_publish"
    /** 编辑已有文章：后端 POST /post/edit，保存后重新进入审核 */
    const val ARTICLE_EDIT = "article_edit/{articleId}"
    /** 我的发布：后端 /post/myList 已提供，状态筛选在客户端做 */
    const val MY_ARTICLES = "my_articles"
    const val TAG_ARTICLES = "tag_articles/{tagId}"
    const val TOPIC_SQUARE = "topic_square"
    const val BLOG_HOME = "blog_home/{userId}"

    // ---- 我的 ----
    const val EDIT_PROFILE = "edit_profile"
    const val MY_COURSES = "my_courses"
    const val MY_ORDERS = "my_orders"
    const val STUDY_STATS = "study_stats"
    const val MY_FAVORITES = "my_favorites"
    const val MY_LIKES = "my_likes"
    const val WATCH_HISTORY = "watch_history"
    /** 可指定默认筛选的观看历史：1 文章 / 2 课程 / 3 视频（缺省 2 课程，与原入口一致） */
    const val WATCH_HISTORY_PATTERN = "watch_history?targetType={targetType}"
    const val NOTES = "notes"
    const val NOTE_DETAIL = "note_detail/{noteId}"
    const val SETTINGS = "settings"
    const val SHIPPING_ADDRESS = "shipping_address"
    const val CHANGE_PASSWORD = "change_password"
    const val AGREEMENT = "agreement/{type}"
    const val FOLLOWING = "following"
    const val FANS = "fans"

    // ---- 通知 ----
    const val NOTIFICATIONS = "notifications"

    // ---- 签到 / 任务中心（全屏）----
    const val CHECKIN = "checkin"
    const val CHECKIN_RECORD = "checkin_record"

    // ---- 积分商城（全屏）----
    const val POINTS_MALL = "points_mall?balance={balance}&todayPoints={todayPoints}"
    const val PRIZE_EXCHANGE = "prize_exchange/{prizeId}?balance={balance}"
    const val PRIZE_EXCHANGE_SUCCESS = "prize_exchange_success/{prizeId}?remaining={remaining}&code={code}"
    const val EXCHANGE_RECORDS = "exchange_records"
    const val POINTS_LOG = "points_log"

    // ---- 播放（全屏）----
    const val PLAYER = "player/{courseId}?lessonId={lessonId}"

    // ---- AI 阿星（全屏）----
    const val AXING = "axing?courseId={courseId}&courseTitle={courseTitle}&videoId={videoId}"

    /** 显示底部导航的 route 集合 */
    val barRoutes: Set<String> = setOf(HOME, VIDEO, COMMUNITY, PROFILE)

    /** 这些页面属于主框架（有底栏，Tab 切换动画共享），其余为全屏页 */
    val mainRoutes: Set<String> = setOf(
        HOME, VIDEO, COMMUNITY, PROFILE,
        COURSE_DETAIL, COURSE_CART, COURSE_CHECKOUT, SEARCH,
        ARTICLE_DETAIL, ARTICLE_PUBLISH, ARTICLE_EDIT, TAG_ARTICLES, TOPIC_SQUARE, BLOG_HOME, MY_ARTICLES,
        EDIT_PROFILE, MY_COURSES, MY_FAVORITES, MY_LIKES, WATCH_HISTORY,
        NOTES, NOTE_DETAIL, SETTINGS, CHANGE_PASSWORD, FOLLOWING, FANS, AGREEMENT
    )

    /**
     * @param type 1-文章 2-视频课程。由入口决定：课程首页传 2（默认），社区传 1。
     * 页面不展示切换 Tab，关键词为空时展示搜索历史与当前域的热门内容。
     */
    fun search(keyword: String? = null, type: Int = 2) =
        "search?keyword=${keyword.orEmpty()}&type=$type"

    fun courseDetail(courseId: Long) = "course_detail/$courseId"

    /** 订单确认页：把购物车勾选的课程 id 用逗号带上 */
    fun courseCheckout(courseIds: List<Long>) =
        "course_checkout?courseIds=${courseIds.distinct().joinToString(",")}"
    fun articleDetail(articleId: Long) = "article_detail/$articleId"

    /** 编辑文章：从详情页 / 我的发布 / 我的主页进入 */
    fun articleEdit(articleId: Long) = "article_edit/$articleId"

    /** 观看历史：默认落哪个 tab（1 文章 / 2 课程 / 3 视频） */
    fun watchHistory(targetType: Int = 2) = "$WATCH_HISTORY?targetType=$targetType"
    fun video(focusId: Long? = null) = "$VIDEO?focusId=${focusId ?: 0L}"
    fun noteDetail(noteId: Long) = "note_detail/$noteId"
    fun tagArticles(tagId: Long) = "tag_articles/$tagId"
    fun blogHome(userId: Long, self: Boolean = false) = "blog_home/$userId?self=$self"

    /** 协议详情：type 取 user_agreement / privacy_policy / about_us */
    fun agreement(type: String) = "agreement/$type"
    fun player(courseId: Long, lessonId: Long? = null) =
        "player/$courseId?lessonId=${lessonId ?: 0L}"

    /**
     * 阿星助手：courseId/courseTitle 用于课程详情进入时带上上下文；
     * videoId 由播放页传入，视频总结需要用它定位小节。
     */
    fun axing(courseId: Long = 0L, courseTitle: String = "", videoId: Long = 0L) =
        "axing?courseId=$courseId&courseTitle=${android.net.Uri.encode(courseTitle)}&videoId=$videoId"

    /** 积分商城：把任务中心已加载的余额 / 今日任务积分带过去，避免商城再请求一次账户 */
    fun pointsMall(balance: Int, todayPoints: Int) =
        "points_mall?balance=$balance&todayPoints=$todayPoints"

    /** 奖品兑换：带上奖品 id 和余额，确认页直接复用商城已加载的数据 */
    fun prizeExchange(prizeId: String, balance: Int) =
        "prize_exchange/$prizeId?balance=$balance"

    /** 兑换成功：携带奖品 id、兑换后剩余积分与兑换码（-1 表示余额未知/已扣光），仅供结果展示 */
    fun prizeExchangeSuccess(prizeId: String, remaining: Int, code: String = "") =
        "prize_exchange_success/$prizeId?remaining=$remaining&code=$code"
}