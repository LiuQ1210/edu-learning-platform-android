package com.github.learningplatform.ui.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.data.local.TaskCenterStore
import com.github.learningplatform.data.remote.dto.ArticleDetailDto
import com.github.learningplatform.data.remote.dto.CommentDto
import com.github.learningplatform.data.remote.dto.CreateCommentRequest
import com.github.learningplatform.data.remote.dto.CreateNoteRequest
import com.github.learningplatform.data.remote.dto.PostStatus
import com.github.learningplatform.data.repository.ArticleRepository
import com.github.learningplatform.data.repository.ContentWatchRepository
import com.github.learningplatform.data.repository.InteractionRepository
import com.github.learningplatform.data.repository.NoteRepository
import com.github.learningplatform.domain.model.ContentTaskType
import com.github.learningplatform.domain.model.WatchAccumulator
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch


/** 分享平台：4-复制链接（接口 8.11 platform） */
private const val SHARE_PLATFORM_COPY_LINK = 4

data class ArticleDetailUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val detail: ArticleDetailDto? = null,
    /** 当前文章是否属于本人（决定是否显示「编辑」入口） */
    val isMine: Boolean = false,
    /**
     * 本人文章的审核状态，取值见 [PostStatus]。
     * 详情接口不返回 status，只能从左表 `/post/myList` 里对上；非本人文章恒为已发布。
     */
    val mineStatus: Int = PostStatus.PUBLISHED,
    val isLiked: Boolean = false,
    val isFavorited: Boolean = false,
    val comments: List<CommentDto> = emptyList(),
    val myUserId: Long = 0L,
    val commentsLoading: Boolean = false,
    val commentsCursor: String? = null,
    val commentsHasMore: Boolean = false,
    /** 写笔记弹窗是否可见 */
    val showNoteDialog: Boolean = false,
    /** 笔记保存中（禁用按钮防重复提交） */
    val noteSaving: Boolean = false,
    val message: String? = null
)

/**
 * 文章详情。
 *
 * 评论走游标分页（8.1）：首页 cursor=null，后续用上一页 nextCursor。
 * 新评论盖楼时 rootId/parentId 均传 0（接口 8.3）。
 */
@HiltViewModel
class ArticleDetailViewModel @Inject constructor(
    private val articleRepository: ArticleRepository,
    private val interactionRepository: InteractionRepository,
    private val noteRepository: NoteRepository,
    private val userRepository: com.github.learningplatform.data.repository.UserRepository,
    private val userPreferences: com.github.learningplatform.data.local.UserPreferences,
    private val contentWatchRepository: ContentWatchRepository,
    private val taskCenterStore: TaskCenterStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(ArticleDetailUiState())
    val uiState: StateFlow<ArticleDetailUiState> = _uiState.asStateFlow()

    private var articleId: Long = 0L

    /** 上一次看到的编辑版本号；回到前台时据此判断是否需要刷新正文 */
    private var seenArticleRevision = ArticleEvents.revision.value

    /** 前台阅读秒数累计；积分是否到账由服务端判定 */
    private val watchAccumulator = WatchAccumulator()

    /**
     * 页面首次进入 / 切换到另一篇文章时加载。
     *
     * 从编辑页返回时本页可能重新组合，[LaunchedEffect] 会再执行一次；
     * 已有同一篇的详情就跳过，避免和 [refreshIfEdited] 重复请求、重复上报阅读数。
     */
    fun loadIfNeeded(id: Long) {
        if (articleId == id && _uiState.value.detail != null) return
        load(id)
    }

    /**
     * @param reportView 是否上报一次「阅读」（浏览数 +1）。
     *        编辑文章后原地刷新详情时传 false，避免自己的编辑动作把阅读数刷高。
     */
    fun load(id: Long, reportView: Boolean = true) {
        // 同一 ViewModel 切换到另一篇帖子前，先把上一篇未上报的秒数结算掉
        if (articleId != 0L && articleId != id) flushReading(force = true)
        articleId = id
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val detail = articleRepository.getArticleDetail(id)
                // 审核状态用 7.6 我的发布列表判断（详情接口目前不带 status）。
                // 归属额外用详情里的作者 id 兜底：帖子超过 50 篇时 myList 首页可能不含这篇，
                // 只靠列表会漏掉「编辑」入口。
                val myUserId = runCatching {
                    userPreferences.currentUserId().toLong()
                }.getOrDefault(0L)
                val mineArticle = runCatching {
                    articleRepository.getMyArticles(pageNum = 1, pageSize = 50)
                        .list.firstOrNull { it.articleId == id }
                }.getOrNull()
                val isMine = mineArticle != null ||
                    (myUserId > 0L && detail.authorId == myUserId)
                val mineStatus = mineArticle?.status ?: detail.status

                // 详情接口可能不返回 isLiked/isFavorited，用 activeIds 兜底查一次
                val likeIds = runCatching {
                    interactionRepository.getActiveIds(Constants.TARGET_ARTICLE, 1, listOf(id))
                }.getOrDefault(emptyList()).toSet()
                val favIds = runCatching {
                    interactionRepository.getActiveIds(Constants.TARGET_ARTICLE, 2, listOf(id))
                }.getOrDefault(emptyList()).toSet()

                _uiState.value = ArticleDetailUiState(
                    isLoading = false,
                    detail = detail,
                    isMine = isMine,
                    mineStatus = mineStatus,
                    isLiked = id in likeIds,
                    isFavorited = id in favIds,
                    myUserId = myUserId
                )
                // 上报观看历史（文章）；编辑后的原地刷新不重复计数
                if (reportView) {
                    userRepository.reportView(Constants.TARGET_ARTICLE, id)
                }
                // 评论接口的 existsPost 要求 status='0'，待审核/草稿/下架文章一定报错，
                // 所以本人查非已发布文章时直接不拉评论，避免弹「内容不存在或已被删除」
                if (mineStatus == PostStatus.PUBLISHED) {
                    loadComments(reset = true)
                } else {
                    _uiState.value = _uiState.value.copy(commentsLoading = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.readableMessage())
            }
        }
    }

    /**
     * 回到前台时调用：若期间发生过文章编辑，重新拉一次详情。
     *
     * 用 ViewModel 记住版本号而不是 Compose 的 remember —— 从编辑页返回时本页
     * 会重新组合，remember 会重置成最新版本号，反而检测不到变化。
     * 刷新不再上报阅读数，避免自己编辑把自己的阅读量刷高。
     */
    fun refreshIfEdited() {
        val revision = ArticleEvents.revision.value
        if (revision <= seenArticleRevision) return
        seenArticleRevision = revision
        if (articleId > 0L) load(articleId, reportView = false)
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    /**
     * 文章页在前台停留时每秒调用一次。
     *
     * 只累计正文加载成功后的前台时间；详情未加载成功时不计数，
     * 避免把失败页算成浏览。满一个上报间隔后触发一次增量上报。
     *
     * 后端 `/points/watch` 只认已发布帖子（`countPublishedPost`），
     * 本人看自己的待审核 / 草稿 / 下架文章会被拒绝，这类页面不累计、不上报。
     */
    fun onForegroundSecond() {
        if (articleId == 0L || _uiState.value.detail == null) return
        if (_uiState.value.mineStatus != PostStatus.PUBLISHED) return
        if (watchAccumulator.addSecond()) {
            flushReading()
        }
    }

    /**
     * 上报累计的前台阅读秒数，并把服务端结算结果写入任务中心展示缓存。
     *
     * 后端会同时把这批秒数累加进当天学习时长（总时长 + 文章阅读时长），
     * 前端只上报一次即可，不需要再调 `/learn/report`，否则会重复计时。
     *
     * 请求挂在 appScope 上：退出文章页时 ViewModel 可能立即清理，
     * 挂在 viewModelScope 上的请求会被取消，最后一批秒数就丢了。
     */
    fun flushReading(force: Boolean = false) {
        if (articleId == 0L || _uiState.value.mineStatus != PostStatus.PUBLISHED) return
        val report = watchAccumulator.takeForReport(force) ?: return
        val postId = articleId
        appScope.launch {
            runCatching {
                contentWatchRepository.reportPost(postId, report.seconds)
            }.onSuccess { result ->
                taskCenterStore.applyContentResult(
                    ContentTaskType.ARTICLE,
                    postId,
                    result
                )
            }.onFailure {
                watchAccumulator.restore(report)
            }
        }
    }

    override fun onCleared() {
        flushReading(force = true)
    }

    fun toggleLike() {
        val cur = _uiState.value
        val nowLiked = !cur.isLiked
        _uiState.value = cur.copy(
            isLiked = nowLiked,
            detail = cur.detail?.copy(
                likeCount = if (nowLiked) (cur.detail?.likeCount ?: 0) + 1
                else ((cur.detail?.likeCount ?: 0) - 1).coerceAtLeast(0)
            )
        )
        // 后台静默同步，失败不影响本地状态
        viewModelScope.launch {
            try { interactionRepository.toggleLike(Constants.TARGET_ARTICLE, articleId) } catch (_: Throwable) {}
        }
    }

    fun toggleFavorite() {
        val cur = _uiState.value
        val nowFaved = !cur.isFavorited
        _uiState.value = cur.copy(
            isFavorited = nowFaved,
            detail = cur.detail?.copy(
                favoriteCount = if (nowFaved) (cur.detail?.favoriteCount ?: 0) + 1
                else ((cur.detail?.favoriteCount ?: 0) - 1).coerceAtLeast(0)
            ),
            message = if (nowFaved) "已收藏" else "已取消收藏"
        )
        viewModelScope.launch {
            try { interactionRepository.toggleFavorite(Constants.TARGET_ARTICLE, articleId) } catch (_: Throwable) {}
        }
    }

    /**
     * 发评论 / 回复。
     *
     * @param parentId 0 = 新盖一楼；> 0 = 回复某条评论（后端会挂到该评论的 children 下）
     */
    fun postComment(content: String, parentId: Long = 0L) {
        viewModelScope.launch {
            try {
                val result = interactionRepository.createComment(
                    CreateCommentRequest(
                        targetType = Constants.TARGET_ARTICLE,
                        targetId = articleId,
                        rootId = 0,
                        parentId = parentId,
                        content = content
                    )
                )
                _uiState.value = _uiState.value.copy(
                    // status=0 表示命中违禁词进入审核，评论不会立刻出现在列表
                    message = if (result.status == 1) "评论成功" else "评论已提交，等待审核",
                    detail = _uiState.value.detail?.copy(
                        commentCount = _uiState.value.detail!!.commentCount + 1
                    )
                )
                if (result.status == 1) loadComments(reset = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    fun deleteComment(commentId: Long) {
        viewModelScope.launch {
            try {
                interactionRepository.deleteComment(commentId)
                val state = _uiState.value
                // 先判定被删的是回复项还是一级评论，用于计数递减口径
                val isReply = state.comments.any { c -> c.hotReplies.any { it.commentId == commentId } }
                val targetComment = state.comments.find { it.commentId == commentId }
                // 先在各一级评论的回复列表里移除该回复；若不是回复项，再整项移除一级评论
                val comments = state.comments
                    .map { c ->
                        if (c.hotReplies.any { it.commentId == commentId }) {
                            c.copy(hotReplies = c.hotReplies.filterNot { it.commentId == commentId })
                        } else c
                    }
                    .filterNot { it.commentId == commentId }
                // 计数口径含回复：删一级连带其已加载回复一起减；删回复减 1
                val delta = when {
                    isReply -> 1
                    targetComment != null -> 1 + targetComment.hotReplies.size
                    else -> 0
                }
                val newCount = (state.detail?.commentCount ?: 0) - delta
                _uiState.value = _uiState.value.copy(
                    comments = comments,
                    detail = state.detail?.copy(commentCount = newCount.coerceAtLeast(0)),
                    message = "已删除"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    fun loadMoreComments() {
        if (!_uiState.value.commentsHasMore || _uiState.value.commentsLoading) return
        loadComments(reset = false)
    }

    private fun loadComments(reset: Boolean) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(commentsLoading = true)
            try {
                val page = interactionRepository.getComments(
                    targetType = Constants.TARGET_ARTICLE,
                    targetId = articleId,
                    cursor = if (reset) null else _uiState.value.commentsCursor
                )
                val merged = if (reset) page.list else _uiState.value.comments + page.list
                _uiState.value = _uiState.value.copy(
                    commentsLoading = false,
                    comments = merged,
                    commentsCursor = page.nextCursor,
                    commentsHasMore = page.hasMore
                )
                // 评论接口不回头像：列表先出来，再后台补全作者头像
                hydrateCommentAvatars(merged)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    commentsLoading = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    /**
     * 评论接口不返回头像字段，用 userId 到公开资料接口补全。
     * 头像请求放在列表渲染之后，避免拖慢评论首屏。
     */
    private fun hydrateCommentAvatars(comments: List<CommentDto>) {
        if (comments.none { it.userAvatar.isBlank() && it.userId > 0 }) return
        viewModelScope.launch {
            val hydrated = interactionRepository.withUserAvatars(comments)
            val avatars = hydrated
                .filter { it.userAvatar.isNotBlank() }
                .associate { it.commentId to it.userAvatar }
            if (avatars.isEmpty()) return@launch
            _uiState.value = _uiState.value.copy(
                comments = _uiState.value.comments.map { comment ->
                    val avatar = avatars[comment.commentId]
                    if (avatar.isNullOrBlank()) comment else comment.copy(userAvatar = avatar)
                }
            )
        }
    }

    // ---------------------------------------------------------------- 写笔记

    fun showNoteDialog() {
        _uiState.value = _uiState.value.copy(showNoteDialog = true)
    }

    fun dismissNoteDialog() {
        // 保存中不允许关闭，否则用户以为没保存成功会重复提交
        if (_uiState.value.noteSaving) return
        _uiState.value = _uiState.value.copy(showNoteDialog = false)
    }

    /**
     * 从文章详情创建笔记。
     *
     * `sourceType = 1`（文章）、`sourceId = articleId`。
     * 这两个字段是接口 10.1 的必填项 —— 笔记必须归属于某篇内容，
     * 所以这个入口只能从内容页唤起，不能做成全局「新建笔记」。
     */
    fun createNote(title: String, content: String) {
        if (_uiState.value.noteSaving) return
        _uiState.value = _uiState.value.copy(noteSaving = true)
        viewModelScope.launch {
            try {
                noteRepository.createNote(
                    CreateNoteRequest(
                        title = title.trim(),
                        content = content,
                        sourceType = Constants.TARGET_ARTICLE,
                        sourceId = articleId
                    )
                )
                _uiState.value = _uiState.value.copy(
                    noteSaving = false,
                    showNoteDialog = false,
                    message = "笔记已保存"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 保存失败时**不关闭弹窗**，否则用户输入的内容会丢
                _uiState.value = _uiState.value.copy(
                    noteSaving = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    private companion object {
        /** 退出页面后仍需要把最后一批阅读秒数送达服务端 */
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}