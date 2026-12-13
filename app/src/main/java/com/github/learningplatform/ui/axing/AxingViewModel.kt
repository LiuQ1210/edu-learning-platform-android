package com.github.learningplatform.ui.axing

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.data.local.UserPreferences
import com.github.learningplatform.data.remote.dto.AgentMemoryDto
import com.github.learningplatform.data.remote.dto.AgentMessageDto
import com.github.learningplatform.data.remote.dto.AgentPptResultDto
import com.github.learningplatform.data.remote.dto.AgentRef
import com.github.learningplatform.data.remote.dto.AgentSessionDto
import com.github.learningplatform.data.remote.dto.AgentSubtitleDto
import com.github.learningplatform.data.remote.dto.AgentTaskDto
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.data.repository.AgentRepository
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.data.repository.FileRepository
import com.github.learningplatform.data.repository.StudyRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 长期记忆管理面板状态 */
data class AxingMemoryUiState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val items: List<AgentMemoryDto> = emptyList(),
    val draft: String = "",
    /** 正在编辑的记忆 ID；0 表示新增 */
    val editingId: Long = 0,
    val busy: Boolean = false
)

data class AxingUiState(
    val messages: List<AxingMessage> = emptyList(),
    val input: String = "",
    /**
     * 输入内容是不是「课程摘要」自动准备的提示词。
     *
     * 为 true 时换课 / 重新点摘要胶囊可以直接覆盖；用户一旦手动改过输入（[setInput]）
     * 就置 false，之后不再覆盖用户自己的文字。课程问答不会置 true。
     */
    val autoPrompt: Boolean = false,
    val capability: AxingCapability? = null,
    val course: AxingCourse? = null,
    /** 选中 / 提问付费未购买课程时的弹窗课程；null 表示不显示 */
    val lockedCoursePrompt: AxingCourse? = null,
    /** 待发送图片，最多 [MAX_CHAT_IMAGES] 张（后端同一上限） */
    val images: List<String> = emptyList(),
    val isThinking: Boolean = false,
    val thinkingLabel: String = "阿星正在整理回答…",
    val showCoursePicker: Boolean = false,
    /** 选课弹层模式：普通选课 / 视频总结的「课程 → 视频」 */
    val coursePickerMode: AxingPickerMode = AxingPickerMode.COURSE,
    /** 非 null 表示已进入该课程的视频列表（视频总结二级页） */
    val videoPickerCourse: AxingCourse? = null,
    val videos: List<AxingVideo> = emptyList(),
    val videosLoading: Boolean = false,
    val videosError: String? = null,
    /** 课程详情返回 videoLocked=true：视频列表不展示 */
    val videosLocked: Boolean = false,
    val courses: List<AxingCourse> = emptyList(),
    val coursesLoading: Boolean = false,
    val coursesError: String? = null,
    /** 后端课程总数：课程选择弹层支持分批加载，保证所有课程都能选到 */
    val coursesTotal: Int = 0,
    /** 课程列表已加载到第几页（后端从 1 开始） */
    val coursesPage: Int = 0,
    val showDrawer: Boolean = false,
    val sessions: List<AxingHistoryItem> = emptyList(),
    val sessionsLoading: Boolean = false,
    val sessionsError: String? = null,
    /** 后端会话总数，用于「加载更多历史」 */
    val sessionTotal: Int = 0,
    /** 后端会话 ID：第一次问答由后端创建，后续消息带上它延续上下文 */
    val sessionId: Long = 0,
    /** 当前会话场景：chat / course / community / ppt / video */
    val sessionScene: String = "chat",
    /**
     * 社区会话对应的帖子标题。
     *
     * 后端会话表没有 postId 字段，这里从首条用户消息
     * 「我正在看社区帖子《…》。」里解析，仅用于界面提示；
     * 社区问答的请求仍然靠 sessionId 延续。
     */
    val communityPostTitle: String = "",
    /** 从播放页进入时带上当前小节，视频总结 / 字幕要用 */
    val videoId: Long = 0,
    /** 当前视频所属课程：换课时用它判断是否要清掉旧 videoId */
    val videoCourseId: Long = 0,
    /** 从视频列表选中的小节标题；播放页进入时为空 */
    val videoTitle: String = "",
    val fullscreenDeck: AxingDeck? = null,
    // ---- 长任务 ----
    /** 非 0 表示有可取消的长任务（视频总结 / PPT） */
    val activeTaskId: Long = 0,
    val cancelling: Boolean = false,

    // ---- 长期记忆 ----
    val memory: AxingMemoryUiState = AxingMemoryUiState(),
    /** candidateId -> saved / ignored */
    val candidateStates: Map<String, String> = emptyMap(),

    // ---- 历史会话操作 ----
    val sessionMenu: AxingHistoryItem? = null,
    val renameTarget: AxingHistoryItem? = null,
    val renameDraft: String = "",
    val deleteTarget: AxingHistoryItem? = null,

    // ---- 历史消息分页 ----
    val hasEarlier: Boolean = false,
    val loadingEarlier: Boolean = false,
    val firstMessageId: Long = 0,

    /** 一次性提示（Toast），消费后清空 */
    val notice: String? = null
)

@HiltViewModel
class AxingViewModel @Inject constructor(
    private val agentRepository: AgentRepository,
    private val courseRepository: CourseRepository,
    private val studyRepository: StudyRepository,
    private val fileRepository: FileRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _state = MutableStateFlow(AxingUiState())
    val state: StateFlow<AxingUiState> = _state.asStateFlow()

    private var replyJob: Job? = null
    private var memoryJob: Job? = null

    /** 已购/已加入的课程 ID；null = 还没拉到或拉取失败（此时不显示锁） */
    private var cachedEnrolledCourseIds: Set<Long>? = null

    /** 首页入口只在首次进入时恢复最近会话，避免用户主动新建对话后被覆盖 */
    private var autoResumeTried = false

    private fun update(block: (AxingUiState) -> AxingUiState) {
        _state.value = block(_state.value)
    }

    /**
     * @param videoId 播放页进入时传当前小节 ID；首页 / 课程详情进入传 0
     */
    fun initCourse(courseId: Long, courseTitle: String, videoId: Long = 0) {
        var next = _state.value
        if (videoId > 0 && next.videoId != videoId) {
            next = next.copy(videoId = videoId, videoCourseId = courseId, videoTitle = "")
        }
        if (courseId > 0 && next.course?.id != courseId) {
            next = next.copy(
                course = AxingCourse(courseId, courseTitle.ifBlank { "当前课程" }),
                capability = AxingCapability.QA
            ).clearAutoPrompt()
        }
        if (next != _state.value) _state.value = next
        // 课程列表提前拉一份：没有课程上下文时，也要靠它判断输入里有没有点名付费未购课
        if (_state.value.courses.isEmpty()) loadCourses()
        // 首页入口（没有课程上下文）恢复最近会话；从课程详情进入保持新对话
        if (courseId <= 0) {
            resumeLatestSession()
        }
    }

    /**
     * 课程首页阿星入口：展示最近一条课程会话。
     *
     * 只恢复非社区会话：课程页阿星不应因为最近一条是社区问答就切到社区模式。
     * 拉不到会话 / 用户已经开始操作时保持空态，不影响新对话。
     */
    private fun resumeLatestSession() {
        if (autoResumeTried) return
        autoResumeTried = true
        viewModelScope.launch {
            try {
                val page = agentRepository.sessions(pageNum = 1, pageSize = SESSION_PAGE_SIZE)
                val latest = page.items.firstOrNull { it.scene != "community" } ?: return@launch
                val current = _state.value
                if (current.messages.isNotEmpty() || current.input.isNotBlank() ||
                    current.isThinking || current.sessionId > 0
                ) {
                    return@launch
                }
                openHistory(latest.toHistoryItem())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 恢复失败保持空态，用户仍可正常发起新对话
            }
        }
    }

    fun setInput(value: String) {
        // 用户手动编辑后，自动提示词不再覆盖他的文字
        update { it.copy(input = value, autoPrompt = false) }
    }

    /**
     * 课程摘要的提示词准备：选中课程后把 [summaryPrompt] 写进输入框，发送按钮直接可用。
     *
     * - 只在能力是课程摘要、且输入框为空 / 仍是上一次自动提示词时覆盖；
     * - 用户已经自己输入过内容（[autoPrompt] 为 false 且非空）就保持原样；
     * - 课程问答不调用这里，仍然要求用户自己输入问题。
     */
    private fun AxingUiState.withSummaryPrompt(course: AxingCourse?): AxingUiState {
        if (capability != AxingCapability.SUMMARY || course == null) return this
        if (input.isNotBlank() && !autoPrompt) return this
        val prompt = summaryPrompt(course)
        if (input == prompt && autoPrompt) return this
        return copy(input = prompt, autoPrompt = true)
    }

    /** 清掉课程摘要的自动提示词（切换能力 / 取消选择 / 发送后），用户的文字不动 */
    private fun AxingUiState.clearAutoPrompt(): AxingUiState =
        if (autoPrompt) copy(input = "", autoPrompt = false) else this

    /**
     * 选择能力。课程摘要 / 课程问答 / 生成 PPT / 视频总结依赖课程上下文：
     * 第一次点选中胶囊；再次点已选中的胶囊才弹课程列表。
     *
     * 视频总结特殊：弹层是「课程 → 视频」两级，选完视频才关闭；
     * 摘要 / 问答 / PPT 选完课程直接关闭。课程类能力还会默认选第一条课程，
     * 视频总结不默认选课（它必须落到某一节视频）。取消选中走胶囊上的 ×。
     */
    fun selectCapability(capability: AxingCapability) {
        if (_state.value.sessionScene == "community") {
            notify("社区问答只能围绕当前帖子提问，课程能力请从课程进入")
            return
        }
        val current = _state.value.capability
        when {
            current != capability -> {
                update {
                    // 从课程摘要切到别的能力：自动提示词不再适用，清掉，避免被当成新问题发出去
                    it.copy(capability = capability).clearAutoPrompt()
                }
                if (capability.needsCourse && !capability.needsVideo) ensureDefaultCourse()
            }
            capability == AxingCapability.VIDEO -> openCoursePicker(AxingPickerMode.VIDEO)
            capability.needsCourse -> openCoursePicker(AxingPickerMode.COURSE)
            else -> update { it.copy(capability = null) }
        }
    }

    fun clearCapability() {
        update { it.copy(capability = null).clearAutoPrompt() }
    }

    fun useSuggestion(suggestion: AxingSuggestion) {
        // 社区模式没有课程建议；空态本身也不会展示课程建议，这里做防御
        if (_state.value.sessionScene == "community") return
        update {
            it.copy(input = suggestion.text, autoPrompt = false, capability = suggestion.capability)
        }
        when {
            // 视频总结必须落到具体视频：直接打开「课程 → 视频」弹层
            suggestion.capability.needsVideo -> openCoursePicker(AxingPickerMode.VIDEO)
            suggestion.capability.needsCourse -> ensureDefaultCourse()
        }
    }

    fun consumeNotice() {
        update { it.copy(notice = null) }
    }

    private fun notify(message: String) {
        update { it.copy(notice = message) }
    }

    // ------------------------------------------------------------ 课程选择

    /** 普通选课：课程摘要 / 课程问答 / 生成 PPT / 回答卡上的课程标签 */
    fun openCoursePicker() = openCoursePicker(AxingPickerMode.COURSE)

    fun openCoursePicker(mode: AxingPickerMode) {
        update {
            it.copy(
                showCoursePicker = true,
                coursePickerMode = mode,
                videoPickerCourse = null,
                videos = emptyList(),
                videosError = null,
                videosLocked = false
            )
        }
        if (_state.value.courses.isEmpty()) loadCourses()
    }

    fun closeCoursePicker() {
        update {
            it.copy(
                showCoursePicker = false,
                videoPickerCourse = null,
                videos = emptyList(),
                videosError = null,
                videosLocked = false
            )
        }
    }

    /** 视频总结一级页点课程：进入该课程的视频列表 */
    fun openCourseVideos(course: AxingCourse) {
        if (course.locked) {
            // 付费未购课不能进入视频列表，用弹窗明确告知
            update { it.copy(lockedCoursePrompt = course) }
            return
        }
        update {
            it.copy(
                videoPickerCourse = course,
                videos = emptyList(),
                videosLoading = true,
                videosError = null,
                videosLocked = false
            )
        }
        loadVideos(course)
    }

    /** 视频列表右上角返回：回到课程列表 */
    fun backToCoursePicker() {
        update {
            it.copy(
                videoPickerCourse = null,
                videos = emptyList(),
                videosLoading = false,
                videosError = null,
                videosLocked = false
            )
        }
    }

    fun retryVideos() {
        val course = _state.value.videoPickerCourse ?: return
        if (_state.value.videosLoading || _state.value.videosLocked) return
        update { it.copy(videosLoading = true, videosError = null) }
        loadVideos(course)
    }

    /**
     * 拉课程详情里的章节 + 课时作为可选视频。
     *
     * 详情接口的 `videoLocked` 是权威锁定态：即使本地 `/course/my` 没拿到，
     * 也不会把未购买课程的课时列出来。
     */
    private fun loadVideos(course: AxingCourse) {
        viewModelScope.launch {
            try {
                val detail = courseRepository.getCourseDetail(course.id)
                if (detail.videoLocked == true || (detail.videoLocked == null && course.locked)) {
                    update {
                        it.copy(
                            videos = emptyList(),
                            videosLoading = false,
                            videosError = null,
                            videosLocked = true
                        )
                    }
                    return@launch
                }
                val items = buildList {
                    detail.chapters.forEach { chapter ->
                        chapter.lessons.forEach { lesson ->
                            add(
                                AxingVideo(
                                    id = lesson.lessonId,
                                    title = lesson.title.ifBlank { "未命名视频" },
                                    chapter = chapter.title,
                                    duration = lesson.duration
                                )
                            )
                        }
                    }
                    detail.lessons.forEach { lesson ->
                        add(
                            AxingVideo(
                                id = lesson.lessonId,
                                title = lesson.title.ifBlank { "未命名视频" },
                                chapter = "",
                                duration = lesson.duration
                            )
                        )
                    }
                }.filter { it.id > 0 }.distinctBy { it.id }
                update { it.copy(videos = items, videosLoading = false, videosError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update { it.copy(videosLoading = false, videosError = e.readableMessage()) }
            }
        }
    }

    /** 视频总结选了具体小节：课程 + videoId 一起落到上下文 */
    fun selectVideo(video: AxingVideo) {
        val course = _state.value.videoPickerCourse ?: return
        update {
            it.copy(
                course = course,
                videoId = video.id,
                videoTitle = video.title,
                videoCourseId = course.id,
                showCoursePicker = false,
                videoPickerCourse = null,
                videos = emptyList(),
                videosError = null,
                videosLocked = false
            )
        }
    }

    fun retryCourses() {
        val current = _state.value
        if (current.courses.isEmpty()) {
            update { it.copy(coursesTotal = 0, coursesPage = 0) }
            loadCourses()
        } else {
            loadCourses(page = current.coursesPage + 1)
        }
    }

    /** 课程选择弹层滚到底时继续加载，直到拿到后端全部课程 */
    fun loadMoreCourses() {
        val current = _state.value
        if (current.coursesLoading || current.courses.size >= current.coursesTotal) return
        loadCourses(page = current.coursesPage + 1)
    }

    /**
     * 课程类能力被选中时的兜底：还没有课程上下文就默认选列表第一条。
     * 课程没加载过时先拉第一页，拉到后由 [loadCourses] 补上默认课程。
     */
    private fun ensureDefaultCourse() {
        val current = _state.value
        if (current.course != null) {
            // 课程摘要：课程已就位时把预置提示词补进输入框
            update { it.withSummaryPrompt(it.course) }
            return
        }
        if (current.courses.isNotEmpty()) {
            // 跳过付费未购课：默认课程必须能直接提问
            update {
                val course = defaultSelectableCourse(it.courses)
                it.copy(course = course).withSummaryPrompt(course)
            }
        } else if (!current.coursesLoading) {
            loadCourses()
        }
    }

    private fun loadCourses(page: Int = 1) {
        if (_state.value.coursesLoading) return
        update { it.copy(coursesLoading = true, coursesError = null) }
        viewModelScope.launch {
            try {
                val result = courseRepository.getCourses(pageNum = page, pageSize = COURSE_PAGE_SIZE)
                // 课程列表接口不带 per-user 的已购态，额外拿一次「我的课程」做比对；
                // 取当前用户 ID 用于作者/管理员豁免（与后端 videoLocked 同口径）。
                val viewerId = runCatching { userPreferences.currentUserId() }
                    .getOrNull()?.toLongOrNull() ?: 0L
                val enrolled = loadEnrolledCourseIds()
                val mapped = result.list.map { course ->
                    AxingCourse(
                        id = course.courseId,
                        title = course.courseName,
                        subtitle = course.categoryName,
                        locked = isCourseLocked(course, viewerId, enrolled)
                    )
                }
                update {
                    val merged = if (page <= 1) {
                        mapped
                    } else {
                        (it.courses + mapped).distinctBy { course -> course.id }
                    }
                    // 只有用户已经点了课程类胶囊时才补默认课；单纯预拉列表不能替用户选课，
                    // 否则「没基于课程提问」的自由问答会被悄悄绑到第一门课上。
                    val wantsCourse = it.capability?.needsCourse == true
                    val defaultCourse = if (page <= 1 && it.course == null && wantsCourse) {
                        defaultSelectableCourse(merged)
                    } else {
                        null
                    }
                    it.copy(
                        coursesLoading = false,
                        courses = merged,
                        coursesTotal = result.total.toInt(),
                        coursesPage = page,
                        course = defaultCourse ?: it.course
                    ).withSummaryPrompt(defaultCourse ?: it.course)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update { it.copy(coursesLoading = false, coursesError = e.readableMessage()) }
            }
        }
    }

    /**
     * 当前用户已购/已加入的课程 ID（`GET /api/v1/course/my`）。
     *
     * 列表接口没有 `isJoined` / `videoLocked`，只能自己比对这份集合；
     * 拉取失败返回 null，调用方按「未知」处理，避免把已购课程误标成锁。
     */
    private suspend fun loadEnrolledCourseIds(): Set<Long>? {
        cachedEnrolledCourseIds?.let { return it }
        return runCatching {
            val ids = mutableSetOf<Long>()
            var page = 1
            while (page <= MY_COURSES_MAX_PAGES) {
                val result = courseRepository.getMyLearningCourses(pageNum = page, pageSize = 100)
                ids += result.list.map { it.courseId }
                if (ids.size >= result.total || result.list.isEmpty()) break
                page++
            }
            ids
        }.getOrNull()?.also { cachedEnrolledCourseIds = it }
    }

    /** 与后端 `videoLocked` 同口径：付费未购且不是作者/管理员才显示锁。 */
    private fun isCourseLocked(
        course: CourseDto,
        viewerId: Long,
        enrolled: Set<Long>?
    ): Boolean {
        if (course.price <= 0.0) return false
        if (viewerId == 1L) return false
        if (viewerId > 0 && course.authorId == viewerId) return false
        enrolled ?: return false
        return course.courseId !in enrolled
    }

    fun selectCourse(course: AxingCourse) {
        if (course.locked) {
            // 付费未购课不可选：保持当前课程不变，弹窗提示先购买
            update { it.copy(lockedCoursePrompt = course) }
            return
        }
        update {
            // 换到另一门课时，之前从别的课选中的 videoId 不能继续用
            val keepVideo = it.videoCourseId == course.id
            it.copy(
                course = course,
                showCoursePicker = false,
                videoPickerCourse = null,
                videos = emptyList(),
                videosError = null,
                videosLocked = false,
                videoId = if (keepVideo) it.videoId else 0,
                videoTitle = if (keepVideo) it.videoTitle else "",
                videoCourseId = if (keepVideo) it.videoCourseId else 0
            ).withSummaryPrompt(course)
        }
    }

    /** 关闭「课程未购买」提示弹窗 */
    fun dismissLockedCoursePrompt() {
        update { it.copy(lockedCoursePrompt = null) }
    }

    /**
     * 课程类能力发送前的硬校验。
     *
     * - 视频总结：必须已选具体视频；否则直接打开「课程 → 视频」弹层。
     * - 其余课程类能力（课程摘要 / 课程问答 / 生成 PPT）：必须有课程上下文且未锁定。
     *
     * 自由问答（[AxingCapability.GENERAL]）不依赖课程，直接跳过这里；它不带
     * `courseId`，没选课也不会问进某门课的知识库。点名未购课的拦截在 send() 里
     * 用 [mentionedLockedCourse] 单独做。
     */
    private fun ensureUnlockedCourse(capability: AxingCapability): Boolean {
        if (!capability.needsCourse) return true
        val state = _state.value
        if (capability.needsVideo && state.videoId <= 0) {
            notify("请先选择要总结的视频")
            openCoursePicker(AxingPickerMode.VIDEO)
            return false
        }
        val course = state.course
        when {
            course == null -> {
                notify("请先选择课程后再提问")
                openCoursePicker()
                return false
            }
            course.locked -> {
                // 用弹窗而不是 Toast：锁定课不允许继续提问
                update { it.copy(lockedCoursePrompt = course) }
                return false
            }
        }
        return true
    }

    /** 追加待发送图片：去重、最多 3 张（后端 `/agent/chat` 同一上限） */
    fun attachImage(uri: String) {
        val current = _state.value.images
        if (uri in current) return
        if (current.size >= MAX_CHAT_IMAGES) {
            notify("最多支持 $MAX_CHAT_IMAGES 张图片")
            return
        }
        // 改为带图提问时不再保留课程摘要的自动提示词，避免把摘要问题一起发出去
        update { it.copy(images = it.images + uri).clearAutoPrompt() }
    }

    fun removeImage(uri: String) {
        update { it.copy(images = it.images.filterNot { item -> item == uri }) }
    }

    fun clearImage() {
        update { it.copy(images = emptyList()) }
    }

    // ------------------------------------------------------------ 历史会话

    fun openDrawer() {
        update { it.copy(showDrawer = true) }
        loadSessions()
    }

    fun closeDrawer() {
        update { it.copy(showDrawer = false) }
    }

    fun retrySessions() = loadSessions()

    /** 加载更多历史会话（后端分页，20 条一页） */
    fun loadMoreSessions() {
        val current = _state.value
        if (current.sessionsLoading || current.sessions.size >= current.sessionTotal) return
        loadSessions(page = current.sessions.size / SESSION_PAGE_SIZE + 1)
    }

    private fun loadSessions(page: Int = 1) {
        if (_state.value.sessionsLoading) return
        update { it.copy(sessionsLoading = true, sessionsError = null) }
        viewModelScope.launch {
            try {
                val result = agentRepository.sessions(pageNum = page, pageSize = SESSION_PAGE_SIZE)
                val mapped = result.items.map { session -> session.toHistoryItem() }
                update {
                    val merged = if (page <= 1) {
                        mapped
                    } else {
                        (it.sessions + mapped).distinctBy { item -> item.sessionId }
                    }
                    it.copy(
                        sessionsLoading = false,
                        sessions = merged,
                        sessionTotal = result.total
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update { it.copy(sessionsLoading = false, sessionsError = e.readableMessage()) }
            }
        }
    }

    private fun AgentSessionDto.toHistoryItem(): AxingHistoryItem {
        val time = lastMessageTime.takeIf { it.isNotBlank() }?.let { " · ${shortDate(it)}" }.orEmpty()
        return AxingHistoryItem(
            sessionId = sessionId,
            title = historyTitle(title, scene),
            meta = sceneLabel(scene) + time,
            scene = scene
        )
    }

    /**
     * 社区会话的标题是首条消息「我正在看社区帖子《…》。问题」的前 30 字，
     * 直接展示会变成「我正在看社区帖子《MySQL 索…」。这里只留帖子标题部分。
     */
    private fun historyTitle(raw: String, scene: String): String {
        if (scene != "community") return raw.ifBlank { "未命名对话" }
        val postTitle = raw
            .removePrefix("我正在看社区帖子《")
            .substringBefore("》。")
            .substringBefore("》")
            .trim()
        return postTitle.ifBlank { "社区问答" }
    }

    /** 从社区会话首条用户消息里还原帖子标题（用于社区模式顶部提示） */
    private fun communityPostTitleOf(firstUserMessage: String): String =
        Regex("我正在看社区帖子《(.+?)》")
            .find(firstUserMessage)
            ?.groupValues
            ?.getOrNull(1)
            .orEmpty()

    /**
     * 去掉社区消息里的帖子上下文，只留用户问题。
     *
     * 新版本每轮都会带「我正在看社区帖子《…》 + 帖子信息 / 正文 / 评论 + 【我的问题】」，
     * 历史里展示完整上下文会很吵，所以优先从【我的问题】标记后取；老会话没有标记时
     * 仍按原来的「》。」前缀兜底。
     */
    private fun stripCommunityPrefix(text: String): String {
        val afterMarker = text.substringAfter("【我的问题】", "")
        if (afterMarker.isNotBlank()) return afterMarker.trim()
        return text.substringAfter("》。", text).trim().ifBlank { text }
    }

    private fun shortDate(value: String): String =
        if (value.length >= 16) value.substring(5, 16) else value

    /** 打开历史会话：按 sessionId 拉真实消息（默认最近 30 条，可向上翻页） */
    fun openHistory(item: AxingHistoryItem) {
        replyJob?.cancel()
        val community = item.scene == "community"
        update {
            it.copy(
                messages = emptyList(),
                input = "",
                autoPrompt = false,
                images = emptyList(),
                capability = null,
                showDrawer = false,
                showCoursePicker = false,
                sessionId = item.sessionId,
                sessionScene = item.scene,
                // 社区会话与课程上下文互斥：进入社区会话时清掉课程 / 视频 / PPT 上下文
                course = if (community) null else it.course,
                videoId = if (community) 0 else it.videoId,
                videoCourseId = if (community) 0 else it.videoCourseId,
                videoTitle = if (community) "" else it.videoTitle,
                communityPostTitle = "",
                isThinking = true,
                thinkingLabel = "正在载入历史对话…",
                activeTaskId = 0,
                hasEarlier = false,
                firstMessageId = 0
            )
        }
        replyJob = viewModelScope.launch {
            try {
                val list = agentRepository.messages(item.sessionId)
                val ui = list.mapNotNull { message -> message.toUiMessage(item.scene) }
                val postTitle = if (community) {
                    communityPostTitleOf(list.firstOrNull { it.role == "user" }?.content.orEmpty())
                } else {
                    ""
                }
                update {
                    it.copy(
                        isThinking = false,
                        messages = ui,
                        communityPostTitle = postTitle,
                        hasEarlier = list.size >= HISTORY_PAGE_SIZE,
                        firstMessageId = list.firstOrNull()?.messageId ?: 0
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update {
                    it.copy(
                        isThinking = false,
                        messages = listOf(AxingMessage.Error(e.readableMessage()))
                    )
                }
            }
        }
    }

    /** 向上翻更早的消息（走 beforeMessageId 游标） */
    fun loadEarlier() {
        val current = _state.value
        if (current.loadingEarlier || !current.hasEarlier || current.firstMessageId <= 0) return
        if (current.sessionId <= 0) return
        update { it.copy(loadingEarlier = true) }
        viewModelScope.launch {
            try {
                val list = agentRepository.messages(current.sessionId, current.firstMessageId)
                val older = list.mapNotNull { message ->
                    message.toUiMessage(current.sessionScene)
                }
                update {
                    it.copy(
                        loadingEarlier = false,
                        messages = older + it.messages,
                        hasEarlier = list.size >= HISTORY_PAGE_SIZE,
                        firstMessageId = list.firstOrNull()?.messageId ?: it.firstMessageId
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update { it.copy(loadingEarlier = false) }
                notify(e.readableMessage())
            }
        }
    }

    // ------------------------------------------------------------ 会话重命名 / 删除

    fun openSessionMenu(item: AxingHistoryItem) {
        update { it.copy(sessionMenu = item) }
    }

    fun closeSessionMenu() {
        update { it.copy(sessionMenu = null) }
    }

    fun startRename(item: AxingHistoryItem) {
        update {
            it.copy(
                sessionMenu = null,
                renameTarget = item,
                renameDraft = item.title
            )
        }
    }

    fun setRenameDraft(value: String) {
        update { it.copy(renameDraft = value) }
    }

    fun cancelRename() {
        update { it.copy(renameTarget = null, renameDraft = "") }
    }

    fun confirmRename() {
        val target = _state.value.renameTarget ?: return
        val title = _state.value.renameDraft.trim()
        if (title.isEmpty()) {
            notify("会话标题不能为空")
            return
        }
        update { it.copy(renameTarget = null, renameDraft = "") }
        viewModelScope.launch {
            try {
                agentRepository.renameSession(target.sessionId, title)
                update { state ->
                    state.copy(
                        sessions = state.sessions.map {
                            if (it.sessionId == target.sessionId) it.copy(title = title) else it
                        }
                    )
                }
                notify("已重命名")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                notify(e.readableMessage())
            }
        }
    }

    fun startDelete(item: AxingHistoryItem) {
        update { it.copy(sessionMenu = null, deleteTarget = item) }
    }

    fun cancelDelete() {
        update { it.copy(deleteTarget = null) }
    }

    fun confirmDelete() {
        val target = _state.value.deleteTarget ?: return
        update { it.copy(deleteTarget = null) }
        viewModelScope.launch {
            try {
                agentRepository.deleteSession(target.sessionId)
                update { state ->
                    state.copy(
                        sessions = state.sessions.filterNot { it.sessionId == target.sessionId },
                        sessionTotal = (state.sessionTotal - 1).coerceAtLeast(0)
                    )
                }
                if (_state.value.sessionId == target.sessionId) newChat()
                notify("已删除会话")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                notify(e.readableMessage())
            }
        }
    }

    fun newChat() {
        cancelRunningTask()
        replyJob?.cancel()
        update {
            it.copy(
                messages = emptyList(),
                input = "",
                autoPrompt = false,
                capability = null,
                images = emptyList(),
                isThinking = false,
                activeTaskId = 0,
                cancelling = false,
                showDrawer = false,
                sessionId = 0,
                sessionScene = "chat",
                communityPostTitle = "",
                hasEarlier = false,
                firstMessageId = 0
            )
        }
        // 后端支持先建空会话：历史列表里立刻出现这条「新对话」。
        // 建失败就退回老行为（首条消息由后端自动建会话），不影响发消息。
        viewModelScope.launch {
            try {
                val session = agentRepository.createSession("新对话")
                // 等待期间用户已经发出第一条消息，就别用空会话 ID 覆盖掉
                if (session.sessionId > 0 && _state.value.messages.isEmpty()) {
                    update { it.copy(sessionId = session.sessionId, sessionScene = "chat") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                notify("新建会话失败，发送第一条消息时会自动创建")
            }
        }
    }

    // ------------------------------------------------------------ 长期记忆

    fun openMemories() {
        update { it.copy(showDrawer = false, memory = it.memory.copy(visible = true)) }
        loadMemories()
    }

    fun closeMemories() {
        memoryJob?.cancel()
        update { it.copy(memory = AxingMemoryUiState()) }
    }

    fun retryMemories() = loadMemories()

    private fun loadMemories() {
        if (_state.value.memory.loading) return
        update { it.copy(memory = it.memory.copy(loading = true, error = null)) }
        memoryJob = viewModelScope.launch {
            try {
                val list = agentRepository.memories()
                update {
                    it.copy(memory = it.memory.copy(loading = false, items = list, error = null))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update {
                    it.copy(memory = it.memory.copy(loading = false, error = e.readableMessage()))
                }
            }
        }
    }

    fun setMemoryDraft(value: String) {
        update { it.copy(memory = it.memory.copy(draft = value.take(MEMORY_MAX_LENGTH))) }
    }

    fun editMemory(memory: AgentMemoryDto) {
        update {
            it.copy(
                memory = it.memory.copy(
                    editingId = memory.memoryId,
                    draft = memory.content.take(MEMORY_MAX_LENGTH)
                )
            )
        }
    }

    fun cancelMemoryEdit() {
        update { it.copy(memory = it.memory.copy(editingId = 0, draft = "")) }
    }

    fun saveMemoryDraft() {
        val current = _state.value.memory
        val content = current.draft.trim()
        if (content.isEmpty()) {
            notify("记忆内容不能为空")
            return
        }
        if (current.busy) return
        update { it.copy(memory = it.memory.copy(busy = true, error = null)) }
        viewModelScope.launch {
            try {
                if (current.editingId > 0) {
                    agentRepository.updateMemory(current.editingId, content)
                } else {
                    agentRepository.addMemory(content, "app")
                }
                update {
                    it.copy(
                        memory = it.memory.copy(
                            busy = false,
                            draft = "",
                            editingId = 0,
                            error = null
                        )
                    )
                }
                notify("已保存")
                loadMemories()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update {
                    it.copy(memory = it.memory.copy(busy = false, error = e.readableMessage()))
                }
            }
        }
    }

    fun deleteMemory(memoryId: Long) {
        viewModelScope.launch {
            try {
                agentRepository.deleteMemory(memoryId)
                update { state ->
                    state.copy(memory = state.memory.copy(items = state.memory.items.filterNot { it.memoryId == memoryId }))
                }
                notify("已删除记忆")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                notify(e.readableMessage())
            }
        }
    }

    /** 模型提议的记忆：保存后调用 POST /agent/memories（后端按内容幂等） */
    fun saveMemoryCandidate(candidateId: String, content: String) {
        if (_state.value.candidateStates[candidateId] != null) return
        viewModelScope.launch {
            try {
                agentRepository.addMemory(content, "app")
                update { it.copy(candidateStates = it.candidateStates + (candidateId to "saved")) }
                notify("已记住这条信息")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                notify(e.readableMessage())
            }
        }
    }

    fun ignoreMemoryCandidate(candidateId: String) {
        update { it.copy(candidateStates = it.candidateStates + (candidateId to "ignored")) }
    }

    // ------------------------------------------------------------ 发送

    fun send() {
        val current = _state.value
        if (current.isThinking) return
        // 社区模式：只允许文字、只走社区问答；不选课程、不允许图片
        if (current.sessionScene == "community") {
            val question = current.input.trim()
            if (question.isEmpty()) return
            if (current.images.isNotEmpty()) {
                notify("社区问答只支持文字提问")
                return
            }
            if (current.sessionId <= 0) {
                notify("社区会话已失效，请从帖子重新进入")
                return
            }
            update {
                it.copy(
                    messages = it.messages + AxingMessage.User(question),
                    input = "",
                    autoPrompt = false,
                    images = emptyList(),
                    capability = null,
                    isThinking = true,
                    thinkingLabel = thinkingLabelOf(AxingCapability.COMMUNITY),
                    activeTaskId = 0,
                    cancelling = false
                )
            }
            dispatch(question, AxingCapability.COMMUNITY, emptyList(), typed = question)
            return
        }
        val images = current.images
        // 只点了能力、没有输入时，气泡里补一句可读的话；真正提交的标题类参数仍用 typed
        val typed = current.input.trim()
        val text = typed.ifBlank {
            when {
                images.isNotEmpty() -> if (images.size > 1) "请描述这几张图片的内容" else "请描述这张图片的内容"
                // 课程摘要即使输入框被清空也补一句带课程名的摘要提示词
                current.capability == AxingCapability.SUMMARY && current.course != null ->
                    summaryPrompt(current.course)
                current.capability != null -> "帮我${current.capability.label}"
                else -> return
            }
        }
        // 带图提问一律按课程问答处理：图片本身就是问题主体，后端 /chat 没有课程也能识别。
        // 这里不能再走「课程 / 视频」的能力推断与选课拦截，否则首页上传图片会被选课弹层挡住、
        // 或者因为输入里带「视频」「总结」被路由到视频总结/PPT，看起来就是「图片发不出去、识别不了」。
        val hasImages = images.isNotEmpty()
        // 没有课程上下文时，没点胶囊的自由输入交给模型判断要做什么（GENERAL，请求不带 courseId）
        val capability = if (hasImages) {
            AxingCapability.QA
        } else {
            current.capability ?: inferCapability(text, hasCourse = current.course != null)
        }
        if (!hasImages) {
            if (!ensureUnlockedCourse(capability)) return
            // 不管有没有选课，输入里点名了付费未购课都要拦：自由问答也不能绕过去问未购买课程。
            // 课程摘要自动预置（或输入为空时补上）的提示词只含当前课程名，不用再反查，
            // 避免两门课名称互相包含时误弹购买弹窗。
            val autoSummary = capability == AxingCapability.SUMMARY && current.course != null &&
                (current.autoPrompt || typed.isBlank())
            if (!autoSummary) {
                mentionedLockedCourse(text, current.courses)?.let { locked ->
                    update { it.copy(lockedCoursePrompt = locked) }
                    return
                }
            }
            // 课程列表还没拉到时补一次，下次提问就能命中上面的拦截
            if (current.courses.isEmpty() && !current.coursesLoading) loadCourses()
        }
        update {
            it.copy(
                messages = it.messages + AxingMessage.User(text, images),
                input = "",
                autoPrompt = false,
                images = emptyList(),
                capability = null,
                isThinking = true,
                thinkingLabel = thinkingLabelOf(capability),
                activeTaskId = 0,
                cancelling = false
            )
        }
        dispatch(text, capability, images, typed = typed)
    }

    fun regenerate() {
        val current = _state.value
        if (current.isThinking) return
        val lastUser = current.messages.lastOrNull { it is AxingMessage.User } as? AxingMessage.User
            ?: return
        val community = current.sessionScene == "community"
        // 带图提问和发送时保持同一套规则：按课程问答重发，不要求课程/视频上下文
        val hasImages = lastUser.images.isNotEmpty()
        val capability = when {
            community -> AxingCapability.COMMUNITY
            hasImages -> AxingCapability.QA
            else -> {
                val previous = (current.messages.lastOrNull { it is AxingMessage.Assistant }
                    as? AxingMessage.Assistant)?.answer?.capability
                // 历史里的课程问答在没有课程上下文时同样按自由问答重发，
                // 否则「重新生成」会被选课弹层挡住
                if (previous != null && (!previous.needsCourse || current.course != null)) {
                    previous
                } else {
                    inferCapability(lastUser.text, hasCourse = current.course != null)
                }
            }
        }
        if (!community && !hasImages && !ensureUnlockedCourse(capability)) return
        // 社区会话的首条消息带着「我正在看社区帖子《…》。」前缀，重问时去掉前缀再提交
        val question = if (community) stripCommunityPrefix(lastUser.text) else lastUser.text
        // 重新生成同样要拦住未购课程内容，不能靠重试绕过选课限制。
        // 课程摘要的自动提示词只含当前课程名，跳过反查，避免课程名互相包含时误弹购买。
        val autoSummary = capability == AxingCapability.SUMMARY &&
            lastUser.text == current.course?.let { summaryPrompt(it) }
        if (!community && !hasImages && !autoSummary) {
            mentionedLockedCourse(question, current.courses)?.let { locked ->
                update { it.copy(lockedCoursePrompt = locked) }
                return
            }
        }
        replyJob?.cancel()
        update {
            it.copy(
                messages = it.messages.dropLastWhile {
                    it is AxingMessage.Assistant || it is AxingMessage.Error
                },
                isThinking = true,
                thinkingLabel = thinkingLabelOf(capability),
                activeTaskId = 0
            )
        }
        dispatch(question, capability, lastUser.images, typed = question)
    }

    /** 回答卡上的「做成 PPT」：用当前课程生成，不需要用户再输入 */
    fun makePpt() {
        if (_state.value.isThinking) return
        if (_state.value.sessionScene == "community") {
            notify("社区问答不支持生成 PPT，请到课程问答里使用")
            return
        }
        val course = _state.value.course
        if (course == null) {
            // 自由问答没有课程上下文：先选一门课，免得生成一份不挂课程的 PPT
            notify("请先选择课程后再生成 PPT")
            openCoursePicker(AxingPickerMode.COURSE)
            return
        }
        if (course.locked) {
            notify("《${course.title}》还未购买，购买后才能生成 PPT")
            return
        }
        val text = "《${course.title}》课程汇报"
        update {
            it.copy(
                messages = it.messages + AxingMessage.User("把课程内容做成一份 PPT"),
                capability = null,
                isThinking = true,
                thinkingLabel = thinkingLabelOf(AxingCapability.PPT),
                activeTaskId = 0
            )
        }
        launchAnswer { answerPpt(text) }
    }

    fun openDeck(deck: AxingDeck) {
        update { it.copy(fullscreenDeck = deck) }
    }

    fun closeDeck() {
        update { it.copy(fullscreenDeck = null) }
    }

    /** 停止正在执行的长任务：只请求取消，轮询会读到 CANCELED */
    fun cancelRunningTask() {
        val taskId = _state.value.activeTaskId
        if (taskId <= 0 || _state.value.cancelling) return
        update { it.copy(cancelling = true) }
        viewModelScope.launch {
            try {
                val canceled = agentRepository.cancelTask(taskId)
                notify(if (canceled) "已请求停止任务" else "任务已结束")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                notify(e.readableMessage())
            } finally {
                update { it.copy(cancelling = false) }
            }
        }
    }

    private fun dispatch(
        text: String,
        capability: AxingCapability,
        images: List<String>,
        typed: String = ""
    ) {
        launchAnswer {
            if (capability == AxingCapability.COMMUNITY) {
                answerCommunity(text)
                return@launchAnswer
            }
            if (images.isNotEmpty()) {
                // 带图提问统一走课程问答：后端 /chat 接收 imageUrls
                answerChat(text, AxingCapability.QA, images)
                return@launchAnswer
            }
            when (capability) {
                AxingCapability.VIDEO -> answerVideo()
                AxingCapability.PPT -> answerPpt(typed.ifBlank { text })
                AxingCapability.STUDY -> answerStudy()
                AxingCapability.COMMUNITY -> answerCommunity(text)
                AxingCapability.SUMMARY, AxingCapability.QA, AxingCapability.GENERAL ->
                    answerChat(text, capability, emptyList())
            }
        }
    }

    private fun launchAnswer(block: suspend () -> Unit) {
        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                update {
                    it.copy(
                        isThinking = false,
                        activeTaskId = 0,
                        messages = it.messages + AxingMessage.Error(e.readableMessage())
                    )
                }
            }
        }
    }

    private fun pushAnswer(answer: AxingAnswer) {
        update {
            it.copy(
                isThinking = false,
                activeTaskId = 0,
                cancelling = false,
                messages = it.messages + AxingMessage.Assistant(answer)
            )
        }
    }

    private fun thinkingLabelOf(capability: AxingCapability): String = when (capability) {
        AxingCapability.VIDEO -> "正在分析视频…"
        AxingCapability.PPT -> "正在生成幻灯片…"
        AxingCapability.STUDY -> "正在统计学习数据…"
        AxingCapability.COMMUNITY -> "阿星正在检索社区帖子…"
        AxingCapability.SUMMARY, AxingCapability.QA, AxingCapability.GENERAL ->
            "阿星正在整理回答…"
    }

    // ------------------------------------------------------------ 各能力实现

    /** 会话延续：只有场景匹配时才复用后端 sessionId，避免两种问答串到一个会话里 */
    private fun continuationId(vararg scenes: String): Long? =
        _state.value.sessionId.takeIf { it > 0 && _state.value.sessionScene in scenes }

    private suspend fun answerChat(
        text: String,
        capability: AxingCapability,
        imageUris: List<String>
    ) {
        val course = _state.value.course
        // 社区会话不能当作课程会话续用
        val sessionId = continuationId("chat", "course")
        // 逐张上传，任意一张失败即中止（后端要求地址必须来自本平台 OSS）
        val imageUrls = buildList { imageUris.forEach { add(uploadChatImage(it)) } }

        val result = agentRepository.chat(
            question = text,
            courseId = course?.id?.takeIf { it > 0 },
            sessionId = sessionId,
            imageUrls = imageUrls
        )

        if (result.answer.isBlank() && result.refs.isEmpty() && result.memoryCandidates.isEmpty()) {
            throw ApiException(-1, "阿星没有返回内容，请换个问法再试")
        }
        update {
            it.copy(
                sessionId = result.sessionId.takeIf { id -> id > 0 } ?: it.sessionId,
                sessionScene = if (sessionId != null) it.sessionScene else "course"
            )
        }
        val blocks = buildList {
            if (result.answer.isNotBlank()) add(AxingBlock.Paragraph(result.answer))
            addRefBlocks(result.refs)
            if (result.memoryCandidates.isNotEmpty()) {
                add(
                    AxingBlock.MemoryOptions(
                        result.memoryCandidates.map {
                            AxingMemoryOption(it.candidateId, it.content, it.reason)
                        }
                    )
                )
            }
        }
        pushAnswer(
            AxingAnswer(
                capability = capability,
                course = course,
                heading = null,
                blocks = blocks,
                caption = when {
                    result.memoryCandidates.isNotEmpty() -> "上面的信息可以保存为长期记忆，下次对话我会记得。"
                    result.refs.isEmpty() -> null
                    result.refs.any { it.isPost } -> "来源：社区帖子检索"
                    else -> "来源：课程知识库检索"
                }
            )
        )
    }

    /**
     * 社区问答：只走 `/agent/community/ask`，用 sessionId 延续同一个社区会话。
     *
     * 与课程问答共用同一套会话 / 历史 / 长期记忆，但不带 courseId、
     * 不出现课程能力，也不生成 PPT。
     */
    private suspend fun answerCommunity(text: String) {
        val sessionId = continuationId("community")
        val result = agentRepository.communityAsk(question = text, sessionId = sessionId)
        if (result.answer.isBlank() && result.refs.isEmpty()) {
            throw ApiException(-1, "阿星没有返回内容，请换个问法再试")
        }
        update {
            it.copy(
                sessionId = result.sessionId.takeIf { id -> id > 0 } ?: it.sessionId,
                sessionScene = "community"
            )
        }
        val blocks = buildList {
            if (result.answer.isNotBlank()) add(AxingBlock.Paragraph(result.answer))
            addRefBlocks(result.refs)
        }
        pushAnswer(
            AxingAnswer(
                capability = AxingCapability.COMMUNITY,
                course = null,
                heading = null,
                blocks = blocks,
                caption = if (result.refs.isNotEmpty()) "来源：社区帖子检索" else null
            )
        )
    }

    private suspend fun answerStudy() {
        val stats = studyRepository.getStats()
        val weekMinutes = stats.weekMinutes.sumOf { it.minutes }
        val summary = if (weekMinutes > 0) {
            "最近 7 天累计学习 ${durationText(weekMinutes)}，连续学习 ${stats.continuousDays} 天。"
        } else {
            "最近 7 天还没有学习记录，先去看一节课吧。"
        }
        val bullets = buildList {
            add("今日学习 ${stats.todayMinutes} 分钟。")
            stats.todayCourseMinutes?.let { add("今日课程 $it 分钟。") }
            stats.todayArticleMinutes?.let { add("今日阅读文章 $it 分钟。") }
            val learning = stats.learningCourses?.let { "，在学 $it 门" }.orEmpty()
            add("已完成课程 ${stats.completedCourses} 门$learning。")
            stats.readPostsWeek?.let { add("本周阅读文章 $it 篇。") }
            add("累计笔记 ${stats.noteCount} 条。")
        }
        pushAnswer(
            AxingAnswer(
                capability = AxingCapability.STUDY,
                course = null,
                heading = "最近 7 天学习数据",
                blocks = listOf(
                    AxingBlock.Paragraph(summary),
                    AxingBlock.Bullets(bullets)
                ),
                caption = "数据来自学习记录接口"
            )
        )
    }

    private suspend fun answerVideo() {
        val videoId = _state.value.videoId
        if (videoId <= 0) {
            pushAnswer(
                AxingAnswer(
                    capability = AxingCapability.VIDEO,
                    course = _state.value.course,
                    heading = null,
                    blocks = listOf(
                        AxingBlock.Paragraph(
                            "视频总结需要带上具体小节：打开课程视频，点右上角的「问阿星」，" +
                                "我就能读到当前这一节的转写内容。"
                        )
                    )
                )
            )
            return
        }
        val start = agentRepository.startVideoSummary(
            videoId = videoId,
            sessionId = continuationId("video", "chat")
        )
        update {
            it.copy(
                sessionId = start.sessionId.takeIf { id -> id > 0 } ?: it.sessionId,
                sessionScene = "video",
                activeTaskId = start.taskId,
                thinkingLabel = "正在分析视频…"
            )
        }
        val task = try {
            agentRepository.awaitTask(start.taskId) { current ->
                update { it.copy(thinkingLabel = progressLabel("正在分析视频", current.progress)) }
            }
        } finally {
            update { it.copy(activeTaskId = 0) }
        }
        if (task.status == AgentTaskDto.STATUS_CANCELED) {
            pushAnswer(
                AxingAnswer(
                    capability = AxingCapability.VIDEO,
                    course = _state.value.course,
                    heading = "已取消总结",
                    blocks = listOf(AxingBlock.Paragraph("已停止分析视频，可以重新发起。"))
                )
            )
            return
        }
        if (!task.isSuccess) {
            throw ApiException(-1, task.errorMsg.ifBlank { "视频总结失败，请稍后重试" })
        }
        val summary = AgentRepository.parseVideoSummary(task.outputJson)
            ?: throw ApiException(-1, "视频总结结果为空")
        val title = summary.videoTitle.ifBlank { "当前视频" }
        val heading = if (summary.durationMinutes > 0) {
            "《$title》· ${summary.durationMinutes} 分钟视频总结"
        } else {
            "《$title》视频总结"
        }
        pushAnswer(
            AxingAnswer(
                capability = AxingCapability.VIDEO,
                course = _state.value.course,
                heading = heading,
                // 只保留总结正文：不再附视频字幕卡片和「由视频转写内容生成…」小字
                blocks = listOf(
                    AxingBlock.Paragraph(summary.summary.ifBlank { "这一节还没有可用的转写内容。" })
                ),
                // 兜底内容不是转写来的，这句提示要留着
                caption = if (summary.fallback) "没有可用的字幕，以上内容基于课程信息生成。" else null
            )
        )
    }

    private suspend fun answerPpt(topic: String) {
        val course = _state.value.course
        // 用户可能输入「把 Java 集合做成一份 PPT」：去掉前缀与动宾尾巴后只留标题
        var cleaned = topic.trim()
            .replace(PPT_PREFIX, "")
            .replace(PPT_SUFFIX, "")
            .trim()
        // 「总结这门课并做成一份 PPT」剥掉尾巴后会留下孤零零的「并」，一并清掉
        while (true) {
            val next = cleaned.replace(PPT_TAIL, "").trim()
            if (next == cleaned) break
            cleaned = next
        }
        val genericTopic = cleaned in PPT_GENERIC_TOPICS
        val title = cleaned.takeIf { it.isNotBlank() && it.length <= 100 && !genericTopic }
            ?: course?.title?.takeIf { it.isNotBlank() }?.let { "《$it》课程汇报" }
            ?: "课程学习总结"
        val start = agentRepository.startPpt(
            topic = title,
            videoId = _state.value.videoId.takeIf { it > 0 },
            sessionId = continuationId("ppt", "chat")
        )
        update {
            it.copy(
                sessionId = start.sessionId.takeIf { id -> id > 0 } ?: it.sessionId,
                sessionScene = "ppt",
                activeTaskId = start.taskId,
                thinkingLabel = "正在生成幻灯片…"
            )
        }
        val task = try {
            agentRepository.awaitTask(start.taskId) { current ->
                update { it.copy(thinkingLabel = progressLabel("正在生成幻灯片", current.progress)) }
            }
        } finally {
            update { it.copy(activeTaskId = 0) }
        }
        if (task.status == AgentTaskDto.STATUS_CANCELED) {
            pushAnswer(
                AxingAnswer(
                    capability = AxingCapability.PPT,
                    course = course,
                    heading = "已取消生成",
                    blocks = listOf(AxingBlock.Paragraph("已停止生成 PPT，可以重新发起。"))
                )
            )
            return
        }
        if (!task.isSuccess) {
            throw ApiException(-1, task.errorMsg.ifBlank { "PPT 生成失败，请稍后重试" })
        }
        val ppt = AgentRepository.parsePpt(task.outputJson)
            ?: throw ApiException(-1, "PPT 生成结果为空")
        val deck = ppt.toDeck(course)
        pushAnswer(
            AxingAnswer(
                capability = AxingCapability.PPT,
                course = course,
                heading = null,
                blocks = listOf(AxingBlock.Deck(deck)),
                caption = buildString {
                    append("共 ${deck.slides.size} 页 · 可全屏演示")
                    if (deck.fileUrl.isNotBlank()) append("，导出可下载 PPTX 文件。") else append("。")
                }
            )
        )
    }

    // ------------------------------------------------------------ 历史消息还原

    private fun AgentMessageDto.toUiMessage(scene: String): AxingMessage? = when (role) {
        "user" -> AxingMessage.User(
            // 社区会话首条消息带着「我正在看社区帖子《…》。」前缀，气泡里只展示真正的问题
            text = if (scene == "community") stripCommunityPrefix(content) else content,
            images = images
        )
        "assistant" -> AxingMessage.Assistant(
            AxingAnswer(
                capability = capabilityOf(scene, contentType, task?.taskType),
                course = null,
                heading = null,
                blocks = messageBlocks(this, scene),
                caption = null
            )
        )
        else -> null
    }

    private fun capabilityOf(scene: String, contentType: String, taskType: String?): AxingCapability =
        when {
            taskType == AgentTaskDto.TYPE_PPT || scene == "ppt" -> AxingCapability.PPT
            taskType == AgentTaskDto.TYPE_VIDEO_SUMMARY ||
                taskType == AgentTaskDto.TYPE_VIDEO_SUBTITLE || scene == "video" -> AxingCapability.VIDEO
            scene == "community" -> AxingCapability.COMMUNITY
            else -> AxingCapability.QA
        }

    private fun messageBlocks(
        message: AgentMessageDto,
        scene: String
    ): List<AxingBlock> = buildList {
        if (message.contentType == "task") {
            val task = message.task
            if (task != null) {
                addTaskResultBlocks(task)
            } else if (message.content.isNotBlank()) {
                add(AxingBlock.Paragraph(message.content))
            }
            return@buildList
        }
        if (message.content.isNotBlank()) add(AxingBlock.Paragraph(message.content))
        addRefBlocks(message.refs)
    }

    private fun MutableList<AxingBlock>.addTaskResultBlocks(task: AgentTaskDto) {
        val title = taskTitle(task.taskType)
        when (task.status) {
            AgentTaskDto.STATUS_SUCCESS -> when (task.taskType) {
                AgentTaskDto.TYPE_PPT -> {
                    val ppt = AgentRepository.parsePpt(task.outputJson)
                    if (ppt != null) {
                        add(AxingBlock.Deck(ppt.toDeck(null)))
                    } else {
                        add(taskCardBlock(title, task, "结果解析失败"))
                    }
                }
                AgentTaskDto.TYPE_VIDEO_SUMMARY -> {
                    val summary = AgentRepository.parseVideoSummary(task.outputJson)
                    if (summary != null) {
                        // 视频总结只展示正文，历史消息里也不再补字幕卡片
                        add(AxingBlock.Paragraph(summary.summary))
                    } else {
                        add(taskCardBlock(title, task, "结果解析失败"))
                    }
                }
                AgentTaskDto.TYPE_VIDEO_SUBTITLE -> {
                    val subtitle = AgentRepository.parseSubtitle(task.outputJson)
                    if (subtitle != null) {
                        add(AxingBlock.SubtitleCard(subtitle.toUiSubtitle()))
                    } else {
                        add(taskCardBlock(title, task, "结果解析失败"))
                    }
                }
                else -> add(taskCardBlock(title, task, ""))
            }
            AgentTaskDto.STATUS_FAILED ->
                add(taskCardBlock(title, task, task.errorMsg.ifBlank { "任务执行失败" }))
            AgentTaskDto.STATUS_CANCELED ->
                add(taskCardBlock(title, task, "任务已取消"))
            else ->
                add(taskCardBlock(title, task, "任务处理中，完成后可在此查看"))
        }
    }

    private fun taskCardBlock(title: String, task: AgentTaskDto, detail: String): AxingBlock =
        AxingBlock.TaskCard(
            AxingTaskInfo(
                title = title,
                status = task.status,
                detail = detail,
                errorMsg = task.errorMsg
            )
        )

    private fun taskTitle(taskType: String): String = when (taskType) {
        AgentTaskDto.TYPE_PPT -> "PPT 生成"
        AgentTaskDto.TYPE_VIDEO_SUMMARY -> "视频总结"
        AgentTaskDto.TYPE_VIDEO_SUBTITLE -> "视频字幕"
        else -> "异步任务"
    }

    private fun MutableList<AxingBlock>.addRefBlocks(refs: List<AgentRef>) {
        if (refs.isEmpty()) return
        val posts = refs.filter { it.isPost }
        val courses = refs.filter { it.isCourse }
        if (posts.isNotEmpty()) {
            add(
                AxingBlock.Quotes(
                    posts.map {
                        AxingQuote(
                            title = it.postTitle.ifBlank { it.title.ifBlank { "相关帖子" } },
                            excerpt = it.excerpt.ifBlank { it.category.ifBlank { "社区帖子" } }
                        )
                    }
                )
            )
        }
        if (courses.isNotEmpty()) {
            add(
                AxingBlock.Sources(
                    courses.map {
                        AxingSource(
                            chapter = it.chapterName.ifBlank { "相关章节" },
                            title = it.courseName.ifBlank { "课程" }
                        )
                    }
                )
            )
        }
    }

    private fun progressLabel(prefix: String, progress: Int): String =
        if (progress > 0) "$prefix $progress%" else "$prefix…"

    // ------------------------------------------------------------ 图片

    private suspend fun uploadChatImage(localUri: String): String {
        // 历史 / 重试时可能已经是远端地址，直接复用
        if (localUri.startsWith("http://") || localUri.startsWith("https://")) return localUri
        val file = fileRepository.uriToCacheFile(Uri.parse(localUri))
        // 服务端只收 ≤5MB 的 JPEG/PNG/GIF/WebP，相机原图要摆正并转 JPEG 后再传
        val prepared = try {
            fileRepository.prepareChatImage(file)
        } catch (e: Throwable) {
            runCatching { file.delete() }
            throw e
        }
        return try {
            agentRepository.uploadChatImage(prepared)
        } finally {
            runCatching { prepared.delete() }
            if (prepared != file) runCatching { file.delete() }
        }
    }

    private fun AgentPptResultDto.toDeck(course: AxingCourse?): AxingDeck {
        val fallbackTitle = course?.title?.let { "《$it》课程汇报" } ?: "课程汇报"
        val deckTitle = outline.title.ifBlank { fallbackTitle }

        // 新版任务返回结构化页；旧任务 slides 是数字，按 outline 降级
        if (slides.isNotEmpty()) {
            val ui = slides.map { slide ->
                AxingSlide(
                    eyebrow = slideTypeLabel(slide.type),
                    title = slide.title.ifBlank { deckTitle },
                    subtitle = "",
                    bullets = slide.bullets.filter { it.isNotBlank() },
                    footer = "阿星 · 学习总结"
                )
            }
            return AxingDeck(
                title = deckTitle,
                courseTitle = course?.title.orEmpty(),
                slides = ui,
                fileUrl = url,
                fileName = fileName
            )
        }

        val bodySlides = buildList {
            outline.sections.forEachIndexed { index, section ->
                add(
                    AxingSlide(
                        eyebrow = "0${index + 1} 章节",
                        title = section.title.ifBlank { "第 ${index + 1} 部分" },
                        subtitle = section.summary,
                        bullets = emptyList(),
                        footer = "阿星 · 学习总结"
                    )
                )
            }
            if (outline.keyPoints.isNotEmpty()) {
                add(
                    AxingSlide(
                        eyebrow = "关键要点",
                        title = "记住这几条",
                        subtitle = "",
                        bullets = outline.keyPoints,
                        footer = "阿星 · 学习总结"
                    )
                )
            }
            if (outline.closing.isNotBlank() || outline.highlights.isNotEmpty()) {
                add(
                    AxingSlide(
                        eyebrow = "结语",
                        title = outline.closing.ifBlank { "把结论用到下一次学习" },
                        subtitle = "",
                        bullets = outline.highlights,
                        footer = "阿星 · 学习总结"
                    )
                )
            }
        }
        val cover = AxingSlide(
            eyebrow = "阿星",
            title = deckTitle,
            subtitle = outline.subtitle,
            bullets = emptyList(),
            footer = "共 ${bodySlides.size + 1} 页"
        )
        return AxingDeck(
            title = deckTitle,
            courseTitle = course?.title.orEmpty(),
            slides = listOf(cover) + bodySlides,
            fileUrl = url,
            fileName = fileName
        )
    }

    private fun slideTypeLabel(type: String): String = when (type) {
        "cover" -> "封面"
        "contents" -> "目录"
        "section" -> "章节"
        "highlights" -> "核心亮点"
        "keyPoints" -> "关键要点"
        "closing" -> "结语"
        else -> "内容"
    }

    private fun AgentSubtitleDto.toUiSubtitle(): AxingSubtitle = AxingSubtitle(
        title = videoTitle.ifBlank { "视频字幕" },
        srtUrl = subtitleUrl,
        vttUrl = subtitleVttUrl,
        format = subtitleFormat.ifBlank { "srt" },
        segments = subtitleSegments,
        cached = cached
    )

    private fun durationText(minutes: Int): String {
        if (minutes <= 0) return "0 分钟"
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours > 0 && rest > 0 -> "$hours 小时 $rest 分钟"
            hours > 0 -> "$hours 小时"
            else -> "$rest 分钟"
        }
    }

    private companion object {
        /** 与后端 `ApiV1AgentController.MAX_CHAT_IMAGES` 一致：单次最多 3 张图 */
        const val MAX_CHAT_IMAGES = 3

        /** 与后端一致：会话消息默认一页 30 条 */
        const val HISTORY_PAGE_SIZE = 30

        /** 会话列表一页 20 条（后端 pageSize 上限 50） */
        const val SESSION_PAGE_SIZE = 20

        /** 课程选择弹层一页 30 门，滑到底再取下一页（后端 pageSize 上限 100） */
        const val COURSE_PAGE_SIZE = 30

        /** 「我的课程」最多翻 5 页（500 门）用于课程列表的锁标，避免异常数据死循环 */
        const val MY_COURSES_MAX_PAGES = 5

        /** 长期记忆单条上限（超出后端截断） */
        const val MEMORY_MAX_LENGTH = 500

        /** 「把 X 做成一份 PPT」里的动宾尾巴，生成主题时要剥掉 */
        val PPT_SUFFIX = Regex(
            "(做成|生成|制作|做|来)(一份|一个|一页|几页)?\\s*(PPT|ppt|幻灯片|课件).*$"
        )

        /** 主题前的客套话 */
        val PPT_PREFIX = Regex("^(帮我|请|麻烦|我想|想要)?\\s*(把|将)?\\s*")

        /** 主题尾部的连接词与标点，如「…这门课并」剥掉尾巴后残留的「并」 */
        val PPT_TAIL = Regex("(并|并且|且|和|以及|然后|再|、|，|。|；|：)\\s*$")

        /** 「总结这门课」这类没有具体主题的说法：生成 PPT 时改用当前课程标题 */
        val PPT_GENERIC_TOPICS = setOf(
            "这门课", "这门课程", "课程", "本课程", "当前课程",
            "总结这门课", "总结课程", "课程总结", "课程汇报"
        )
    }
}
