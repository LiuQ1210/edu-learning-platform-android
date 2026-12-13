package com.github.learningplatform.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.ArticleDto
import com.github.learningplatform.data.repository.ArticleRepository
import com.github.learningplatform.data.repository.CategoryRepository
import com.github.learningplatform.data.repository.InteractionRepository
import com.github.learningplatform.ui.course.CATEGORY_TYPE_ARTICLE
import com.github.learningplatform.ui.readableMessage
import com.github.learningplatform.ui.isStaleRequest
import com.github.learningplatform.ui.PagedUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CommunityUiState(

    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val categories: List<Pair<Long?, String>> = emptyList(),
    /** 分类请求是否已结束（成功或失败都置 true）。false 时 UI 先铺骨架，避免先只出现「全部」 */
    val categoriesLoaded: Boolean = false,
    val selectedCategoryId: Long? = null,
    val sort: Int = 1,
    val articles: List<ArticleDto> = emptyList(),
    val pageNum: Int = 1,
    val hasMore: Boolean = false,
    override val generation: Int = 0
) : PagedUiState

/**
 * 社区文章流。
 *
 * 分类与排序任一变化都重新从第 1 页拉取（服务端分页，客户端只累加）。
 */
@HiltViewModel
class CommunityViewModel @Inject constructor(
    private val articleRepository: ArticleRepository,
    private val categoryRepository: CategoryRepository,
    interactionRepository: InteractionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CommunityUiState())
    val uiState: StateFlow<CommunityUiState> = _uiState.asStateFlow()

    /** 列表接口不返回已赞/已藏，卡片上的爱心和星标靠它批量补 */
    private val feedInteraction = ArticleFeedInteractionSync(interactionRepository)

    /** 补状态的请求正在飞：回前台的补刷别叠一发 */
    private var syncingStates = false

    init {
        loadCategories()
        load(reset = true)
    }

    fun refresh() {
        // 分类也一起强制回源：分类树缓存 24h，不失效的话后台新增分类要等一天才出现
        loadCategories(forceRefresh = true)
        load(reset = true)
    }

    fun selectCategory(categoryId: Long?) {
        if (categoryId == _uiState.value.selectedCategoryId) return
        _uiState.value = _uiState.value.copy(selectedCategoryId = categoryId)
        load(reset = true)
    }

    fun selectSort(sort: Int) {
        if (sort == _uiState.value.sort) return
        _uiState.value = _uiState.value.copy(sort = sort)
        load(reset = true)
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || state.isLoading || !state.hasMore) return
        load(reset = false)
    }

    private fun loadCategories(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            try {
                val tree = categoryRepository.getFlat(CATEGORY_TYPE_ARTICLE, forceRefresh)
                _uiState.value = _uiState.value.copy(
                    categories = tree.map { it.categoryId to it.categoryName },
                    categoriesLoaded = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 失败也要标记「加载结束」：否则骨架胶囊会一直挂着，看起来像卡死
                _uiState.value = _uiState.value.copy(categoriesLoaded = true)
            }
        }
    }

    private fun load(reset: Boolean) {
        val snapshot = _uiState.value
        val nextPage = if (reset) 1 else snapshot.pageNum + 1
        // reset 时开启新一轮；飞行中的旧请求返回后因代次不匹配而被丢弃
        val generation = if (reset) snapshot.generation + 1 else snapshot.generation

        // 重新拉第一页：列表里的赞藏计数回到服务端权威值，之前的 ±1 记录作废
        if (reset) feedInteraction.reset()

        viewModelScope.launch {
            _uiState.value = snapshot.copy(
                isLoading = reset,
                isLoadingMore = !reset,
                error = if (reset) null else snapshot.error,
                generation = generation
            )
            try {
                val page = articleRepository.getArticles(
                    pageNum = nextPage,
                    pageSize = 20,
                    categoryId = snapshot.selectedCategoryId,
                    sort = snapshot.sort
                )
                if (_uiState.value.isStaleRequest(generation)) return@launch
                val accumulated = if (reset) page.list else snapshot.articles + page.list
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = null,
                    articles = accumulated,
                    pageNum = nextPage,
                    hasMore = accumulated.size < page.total
                )
                // 列表先渲染，再补「已赞 / 已藏」：多两路小查询，但不要让它拖慢首屏；
                // 补到后卡片上的爱心/星标再点亮
                syncInteractionStates(adjustCounts = false, generation = generation)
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

    /**
     * 页面回到前台时调用：用户可能刚在文章详情里点了赞 / 收藏，
     * 列表页拿不到实时推送，只能回源把当前这批文章的状态补一次。
     *
     * 只刷布尔状态（以及状态翻转对应的 ±1 计数），不整页重拉：
     * 重拉会丢滚动位置，也白白多下一次 `/post/list`。
     */
    fun refreshInteractionStates() {
        val state = _uiState.value
        // 首屏还在加载 / 已有一次补状态在飞：这时的列表状态本来就会由那次补上
        if (state.articles.isEmpty() || state.isLoading || syncingStates) return
        val generation = state.generation
        viewModelScope.launch { syncInteractionStates(adjustCounts = true, generation = generation) }
    }

    private suspend fun syncInteractionStates(adjustCounts: Boolean, generation: Int) {
        syncingStates = true
        try {
            val current = _uiState.value
            if (current.articles.isEmpty()) return
            // 允许修正计数的 id 要在查询前取：本次查到的文章还没有「服务端确认过的旧布尔」
            val adjustable = feedInteraction.countAdjustableIds(adjustCounts)
            // 失败返回 null：保持原样，别把已经点亮的图标熄灭
            val states = feedInteraction.query(current.articles) ?: return
            if (_uiState.value.isStaleRequest(generation)) return
            // 查询期间可能刚翻页：合并到最新那份列表上，别把新加的一页覆盖掉
            val latest = _uiState.value
            _uiState.value = latest.copy(
                articles = latest.articles.mergeActiveStates(
                    likedIds = states.likedIds,
                    favoritedIds = states.favoritedIds,
                    countAdjustableIds = adjustable
                )
            )
        } finally {
            syncingStates = false
        }
    }
}
