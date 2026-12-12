package com.github.learningplatform.ui.article

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.CreateArticleRequest
import com.github.learningplatform.data.remote.dto.PostStatus
import com.github.learningplatform.data.remote.dto.UpdateArticleRequest
import com.github.learningplatform.data.remote.dto.UploadScene
import com.github.learningplatform.data.repository.ArticleRepository
import com.github.learningplatform.data.repository.CategoryRepository
import com.github.learningplatform.data.repository.FileRepository
import com.github.learningplatform.ui.course.CATEGORY_TYPE_ARTICLE
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MAX_TAGS = 5

/** 正文里的插图标记：发布页写入、详情页渲染，两边同一套语法 */
private val MD_IMAGE = Regex("""!\[([^\]]*)]\(([^)\s]+)\)""")

/** 编辑回填时把详情里的 `<img>` 还原成 Markdown 插图语法，保存后图片不丢 */
private val HTML_IMAGE = Regex(
    """<img\b[^>]*\bsrc\s*=\s*["']([^"']+)["'][^>]*>""",
    RegexOption.IGNORE_CASE
)
private val HTML_IMAGE_ALT = Regex(
    """\balt\s*=\s*["']([^"']*)["']""",
    RegexOption.IGNORE_CASE
)

data class ArticleEditUiState(
    val title: String = "",
    val summary: String = "",
    val content: String = "",
    val categoryId: Long? = null,
    val categories: List<Pair<Long, String>> = emptyList(),
    val tags: List<com.github.learningplatform.data.remote.dto.ArticleTagDto> = emptyList(),
    val selectedTagIds: Set<Long> = emptySet(),
    /** > 0 表示编辑已有文章，null / 0 表示新建 */
    val articleId: Long? = null,
    /** 编辑模式下正在拉取原文章 */
    val loading: Boolean = false,
    /** 编辑模式下原文章拉取失败的原因 */
    val loadError: String? = null,
    /** 编辑模式下原文章已回填，未回填前禁止保存，避免把空内容覆盖上去 */
    val editingLoaded: Boolean = false,
    /** 话题列表是否成功拉到；失败时保存不传 topicIds，保留服务端原有话题 */
    val topicsLoaded: Boolean = false,
    val submitting: Boolean = false,
    val finished: Boolean = false,
    /** 保存成功后回到上一页要带回去的文章 ID（新建时是服务端返回的新 ID） */
    val savedArticleId: Long? = null,
    val message: String? = null,
    /** 插图上传中，UI 用它禁用重复点击并显示进度 */
    val imageUploading: Boolean = false,
    /** 上传成功待插入正文的片段，编辑器插到光标处后回调清空 */
    val pendingImageMarkdown: String? = null
) {
    val isEditing: Boolean
        get() = (articleId ?: 0L) > 0L

    val canPublish: Boolean
        get() = !loading &&
            (!isEditing || editingLoaded) &&
            title.isNotBlank() &&
            content.isNotBlank() &&
            categoryId != null

    /** 正文里已经插了几张图，用于编辑器下方的缩略图预览 */
    val imageUrls: List<String>
        get() = MD_IMAGE.findAll(content).map { it.groupValues[2] }.toList()
}

/**
 * 文章编辑。
 *
 * 正文以纯文本编辑，提交前把空行分段转成 <p> 标签，与后端 HTML 正文格式对齐。
 * 不涉及封面：发布时 coverUrl 传 null，列表/详情页的封面完全由后端下发。
 */
@HiltViewModel
class ArticleEditViewModel @Inject constructor(
    private val articleRepository: ArticleRepository,
    private val categoryRepository: CategoryRepository,
    private val fileRepository: FileRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ArticleEditUiState())
    val uiState: StateFlow<ArticleEditUiState> = _uiState.asStateFlow()

    private var initialized = false

    /**
     * 初始化编辑页。
     *
     * @param articleId 传 > 0 表示编辑已有文章：会先拉详情把标题/正文/分类/话题回填，
     *                  回填完成前 UI 禁止保存；不传或传 0 表示新建。
     */
    fun init(articleId: Long? = null) {
        if (initialized) return
        initialized = true
        val editingId = articleId?.takeIf { it > 0L }
        _uiState.value = _uiState.value.copy(
            articleId = editingId,
            loading = editingId != null
        )
        viewModelScope.launch {
            loadCategories()
            loadTags()
            if (editingId != null) loadArticle(editingId)
            _uiState.value = _uiState.value.copy(loading = false)
        }
    }

    private suspend fun loadCategories() {
        try {
            val flat = categoryRepository.getFlat(CATEGORY_TYPE_ARTICLE)
                .map { it.categoryId to it.categoryName }
            _uiState.value = _uiState.value.copy(categories = flat)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // 分类拉取失败时保留空列表，UI 会给出「暂无分类」提示
        }
    }

    private suspend fun loadTags() {
        try {
            val tags = articleRepository.getTags()
            _uiState.value = _uiState.value.copy(tags = tags, topicsLoaded = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // 话题非必填；拉不到时保存不传 topicIds，避免误清空原文章的话题
        }
    }

    /**
     * 编辑回填：详情里的正文是 HTML，转回纯文本；图片语法要保留，
     * 否则用户只改一个字保存后，原文章里的图片会全部丢失。
     */
    private suspend fun loadArticle(id: Long) {
        _uiState.value = _uiState.value.copy(loadError = null)
        try {
            val detail = articleRepository.getArticleDetail(id)
            // 当前后端 /post/info 只回 categoryName、不回 categoryId，
            // 这里用已加载的分类列表按名称反查，否则编辑页会一直处于「未选分类」而无法保存。
            val categoryId = detail.categoryId.takeIf { it > 0L }
                ?: _uiState.value.categories
                    .firstOrNull { it.second == detail.categoryName }
                    ?.first
            _uiState.value = _uiState.value.copy(
                title = detail.title,
                content = htmlToPlain(detail.content),
                categoryId = categoryId,
                selectedTagIds = detail.topics.map { it.tagId }.toSet(),
                editingLoaded = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _uiState.value = _uiState.value.copy(
                loadError = e.readableMessage()
            )
        }
    }

    /** 编辑回填失败后重试（不重建 ViewModel，保留已加载的分类/话题） */
    fun retryLoad() {
        val id = _uiState.value.articleId ?: return
        if (_uiState.value.loading) return
        _uiState.value = _uiState.value.copy(loading = true, loadError = null)
        viewModelScope.launch {
            loadArticle(id)
            _uiState.value = _uiState.value.copy(loading = false)
        }
    }

    fun onTitleChange(value: String) {
        _uiState.value = _uiState.value.copy(title = value)
    }

    fun onSummaryChange(value: String) {
        _uiState.value = _uiState.value.copy(summary = value)
    }

    fun onContentChange(value: String) {
        _uiState.value = _uiState.value.copy(content = value)
    }

    /**
     * 相册选图：先把 content Uri 落成缓存文件，按 `article_image` 场景上传拿到公网 url，
     * 再交给编辑器在光标处插入 `![](url)`。
     *
     * 之所以插语法而不是塞 HTML，是因为正文在发布页仍是纯文本编辑，
     * 详情页已经能识别这段语法并渲染成图片。
     */
    fun onImagePicked(uri: Uri) {
        if (_uiState.value.imageUploading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(imageUploading = true)
            try {
                val file = fileRepository.uriToCacheFile(uri)
                val dto = fileRepository.upload(file, UploadScene.ARTICLE_IMAGE)
                val url = dto.url
                if (url.isBlank()) throw IllegalStateException("图片上传失败，请重新选择")
                _uiState.value = _uiState.value.copy(
                    imageUploading = false,
                    // 前后各留一个空行，保证图片独立成段，发布后能与文字分段
                    pendingImageMarkdown = "\n\n![]($url)\n\n"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    imageUploading = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    /** 编辑器插完图片后调用，避免重组时重复插入 */
    fun consumePendingImage() {
        _uiState.value = _uiState.value.copy(pendingImageMarkdown = null)
    }

    fun selectCategory(id: Long) {
        _uiState.value = _uiState.value.copy(categoryId = id)
    }

    fun toggleTag(tagId: Long) {
        val current = _uiState.value.selectedTagIds
        _uiState.value = _uiState.value.copy(
            selectedTagIds = when {
                tagId in current -> current - tagId
                current.size >= MAX_TAGS -> current
                else -> current + tagId
            }
        )
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    fun submit() {
        val state = _uiState.value
        if (state.submitting || state.loading) return
        // 编辑模式下原文章还没回填完就保存，会把空标题/空正文覆盖到服务端
        if (state.isEditing && !state.editingLoaded) {
            _uiState.value = state.copy(message = "文章还在加载，请稍候")
            return
        }
        if (state.title.isBlank()) {
            _uiState.value = state.copy(message = "标题不能为空")
            return
        }
        if (state.title.length > 200) {
            _uiState.value = state.copy(message = "标题不能超过 200 个字符")
            return
        }
        if (state.categoryId == null) {
            _uiState.value = state.copy(message = "请选择分类")
            return
        }
        if (state.content.isBlank()) {
            _uiState.value = state.copy(message = "正文不能为空")
            return
        }

        viewModelScope.launch {
            _uiState.value = state.copy(submitting = true)
            try {
                val html = plainToHtml(state.content)
                // 话题列表没拉到时传 null，让服务端保留原文章的话题；
                // 拉到了就按用户选择提交，空集合传空串表示清空。
                val topicIds = if (state.topicsLoaded) {
                    state.selectedTagIds.sorted().joinToString(",")
                } else {
                    null
                }
                val editingId = state.articleId?.takeIf { it > 0L }
                val result = if (editingId != null) {
                    articleRepository.updateArticle(
                        UpdateArticleRequest(
                            postId = editingId,
                            postTitle = state.title,
                            categoryId = (state.categoryId ?: 0L).toString(),
                            content = html,
                            topicIds = topicIds
                        )
                    )
                } else {
                    articleRepository.createArticle(
                        CreateArticleRequest(
                            title = state.title,
                            summary = state.summary.ifBlank { null },
                            content = html,
                            categoryId = state.categoryId ?: 0L,
                            tagIds = state.selectedTagIds.toList(),
                            publish = 1
                        )
                    )
                }
                val savedId = result.articleId.takeIf { it > 0L } ?: editingId
                // 通知详情页 / 我的发布 / 我的主页刷新，避免返回后还显示旧标题正文
                savedId?.let { ArticleEvents.notifyChanged(it) }
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    finished = true,
                    savedArticleId = savedId,
                    // 后端普通用户发帖/改帖统一进「待审核」，需管理员审核通过后才公开
                    message = when {
                        result.status != PostStatus.PENDING ->
                            if (editingId != null) "修改已保存" else "已提交发布"
                        editingId != null -> "修改成功，等待审核"
                        else -> "提交成功，等待审核"
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    message = e.readableMessage()
                )
            }
        }
    }

    /** 纯文本 -> 简单 HTML：空行分段；整段只有一张图时直接输出 <img>，不包 <p> */
    private fun plainToHtml(text: String): String =
        text.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("") { block ->
                val img = MD_IMAGE.matchEntire(block)
                if (img != null) {
                    imageTag(img.groupValues[2], img.groupValues[1])
                } else {
                    // 先转义再替换插图语法，保证正文里的 < > & 不会被当成 HTML
                    val escaped = block
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                    "<p>" + MD_IMAGE.replace(escaped) {
                        imageTag(it.groupValues[2], it.groupValues[1])
                    } + "</p>"
                }
            }

    private fun imageTag(src: String, alt: String): String =
        "<img src=\"${src.replace("\"", "&quot;")}\" alt=\"${alt.replace("\"", "&quot;")}\">"

    /**
     * HTML -> 纯文本：用于把已有正文搬进编辑器。
     *
     * 图片必须转回 `![](url)`，否则用户编辑旧文章时只要保存一次，
     * 正文里的图片就会被 `<[^>]+>` 整段删掉。其余标签退化为文本，保真度不作为目标。
     */
    private fun htmlToPlain(html: String): String {
        var text = HTML_IMAGE.replace(html) { match ->
            val src = match.groupValues[1]
            val alt = HTML_IMAGE_ALT.find(match.value)?.groupValues?.get(1).orEmpty()
            "\n\n![$alt]($src)\n\n"
        }
        text = text.replace(
            Regex("</p\\s*>|</div\\s*>|<br\\s*/?>", RegexOption.IGNORE_CASE),
            "\n\n"
        )
        text = text.replace(Regex("<[^>]+>"), "")
        text = text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
        // 去掉行尾空白，并把连续空行收敛成段落分隔
        text = text.replace(Regex("[ \\t]+\\n"), "\n")
        return text.replace(Regex("\\n{3,}"), "\n\n").trim()
    }
}
