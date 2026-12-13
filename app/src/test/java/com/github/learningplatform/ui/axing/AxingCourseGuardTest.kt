package com.github.learningplatform.ui.axing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 课程阿星选课 / 提问守卫的纯逻辑测试。
 *
 * 覆盖两类容易回归的规则：
 *  - 课程胶囊默认课要跳过付费未购课；
 *  - 输入里提到另一门付费未购课时要能被识别出来。
 */
class AxingCourseGuardTest {

    private val free = AxingCourse(230, "21天系统学习变身")
    private val locked = AxingCourse(219, "烹饪美学", locked = true)
    private val purchased = AxingCourse(210, "桌面美化")

    @Test
    fun `default course skips a locked first item`() {
        assertEquals(free, defaultSelectableCourse(listOf(locked, free)))
    }

    @Test
    fun `default course is null when every course is locked`() {
        assertNull(defaultSelectableCourse(listOf(locked, locked.copy(id = 224, title = "版式设计基础"))))
    }

    @Test
    fun `default course keeps the first unlocked item`() {
        assertEquals(free, defaultSelectableCourse(listOf(free, purchased)))
    }

    @Test
    fun `mentioned locked course matches an exact title`() {
        assertEquals(locked, mentionedLockedCourse("烹饪美学讲什么？", listOf(locked, purchased)))
    }

    @Test
    fun `mentioned locked course ignores spaces in the input`() {
        assertEquals(locked, mentionedLockedCourse("烹 饪 美 学 的重点是什么", listOf(locked)))
    }

    @Test
    fun `mentioned locked course ignores unlocked titles`() {
        assertNull(mentionedLockedCourse("桌面美化讲什么？", listOf(locked, purchased)))
    }

    @Test
    fun `mentioned locked course ignores blank input`() {
        assertNull(mentionedLockedCourse("   ", listOf(locked)))
    }

    @Test
    fun `summary prompt names the selected course`() {
        assertEquals(
            "帮我总结《桌面美化》这门课的重点，列出核心知识点和学习建议。",
            summaryPrompt(purchased)
        )
    }
}
