package com.github.learningplatform.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 找回密码本地预校验的单测。
 *
 * 这些文案会直接展示给用户，必须和后端 `PasswordResetService` 的提示保持一致，
 * 否则同一个错误会因为「请求前 / 请求后」出现两种说法。
 */
class ForgotPasswordValidatorTest {

    // ---- 手机号 ----

    @Test
    fun `空手机号提示不能为空`() {
        assertEquals("手机号不能为空", ForgotPasswordValidator.phone(""))
    }

    @Test
    fun `合法手机号通过`() {
        assertNull(ForgotPasswordValidator.phone("13800138000"))
        assertNull(ForgotPasswordValidator.phone("19912345678"))
    }

    @Test
    fun `位数不足或不是 1 开头判为格式错误`() {
        assertEquals("手机号格式不正确", ForgotPasswordValidator.phone("1380013800"))
        assertEquals("手机号格式不正确", ForgotPasswordValidator.phone("23800138000"))
    }

    @Test
    fun `第二位不在 3 到 9 之间判为格式错误`() {
        assertEquals("手机号格式不正确", ForgotPasswordValidator.phone("12800138000"))
        assertEquals("手机号格式不正确", ForgotPasswordValidator.phone("10000138000"))
    }

    // ---- 验证码 ----

    @Test
    fun `6 位数字验证码通过`() {
        assertNull(ForgotPasswordValidator.code("123456"))
    }

    @Test
    fun `验证码位数或字符不对时提示 6 位数字`() {
        val expected = "请输入 6 位数字验证码"
        assertEquals(expected, ForgotPasswordValidator.code(""))
        assertEquals(expected, ForgotPasswordValidator.code("12345"))
        assertEquals(expected, ForgotPasswordValidator.code("1234567"))
        assertEquals(expected, ForgotPasswordValidator.code("12345a"))
    }

    // ---- 新密码 ----

    @Test
    fun `空密码提示不能为空`() {
        assertEquals("新密码不能为空", ForgotPasswordValidator.password(""))
    }

    @Test
    fun `5 到 20 位密码通过`() {
        assertNull(ForgotPasswordValidator.password("12345"))
        assertNull(ForgotPasswordValidator.password("a".repeat(20)))
    }

    @Test
    fun `少于 5 位或多于 20 位提示长度区间`() {
        val expected = "新密码长度必须在 5 到 20 位之间"
        assertEquals(expected, ForgotPasswordValidator.password("1234"))
        assertEquals(expected, ForgotPasswordValidator.password("a".repeat(21)))
    }

    // ---- 确认密码 ----

    @Test
    fun `两次密码一致通过`() {
        assertNull(ForgotPasswordValidator.confirmPassword("abc123", "abc123"))
    }

    @Test
    fun `两次密码不一致给出提示`() {
        assertEquals(
            "两次输入的新密码不一致",
            ForgotPasswordValidator.confirmPassword("abc123", "abc124")
        )
    }
}
