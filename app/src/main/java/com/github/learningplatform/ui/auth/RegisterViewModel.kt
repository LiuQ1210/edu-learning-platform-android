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
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RegisterUiState(
    val username: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val isLoading: Boolean = false,
    val usernameError: String? = null,
    val passwordError: String? = null,
    val confirmError: String? = null,
    val error: String? = null,
    /** 是否已同意《用户协议》和《隐私政策》；未勾选不允许注册 */
    val agreed: Boolean = false,
    val agreementError: String? = null,
    val registerSuccess: Boolean = false
)

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(RegisterUiState())
    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    // 注册页不继承「上次已同意」的持久化状态：法律合规要求每次注册都由用户
    // 主动勾选一次协议。勾选结果只在注册成功后写入 DataStore，供登录页复用。

    fun onUsernameChange(value: String) {
        _uiState.value = _uiState.value.copy(username = value, usernameError = null, error = null)
    }

    fun onPasswordChange(value: String) {
        _uiState.value = _uiState.value.copy(password = value, passwordError = null, error = null)
    }

    fun onConfirmPasswordChange(value: String) {
        _uiState.value = _uiState.value.copy(confirmPassword = value, confirmError = null, error = null)
    }

    fun onAgreedChange(value: Boolean) {
        _uiState.value = _uiState.value.copy(agreed = value, agreementError = null)
    }

    fun register() {
        val state = _uiState.value
        if (state.isLoading) return

        when {
            state.username.isBlank() -> {
                _uiState.value = state.copy(usernameError = "请输入手机号")
                return
            }
            state.password.length < 6 -> {
                _uiState.value = state.copy(passwordError = "密码至少 6 位")
                return
            }
            state.password.length > 20 -> {
                _uiState.value = state.copy(passwordError = "密码不能超过 20 位")
                return
            }
            state.password != state.confirmPassword -> {
                _uiState.value = state.copy(confirmError = "两次输入的密码不一致")
                return
            }
            !state.agreed -> {
                _uiState.value = state.copy(agreementError = "请先阅读并同意《用户协议》和《隐私政策》")
                return
            }
        }

        viewModelScope.launch {
            _uiState.value = state.copy(isLoading = true, error = null)
            try {
                authRepository.register(
                    phone = state.username.trim(),
                    password = state.password,
                    confirmPassword = state.confirmPassword
                )
                // 注册成功才记录协议同意，作为该用户后续登录页的默认勾选状态
                runCatching { userPreferences.setAgreed(true) }
                _uiState.value = _uiState.value.copy(isLoading = false, registerSuccess = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = if (e is ApiException) e.message else "网络异常，请稍后重试"
                )
            }
        }
    }
}
