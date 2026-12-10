package com.github.learningplatform.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.data.local.UserPreferences
import com.github.learningplatform.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val usernameError: String? = null,
    val passwordError: String? = null,
    val error: String? = null,
    val loginSuccess: Boolean = false,
    val rememberMe: Boolean = false,
    /** 是否已同意《用户协议》和《隐私政策》；未勾选不允许登录 */
    val agreed: Boolean = false,
    val agreementError: String? = null,
    /** 找回密码成功后的提示（如「密码已重置，请用新密码登录」） */
    val notice: String? = null
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            // 回填最近登录的手机号作为历史账号；密码从不落盘，始终留空需重新输入
            val lastPhone = runCatching { userPreferences.phone.first() }.getOrDefault("")
            _uiState.value = _uiState.value.copy(username = lastPhone)
        }
        // 协议同意标记与注册页共享：持续观察，任一页面勾选/取消后两页状态实时一致
        viewModelScope.launch {
            userPreferences.agreementAgreed.collect { agreed ->
                _uiState.value = _uiState.value.copy(agreed = agreed)
            }
        }
    }

    fun onUsernameChange(value: String) {
        _uiState.value = _uiState.value.copy(
            username = value,
            usernameError = null,
            error = null,
            notice = null
        )
    }

    fun onPasswordChange(value: String) {
        _uiState.value = _uiState.value.copy(
            password = value,
            passwordError = null,
            error = null,
            notice = null
        )
    }

    fun onRememberMeChange(value: Boolean) {
        _uiState.value = _uiState.value.copy(rememberMe = value)
    }

    fun onAgreedChange(value: Boolean) {
        _uiState.value = _uiState.value.copy(agreed = value, agreementError = null)
        viewModelScope.launch { runCatching { userPreferences.setAgreed(value) } }
    }

    /**
     * 找回密码成功回到登录页时调用：回填手机号、清空密码，并提示用新密码登录。
     *
     * 密码输入框必须清空 —— 用户可能还留着旧密码，直接点登录会再次失败。
     */
    fun applyResetResult(phone: String) {
        _uiState.value = _uiState.value.copy(
            username = phone,
            password = "",
            usernameError = null,
            passwordError = null,
            error = null,
            notice = "密码已重置，请使用新密码登录"
        )
    }

    fun login() {
        val state = _uiState.value
        if (state.isLoading) return

        if (state.username.isBlank()) {
            _uiState.value = state.copy(usernameError = "请输入手机号")
            return
        }
        if (state.password.isBlank()) {
            _uiState.value = state.copy(passwordError = "请输入密码")
            return
        }
        if (!state.agreed) {
            _uiState.value = state.copy(agreementError = "请先阅读并同意《用户协议》和《隐私政策》")
            return
        }

        viewModelScope.launch {
            _uiState.value = state.copy(isLoading = true, error = null)
            try {
                authRepository.login(state.username, state.password, state.rememberMe)
                _uiState.value = _uiState.value.copy(isLoading = false, loginSuccess = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val msg = if (e is ApiException) e.message else "网络异常，请稍后重试"
                _uiState.value = _uiState.value.copy(isLoading = false, error = msg)
            }
        }
    }
}
