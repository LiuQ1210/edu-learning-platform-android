package com.github.learningplatform.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.data.local.UserPreferences
import com.github.learningplatform.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ForgotPasswordUiState(
    val phone: String = "",
    val code: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val phoneError: String? = null,
    val codeError: String? = null,
    val passwordError: String? = null,
    val confirmError: String? = null,
    /** 网络 / 后端业务错误 */
    val error: String? = null,
    /** 验证码已发送等中性提示 */
    val notice: String? = null,
    /** 后端联调验证码，仅 dev-return-code 打开时非空 */
    val devCode: String? = null,
    /** 重发倒计时（秒），大于 0 时不允许再次申请 */
    val countdown: Int = 0,
    val sendingCode: Boolean = false,
    val submitting: Boolean = false,
    /** 重置成功，页面据此回登录页 */
    val success: Boolean = false
)

/**
 * 忘记密码（后端 `/api/v1/password/forgot` 下的两个匿名接口）。
 *
 * 两步：先按手机号申请 6 位验证码，再提交验证码 + 新密码。
 * 只做与后端一致的本地预校验，真正的校验（验证码是否有效、是否与旧密码相同）
 * 以后端返回的 msg 为准，直接展示给用户。
 */
@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(ForgotPasswordUiState())
    val uiState: StateFlow<ForgotPasswordUiState> = _uiState.asStateFlow()

    private var countdownJob: Job? = null

    /** 验证码实际发往的手机号：改号后应允许立即重发，不能把旧号的倒计时带过去 */
    private var codeSentTo: String? = null

    init {
        // 与登录页一致：进入即回填最近一次登录的手机号，省去重复输入
        viewModelScope.launch {
            val lastPhone = runCatching { userPreferences.phone.first() }.getOrDefault("")
            if (lastPhone.isNotBlank() && _uiState.value.phone.isBlank()) {
                _uiState.value = _uiState.value.copy(phone = lastPhone)
            }
        }
    }

    fun onPhoneChange(value: String) {
        val phone = value.filter { it.isDigit() }.take(MAX_PHONE_LENGTH)
        val current = _uiState.value
        // 号码改了就作废旧号的倒计时，允许给新号码重新申请
        val changedRecipient = codeSentTo != null && phone != codeSentTo
        if (changedRecipient) {
            countdownJob?.cancel()
            codeSentTo = null
        }
        _uiState.value = current.copy(
            phone = phone,
            phoneError = null,
            error = null,
            notice = null,
            devCode = null,
            countdown = if (changedRecipient) 0 else current.countdown
        )
    }

    fun onCodeChange(value: String) {
        _uiState.value = _uiState.value.copy(
            code = value.filter { it.isDigit() }.take(CODE_LENGTH),
            codeError = null,
            error = null
        )
    }

    fun onNewPasswordChange(value: String) {
        _uiState.value = _uiState.value.copy(
            newPassword = value,
            passwordError = null,
            error = null
        )
    }

    fun onConfirmPasswordChange(value: String) {
        _uiState.value = _uiState.value.copy(
            confirmPassword = value,
            confirmError = null,
            error = null
        )
    }

    /** 申请验证码：60 秒倒计时内不允许重复点击 */
    fun sendCode() {
        val state = _uiState.value
        if (state.sendingCode || state.countdown > 0) return

        val phone = state.phone.trim()
        val phoneError = ForgotPasswordValidator.phone(phone)
        if (phoneError != null) {
            _uiState.value = state.copy(phoneError = phoneError)
            return
        }

        // 先置位再发请求：避免连点时两次请求都通过 sendingCode 判断
        _uiState.value = state.copy(
            sendingCode = true,
            phoneError = null,
            codeError = null,
            error = null,
            notice = null,
            devCode = null
        )
        viewModelScope.launch {
            try {
                val result = authRepository.sendForgotPasswordCode(phone)
                codeSentTo = phone
                val devCode = result.devCode
                val minutes = result.expireIn / 60
                _uiState.value = _uiState.value.copy(
                    sendingCode = false,
                    // 后端返回验证码时直接填入输入框，用户能看到并核对要输入的内容；
                    // 没有返回码（正式环境）则清空上一次的旧验证码
                    code = devCode.orEmpty(),
                    codeError = null,
                    notice = if (devCode.isNullOrBlank()) {
                        // 沿用后端的模糊文案：手机号未注册时也这样提示，避免枚举用户
                        "如果手机号已注册，验证码已发送（$minutes 分钟内有效）"
                    } else {
                        "验证码已自动填入（$minutes 分钟内有效）"
                    },
                    devCode = devCode
                )
                startCountdown()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    sendingCode = false,
                    error = if (e is ApiException) e.message else "网络异常，请稍后重试"
                )
            }
        }
    }

    /** 提交重置：本地先校验手机号 / 验证码 / 密码规则，再调后端 */
    fun reset() {
        val state = _uiState.value
        if (state.submitting) return

        val phone = state.phone.trim()
        val code = state.code.trim()

        ForgotPasswordValidator.phone(phone)?.let { message ->
            _uiState.value = state.copy(phoneError = message)
            return
        }
        ForgotPasswordValidator.code(code)?.let { message ->
            _uiState.value = state.copy(codeError = message)
            return
        }
        ForgotPasswordValidator.password(state.newPassword)?.let { message ->
            _uiState.value = state.copy(passwordError = message)
            return
        }
        ForgotPasswordValidator.confirmPassword(state.newPassword, state.confirmPassword)?.let { message ->
            _uiState.value = state.copy(confirmError = message)
            return
        }

        // 先置位再发请求，避免连点重复提交
        _uiState.value = state.copy(submitting = true, error = null)
        viewModelScope.launch {
            try {
                authRepository.resetPassword(
                    phone = phone,
                    code = code,
                    newPassword = state.newPassword,
                    confirmPassword = state.confirmPassword
                )
                _uiState.value = _uiState.value.copy(submitting = false, success = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    error = if (e is ApiException) e.message else "网络异常，请稍后重试"
                )
            }
        }
    }

    /**
     * 重发倒计时。
     *
     * 后端限制同一手机号 60 秒内不能重复发送，这里只做按钮可用性的前端提示，
     * 真正的频控仍由后端负责（提前重发会收到「请 60 秒后再试」）。
     */
    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (remaining in RESEND_INTERVAL_SECONDS downTo 1) {
                _uiState.value = _uiState.value.copy(countdown = remaining)
                delay(1_000)
            }
            _uiState.value = _uiState.value.copy(countdown = 0)
        }
    }

    companion object {
        /** 手机号输入上限：11 位（中国大陆手机号） */
        private const val MAX_PHONE_LENGTH = 11
        private const val CODE_LENGTH = 6

        /** 与后端 app.password-reset.resend-interval-seconds 默认值一致 */
        private const val RESEND_INTERVAL_SECONDS = 60
    }
}
