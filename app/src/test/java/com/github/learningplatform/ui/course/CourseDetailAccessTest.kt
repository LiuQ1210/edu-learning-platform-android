package com.github.learningplatform.ui.course

import com.github.learningplatform.data.remote.dto.CourseDetailDto
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 课程详情「问阿星」入口的权限口径。
 *
 * 以新后端 `videoLocked` 为准：付费未购买时为 true；免费、已购/已加入、
 * 作者/管理员为 false。老后端没返回该字段时才回退到免费/已加入判断。
 */
class CourseDetailAccessTest {

    private val state = CourseDetailUiState()

    private fun detail(
        videoLocked: Boolean? = null,
        isFree: Int = 0,
        isJoined: Boolean = false
    ) = CourseDetailDto(
        courseId = 1L,
        isFree = isFree,
        isJoined = isJoined,
        videoLocked = videoLocked
    )

    @Test
    fun `paid course not purchased cannot use axing`() {
        assertFalse(
            state.canUseAxing(
                detail(videoLocked = true, isFree = 0, isJoined = false)
            )
        )
    }

    @Test
    fun `free course can use axing`() {
        assertTrue(
            state.canUseAxing(
                detail(videoLocked = false, isFree = 1, isJoined = false)
            )
        )
    }

    @Test
    fun `purchased course can use axing`() {
        assertTrue(
            state.canUseAxing(
                detail(videoLocked = false, isFree = 0, isJoined = true)
            )
        )
    }

    @Test
    fun `author or admin preview can use axing`() {
        // 作者/管理员没走加入关系，但后端 videoLocked=false
        assertTrue(
            state.canUseAxing(
                detail(videoLocked = false, isFree = 0, isJoined = false)
            )
        )
    }

    @Test
    fun `legacy backend paid course falls back to joined flag`() {
        assertFalse(
            state.canUseAxing(
                detail(videoLocked = null, isFree = 0, isJoined = false)
            )
        )
        assertTrue(
            state.canUseAxing(
                detail(videoLocked = null, isFree = 0, isJoined = true)
            )
        )
    }
}
