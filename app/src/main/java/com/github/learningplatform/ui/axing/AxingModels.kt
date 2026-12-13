package com.github.learningplatform.ui.axing

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.github.learningplatform.ui.theme.AccentTeal
import com.github.learningplatform.ui.theme.Primary

/**
 * 阿星助手的界面模型。
 *
 * 这些类只描述「怎么展示」，数据全部来自 `/api/v1/agent` 与学习数据接口，
 * 页面里不再保留任何写死的演示回答。
 */

enum class AxingCapability(
    val label: String,
    /** 需要课程上下文：再次点胶囊弹课程列表，发送前要求课程未锁定 */
    val needsCourse: Boolean = false,
    /** 还需要具体视频：视频总结先选课程，再选该课程的视频 */
    val needsVideo: Boolean = false,
    /**
     * 必须先输入问题（课程问答）；视频总结、生成 PPT、课程摘要可以只选能力直接发。
     *
     * 课程摘要选中课程后会由 [AxingViewModel] 把 [summaryPrompt] 写进输入框，
     * 用户不改也能直接发送；课程问答不走这套预置提示词，必须自己输入问题。
     */
    val needsQuestion: Boolean = false
) {
    SUMMARY("课程摘要", needsCourse = true),
    QA("课程问答", needsCourse = true, needsQuestion = true),
    VIDEO("视频总结", needsCourse = true, needsVideo = true),
    PPT("生成 PPT", needsCourse = true),
    STUDY("学习数据"),

    /**
     * 社区问答：只从帖子详情进入，只能围绕当前帖子提问。
     *
     * 它不出现在输入栏的课程能力胶囊里（[AxingInputCapabilities]），
     * 也不会被 [inferCapability] 猜出来；只有 [AxingUiState.sessionScene] 为
     * `community` 时才会被显式使用。
     */
    COMMUNITY("社区问答", needsQuestion = true),

    /**
     * 自由问答：没选课程、也没有点课程胶囊时，把输入原样交给模型判断要做什么。
     *
     * [needsCourse] 为 false，请求不带 `courseId`（[AxingViewModel] 里按
     * `course?.id` 传空），所以不需要选课就能发；后端只按问题本身回答，
     * 不会去检索某门课的内容。它不出现在课程能力胶囊里，也不允许手动选中。
     */
    GENERAL("自由问答", needsQuestion = true)
}

/** 选课弹层的两种模式：普通选课 / 视频总结的「课程 → 视频」两级选择 */
enum class AxingPickerMode { COURSE, VIDEO }

/** 课程上下文：id 传给 `/agent/chat` 的 courseId，subtitle 仅用于选择弹层 */
data class AxingCourse(
    val id: Long,
    val title: String,
    val subtitle: String = "",
    /** 付费且未购买（且不是作者/管理员）：列表右侧显示锁 */
    val locked: Boolean = false
)

/** 视频总结可选的一节视频 */
data class AxingVideo(
    val id: Long,
    val title: String,
    val chapter: String = "",
    val duration: Int = 0
)

data class AxingSuggestion(
    val text: String,
    val capability: AxingCapability,
    val icon: ImageVector,
    val tint: Color
)

val AxingSuggestions = listOf(
    AxingSuggestion("总结一门课，列出重点", AxingCapability.SUMMARY, AxingIcons.Summarize, Color(0xFF3677EF)),
    AxingSuggestion("这条视频讲了什么？", AxingCapability.VIDEO, AxingIcons.VideoSummary, AccentTeal),
    AxingSuggestion(
        "帮我总结这门课并做成一份 PPT",
        AxingCapability.PPT,
        AxingIcons.Slideshow,
        Color(0xFF2E9FD4)
    ),
    AxingSuggestion(
        "这门课的重点、难点和学习路线是什么？",
        AxingCapability.QA,
        AxingIcons.PostAsk,
        Primary
    )
)

/** 历史会话：sessionId 用来拉消息，scene 区分课程 / 社区 / 执行任务等场景 */
data class AxingHistoryItem(
    val sessionId: Long,
    val title: String,
    val meta: String,
    val scene: String = "chat"
)

/** 会话场景文案：不在表内的值按 chat 兜底（契约要求） */
fun sceneLabel(scene: String): String = when (scene) {
    "course" -> "课程问答"
    "community" -> "社区问答"
    "ppt" -> "PPT 生成"
    "video" -> "视频总结"
    else -> "自由对话"
}

/** 会话场景图标：与 [sceneLabel] 同一张表，未知场景按 chat 兜底 */
fun sceneIcon(scene: String): ImageVector = when (scene) {
    "course" -> AxingIcons.Summarize
    "community" -> AxingIcons.PostAsk
    "ppt" -> AxingIcons.Slideshow
    "video" -> AxingIcons.VideoSummary
    else -> AxingIcons.PostAsk
}

/** 会话场景配色：与能力胶囊一致 */
fun sceneTint(scene: String): Color = when (scene) {
    "course", "chat" -> Primary
    "community" -> Primary
    "ppt" -> Color(0xFF2E9FD4)
    "video" -> Color(0xFF2AA7B8)
    else -> Primary
}

data class AxingSource(
    val chapter: String,
    val title: String,
    val time: String? = null
)

data class AxingQuote(
    val title: String,
    val excerpt: String
)

data class AxingSlide(
    val eyebrow: String,
    val title: String,
    val subtitle: String,
    val bullets: List<String>,
    val footer: String
)

data class AxingDeck(
    val title: String,
    val courseTitle: String,
    val slides: List<AxingSlide>,
    /** 后端生成的 pptx 下载地址；为空时导出退化为文本分享 */
    val fileUrl: String = "",
    val fileName: String = ""
)

/** 视频字幕卡：SRT 直链 + 可挂 `<track>` 的 VTT */
data class AxingSubtitle(
    val title: String,
    val srtUrl: String,
    val vttUrl: String,
    val format: String = "srt",
    val segments: Int = 0,
    val cached: Boolean = false
)

/** 历史里的任务结果卡（PPT / 视频 / 执行任务）状态 */
data class AxingTaskInfo(
    val title: String,
    val status: String,
    val detail: String = "",
    val errorMsg: String = ""
) {
    val pending: Boolean get() = status == "PENDING" || status == "RUNNING"
    val failed: Boolean get() = status == "FAILED"
    val canceled: Boolean get() = status == "CANCELED"
}

/** 模型提议的长期记忆：展示「保存 / 忽略」 */
data class AxingMemoryOption(
    val candidateId: String,
    val content: String,
    val reason: String = ""
)

sealed interface AxingBlock {
    data class Paragraph(val text: String) : AxingBlock
    data class Bullets(val items: List<String>) : AxingBlock
    data class Sources(val items: List<AxingSource>) : AxingBlock
    data class Quotes(val items: List<AxingQuote>) : AxingBlock
    data class Deck(val deck: AxingDeck) : AxingBlock

    data class SubtitleCard(val subtitle: AxingSubtitle) : AxingBlock
    data class TaskCard(val info: AxingTaskInfo) : AxingBlock
    data class MemoryOptions(val items: List<AxingMemoryOption>) : AxingBlock
}

data class AxingAnswer(
    val capability: AxingCapability,
    val course: AxingCourse?,
    val heading: String?,
    val blocks: List<AxingBlock>,
    val caption: String? = null
)

sealed interface AxingMessage {
    /** [images] 最多 3 张，与后端 `/agent/chat` 的 MAX_CHAT_IMAGES 对齐 */
    data class User(val text: String, val images: List<String> = emptyList()) : AxingMessage
    data class Assistant(val answer: AxingAnswer) : AxingMessage

    /** 请求失败：保留错误原因，页面提供重试 */
    data class Error(val text: String) : AxingMessage
}

/** 帖子内问阿星的回答 */
data class AxingPostAnswer(
    val paragraphs: List<String>,
    val quotes: List<AxingQuote>
)

/**
 * 帖子内问阿星的帖子上下文。
 *
 * 后端 `/agent/community/ask` 目前只按问题检索整个社区索引，`postId` 尚未参与过滤；
 * 客户端把帖子元信息、正文、评论摘录随问题一起带给模型，保证每次追问都能围绕
 * 当前帖子回答，不会因为检索漂移而丢失正文或引到别的帖子。
 */
data class AxingPostContext(
    val title: String = "",
    val author: String = "",
    val category: String = "",
    val publishTime: String = "",
    val likeCount: Int = 0,
    val commentCount: Int = 0,
    val viewCount: Int = 0,
    /** 已去 HTML 的正文纯文本 */
    val content: String = "",
    val comments: List<AxingPostComment> = emptyList(),
    val imageCount: Int = 0
)

/** 评论摘录：只带作者和正文，控制随问题发送的长度 */
data class AxingPostComment(
    val author: String,
    val content: String
)

sealed interface AxingPostMessage {
    data class User(val text: String) : AxingPostMessage
    data class Answer(val content: AxingPostAnswer) : AxingPostMessage
    data class Error(val text: String) : AxingPostMessage
}

/**
 * 富文本正文转纯文本。
 *
 * 与后端 `community_rag._clean` 口径一致：块级标签转换行、去掉其余标签、还原常用实体。
 * 保留换行是为了让帖子里的分段 / 列表在发给模型时仍然可读。
 */
internal fun htmlToPlainText(html: String): String =
    html.replace(Regex("</p>|</div>|<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

/**
 * 没选能力时按关键词猜一个，猜不到就走课程问答。执行任务 / 数据查询 / 视频字幕已下线，不再推断。
 *
 * [hasCourse] 表示当前有没有课程上下文（选过课 / 从课程页进入）。没有课程时，
 * 猜出来需要课程的能力（摘要 / 视频总结 / PPT / 课程问答）一律降级成
 * [AxingCapability.GENERAL]：用户只是直接打字问一句，不该被选课弹层挡住，
 * 交给模型自己判断要做什么；[AxingCapability.STUDY] 不依赖课程，保持原样。
 */
fun inferCapability(text: String, hasCourse: Boolean = true): AxingCapability {
    val inferred = when {
        text.contains("PPT", ignoreCase = true) || text.contains("幻灯片") -> AxingCapability.PPT
        text.contains("视频") -> AxingCapability.VIDEO
        text.contains("多久") || text.contains("7 天") || text.contains("学了") -> AxingCapability.STUDY
        text.contains("总结") || text.contains("重点") -> AxingCapability.SUMMARY
        else -> AxingCapability.QA
    }
    return if (!hasCourse && inferred.needsCourse) AxingCapability.GENERAL else inferred
}

/**
 * 课程类胶囊的默认课程：课程列表里第一门可提问的课。
 *
 * 后端课程列表会把付费未购课一起返回，直接取第一条可能正好是锁定课；
 * 这里跳过锁定课，保证「选中胶囊后默认课程可以直接提问」。
 * 全部课程都未购买时返回 null，交给发送前的选课提示兜底。
 */
internal fun defaultSelectableCourse(courses: List<AxingCourse>): AxingCourse? =
    courses.firstOrNull { !it.locked }

/**
 * 课程摘要的预置提示词。
 *
 * 用户在输入栏点「课程摘要」并选中 / 切换课程后，把这句写进输入框：发送按钮直接可用，
 * 用户不改也能发；想补充要求时可以继续编辑。课程问答（[AxingCapability.QA]）不使用它，
 * 仍然要求用户自己输入问题。
 */
internal fun summaryPrompt(course: AxingCourse): String =
    "帮我总结《${course.title}》这门课的重点，列出核心知识点和学习建议。"

/**
 * 从用户输入里找出被提到的「付费且未购买」课程。
 *
 * 选课弹层已经拦住了显式选择锁定课；这里再兜一层：如果当前选的是已购课程，
 * 但输入内容里出现了另一门未购课程的名称，也提示先购买，避免用户以为
 * 换个问法就能问到未购买课程的内容。只做课程名匹配，忽略空格与大小写。
 */
internal fun mentionedLockedCourse(text: String, courses: List<AxingCourse>): AxingCourse? {
    val haystack = text.replace(" ", "").lowercase()
    if (haystack.isEmpty()) return null
    return courses.firstOrNull { course ->
        course.locked && course.title.length >= 2 &&
            haystack.contains(course.title.replace(" ", "").lowercase())
    }
}

/** 头像资源：素材目录里的阿星立绘，已压缩到 512px */
@DrawableRes
val AxingAvatarRes: Int = com.github.learningplatform.R.drawable.axing_avatar

/** 各能力的图标与主色，输入栏与回答卡共用 */
fun capabilityIcon(capability: AxingCapability): Pair<ImageVector, Color> = when (capability) {
    AxingCapability.SUMMARY -> AxingIcons.Summarize to Primary
    AxingCapability.QA -> AxingIcons.PostAsk to Primary
    AxingCapability.VIDEO -> AxingIcons.VideoSummary to Color(0xFF2AA7B8)
    AxingCapability.PPT -> AxingIcons.Slideshow to Color(0xFF2E9FD4)
    AxingCapability.STUDY -> AxingIcons.DataStack to Color(0xFF22A9B8)
    AxingCapability.COMMUNITY -> AxingIcons.PostAsk to Primary
    AxingCapability.GENERAL -> AxingIcons.PostAsk to Primary
}
