package com.github.learningplatform.ui.auth

/**
 * 找回密码的本地预校验。
 *
 * 规则与后端 `PasswordResetService` 一一对应，提示文案也保持一致：
 * 本地只做「提交前能发现」的校验，验证码是否有效、是否与旧密码相同仍以后端为准。
 * 抽成纯函数是为了能直接单测，不依赖 Android / 网络。
 */
internal object ForgotPasswordValidator {

    /** 与后端 UserConstants.MOBILE_PHONE_NUMBER_PATTERN 一致 */
    private val PHONE_PATTERN = Regex("^1[3-9]\\d{9}$")

    private val CODE_PATTERN = Regex("^\\d{6}$")

    /** 与后端 UserConstants.PASSWORD_MIN/MAX_LENGTH 一致 */
    const val PASSWORD_MIN_LENGTH = 5
    const val PASSWORD_MAX_LENGTH = 20

    /** @return 错误文案；null 表示通过 */
    fun phone(phone: String): String? = when {
        phone.isEmpty() -> "手机号不能为空"
        !PHONE_PATTERN.matches(phone) -> "手机号格式不正确"
        else -> null
    }

    /** @return 错误文案；null 表示通过 */
    fun code(code: String): String? =
        if (CODE_PATTERN.matches(code)) null else "请输入 6 位数字验证码"

    /** @return 错误文案；null 表示通过 */
    fun password(password: String): String? = when {
        password.isEmpty() -> "新密码不能为空"
        password.length < PASSWORD_MIN_LENGTH ||
            password.length > PASSWORD_MAX_LENGTH -> "新密码长度必须在 5 到 20 位之间"
        else -> null
    }

    /** @return 错误文案；null 表示两次输入一致 */
    fun confirmPassword(password: String, confirmPassword: String): String? =
        if (password == confirmPassword) null else "两次输入的新密码不一致"
}
