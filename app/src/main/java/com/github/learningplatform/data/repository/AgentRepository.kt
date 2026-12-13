package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.core.network.AppJson
import com.github.learningplatform.core.network.bool
import com.github.learningplatform.core.network.int
import com.github.learningplatform.core.network.listOf
import com.github.learningplatform.core.network.long
import com.github.learningplatform.core.network.lookup
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.remote.AgentApi
import com.github.learningplatform.data.remote.dto.AgentChatResult
import com.github.learningplatform.data.remote.dto.AgentMemoryCandidate
import com.github.learningplatform.data.remote.dto.AgentMemoryDto
import com.github.learningplatform.data.remote.dto.AgentMessageDto
import com.github.learningplatform.data.remote.dto.AgentPptOutlineDto
import com.github.learningplatform.data.remote.dto.AgentPptResultDto
import com.github.learningplatform.data.remote.dto.AgentPptSectionDto
import com.github.learningplatform.data.remote.dto.AgentPptSlideDto
import com.github.learningplatform.data.remote.dto.AgentRef
import com.github.learningplatform.data.remote.dto.AgentSessionDto
import com.github.learningplatform.data.remote.dto.AgentSessionPage
import com.github.learningplatform.data.remote.dto.AgentSubtitleDto
import com.github.learningplatform.data.remote.dto.AgentTaskDto
import com.github.learningplatform.data.remote.dto.AgentTaskStart
import com.github.learningplatform.data.remote.dto.AgentVideoSummaryDto
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

/**
 * 阿星智能体仓库。
 *
 * 后端把「会话 / 消息 / 任务 / 记忆 / 步骤」落库，Python 只做计算，因此这里
 * 除了问答入口，还负责：
 *  - 异步任务轮询（video summary / subtitle / ppt / act）；
 *  - 执行步骤与取消；
 *  - 会话与长期记忆的增删改查；
 *  - 把 `outputJson` / `resultJson` / `refsJson` 这些**字符串**二次解析成 UI 能直接用的对象。
 */
@Singleton
class AgentRepository @Inject constructor(
    private val agentApi: AgentApi
) {

    // ------------------------------------------------------------ 问答

    suspend fun chat(
        question: String,
        courseId: Long?,
        sessionId: Long?,
        imageUrls: List<String> = emptyList()
    ): AgentChatResult {
        val body = buildJsonObject {
            if (question.isNotBlank()) put("question", question)
            if (courseId != null && courseId > 0) put("courseId", courseId)
            if (sessionId != null && sessionId > 0) put("sessionId", sessionId)
            if (imageUrls.isNotEmpty()) {
                put("imageUrls", JsonArray(imageUrls.map { JsonPrimitive(it) }))
            }
        }
        return agentApi.chat(body).okBody().toChatResult()
    }

    /**
     * 社区问答。
     *
     * [postId] 是当前帖子 ID：后端目前只按问题检索整个社区索引，
     * 这个字段先按契约传过去，服务端按 postId 限定检索后即可生效。
     */
    suspend fun communityAsk(question: String, sessionId: Long?, postId: Long = 0): AgentChatResult {
        val body = buildJsonObject {
            put("question", question)
            if (sessionId != null && sessionId > 0) put("sessionId", sessionId)
            if (postId > 0) put("postId", postId)
        }
        return agentApi.communityAsk(body).okBody().toChatResult()
    }

    // ------------------------------------------------------------ 异步任务

    /** 提交视频总结，返回任务与落库的会话/消息 ID */
    suspend fun startVideoSummary(videoId: Long, sessionId: Long? = null): AgentTaskStart =
        parseTaskStart(agentApi.videoSummary(buildJsonObject {
            put("videoId", videoId)
            if (sessionId != null && sessionId > 0) put("sessionId", sessionId)
        }).okBody().payload())

    /**
     * 提交 PPT 生成。
     *
     * 契约：topic 只做标题，最长 100 字；content 是正文素材，最长 8000 字。
     * 产品规则：页数固定 [PPT_PAGES] 页，不开放用户自选；
     * 本地先校验，避免白跑一次网络再拿回中文错误。
     */
    suspend fun startPpt(
        topic: String,
        content: String = "",
        videoId: Long? = null,
        sessionId: Long? = null
    ): AgentTaskStart {
        val trimmedTopic = topic.trim()
        if (trimmedTopic.isEmpty()) throw ApiException(400, "PPT 主题不能为空")
        if (trimmedTopic.length > 100) {
            throw ApiException(
                400,
                "PPT 主题最长 100 字（当前 ${trimmedTopic.length} 字）；" +
                    "正文素材请放到素材里，标题只做标题"
            )
        }
        if (content.length > 8000) {
            throw ApiException(400, "PPT 素材最长 8000 字（当前 ${content.length} 字），请精简后再提交")
        }
        val body = buildJsonObject {
            put("topic", trimmedTopic)
            put("pages", PPT_PAGES)
            if (content.isNotBlank()) put("content", content)
            if (videoId != null && videoId > 0) put("videoId", videoId)
            if (sessionId != null && sessionId > 0) put("sessionId", sessionId)
        }
        return parseTaskStart(agentApi.pptGenerate(body).okBody().payload())
    }

    /** 任务状态：`{task:{taskId,status,progress,outputJson,errorMsg}}` */
    suspend fun task(taskId: Long): AgentTaskDto {
        val p = agentApi.task(taskId).okBody().payload()
        val t = (p.lookup("task") as? JsonObject) ?: p
        return taskOf(t, taskId)
    }

    /** 取消任务：已结束的任务返回 false，不报错 */
    suspend fun cancelTask(taskId: Long): Boolean {
        val p = agentApi.cancelTask(taskId).okBody().payload()
        return p.bool("canceled")
    }

    /**
     * 轮询到任务结束。
     *
     * 视频要跑 ASR、PPT 要调大模型，耗时按分钟计，不能用 Retrofit 的普通超时去等，
     * 所以提交接口立即返回 taskId，这里按 [pollMillis] 轮询。
     */
    suspend fun awaitTask(
        taskId: Long,
        pollMillis: Long = 1500,
        timeoutMillis: Long = 300_000,
        onProgress: (AgentTaskDto) -> Unit = {}
    ): AgentTaskDto {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (true) {
            val current = task(taskId)
            onProgress(current)
            if (current.isDone) return current
            if (System.currentTimeMillis() >= deadline) {
                throw ApiException(-1, "生成超时，请稍后重试")
            }
            delay(pollMillis)
        }
    }

    // ------------------------------------------------------------ 会话

    suspend fun sessions(pageNum: Int = 1, pageSize: Int = 20): AgentSessionPage {
        val p = agentApi.sessions(pageNum, pageSize).okBody().payload()
        return AgentSessionPage(
            total = p.int("total"),
            items = p.listOf("rows").mapNotNull { it as? JsonObject }.map { row ->
                sessionOf(row)
            }
        )
    }

    suspend fun createSession(title: String): AgentSessionDto {
        val body = buildJsonObject { if (title.isNotBlank()) put("title", title) }
        val p = agentApi.createSession(body).okBody().payload()
        return (p.lookup("session") as? JsonObject)?.let { sessionOf(it) }
            ?: AgentSessionDto(title = title.ifBlank { "新会话" })
    }

    suspend fun renameSession(sessionId: Long, title: String): AgentSessionDto? {
        val p = agentApi.renameSession(sessionId, buildJsonObject { put("title", title) })
            .okBody().payload()
        return (p.lookup("session") as? JsonObject)?.let { sessionOf(it) }
    }

    suspend fun deleteSession(sessionId: Long) {
        agentApi.deleteSession(sessionId).okBody()
    }

    /**
     * 会话消息。
     *
     * @param beforeMessageId 游标：拉更早的一页；null 表示最近一页（默认 30 条）
     */
    suspend fun messages(sessionId: Long, beforeMessageId: Long? = null): List<AgentMessageDto> {
        val p = agentApi.messages(sessionId, beforeMessageId).okBody().payload()
        return p.listOf("rows").mapNotNull { it as? JsonObject }
            .filter { it.str("role") == "user" || it.str("role") == "assistant" }
            .map { row ->
                val (refs, images) = refsAndImages(row.lookup("refsJson"))
                val task = (row.lookup("task") as? JsonObject)?.let {
                    taskOf(it, row.long("taskId"))
                }
                AgentMessageDto(
                    messageId = row.long("messageId"),
                    role = row.str("role"),
                    content = cleanAnswer(row.str("content")),
                    contentType = row.str("contentType", "text"),
                    refs = refs,
                    images = images,
                    taskId = row.long("taskId"),
                    task = task,
                    resultJson = row.str("resultJson"),
                    createTime = row.dateText("createTime")
                )
            }
    }

    // ------------------------------------------------------------ 长期记忆

    suspend fun memories(): List<AgentMemoryDto> {
        val p = agentApi.memories().okBody().payload()
        return p.listOf("rows").mapNotNull { it as? JsonObject }.map { row ->
            AgentMemoryDto(
                memoryId = row.long("memoryId"),
                content = row.str("content"),
                source = row.str("source", "manual"),
                status = row.str("status"),
                createTime = row.dateText("createTime"),
                updateTime = row.dateText("updateTime")
            )
        }
    }

    /** 新增记忆；后端按内容幂等，重复保存不会叠加 */
    suspend fun addMemory(content: String, source: String = "app"): Long {
        val body = buildJsonObject {
            put("content", content.trim())
            put("source", source)
        }
        return agentApi.addMemory(body).okBody().payload().long("memoryId")
    }

    suspend fun updateMemory(memoryId: Long, content: String) {
        agentApi.updateMemory(memoryId, buildJsonObject { put("content", content.trim()) }).okBody()
    }

    suspend fun deleteMemory(memoryId: Long) {
        agentApi.deleteMemory(memoryId).okBody()
    }

    // ------------------------------------------------------------ 图片

    /**
     * 上传聊天图片。
     *
     * 后端限制：单张 ≤ 5MB，只认 JPEG/PNG/GIF/WebP（按文件头判断），
     * 地址必须上传后才能被 /agent/chat 引用。
     */
    suspend fun uploadChatImage(file: File): String {
        require(file.exists() && file.length() > 0) { "图片不存在或内容为空" }
        if (file.length() > 5L * 1024 * 1024) throw ApiException(400, "图片不能超过 5MB")
        val mime = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        val part = MultipartBody.Part.createFormData(
            "file",
            file.name,
            file.asRequestBody(mime.toMediaTypeOrNull())
        )
        return agentApi.uploadChatImage(part).okBody().payload().str("url")
    }

    // ------------------------------------------------------------ 解析

    private fun parseTaskStart(p: JsonObject): AgentTaskStart = AgentTaskStart(
        taskId = p.long("taskId"),
        status = p.str("status", AgentTaskDto.STATUS_PENDING),
        sessionId = p.long("sessionId"),
        messageId = p.long("messageId"),
        idempotent = p.bool("idempotent")
    )

    private fun sessionOf(row: JsonObject): AgentSessionDto = AgentSessionDto(
        sessionId = row.long("sessionId"),
        title = row.str("title"),
        scene = row.str("scene", "chat"),
        lastMessageTime = row.dateText("lastMessageTime"),
        createTime = row.dateText("createTime")
    )

    private fun taskOf(t: JsonObject, fallbackId: Long): AgentTaskDto = AgentTaskDto(
        taskId = t.long("taskId", fallbackId),
        taskType = t.str("taskType"),
        status = t.str("status", AgentTaskDto.STATUS_PENDING),
        progress = t.int("progress"),
        inputJson = t.str("inputJson"),
        outputJson = t.str("outputJson"),
        errorMsg = t.str("errorMsg")
    )

    private fun JsonObject.toChatResult(): AgentChatResult {
        val p = payload()
        return AgentChatResult(
            sessionId = p.long("sessionId"),
            messageId = p.long("messageId"),
            answer = cleanAnswer(p.str("answer")),
            refs = refsOf(p.lookup("refs")),
            retrieved = p.int("retrieved"),
            memoryCandidates = memoryCandidatesOf(p.lookup("memoryCandidates"))
        )
    }

    private fun memoryCandidatesOf(element: JsonElement?): List<AgentMemoryCandidate> =
        (element as? JsonArray)?.mapNotNull { it as? JsonObject }?.map { item ->
            AgentMemoryCandidate(
                candidateId = item.str("candidateId"),
                content = item.str("content"),
                reason = item.str("reason")
            )
        }.orEmpty()

    private fun JsonObject.dateText(key: String): String {
        val value = this[key] as? JsonPrimitive ?: return ""
        if (value.isString) return value.content
        val millis = value.longOrNull ?: return value.content
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(millis))
    }

    companion object {

        /** 产品规则：PPT 固定 6 页，不开放用户自选（后端 `/ppt/generate` 的 pages 入参是 1~20） */
        private const val PPT_PAGES = 6

        /** 旧版回答结尾带 `[来源: 课程-章节]` 标记，refs 已单独展示，正文里去掉避免重复 */
        private val SOURCE_TAG = Regex("""\[来源[:：][^\]]*]""")

        fun cleanAnswer(text: String): String = text.replace(SOURCE_TAG, "").trim()

        /** refs 可能是数组，也可能是历史消息里的 JSON 字符串（refsJson） */
        private fun refsOf(element: JsonElement?): List<AgentRef> {
            val array = jsonArrayOf(element) ?: return emptyList()
            return array.mapNotNull { it as? JsonObject }.map { item -> refOf(item) }
        }

        private fun refOf(item: JsonObject): AgentRef = AgentRef(
            course = item.str("course"),
            chapter = item.str("chapter"),
            postId = item.long("postId"),
            postTitle = item.str("postTitle"),
            category = item.str("category"),
            excerpt = item.str("excerpt"),
            title = item.str("title"),
            courseId = item.long("courseId"),
            chapterTitle = item.str("chapterTitle")
        )

        /**
         * refsJson 有两种形态：
         *  - 字符串/数组：课程或帖子引用；
         *  - `{"images":[{"url":...}]}`：图片提问的附件地址。
         */
        private fun refsAndImages(element: JsonElement?): Pair<List<AgentRef>, List<String>> {
            val parsed = when (element) {
                is JsonPrimitive -> runCatching {
                    AppJson.parseToJsonElement(element.content)
                }.getOrNull()
                else -> element
            }
            return when (parsed) {
                is JsonObject -> emptyList<AgentRef>() to imagesOf(parsed)
                is JsonArray -> parsed.mapNotNull { it as? JsonObject }.map { refOf(it) } to emptyList()
                else -> emptyList<AgentRef>() to emptyList()
            }
        }

        private fun imagesOf(obj: JsonObject): List<String> =
            (obj["images"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.mapNotNull { it.str("url").takeIf { url -> url.isNotBlank() } }
                .orEmpty()

        private fun jsonArrayOf(element: JsonElement?): JsonArray? = when (element) {
            is JsonArray -> element
            is JsonPrimitive -> runCatching {
                AppJson.parseToJsonElement(element.content) as? JsonArray
            }.getOrNull()
            else -> null
        }

        /** 视频总结任务的 outputJson */
        fun parseVideoSummary(outputJson: String): AgentVideoSummaryDto? {
            val obj = parseObject(outputJson) ?: return null
            return AgentVideoSummaryDto(
                videoId = obj.long("videoId"),
                videoTitle = obj.str("videoTitle"),
                courseId = obj.long("courseId"),
                durationMinutes = obj.numberInt("durationMinutes"),
                summary = obj.str("summary"),
                transcriptChars = obj.int("transcriptChars"),
                asr = obj.bool("asr"),
                fallback = obj.bool("fallback"),
                asrErrorCode = obj.str("asrErrorCode"),
                subtitleUrl = obj.str("subtitleUrl"),
                subtitleVttUrl = obj.str("subtitleVttUrl"),
                subtitleFormat = obj.str("subtitleFormat"),
                subtitleSegments = obj.int("subtitleSegments")
            )
        }

        /** 视频字幕任务的 outputJson */
        fun parseSubtitle(outputJson: String): AgentSubtitleDto? {
            val obj = parseObject(outputJson) ?: return null
            return AgentSubtitleDto(
                videoId = obj.long("videoId"),
                videoTitle = obj.str("videoTitle"),
                courseId = obj.long("courseId"),
                durationMinutes = obj.numberInt("durationMinutes"),
                subtitleUrl = obj.str("subtitleUrl"),
                subtitleVttUrl = obj.str("subtitleVttUrl"),
                subtitleFormat = obj.str("subtitleFormat", "srt"),
                subtitleSegments = obj.int("subtitleSegments"),
                transcriptChars = obj.int("transcriptChars"),
                cached = obj.bool("cached"),
                asr = obj.bool("asr")
            )
        }

        /**
         * PPT 任务的 outputJson：url/fileName 用于下载，outline/slides 用于应用内演示。
         *
         * 旧任务 `slides` 是数字（页数）且没有 pageCount，这里按老结构降级，只展示 outline。
         */
        fun parsePpt(outputJson: String): AgentPptResultDto? {
            val obj = parseObject(outputJson) ?: return null
            val outlineObj = obj["outline"] as? JsonObject
            val outline = if (outlineObj == null) {
                AgentPptOutlineDto(title = obj.str("title"))
            } else {
                AgentPptOutlineDto(
                    title = outlineObj.str("title"),
                    subtitle = outlineObj.str("subtitle"),
                    sections = (outlineObj["sections"] as? JsonArray)
                        ?.mapNotNull { it as? JsonObject }
                        ?.map { AgentPptSectionDto(it.str("title"), it.str("summary")) }
                        .orEmpty(),
                    highlights = outlineObj.strList("highlights"),
                    keyPoints = outlineObj.strList("keyPoints"),
                    closing = outlineObj.str("closing")
                )
            }
            val slidesElement = obj["slides"]
            val slides = if (slidesElement is JsonArray) {
                slidesElement.mapNotNull { it as? JsonObject }.map { slide ->
                    AgentPptSlideDto(
                        page = slide.int("page"),
                        type = slide.str("type"),
                        title = slide.str("title"),
                        bullets = slide.strList("bullets")
                    )
                }
            } else {
                emptyList()
            }
            val pageCount = obj.int("pageCount").takeIf { it > 0 }
                ?: (slidesElement as? JsonPrimitive)?.longOrNull?.toInt()
                ?: slides.size
            return AgentPptResultDto(
                url = obj.str("url"),
                fileName = obj.str("fileName"),
                pageCount = pageCount,
                slides = slides,
                outline = outline,
                videoId = obj.long("videoId")
            )
        }

        /** 执行型智能体的 outputJson：answer / refs / 轮次 / 截断说明 */
        /** SQL 历史消息的 resultJson 快照：`{sql, rows, rowCount, error}` */
        /** 表格：行是 JSON 对象，列顺序按首次出现顺序合并 */
        private fun tableOf(element: JsonElement?): Pair<List<String>, List<List<String>>> {
            val objects = (element as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            if (objects.isEmpty()) return emptyList<String>() to emptyList()
            val headers = LinkedHashSet<String>()
            objects.forEach { row -> row.keys.forEach { headers.add(it) } }
            val columns = headers.toList()
            val rows = objects.map { row -> columns.map { key -> row[key]?.cellText().orEmpty() } }
            return columns to rows
        }

        private fun JsonElement.cellText(): String = when (this) {
            is JsonNull -> ""
            is JsonPrimitive -> content
            is JsonObject -> toString()
            is JsonArray -> joinToString("，") { it.cellText() }
        }

        private fun parseObject(raw: String): JsonObject? =
            if (raw.isBlank()) null
            else runCatching { AppJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()

        private fun JsonObject.strList(key: String): List<String> =
            (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()

        /** 后端 durationMinutes 是 float，intOrNull 会取不到，这里退回 double */
        private fun JsonObject.numberInt(key: String): Int {
            val value = this[key] as? JsonPrimitive ?: return 0
            return value.longOrNull?.toInt() ?: value.doubleOrNullDefault()
        }

        private fun JsonPrimitive.doubleOrNullDefault(): Int {
            val text = content
            return text.toDoubleOrNull()?.toInt() ?: 0
        }
    }
}
