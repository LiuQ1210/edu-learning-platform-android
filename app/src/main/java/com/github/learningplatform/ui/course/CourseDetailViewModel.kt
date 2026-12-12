package com.github.learningplatform.ui.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.data.remote.dto.CourseDetailDto
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.data.repository.FollowRepository
import com.github.learningplatform.data.repository.InteractionRepository
import com.github.learningplatform.data.repository.RatingRepository
import com.github.learningplatform.data.repository.UserRepository
import com.github.learningplatform.domain.model.CoursePublisher
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CourseDetailUiState(
    val isLoading: Boolean = false,
    /** 【任务④】下拉刷新中（内容仍显示，仅顶部转圈） */
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val detail: CourseDetailDto? = null,
    val tab: Int = 0,
    /** 当前用户已提交的评分（0 = 未评分），来自 /api/v1/rating/info */
    val myScore: Double = 0.0,
    /** 当前用户已提交的评价文字（从 /rating/list 中按 userId 回填） */
    val myRatingContent: String = "",
    /** 评分列表（接后端 /rating/list） */
    val ratings: List<com.github.learningplatform.data.remote.dto.RatingDto> = emptyList(),
    /** 后端返回的评分总条数（分页时可能大于当前列表条数） */
    val ratingTotal: Int = 0,
    /** 评论列表 */
    val comments: List<com.github.learningplatform.data.remote.dto.CommentDto> = emptyList(),
    /** 当前登录用户ID（用于判断评论是否可删） */
    val myUserId: Long = 0L,
    /** 当前用户是否已点赞该课程（interaction/status 或点击后由 toggle 返回） */
    val isLiked: Boolean = false,
    val isFavorited: Boolean = false,
    val joining: Boolean = false,
    /** 购买中：下单 + 模拟支付，期间按钮置灰防连点 */
    val purchasing: Boolean = false,
    /** 加入购物车提交中 */
    val cartAdding: Boolean = false,
    /**
     * 该课程是否已在购物车。
     *
     * 新后端详情直接返回 `course.inCart`；老后端没有该字段时回读 `cart/list` 兜底。
     * 加购成功后本地同步置 true，底部按钮随之变成「去结算」。
     */
    val inCart: Boolean = false,
    /** 退出（免费）课程提交中 */
    val quitting: Boolean = false,
    /** 发布者（后端公开资料 + 课程数），加载失败为 null，UI 回退 authorName */
    val publisher: CoursePublisher? = null,
    /** 关注/取关提交中 */
    val followSubmitting: Boolean = false,
    val message: String? = null
) {
    /**
     * 后端是否把整门课的视频锁住。
     *
     * 新后端 `videoLocked` 是权威值：true 时所有章节的 videoUrl 都已被置空，
     * 前端不能再放“试看”。老后端没返回该字段时，回退到免费/已加入判断。
     */
    fun isLocked(detail: CourseDetailDto): Boolean =
        detail.videoLocked ?: !(detail.isFree == 1 || detail.isJoined)

    /**
     * 是否允许从课程详情进入阿星。
     *
     * 直接复用 [isLocked] 的口径：后端 `videoLocked` 已经综合了
     * 免费、已购/已加入、作者、管理员；付费未购时为 true。
     * 注意不要只用 `isJoined`：免费未加入、作者/管理员都会被误判成未购买。
     */
    fun canUseAxing(detail: CourseDetailDto): Boolean = !isLocked(detail)

    /**
     * 是否可直接播放。
     *
     * 有 `videoLocked` 时完全听后端：true 全锁，false 全开（免费/已购/作者/管理员）。
     * 老后端没有该字段时才用免费、已加入或课时免费试看做兜底。
     */
    fun hasPlayPermission(detail: CourseDetailDto, lessonIsFree: Boolean = false): Boolean =
        when (detail.videoLocked) {
            true -> false
            false -> true
            null -> detail.isFree == 1 || detail.isJoined || lessonIsFree
        }
}

@HiltViewModel
class CourseDetailViewModel @Inject constructor(
    private val courseRepository: CourseRepository,
    private val userRepository: UserRepository,
    private val interactionRepository: InteractionRepository,
    private val ratingRepository: RatingRepository,
    private val commentRepository: com.github.learningplatform.data.repository.CommentRepository,
    private val userPreferences: com.github.learningplatform.data.local.UserPreferences,
    private val followRepository: FollowRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CourseDetailUiState())
    val uiState: StateFlow<CourseDetailUiState> = _uiState.asStateFlow()

    private var courseId: Long = 0L

    fun load(id: Long) {
        courseId = id
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val myUid = runCatching { userPreferences.currentUserId().toLong() }.getOrDefault(0L)
            try {
                val detail = courseRepository.getCourseDetail(id)
                // 评分汇总与「我的评分」来自后端 rating/info；失败不影响课程详情展示
                val rating = runCatching { ratingRepository.getRatingInfo(id) }.getOrNull()
                // 评分列表（接后端 /rating/list）
                val ratingPage = runCatching { ratingRepository.getRatingList(id) }
                    .getOrDefault(com.github.learningplatform.data.repository.CourseRatingPage())
                val myContent = ratingPage.items.firstOrNull { it.userId == myUid }?.comment.orEmpty()
                // 上报观看历史（课程）
                userRepository.reportView(Constants.TARGET_COURSE, id)
                // 进页面时同步点赞/收藏态：interaction/status?type=1 点赞、type=2 收藏
                val likedIds = runCatching {
                    interactionRepository.getActiveIds(Constants.TARGET_COURSE, 1, listOf(id))
                }.getOrDefault(emptyList())
                val favIds = runCatching {
                    interactionRepository.getActiveIds(Constants.TARGET_COURSE, 2, listOf(id))
                }.getOrDefault(emptyList())
                // 发布者：后端公开资料 + 该作者课程数；失败不影响课程详情展示
                val publisher = runCatching { userRepository.getCoursePublisher(detail.authorId) }
                    .getOrNull()
                    ?.let { if (it.name.isBlank()) it.copy(name = detail.authorName) else it }
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    detail = detail.withRating(rating?.averageScore, rating?.ratingCount),
                    ratings = ratingPage.items,
                    ratingTotal = ratingPage.total,
                    myScore = rating?.myScore ?: 0.0,
                    myRatingContent = myContent,
                    isLiked = likedIds.contains(id),
                    isFavorited = favIds.contains(id),
                    myUserId = myUid,
                    publisher = publisher,
                    // 新后端详情直接带 course.inCart；老后端为 null 时先按未加购渲染，
                    // 等购物车回读结果到了再纠正，不让 cart/list 拖住整页 Loading
                    inCart = detail.inCart ?: false
                )
                // 评论列表
                loadComments()
                // 只有老后端没有 inCart 字段时才回读购物车兜底；
                // 新后端一次详情请求就能拿到加购态，不用再发 cart/list
                if (detail.inCart == null) refreshCartState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.readableMessage())
            }
        }
    }

    /**
     * 回读「这门课在不在购物车」。
     *
     * 用于两种情况：
     *  - 老后端详情没有 `inCart` 字段时兜底；
     *  - 从购物车页返回 / 上下文变化时刷新（详情里的 inCart 只是上次加载的快照）。
     *
     * 查询失败（未登录 / 网络抖动 / 购物车接口异常）返回 null，由调用方保留旧状态：
     * 失败不等于没加购，不能把「去结算」误降级回「加入购物车」。
     *
     * 不能只用本地 `userId` 判断登录态：用户不勾「记住我」时 token 只在内存，
     * DataStore 里没有 userId（myUserId 恒为 0），但那依然是登录状态。
     * 未登录时这里会拿到 401 并返回 null，状态保持「未加购」。
     */
    private suspend fun queryInCart(id: Long): Boolean? =
        try {
            courseRepository.getCourseCart().items.any { it.courseId == id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }

    /**
     * 回到详情页时回读加购态。
     *
     * 用户可能刚在购物车页把课移除或结算掉，返回后按钮要恢复成「加入购物车」；
     * 只改 inCart，不触发整页 Loading。
     */
    fun refreshCartState() {
        val detail = _uiState.value.detail ?: return
        if (detail.isJoined || coursePriceOf(detail) == null) return
        viewModelScope.launch {
            val inCart = queryInCart(detail.courseId) ?: return@launch
            // 请求期间可能已经切到另一门课，旧结果不能写到新详情上
            if (_uiState.value.detail?.courseId != detail.courseId) return@launch
            _uiState.value = _uiState.value.copy(inCart = inCart)
        }
    }

    /** 只回读发布者资料与关注态：从对方主页返回时用，不触发整页 Loading */
    fun refreshPublisher() {
        val detail = _uiState.value.detail ?: return
        if (detail.authorId <= 0) return
        viewModelScope.launch {
            val publisher = runCatching { userRepository.getCoursePublisher(detail.authorId) }
                .getOrNull()
                ?.let { if (it.name.isBlank()) it.copy(name = detail.authorName) else it }
                ?: return@launch
            _uiState.value = _uiState.value.copy(publisher = publisher)
        }
    }

    fun selectTab(index: Int) {
        _uiState.value = _uiState.value.copy(tab = index)
    }

    /**
     * 【任务④：下拉强制回源】
     *
     * 详情页下拉手势触发：跳过缓存（forceRefresh = true）直接回源并覆盖写缓存。
     * 与首次加载（[load]）的区别：
     *  - 已有内容时保持显示，只开顶部下拉转圈（isRefreshing），不整页 Loading；
     *  - 失败时不清空已有内容，改为 Snackbar 提示（error 字段整页错误只用于首次加载）。
     */
    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, message = null)
            try {
                val detail = courseRepository.getCourseDetail(courseId, forceRefresh = true)
                val rating = runCatching { ratingRepository.getRatingInfo(courseId) }.getOrNull()
                val ratingPage = runCatching { ratingRepository.getRatingList(courseId) }.getOrNull()
                // 发布者一起刷新：关注态、粉丝数都以服务端为准
                val publisher = runCatching { userRepository.getCoursePublisher(detail.authorId) }
                    .getOrNull()
                _uiState.value = _uiState.value.copy(
                    isRefreshing = false,
                    detail = detail.withRating(rating?.averageScore, rating?.ratingCount),
                    publisher = publisher ?: _uiState.value.publisher,
                    myScore = rating?.myScore ?: _uiState.value.myScore,
                    ratings = ratingPage?.items ?: _uiState.value.ratings,
                    ratingTotal = ratingPage?.total ?: _uiState.value.ratingTotal,
                    myRatingContent = ratingPage?.items
                        ?.firstOrNull { it.userId == _uiState.value.myUserId }
                        ?.comment ?: _uiState.value.myRatingContent,
                    isFavorited = _uiState.value.isFavorited,
                    // 下拉重新拉详情时，加购态也以这次详情返回的 inCart 为准
                    inCart = detail.inCart ?: _uiState.value.inCart
                )
                // 老后端没有 inCart 字段时才回读购物车兜底
                if (detail.inCart == null) refreshCartState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    isRefreshing = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    fun notifyNeedJoin() {
        _uiState.value = _uiState.value.copy(message = "加入课程后即可观看完整内容")
    }

    fun joinOrPlay(onJoined: (() -> Unit)? = null) {
        if (_uiState.value.joining) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(joining = true)
            try {
                courseRepository.joinCourse(courseId)
                _uiState.value = _uiState.value.copy(
                    joining = false,
                    detail = _uiState.value.detail?.copy(isJoined = true),
                    message = "已加入课程"
                )
                onJoined?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 2001 = 已加入：幂等处理，直接视为成功
                val already = (e as? com.github.learningplatform.core.network.ApiException)?.code ==
                    Constants.CODE_ALREADY_JOINED_COURSE
                _uiState.value = _uiState.value.copy(
                    joining = false,
                    detail = if (already) _uiState.value.detail?.copy(isJoined = true) else _uiState.value.detail,
                    message = if (already) "已加入课程" else e.readableMessage()
                )
            }
        }
    }

    /**
     * 解锁课程：按后端 is_free / price 分流。
     *
     *  - 免费课 → `course/{id}/join`（后端拒绝给免费课下单）
     *  - 付费课 → `order/create` 下单 + `order/mock-pay` 模拟支付
     *
     * 成功后重拉详情（isJoined 变 true），页面据此解锁全部课时。
     */
    fun purchase(onPaid: (() -> Unit)? = null) {
        if (_uiState.value.purchasing) return
        val detail = _uiState.value.detail
        val free = detail?.let { isFreeCourse(it.price, it.isFree == 1) } ?: false
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(purchasing = true)
            try {
                val result = courseRepository.unlockCourse(courseId, isFree = free)
                // 付费课直接买成功后同样要把课程移出购物车：后端支付只发权益、不清理购物车，
                // 不处理的话用户回到购物车还能看到这门已购课程。
                if (result != null) {
                    courseRepository.removeCoursesFromCart(listOf(courseId))
                }
                val fresh = runCatching {
                    courseRepository.getCourseDetail(courseId, forceRefresh = true)
                }.getOrNull()
                _uiState.value = _uiState.value.copy(
                    purchasing = false,
                    detail = fresh ?: _uiState.value.detail?.copy(isJoined = true),
                    // 已购课程不再有加购态；免费课保持原状态
                    inCart = if (result != null) false else fresh?.inCart ?: _uiState.value.inCart,
                    message = if (result == null) {
                        "已加入课程，可以观看全部视频"
                    } else {
                        "购买成功，已解锁全部视频（订单号 ${result.orderNo}）"
                    }
                )
                onPaid?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    purchasing = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    /**
     * 付费课加入购物车（后端对已拥有/免费课/已下架会直接拒绝，前端只透传提示）。
     * 成功后跳到购物车，由购物车统一结算，符合「先加购再结算」。
     */
    fun addToCart(onAdded: () -> Unit) {
        if (_uiState.value.cartAdding) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(cartAdding = true)
            try {
                courseRepository.addCourseToCart(courseId)
                _uiState.value = _uiState.value.copy(
                    cartAdding = false,
                    // 本地同步加购态：detail.inCart 与 UI 状态一起改，
                    // 即使不去购物车，返回本页也显示「去结算」
                    detail = _uiState.value.detail?.copy(inCart = true),
                    inCart = true,
                    message = "已加入购物车"
                )
                onAdded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    cartAdding = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    /** 退出已加入的免费课；后端会拒绝已购课程，这里只做成功后的状态回收。 */
    fun quitCourse(onQuit: (() -> Unit)? = null) {
        if (_uiState.value.quitting) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(quitting = true)
            try {
                courseRepository.quitCourse(courseId)
                _uiState.value = _uiState.value.copy(
                    quitting = false,
                    detail = _uiState.value.detail?.copy(isJoined = false),
                    message = "已退出课程"
                )
                onQuit?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    quitting = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    /** 点赞 / 取消点赞：后端 interaction/toggle，返回最新状态与计数 */    fun toggleLike() {
        viewModelScope.launch {
            try {
                val result = interactionRepository.toggleLike(Constants.TARGET_COURSE, courseId)
                _uiState.value = _uiState.value.copy(
                    isLiked = result.isLiked,
                    // 计数以服务端为准，避免本地 ±1 与真实值漂移
                    detail = _uiState.value.detail?.copy(likeCount = result.likeCount),
                    message = if (result.isLiked) "已点赞" else "已取消点赞"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    fun toggleFavorite() {
        viewModelScope.launch {
            try {
                val result = interactionRepository.toggleFavorite(Constants.TARGET_COURSE, courseId)
                _uiState.value = _uiState.value.copy(
                    isFavorited = result.isFavorited,
                    message = if (result.isFavorited) "已加入收藏" else "已取消收藏"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    /**
     * 关注 / 取关发布者：`/api/v1/follow/add|cancel?targetUserId=`，成功后按 `follow/count` 回填粉丝数。
     *
     * 关注状态来自 publicProfile 的 isFollowing，不再用本地状态假装。
     */
    fun togglePublisherFollow() {
        val publisher = _uiState.value.publisher ?: return
        if (publisher.isSelf || publisher.userId <= 0 || _uiState.value.followSubmitting) return
        val wasFollowed = publisher.isFollowing
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(followSubmitting = true)
            try {
                if (wasFollowed) {
                    followRepository.cancelFollow(publisher.userId)
                } else {
                    followRepository.addFollow(publisher.userId)
                }
                // 计数与关注态都以服务端为准：写完再回读 follow/status，
                // 避免重复点击、请求乱序时本地取反得到与库不一致的状态
                val counts = runCatching { followRepository.getFollowCount(publisher.userId) }.getOrNull()
                val following = runCatching {
                    followRepository.getFollowStatus(listOf(publisher.userId)).contains(publisher.userId)
                }.getOrNull() ?: !wasFollowed
                _uiState.value = _uiState.value.copy(
                    followSubmitting = false,
                    publisher = publisher.copy(
                        isFollowing = following,
                        fansCount = counts?.get("fansCount") ?: publisher.fansCount
                    ),
                    message = if (following) "关注成功" else "已取消关注"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    followSubmitting = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    /** 评分范围 1-5 星；后端按 userId+courseId 覆盖更新，已有评分走 update。content 可选。 */
    fun rate(score: Double, content: String = "") {
        val star = score.toInt().coerceIn(1, 5)
        viewModelScope.launch {
            try {
                val c = content.trim().ifBlank { null }
                val result = if (_uiState.value.myScore > 0) {
                    ratingRepository.updateRating(courseId, star, c)
                } else {
                    ratingRepository.addRating(courseId, star, c)
                }
                val detail = _uiState.value.detail
                // 评完刷新评分列表
                val newPage = runCatching { ratingRepository.getRatingList(courseId) }.getOrNull()
                _uiState.value = _uiState.value.copy(
                    myScore = star.toDouble(),
                    ratings = newPage?.items ?: _uiState.value.ratings,
                    ratingTotal = newPage?.total ?: _uiState.value.ratingTotal,
                    myRatingContent = newPage?.items
                        ?.firstOrNull { it.userId == _uiState.value.myUserId }
                        ?.comment ?: _uiState.value.myRatingContent,
                    detail = detail?.copy(
                        // 后端没回字段时保留原值，别把详情页的平均分清成 0
                        averageScore = if (result.averageScore > 0) result.averageScore else detail.averageScore,
                        ratingCount = if (result.ratingCount > 0) result.ratingCount else detail.ratingCount
                    ),
                    message = "评分成功"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    /** 删除我的课程评价：同时刷新评分汇总、列表与「我的评价」输入。 */
    fun deleteMyRating() {
        viewModelScope.launch {
            try {
                ratingRepository.removeRating(courseId)
                val info = runCatching { ratingRepository.getRatingInfo(courseId) }.getOrNull()
                val page = runCatching { ratingRepository.getRatingList(courseId) }.getOrNull()
                val detail = _uiState.value.detail
                val myUid = _uiState.value.myUserId
                _uiState.value = _uiState.value.copy(
                    myScore = 0.0,
                    myRatingContent = "",
                    ratings = page?.items
                        ?: _uiState.value.ratings.filterNot { it.userId == myUid },
                    ratingTotal = page?.total
                        ?: (_uiState.value.ratingTotal - 1).coerceAtLeast(0),
                    detail = detail?.copy(
                        averageScore = info?.averageScore ?: 0.0,
                        ratingCount = info?.ratingCount
                            ?: (detail.ratingCount - 1).coerceAtLeast(0)
                    ),
                    message = "评价已删除"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    // ---------------------------------------------------------------- 评论

    fun loadComments() {
        viewModelScope.launch {
            val list = runCatching { commentRepository.list("2", courseId) }.getOrDefault(emptyList())
            _uiState.value = _uiState.value.copy(comments = list)
        }
    }

    fun addComment(content: String) {
        val c = content.trim()
        if (c.isEmpty()) return
        viewModelScope.launch {
            try {
                commentRepository.add("2", courseId, c)
                loadComments()
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    fun deleteComment(commentId: Long) {
        viewModelScope.launch {
            try {
                commentRepository.remove(commentId)
                loadComments()
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }
}

/**
 * 用评分接口的汇总值覆盖课程详情里的同名字段。
 *
 * 列表/详情接口本身也返回 avgScore / ratingCount，但用户刚评完分时
 * 评分接口的返回值更新；字段缺省（0）时保留详情原值。
 */
private fun CourseDetailDto.withRating(averageScore: Double?, ratingCount: Int?): CourseDetailDto {
    val avg = averageScore?.takeIf { it > 0 } ?: this.averageScore
    val count = ratingCount?.takeIf { it > 0 } ?: this.ratingCount
    if (avg == this.averageScore && count == this.ratingCount) return this
    return copy(averageScore = avg, ratingCount = count)
}