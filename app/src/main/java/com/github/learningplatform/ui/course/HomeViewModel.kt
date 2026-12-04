package com.github.learningplatform.ui.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.BannerDto
import com.github.learningplatform.data.remote.dto.CategoryNodeDto
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.data.repository.AppRepository
import com.github.learningplatform.data.repository.BannerRepository
import com.github.learningplatform.data.repository.CategoryRepository
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.ui.isStaleRequest
import com.github.learningplatform.ui.readableMessage
import kotlinx.coroutines.CancellationException
import com.github.learningplatform.ui.PagedUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

const val CATEGORY_TYPE_COURSE = 2
const val CATEGORY_TYPE_ARTICLE = 1

/**
 * 广告位请求延后时长。
 *
 * 200ms 足够让首帧渲染完（实测首帧约在 300ms 内出），
 * 又不至于让广告位出现得太晚。调整这个值时同时看冷启动耗时和广告位可见时间。
 */
private const val AD_SLOTS_DEFER_MS = 200L

data class HomeUiState(

    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    /** 课程分类三级树（一级 → 二级 → 三级） */
    val categoryTree: List<CategoryNodeDto> = emptyList(),
    /** 分类请求是否已结束（成功或失败都置 true）。false 时 UI 铺骨架，避免整行分类突然出现把列表顶下去 */
    val categoriesLoaded: Boolean = false,
    /** 当前选中的分类路径：[一级] / [一级, 二级] / [一级, 二级, 三级]；空列表表示「全部」 */
    val selectedPath: List<Long> = emptyList(),
    val hotCourses: List<CourseDto> = emptyList(),
    val rankCourses: List<CourseDto> = emptyList(),
    /** 首页轮播图（/api/v1/banner/list，按分类窗口）。为空时轮播回落到课程前 5 条 */
    val banners: List<BannerDto> = emptyList(),
    /** 轮播图是否已请求过（区分「还没加载」和「后端确实没有配置」） */
    val bannersLoaded: Boolean = false,
    val adSlots: List<Pair<String, String>> = emptyList(),
    /** 已购/已加入的课程 ID：这些课在卡片上不再显示价格与「免费」 */
    val myCourseIds: Set<Long> = emptySet(),
    val pageNum: Int = 1,
    val hasMore: Boolean = false,
    /** 分页竞态代次：reset 时 +1，响应回来时校验 */
    override val generation: Int = 0
) : PagedUiState {
    /**
     * 顶部轮播的精选课程。
     *
     * 取热度排行前 5。之所以不复用 hotCourses：那个列表会被上拉加载不断追加，
     * 轮播跟着变长会让用户滑到一半发现页数变了。
     * 单独一个固定 5 条的列表，页数稳定。
     */
    val featuredCourses: List<CourseDto>
        get() = rankCourses.take(5).ifEmpty { hotCourses.take(5) }

    /** 最终用于请求课程/轮播的分类：三级 > 二级 > 一级 > 全部 */
    val selectedCategoryId: Long?
        get() = selectedPath.lastOrNull()

    val selectedLevel1: CategoryNodeDto?
        get() = categoryTree.firstOrNull { it.categoryId == selectedPath.getOrNull(0) }

    val level2Categories: List<CategoryNodeDto>
        get() = selectedLevel1?.children.orEmpty()

    val selectedLevel2: CategoryNodeDto?
        get() = level2Categories.firstOrNull { it.categoryId == selectedPath.getOrNull(1) }

    val level3Categories: List<CategoryNodeDto>
        get() = selectedLevel2?.children.orEmpty()
}

/**
 * 课程首页。
 *
 * 首页同时需要三份数据，来源不同、失败互不影响：
 *  - 分类树（4.1，匿名可访问）
 *  - 热门课程（6.1，按热门度排序）与热度排行（6.1，sort=2）
 *  - 广告位（13.1，仅取 slotCode 占位）
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val courseRepository: CourseRepository,
    private val studyRepository: com.github.learningplatform.data.repository.StudyRepository,
    private val appRepository: AppRepository,
    private val bannerRepository: BannerRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        loadCategories()
        loadBanners()
        loadCourses(reset = true)
        loadMyCourses()
        // 广告位延后到首帧之后再取。
        //
        // 它不影响首屏可见内容：项目当前没接广告 SDK（首页的 AdSlot 是空挂载点），
        // 而它跟着启动走会多占一次主线程调度 + 一次网络请求，直接压后首帧时间。
        // delay(0) 会把这次加载排到当前帧之后，属于「不阻塞首帧」的最小改法。
        viewModelScope.launch {
            delay(AD_SLOTS_DEFER_MS)
            loadAdSlots()
        }
    }

    /**
     * 下拉刷新。
     *
     * 走 forceRefresh 路径：跳过缓存强制回源。
     * 不这么做的话，5 分钟内的下拉刷新会直接返回缓存，用户会以为「刷新没反应」——
     * 下拉刷新是用户明确表达「我要最新数据」的动作，必须真的去请求。
     */
    fun refresh() {
        // 分类树有 24h 缓存，下拉刷新必须强制回源，否则后台新增的分类要等一天才出现
        loadCategories(forceRefresh = true)
        loadBanners()
        loadCourses(reset = true, forceRefresh = true)
        loadMyCourses()
    }

    /**
     * 已购/已加入的课程 ID（`/api/v1/course/my`）。
     *
     * 列表接口的 `isJoined` 目前恒为 null，卡片只能自己比对这份集合；
     * 下单成功返回首页时也要重拉一次，否则卡片还挂着价格。
     * 失败静默：拿不到就按「未加入」展示价格，不影响首页浏览。
     */
    fun loadMyCourses() {
        viewModelScope.launch {
            val mine = runCatching {
                courseRepository.getMyLearningCourses(pageNum = 1, pageSize = 50).list
            }.getOrDefault(emptyList()).map { it.courseId }
            // 学完但没走「加入/购买」的老课（例如只上报过进度）也算学过，同样不该再报价
            val completed = runCatching {
                studyRepository.getLearningCourses(
                    com.github.learningplatform.ui.mine.CourseStatus.COMPLETED,
                    pageSize = 50
                ).list
            }.getOrDefault(emptyList()).map { it.courseId }
            _uiState.value = _uiState.value.copy(myCourseIds = (mine + completed).toSet())
        }
    }

    /** 点「全部」：清空分类路径 */
    fun selectAll() = selectPath(emptyList())

    /** 点一级分类：筛选整棵子树，并在下面展示二级 */
    fun selectLevel1(categoryId: Long) = selectPath(listOf(categoryId))

    /** 点二级分类：筛选该二级及其三级子类，并在下面展示三级 */
    fun selectLevel2(categoryId: Long) {
        val level1 = _uiState.value.selectedPath.getOrNull(0) ?: return
        selectPath(listOf(level1, categoryId))
    }

    /** 点三级分类：按三级叶子筛选 */
    fun selectLevel3(categoryId: Long) {
        val path = _uiState.value.selectedPath
        val level1 = path.getOrNull(0) ?: return
        val level2 = path.getOrNull(1) ?: return
        selectPath(listOf(level1, level2, categoryId))
    }

    private fun selectPath(path: List<Long>) {
        if (path == _uiState.value.selectedPath) return
        _uiState.value = _uiState.value.copy(selectedPath = path)
        // 轮播按分类窗口配置（categoryId=0 为全部），切分类时重新拉
        loadBanners(path.lastOrNull())
        loadCourses(reset = true)
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || !state.hasMore || state.isLoading) return
        loadCourses(reset = false)
    }

    private fun loadCategories(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            try {
                val tree = categoryRepository.getTree(CATEGORY_TYPE_COURSE, forceRefresh)
                _uiState.value = _uiState.value.copy(
                    categoryTree = tree,
                    categoriesLoaded = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 分类树失败不阻塞首页主内容，静默降级为「仅全部」。
                // 但仍要标记「加载结束」，否则骨架会一直挂着。
                _uiState.value = _uiState.value.copy(categoriesLoaded = true)
            }
        }
    }

    /**
     * 轮播图（/api/v1/banner/list）。
     *
     * 失败不阻塞首页：`banners` 为空时首页轮播会回落到「课程前 5 条」的旧展示。
     */
    private fun loadBanners(categoryId: Long? = null) {
        viewModelScope.launch {
            try {
                val banners = bannerRepository.getBanners(categoryId)
                _uiState.value = _uiState.value.copy(banners = banners, bannersLoaded = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 静默降级；bannersLoaded 保持原值，避免把「请求失败」当成「后台没配轮播」
            }
        }
    }

    private fun loadAdSlots() {        viewModelScope.launch {
            try {
                val slots = appRepository.getAdSlots("startup")
                _uiState.value = _uiState.value.copy(
                    adSlots = slots.map { it.slotCode to it.slotName }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 广告位失败不影响首页
            }
        }
    }

    /**
     * @param forceRefresh 仅在下拉刷新时为 true：跳过缓存强制回源
     */
    private fun loadCourses(reset: Boolean, forceRefresh: Boolean = false) {
        val snapshot = _uiState.value
        val nextPage = if (reset) 1 else snapshot.pageNum + 1
        // reset 时开启新一轮：飞行中的旧请求回来后因代次不匹配会被丢弃
        val generation = if (reset) snapshot.generation + 1 else snapshot.generation

        viewModelScope.launch {
            _uiState.value = snapshot.copy(
                isLoading = reset,
                isLoadingMore = !reset,
                error = if (reset) null else snapshot.error,
                generation = generation
            )
            try {
                val page = courseRepository.getCourses(
                    pageNum = nextPage,
                    pageSize = 20,
                    categoryId = snapshot.selectedCategoryId,
                    sort = 1,
                    forceRefresh = forceRefresh
                )
                val rank = courseRepository.getCourses(
                    pageNum = 1,
                    pageSize = 10,
                    categoryId = snapshot.selectedCategoryId,
                    sort = 2,
                    forceRefresh = forceRefresh
                ).list

                // 分类在请求飞行途中被切换 → 这份结果属于上一轮
                if (_uiState.value.isStaleRequest(generation)) return@launch

                val accumulated = if (reset) page.list else snapshot.hotCourses + page.list
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = null,
                    hotCourses = accumulated,
                    rankCourses = rank,
                    pageNum = nextPage,
                    // 用后端返回的 total 判断是否还有下一页。
                    // 之前写死 true（demo 遗留）会导致无限 loadMore，而后端 PageHelper
                    // 对越界页会回退到最后一页（reasonable），于是同一批课程被反复追加，
                    // 首页出现重复卡片。
                    hasMore = accumulated.size < page.total
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (_uiState.value.isStaleRequest(generation)) return@launch
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = if (reset) e.readableMessage() else _uiState.value.error
                )
            }
        }
    }
}
