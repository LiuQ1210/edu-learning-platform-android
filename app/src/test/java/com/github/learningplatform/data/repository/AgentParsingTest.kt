package com.github.learningplatform.data.repository

import com.github.learningplatform.data.remote.dto.AgentRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 智能体结果解析的纯逻辑测试。
 *
 * 这些 JSON 都摘自后端 `docs/智能体接口契约.md` 与 agent-service 的真实输出，
 * 解析错一处，App 就会把 PPT / 视频 / SQL / 执行步骤展示成空白。
 */
class AgentParsingTest {

    @Test
    fun `clean answer removes legacy source tag`() {
        val answer = "循环有三个要素。\n\n[来源: 第3章 循环结构]"
        assertEquals("循环有三个要素。", AgentRepository.cleanAnswer(answer))
    }

    @Test
    fun `ppt new structure keeps structured slides`() {
        val json = """
            {
              "url": "https://oss.example.com/agent/ppt/9/58.pptx",
              "fileName": "循环结构.pptx",
              "pageCount": 6,
              "slides": [
                {"page": 1, "type": "cover", "title": "循环结构", "bullets": ["从入门到实践"]},
                {"page": 2, "type": "contents", "title": "目录", "bullets": ["第一章"]}
              ],
              "outline": {"title": "循环结构", "subtitle": "课程汇报", "sections": []}
            }
        """.trimIndent()

        val ppt = AgentRepository.parsePpt(json)
        assertEquals("https://oss.example.com/agent/ppt/9/58.pptx", ppt?.url)
        assertEquals("循环结构.pptx", ppt?.fileName)
        assertEquals(6, ppt?.pageCount)
        assertEquals(2, ppt?.slides?.size)
        assertEquals("cover", ppt?.slides?.first()?.type)
        assertEquals(listOf("从入门到实践"), ppt?.slides?.first()?.bullets)
    }

    @Test
    fun `ppt legacy numeric slides falls back to outline`() {
        val json = """
            {"url":"https://oss/1.pptx","fileName":"a.pptx","slides":6,
             "outline":{"title":"旧任务","sections":[{"title":"第一章","summary":"概述"}]}}
        """.trimIndent()

        val ppt = AgentRepository.parsePpt(json)
        assertEquals(6, ppt?.pageCount)
        assertTrue(ppt?.slides.isNullOrEmpty())
        assertEquals(1, ppt?.outline?.sections?.size)
    }

    @Test
    fun `video summary parses float duration and subtitle fields`() {
        val json = """
            {"videoId":201,"courseId":12,"videoTitle":"01-环境搭建","durationMinutes":12.5,
             "summary":"本节讲环境搭建。","transcriptChars":800,"asr":true,"fallback":false,
             "subtitleUrl":"https://oss/v-201.srt","subtitleVttUrl":"https://oss/v-201.vtt",
             "subtitleFormat":"srt","subtitleSegments":42}
        """.trimIndent()

        val summary = AgentRepository.parseVideoSummary(json)
        assertEquals(201L, summary?.videoId)
        assertEquals(12, summary?.durationMinutes)
        assertEquals(42, summary?.subtitleSegments)
        assertTrue(summary?.asr == true)
        assertFalse(summary?.fallback == true)
    }

    @Test
    fun `subtitle task result parses cache flag and urls`() {
        val json = """
            {"videoId":201,"videoTitle":"01-环境搭建","durationMinutes":12.5,
             "subtitleUrl":"https://oss/v-201.srt","subtitleVttUrl":"https://oss/v-201.vtt",
             "subtitleFormat":"srt","subtitleSegments":42,"transcriptChars":800,
             "cached":true,"asr":true}
        """.trimIndent()

        val subtitle = AgentRepository.parseSubtitle(json)
        assertEquals("https://oss/v-201.srt", subtitle?.subtitleUrl)
        assertEquals(42, subtitle?.subtitleSegments)
        assertTrue(subtitle?.cached == true)
    }

    @Test
    fun `course ref falls back to title and chapterTitle`() {
        val ref = AgentRef(courseId = 12, title = "MySQL 性能优化实战", chapterTitle = "第一章")
        assertTrue(ref.isCourse)
        assertEquals("MySQL 性能优化实战", ref.courseName)
        assertEquals("第一章", ref.chapterName)
    }

    @Test
    fun `session scene label maps known scenes and falls back to chat`() {
        assertEquals("课程问答", com.github.learningplatform.ui.axing.sceneLabel("course"))
        assertEquals("社区问答", com.github.learningplatform.ui.axing.sceneLabel("community"))
        assertEquals("PPT 生成", com.github.learningplatform.ui.axing.sceneLabel("ppt"))
        assertEquals("视频总结", com.github.learningplatform.ui.axing.sceneLabel("video"))
        // act / sql 执行链已下线，未知场景统一兜底为自由对话
        assertEquals("自由对话", com.github.learningplatform.ui.axing.sceneLabel("act"))
        assertEquals("自由对话", com.github.learningplatform.ui.axing.sceneLabel("unknown"))
    }
}
