package com.github.learningplatform.ui.axing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 没选课程时的能力推断：自由输入交给模型判断，不再被课程类能力拦住去选课。
 *
 * 覆盖两条规则：
 *  - 没有课程上下文时，需要课程的推断结果降级成自由问答；
 *  - 选了课程后，关键词路由保持原样（摘要 / 视频总结 / PPT / 学习数据）。
 */
class AxingCapabilityTest {

    @Test
    fun `free text without a course falls back to general chat`() {
        assertEquals(
            AxingCapability.GENERAL,
            inferCapability("链表和数组有什么区别", hasCourse = false)
        )
    }

    @Test
    fun `course capabilities degrade to general chat when no course is selected`() {
        assertEquals(
            AxingCapability.GENERAL,
            inferCapability("帮我总结一下这门课的重点", hasCourse = false)
        )
        assertEquals(
            AxingCapability.GENERAL,
            inferCapability("这条视频讲了什么？", hasCourse = false)
        )
        assertEquals(
            AxingCapability.GENERAL,
            inferCapability("把课件做成 PPT", hasCourse = false)
        )
    }

    @Test
    fun `study stats stays because it does not need a course`() {
        assertEquals(
            AxingCapability.STUDY,
            inferCapability("我最近 7 天学了多久", hasCourse = false)
        )
    }

    @Test
    fun `course context keeps the keyword routing`() {
        assertEquals(AxingCapability.QA, inferCapability("链表和数组有什么区别"))
        assertEquals(AxingCapability.SUMMARY, inferCapability("帮我总结一下这门课的重点"))
        assertEquals(AxingCapability.VIDEO, inferCapability("这条视频讲了什么？"))
        assertEquals(AxingCapability.PPT, inferCapability("把课件做成 PPT"))
        assertEquals(AxingCapability.STUDY, inferCapability("我最近 7 天学了多久"))
    }

    @Test
    fun `general chat never requires a course to send`() {
        assertFalse(AxingCapability.GENERAL.needsCourse)
        assertTrue(AxingCapability.GENERAL.needsQuestion)
        // 点胶囊显式选的能力仍然要求课程，行为不变
        assertTrue(AxingCapability.QA.needsCourse)
        assertTrue(AxingCapability.SUMMARY.needsCourse)
        assertTrue(AxingCapability.PPT.needsCourse)
        assertTrue(AxingCapability.VIDEO.needsCourse)
    }

    @Test
    fun `course summary can send without typing but course qa cannot`() {
        // 课程摘要选中课程后会预置提示词，和 PPT / 视频总结一样可直接发送
        assertFalse(AxingCapability.SUMMARY.needsQuestion)
        // 课程问答保持原样：选了课程也必须自己输入问题
        assertTrue(AxingCapability.QA.needsQuestion)
    }
}
