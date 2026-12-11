package com.github.learningplatform.core.session

import com.github.learningplatform.core.di.ApplicationScope
import com.github.learningplatform.core.network.AuthInterceptor
import com.github.learningplatform.data.local.PointsBalanceStore
import com.github.learningplatform.data.local.TaskCenterStore
import com.github.learningplatform.data.local.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 登录态失效的统一处理入口。
 *
 * 触发来源：
 *  - [com.github.learningplatform.core.network.SessionExpiryInterceptor]：任意 HTTP 401；
 *  - [com.github.learningplatform.core.network.okBody]/[com.github.learningplatform.core.network.okTable]
 *    /[com.github.learningplatform.core.network.safeApiCall]：HTTP 200 但业务 code=401。
 *
 * 处理动作：清内存 token、清本地登录态（保留最近手机号 / 主题 / 协议同意）、
 * 通知上层跳登录页。用 [AtomicBoolean] 去重，避免并发请求同时 401 时弹出多次提示；
 * 下一次登录成功后调用 [reset] 重新布防。
 */
@Singleton
class SessionManager @Inject constructor(
    @param:ApplicationScope private val appScope: CoroutineScope,
    private val userPreferences: UserPreferences,
    private val authInterceptor: AuthInterceptor,
    private val taskCenterStore: TaskCenterStore,
    private val pointsBalanceStore: PointsBalanceStore
) {
    private val handling = AtomicBoolean(false)

    private val _expired = MutableSharedFlow<Unit>(
        // AppViewModel 在应用启动时就订阅；这里只做短缓冲，避免并发 401 把事件挤掉
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val expired: SharedFlow<Unit> = _expired.asSharedFlow()

    init {
        // 网络层没有 Hilt 注入入口，通过这个进程级单例把 401 回调进来
        SessionExpiryNotifier.install(::onUnauthorized)
    }

    /**
     * 收到 401 时调用。
     *
     * 无 token 的 401（例如未登录时访问需登录接口、登录接口密码错误）不当作
     * 「会话失效」处理：这类请求本来就没有可清理的登录态，也不该跳登录页。
     */
    fun onUnauthorized() {
        if (!authInterceptor.hasToken()) return
        if (!handling.compareAndSet(false, true)) return

        // 先同步清内存 token，后续并发请求不再带过期凭证
        authInterceptor.clearToken()

        // DataStore / 任务中心是磁盘操作，放到应用级作用域，不阻塞网络回调线程
        appScope.launch {
            runCatching { userPreferences.clearOnLogout() }
            runCatching { taskCenterStore.clear() }
            pointsBalanceStore.clear()
        }

        _expired.tryEmit(Unit)
    }

    /** 登录成功后重新布防，允许下一次会话失效再次触发 */
    fun reset() {
        handling.set(false)
    }
}

/**
 * 网络工具层与 [SessionManager] 之间的桥。
 *
 * [okBody] / [okTable] / [safeApiCall] 是顶层函数，拿不到 Hilt 实例；
 * [SessionManager] 创建时把自己的回调装进来，网络层只负责通知。
 */
object SessionExpiryNotifier {
    @Volatile
    private var handler: (() -> Unit)? = null

    fun install(handler: () -> Unit) {
        this.handler = handler
    }

    /** 业务 code 为 401 时调用；HTTP 401 由拦截器负责 */
    fun notifyUnauthorized() {
        handler?.invoke()
    }
}
