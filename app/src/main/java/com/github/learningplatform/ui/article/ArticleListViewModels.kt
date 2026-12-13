package com.github.learningplatform.ui.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.ArticleDto
import com.github.learningplatform.data.repository.ArticleRepository
import com.github.learningplatform.data.repository.InteractionRepository
import com.github.learningplatform.ui.community.ArticleFeedInteractionSync
import com.github.learningplatform.ui.community.mergeActiveStates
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

data class MyArticlesUiState(

    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val status: Int? = null,
    val articles: List<ArticleDto> = emptyList(),
    val pageNum: Int = 1,
    val hasMore: Boolean = false,
    val message: String? = null,
    override val generation: Int = 0
) : PagedUiState

/** 我的发布（接口 7.6），支持按状态筛选与 7.5 删除、7.7 撤回 */
@HiltViewModel
class MyArticlesViewModel @Inject constructor(
    private val articleRepository: ArticleRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MyArticlesUiState())
    val uiState: StateFlow<MyArticlesUiState> = _uiState.asStateFlow()

    /** 上一次看到的编辑版本号；从编辑页返回时据此决定是否刷新 */
    private var seenArticleRevision = ArticleEvents.revision.value

    init { load(reset = true) }

    fun refresh() = load(reset = true)

    /** 页面回到前台时调用：编辑过文章就重新拉第一页，避免列表还显示旧标题/旧状态 */
    fun refreshIfEdited() {
        val revision = ArticleEvents.revision.value
        if (revision <= seenArticleRevision) return
        seenArticleRevision = revision
        refresh()
    }

    fun selectStatus(status: Int?) {
        if (status == _uiState.value.status) return
        _uiState.value = _uiState.value.copy(status = status)
        load(reset = true)
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || state.isLoading || !state.hasMore) return
        load(reset = false)
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    fun delete(articleId: Long) {
        viewModelScope.launch {
            try {
                articleRepository.deleteArticle(articleId)
                _uiState.value = _uiState.value.copy(
                    articles = _uiState.value.articles.filterNot { it.articleId == articleId },
                    message = "已删除"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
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
                val page = articleRepository.getMyArticles(nextPage, 20, snapshot.status)
                if (_uiState.value.isStaleRequest(generation)) return@launch
                // 后端 /post/myList 不支持按状态过滤，这里在客户端做一次筛选，
                // 保证顶部「已发布/草稿/待审核/已驳回」标签点下去确实生效。
                val pageRows = if (snapshot.status == null) {
                    page.list
                } else {
                    page.list.filter { it.status == snapshot.status }
                }
                val accumulated = if (reset) pageRows else snapshot.articles + pageRows
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = null,
                    articles = accumulated,
                    pageNum = nextPage,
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

data class TagArticlesUiState(

    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val tagName: String = "",
    val tagDesc: String = "",
    val postCount: Int = 0,
    val articles: List<ArticleDto> = emptyList(),
    val pageNum: Int = 1,
    val hasMore: Boolean = false,
    override val generation: Int = 0
) : PagedUiState

/**
 * 话题页（后端 topicId）。
 *
 * 话题名 / 简介 / 文章数由 `/api/v1/topic/{topicId}` 提供；文章列表复用
 * `/api/v1/post/list?topicId=xxx`。
 */
@HiltViewModel
class TagArticlesViewModel @Inject constructor(
    private val articleRepository: ArticleRepository,
    interactionRepository: InteractionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TagArticlesUiState())
    val uiState: StateFlow<TagArticlesUiState> = _uiState.asStateFlow()

    private var tagId: Long = 0L
    private var loaded = false

    /** 话题页与社区流共用卡片：列表接口不返回已赞/已藏，这里批量补 */
    private val feedInteraction = ArticleFeedInteractionSync(interactionRepository)

    private var syncingStates = false

    fun load(id: Long, force: Boolean = false) {
        if (!force && loaded && id == tagId) return
        tagId = id
        loaded = true
        viewModelScope.launch {
            try {
                val detail = articleRepository.getTopicDetail(id)
                _uiState.value = _uiState.value.copy(
                    tagName = detail.topicName,
                    tagDesc = detail.topicDesc,
                    postCount = detail.postCount
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 话题详情拿不到就只显示 ID，不影响列表
            }
        }
        loadPage(reset = true)
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || state.isLoading || !state.hasMore) return
        loadPage(reset = false)
    }

    /** 页面回到前台时调用：用户可能刚在文章详情里点过赞 / 收藏 */
    fun refreshInteractionStates() {
        val state = _uiState.value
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

    private fun loadPage(reset: Boolean) {
        val snapshot = _uiState.value
        val nextPage = if (reset) 1 else snapshot.pageNum + 1
        // reset 时开启新一轮；飞行中的旧请求返回后因代次不匹配而被丢弃
        val generation = if (reset) snapshot.generation + 1 else snapshot.generation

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
                    tagId = tagId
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
                // 先出列表，再补「已赞 / 已藏」，避免多两路查询拖慢首屏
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
}
