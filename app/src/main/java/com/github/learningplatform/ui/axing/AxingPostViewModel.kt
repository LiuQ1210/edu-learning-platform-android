package com.github.learningplatform.ui.axing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.data.remote.dto.AgentRef
import com.github.learningplatform.data.repository.AgentRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AxingPostUiState(
    val messages: List<AxingPostMessage> = emptyList(),
    val input: String = "",
    val thinking: Boolean = false,
    val sessionId: Long = 0,
    /** 当前帖子 ID；社区问答只能围绕这篇帖子 */
    val postId: Long = 0,
    /** 当前帖子上下文：标题 / 作者 / 正文 / 评论摘录，随每次提问带给模型 */
    val postContext: AxingPostContext? = null
)

/**
 * 帖子内「问阿星」。
 *
 * 这是社区问答的唯一入口：只能从帖子详情进入，只允许问当前帖子，
 * 不提供课程能力 / 选课 / PPT。会话仍然落在同一套 `/agent/sessions`
 * 与长期记忆里，和课程阿星共用一套历史。
 *
 * 后端 `/agent/community/ask` 目前只能按问题检索帖子、不能按 postId 限定范围，
 * 因此客户端每次都把帖子标题、元信息、正文和评论摘录带进问题里：
 *  - 首轮和后续轮次都能稳定召回当前帖子，不会因为追问太短而检索失败；
 *  - 正文 / 评论 / 点赞数等索引里没有的字段也能回答；
 *  - 问题里明确要求「只根据这篇帖子」，用于和课程阿星的知识范围区分开。
 * postId 仍然会随请求带上，供后端后续按帖子过滤。
 */
@HiltViewModel
class AxingPostViewModel @Inject constructor(
    private val agentRepository: AgentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AxingPostUiState())
    val state: StateFlow<AxingPostUiState> = _state.asStateFlow()

    fun setInput(value: String) {
        _state.value = _state.value.copy(input = value)
    }

    /** 详情 / 评论异步加载完成后刷新上下文，保证发送时拿到的是最新数据 */
    fun updateContext(context: AxingPostContext?) {
        if (_state.value.postContext != context) {
            _state.value = _state.value.copy(postContext = context)
        }
    }

    fun ask(
        postId: Long,
        articleTitle: String,
        context: AxingPostContext?,
        text: String
    ) {
        val question = text.trim()
        if (question.isEmpty() || _state.value.thinking) return
        _state.value = _state.value.copy(
            messages = _state.value.messages + AxingPostMessage.User(question),
            input = "",
            thinking = true,
            postId = postId,
            postContext = context
        )
        send(articleTitle, question)
    }

    /** 失败后重试上一条问题（不重复追加用户气泡） */
    fun retry(postId: Long, articleTitle: String) {
        if (_state.value.thinking) return
        val lastUser = _state.value.messages.lastOrNull { it is AxingPostMessage.User }
            as? AxingPostMessage.User ?: return
        _state.value = _state.value.copy(
            messages = _state.value.messages.dropLastWhile { it is AxingPostMessage.Error },
            thinking = true,
            postId = postId
        )
        send(articleTitle, lastUser.text)
    }

    private fun send(articleTitle: String, text: String) {
        viewModelScope.launch {
            try {
                val sessionId = _state.value.sessionId
                val context = _state.value.postContext
                val title = context?.title?.takeIf { it.isNotBlank() } ?: articleTitle
                val question = buildCommunityQuestion(title, context, text)
                val result = agentRepository.communityAsk(
                    question = question,
                    sessionId = sessionId.takeIf { it > 0 },
                    postId = _state.value.postId
                )
                val answer = AxingPostAnswer(
                    paragraphs = paragraphsOf(result.answer),
                    quotes = relevantRefs(result.refs, text, _state.value.postId).map {
                        AxingQuote(
                            title = it.postTitle.ifBlank { it.title.ifBlank { "相关帖子" } },
                            excerpt = it.excerpt.ifBlank { it.category.ifBlank { "社区帖子" } }
                        )
                    }
                )
                if (answer.paragraphs.isEmpty()) {
                    throw ApiException(-1, "阿星没有返回内容，请换个问法再试")
                }
                _state.value = _state.value.copy(
                    thinking = false,
                    sessionId = result.sessionId.takeIf { it > 0 } ?: sessionId,
                    messages = _state.value.messages + AxingPostMessage.Answer(answer)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = _state.value.copy(
                    thinking = false,
                    messages = _state.value.messages + AxingPostMessage.Error(e.readableMessage())
                )
            }
        }
    }

    /**
     * 普通问题只保留当前帖子的引用，避免「在 A 帖里问课程问题却引用 B、C 帖」；
     * 用户明确问「有没有相关帖子」时才把检索到的其他帖子一起展示。
     */
    private fun relevantRefs(
        refs: List<AgentRef>,
        question: String,
        postId: Long
    ): List<AgentRef> {
        if (postId <= 0 || isRelatedPostQuestion(question)) return refs
        return refs.filter { it.postId == postId }
    }

    private fun paragraphsOf(text: String): List<String> =
        text.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    companion object {

        /** 随问题携带的正文上限：够覆盖正常帖子，又避免把上下文撑爆 */
        internal const val MAX_CONTEXT_CHARS = 6000

        /** 评论只带最新几条，每条截断，避免评论区长文挤占正文 */
        internal const val MAX_COMMENTS = 8
        internal const val MAX_COMMENT_CHARS = 80

        /** 用户明确想找相关帖子 / 讨论时，才放开「只根据本贴」的限制 */
        internal fun isRelatedPostQuestion(text: String): Boolean =
            text.contains("相关帖子") ||
                text.contains("相关讨论") ||
                text.contains("有没有相关") ||
                text.contains("类似的帖子") ||
                text.contains("related post", ignoreCase = true) ||
                text.contains("similar post", ignoreCase = true)

        /**
         * 组装社区问答的请求问题。
         *
         * 第一句固定是「我正在看社区帖子《标题》。」，既给模型上下文，也让后端检索
         * 每轮都能命中当前帖子；后续是元信息、正文、评论摘录和用户问题。
         */
        internal fun buildCommunityQuestion(
            title: String,
            context: AxingPostContext?,
            text: String
        ): String {
            val related = isRelatedPostQuestion(text)
            return buildString {
                append("我正在看社区帖子《").append(title.ifBlank { context?.title.orEmpty() }).append("》。")
                if (context != null) {
                    val info = buildList {
                        if (context.author.isNotBlank()) add("作者：${context.author}")
                        if (context.category.isNotBlank()) add("分类：${context.category}")
                        if (context.publishTime.isNotBlank()) add("发布时间：${context.publishTime}")
                        add("点赞：${context.likeCount}")
                        add("评论：${context.commentCount}")
                        add("浏览：${context.viewCount}")
                    }
                    append("\n【帖子信息】").append(info.joinToString("；")).append("。")
                    if (context.content.isNotBlank()) {
                        append("\n【帖子正文】\n")
                        append(context.content.take(MAX_CONTEXT_CHARS))
                        if (context.content.length > MAX_CONTEXT_CHARS) {
                            append("\n（正文过长，以上为前 ").append(MAX_CONTEXT_CHARS).append(" 字）")
                        }
                    }
                    if (context.comments.isNotEmpty()) {
                        append("\n【评论区摘录】")
                        context.comments.take(MAX_COMMENTS).forEach { comment ->
                            append("\n- ").append(comment.author.ifBlank { "匿名用户" }).append("：")
                            append(comment.content.take(MAX_COMMENT_CHARS))
                        }
                    }
                    if (context.imageCount > 0) {
                        append("\n【配图】本帖含 ").append(context.imageCount)
                            .append(" 张图片，图片内容暂无法读取。")
                    }
                }
                if (related) {
                    append("\n可以结合社区里的其他相关帖子回答，并说明引用的是哪篇帖子。")
                } else {
                    append("\n请只根据这篇帖子的内容回答，不要引用其他帖子；如果帖子没有提到，就直接说明没有提到。")
                }
                append("\n【我的问题】").append(text.trim())
            }
        }
    }
}
