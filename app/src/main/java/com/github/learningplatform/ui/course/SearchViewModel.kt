package com.github.learningplatform.ui.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.local.UserPreferences
import com.github.learningplatform.data.remote.dto.ContentItemDto
import com.github.learningplatform.data.repository.SearchRepository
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

data class SearchUiState(

    val keyword: String = "",
    /** 1-文章 2-视频课程：由入口决定，页面不再提供切换 Tab */
    val type: Int = 2,
    /** 本机搜索历史，最新在前；为空时不展示历史区块 */
    val history: List<String> = emptyList(),
    /** 热门搜索：按当前搜索域取点赞量前 10（课程或文章） */
    val hotItems: List<ContentItemDto> = emptyList(),
    val isHotLoading: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val searched: Boolean = false,
    val results: List<ContentItemDto> = emptyList(),
    val total: Long = 0L,
    val pageNum: Int = 1,
    val hasMore: Boolean = false,
    override val generation: Int = 0
) : PagedUiState

/**
 * 搜索（接口文档 5.1 / 5.2）。
 *
 * 页面不展示「文章 / 视频课程」Tab，按入口决定搜索域：
 *  - 课程首页进入：type=2，只搜课程视频
 *  - 社区进入：type=1，只搜文章帖子
 * 关键词为空时展示搜索历史与当前域的热门内容。
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var initialized = false

    init {
        // 搜索历史是本地 Flow：新增 / 清空后页面自动刷新，不用手动通知
        viewModelScope.launch {
            userPreferences.searchHistory.collect { words ->
                _uiState.value = _uiState.value.copy(history = words)
            }
        }
    }

    fun init(keyword: String, initialType: Int = 2) {
        if (initialized) return
        initialized = true
        _uiState.value = _uiState.value.copy(
            keyword = keyword,
            // 入口决定搜索域：从课程首页进来只搜课程，从社区进来只搜文章
            type = initialType
        )
        loadHotContent()
        if (keyword.isNotBlank()) search()
    }

    fun onKeywordChange(value: String) {
        _uiState.value = _uiState.value.copy(
            keyword = value,
            // 清空输入后回到搜索历史 / 热门搜索页
            searched = if (value.isBlank()) false else _uiState.value.searched
        )
    }

    fun search() {
        val keyword = _uiState.value.keyword.trim()
        if (keyword.isBlank()) return
        // 真正发起搜索时才写历史；翻页不重复记录
        viewModelScope.launch { userPreferences.recordSearchHistory(keyword) }
        load(reset = true)
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || !state.hasMore) return
        load(reset = false)
    }

    /**
     * 点击热门搜索项：把它当作一次搜索行为记入历史。
     *
     * 热门榜展示的是内容标题而不是热词，点进去直接看详情、不走搜索接口；
     * 但用户主观上就是「从搜索页点了一个词」，所以标题要和手动输入一样
     * 写进搜索历史，否则会出现「手动搜有历史、点热门没历史」的不一致。
     * 标题为空或只有空白时不记录，避免历史里出现空胶囊。
     */
    fun onHotItemOpened(title: String) {
        val word = title.trim()
        if (word.isEmpty()) return
        viewModelScope.launch { userPreferences.recordSearchHistory(word) }
    }

    /** 删除单条搜索历史（胶囊右上角的叉叉）。 */
    fun removeHistory(keyword: String) {
        viewModelScope.launch { userPreferences.removeSearchHistory(keyword) }
    }

    /** 清空搜索历史（页面「清空」入口）。 */
    fun clearHistory() {
        viewModelScope.launch { userPreferences.clearSearchHistory() }
    }

    private fun loadHotContent() {
        val type = _uiState.value.type
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isHotLoading = true)
            try {
                val items = if (type == ContentItemDto.TARGET_TYPE_ARTICLE) {
                    searchRepository.getHotPosts()
                } else {
                    searchRepository.getHotCourses()
                }
                _uiState.value = _uiState.value.copy(
                    hotItems = items,
                    isHotLoading = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 热门内容失败不阻塞搜索，页面展示空态
                _uiState.value = _uiState.value.copy(isHotLoading = false)
            }
        }
    }

    private fun load(reset: Boolean) {
        val snapshot = _uiState.value
        val nextPage = if (reset) 1 else snapshot.pageNum + 1
        // reset 时开启新一轮；飞行中的旧请求返回后因代次不匹配而被丢弃
        val generation = if (reset) snapshot.generation + 1 else snapshot.generation

        viewModelScope.launch {
            _uiState.value = snapshot.copy(
                isLoading = reset,
                isLoadingMore = !reset,
                error = if (reset) null else snapshot.error,
                generation = generation
            )
            try {
                val page = searchRepository.searchPage(
                    keyword = snapshot.keyword.trim().ifBlank { null },
                    type = snapshot.type,
                    pageNum = nextPage
                )
                if (_uiState.value.isStaleRequest(generation)) return@launch
                val accumulated = if (reset) page.list else snapshot.results + page.list
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = null,
                    searched = true,
                    results = accumulated,
                    total = page.total,
                    pageNum = nextPage,
                    hasMore = accumulated.size < page.total
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    searched = true,
                    error = if (reset) e.readableMessage() else _uiState.value.error
                )
            }
        }
    }
}
