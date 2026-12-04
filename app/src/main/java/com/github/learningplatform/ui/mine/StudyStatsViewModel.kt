package com.github.learningplatform.ui.mine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.LearningCourseDto
import com.github.learningplatform.data.remote.dto.StudyStatsDto
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.data.repository.StudyRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 课程列表筛选值，与后端 `/learn/courses` 的 status 一一对应 */
object CourseStatus {
    const val LEARNING = "learning"
    const val COMPLETED = "completed"
}

data class StudyStatsUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val stats: StudyStatsDto? = null,
    /** 当前课程列表筛选：learning / completed */
    val courseStatus: String = CourseStatus.LEARNING,
    /** 课程列表；null = 还没加载 */
    val courses: List<LearningCourseDto>? = null,
    /** 在学课程总数（含已购未开始），加载过课程列表后以它为准 */
    val learningCount: Int? = null,
    val coursesLoading: Boolean = false,
    val coursesError: String? = null
)

/**
 * 学习数据页：总览（GET /api/v1/learn/stats）+ 我的课程（GET /api/v1/learn/courses）。
 *
 * 总览失败整页报错；课程列表失败只影响课程区块，不影响其他统计。
 * 切筛选会取消上一次课程请求，避免旧结果覆盖新结果。
 */
@HiltViewModel
class StudyStatsViewModel @Inject constructor(
    private val studyRepository: StudyRepository,
    private val courseRepository: CourseRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(StudyStatsUiState())
    val uiState: StateFlow<StudyStatsUiState> = _uiState.asStateFlow()

    private var courseJob: Job? = null

    /** 已确认下架/删除的课程 ID，列表里置灰并禁止点击 */
    private val delistedIds = mutableSetOf<Long>()
    /** 已探测过详情的课程（网络异常不算，下次再探） */
    private val checkedIds = mutableSetOf<Long>()
    /** 订单里查到、已确认下架的已购课程；null = 还没查过 */
    private var delistedPurchases: List<LearningCourseDto>? = null

    /** 页面停留期间的轮询任务；页面不可见就取消，避免后台空跑 */
    private var pollJob: Job? = null

    init { load() }

    /** 页面可见时每 [POLL_INTERVAL_MS] 静默刷新一次，做到停留页面时数据自动更新 */
    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                refresh()
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    /** 首次进入整页 loading；[refresh] 静默刷新，不闪加载态 */
    fun load(showLoading: Boolean = true) {
        if (showLoading) {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
        }
        viewModelScope.launch {
            try {
                val stats = studyRepository.getStats()
                _uiState.value = _uiState.value.copy(isLoading = false, error = null, stats = stats)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (showLoading) {
                    _uiState.value = _uiState.value.copy(isLoading = false, error = e.readableMessage())
                }
                return@launch
            }
            loadCourses(_uiState.value.courseStatus, silent = !showLoading)
        }
    }

    /** 回到学习数据页（从播放器 / 详情页返回、切回前台）时静默刷新统计与课程进度 */
    fun refresh() = load(showLoading = false)

    fun setCourseStatus(status: String) {
        if (_uiState.value.courseStatus == status) return
        _uiState.value = _uiState.value.copy(
            courseStatus = status,
            courses = null,
            coursesError = null
        )
        loadCourses(status)
    }

    fun loadCourses(status: String, silent: Boolean = false) {
        courseJob?.cancel()
        courseJob = viewModelScope.launch {
            if (!silent) {
                _uiState.value = _uiState.value.copy(coursesLoading = true, coursesError = null)
            }
            try {
                val page = studyRepository.getLearningCourses(status)
                val list = if (status == CourseStatus.LEARNING) {
                    // 后端 /learn/courses 只认「有观看记录」的课程：刚买完还没看过的课不会出现。
                    // 用 /course/my（已加入 + 已购买）补齐，进度按 0 展示并打「已购」标记，
                    // 这样下单成功后学习数据里立刻能看到这门课。
                    val mine = runCatching { courseRepository.getMyLearningCourses().list }
                        .getOrDefault(emptyList())
                    // 已学完的课归「已完成」页，不能因为「不在在学列表」又被补成已购未开始
                    // 后端 pageSize 上限 50，传大了会整页报错（已完成的课就会被误当成“未开始”）
                    val completedIds = runCatching {
                        studyRepository.getLearningCourses(CourseStatus.COMPLETED, pageSize = 50).list
                    }.getOrDefault(emptyList()).map { it.courseId }.toSet()
                    val seen = page.list.map { it.courseId }.toSet()
                    val merged = page.list + mine
                        .filter { it.courseId !in seen && it.courseId !in completedIds }
                        .map { c ->
                        LearningCourseDto(
                            courseId = c.courseId,
                            courseTitle = c.courseName.ifBlank { c.title },
                            coverUrl = c.coverUrl,
                            totalLessons = 0,
                            finishedLessons = 0,
                            progressPercent = 0,
                            fromPurchase = true
                        )
                    }
                    // 已购但已下架、且一节没看过的课：/course/my 与 /learn/courses 都不会返回，
                    // 只能从订单流水补一条「已下架」记录，否则用户会觉得课凭空消失。
                    val mergedIds = merged.map { it.courseId }.toSet()
                    merged + delistedPurchasedCourses()
                        .filter { it.courseId !in mergedIds && it.courseId !in completedIds }
                } else {
                    page.list
                }
                _uiState.value = _uiState.value.copy(
                    coursesLoading = false,
                    courses = withDelistedFlags(list),
                    learningCount = if (status == CourseStatus.LEARNING) list.size else _uiState.value.learningCount
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    coursesLoading = false,
                    coursesError = e.readableMessage()
                )
            }
        }
    }

    /**
     * 已购但已下架、且没有任何观看记录的课程。
     *
     * 这类课 `/course/my`（过滤 status）和 `/learn/courses`（要求有进度）都不会返回，
     * 只能用订单流水（`/mall/course/order/list`，订单里存了课程名/封面快照）反推：
     * 订单已支付、但课程既不在「我的课程」里、详情又打不开 → 判定为已下架。
     * 结果缓存一次；订单接口失败不缓存，下次轮询再试。
     */
    private suspend fun delistedPurchasedCourses(): List<LearningCourseDto> {
        delistedPurchases?.let { return it }
        val orders = runCatching {
            courseRepository.getCourseOrders(pageNum = 1, pageSize = 50).list
        }.getOrNull() ?: return emptyList()
        val ownedIds = runCatching {
            courseRepository.getMyLearningCourses(pageNum = 1, pageSize = 50).list
        }.getOrDefault(emptyList()).map { it.courseId }.toSet()
        val candidates = orders
            .filter { it.status == "PAID" || it.status == "COMPLETED" }
            .filter { it.courseId > 0 && it.courseId !in ownedIds }
            .distinctBy { it.courseId }

        val result = mutableListOf<LearningCourseDto>()
        var transientFailure = false
        candidates.forEach { order ->
            val error = runCatching { courseRepository.getCourseDetail(order.courseId) }.exceptionOrNull()
            when {
                error == null -> Unit // 详情还能打开：不是下架，按 /course/my 的规则处理
                error.message.orEmpty().let { it.contains("下架") || it.contains("不存在") } ->
                    result += LearningCourseDto(
                        courseId = order.courseId,
                        courseTitle = order.title.ifBlank { "课程 ${order.courseId}" },
                        coverUrl = order.coverUrl,
                        totalLessons = 0,
                        finishedLessons = 0,
                        progressPercent = 0,
                        fromPurchase = true,
                        isDelisted = true
                    )
                else -> transientFailure = true // 网络类失败：不下结论，下次再探
            }
        }
        if (!transientFailure) delistedPurchases = result
        return result
    }

    /**
     * 给下架/删除的课程打标记。
     *
     * 后端 `/learn/courses` 只过滤 `del_flag`、不过滤 `status`，下架课会留在列表里，
     * 但详情接口对它们返回「课程不存在或已下架」。列表接口没有 status 字段，
     * 只能逐门探一次详情；结果按 courseId 缓存，轮询时不会重复请求。
     * 网络类失败不下结论（不缓存），避免把暂时连不上误判成下架。
     */
    private suspend fun withDelistedFlags(list: List<LearningCourseDto>): List<LearningCourseDto> {
        val unknown = list.filter { !it.fromPurchase && it.courseId > 0 && it.courseId !in checkedIds }
            .map { it.courseId }
        // 小批量并发，课程通常只有几门；限 4 避免一次打太多详情请求
        unknown.chunked(4).forEach { chunk ->
            kotlinx.coroutines.coroutineScope {
                chunk.map { id ->
                    async {
                        val error = runCatching { courseRepository.getCourseDetail(id) }.exceptionOrNull()
                        if (error == null) {
                            checkedIds += id
                        } else {
                            val msg = error.message.orEmpty()
                            if (msg.contains("下架") || msg.contains("不存在")) {
                                delistedIds += id
                                checkedIds += id
                            }
                        }
                    }
                }.forEach { it.await() }
            }
        }
        return list.map {
            if (it.courseId in delistedIds) it.copy(isDelisted = true) else it
        }
    }

    companion object {
        /**
         * 轮询间隔：15 秒。
         *
         * 课程播放与文章阅读都是每 20 秒上报一次增量（WatchAccumulator），
         * 间隔取 15 秒小于上报节奏，保证「阅读/播放结束后最多十几秒」页面数字就更新，
         * 又不会像秒级轮询那样频繁打接口。
         */
        private const val POLL_INTERVAL_MS = 15_000L
    }
}
