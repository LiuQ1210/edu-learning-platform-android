package com.github.learningplatform.ui.nav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.core.session.SessionManager
import com.github.learningplatform.data.local.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AppStartState { LOADING, LOGGED_IN, LOGGED_OUT }

/**
 * 应用启动态。
 *
 * 原来的实现把 startDestination 硬编码为 login，导致每次冷启动都要重新登录；
 * 这里改为读取 DataStore 中持久化的 token 后三态分发。
 *
 * 必须用 token（而不是 userId）判断：userId 可能在「不记住我」登录、旧版本
 * 升级、编辑资料回写缓存后残留，但 token 已被清掉。此时若按 userId 进入主界面，
 * 所有鉴权接口都会 401（个人主页就是第一个暴露问题的页面）。
 *
 * 注意不能直接 collect UserPreferences.isLoggedIn —— DataStore.data 是永不完成的 Flow，
 * 用它当 startDestination 的来源会让 NavHost 的图结构在运行中重建。
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val userPreferences: UserPreferences,
    private val sessionManager: SessionManager
) : ViewModel() {

    private val _startState = MutableStateFlow(AppStartState.LOADING)
    val startState: StateFlow<AppStartState> = _startState.asStateFlow()

    /**
     * 会话失效次数。
     *
     * 用计数而不是一次性事件：Compose 侧可能正处在页面切换、重组中，
     * 一次性事件容易在收集者未就绪时丢失；计数会一直保留到界面消费。
     */
    private val _sessionExpiredCount = MutableStateFlow(0)
    val sessionExpiredCount: StateFlow<Int> = _sessionExpiredCount.asStateFlow()

    init {
        viewModelScope.launch {
            val loggedIn = runCatching { userPreferences.token.first().isNotBlank() }
                .getOrDefault(false)
            // 冷启动读取较慢时，期间发生的 401 可能已经把状态改成 LOGGED_OUT；
            // 这里只在仍处于 LOADING 时落初值，避免旧 token 把用户又送回主界面
            if (_startState.value == AppStartState.LOADING) {
                _startState.value = if (loggedIn) AppStartState.LOGGED_IN else AppStartState.LOGGED_OUT
            }
        }
        viewModelScope.launch {
            sessionManager.expiredCount.collect { count ->
                if (count > 0) {
                    // 回到未登录态：Activity 重建 / 进程恢复时也会直接落到登录页，不会误入主界面
                    _startState.value = AppStartState.LOGGED_OUT
                    _sessionExpiredCount.value = count
                }
            }
        }
    }
}
