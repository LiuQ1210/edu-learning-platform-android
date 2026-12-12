package com.github.learningplatform.core.network

import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.data.local.UserPreferences
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 认证拦截器（v1 Token 版）：给每个请求加 `Authorization: Bearer <token>`。
 *
 * token 有三个来源：登录时 [setToken]、登出/改密时 [clearToken]、冷启动时从
 * [UserPreferences] 懒加载一次。
 *
 * 这里**不能**持续 collect `UserPreferences.token`：登录成功后会先 `setToken()`，
 * 而「不记住我」分支紧接着调用 `clearLoginInfo()` 删除 DataStore 里的 token。
 * 如果 collector 把这次空值同步回内存，刚登录的 token 会被清空 —— 首个请求可能
 * 侥幸成功，之后的 `/user/home` 等鉴权接口就全部 401。
 * token 的写入入口只有登录/登出，显式调用 setToken/clearToken 即可，不需要订阅。
 */
@Singleton
class AuthInterceptor @Inject constructor(
    private val userPreferences: UserPreferences
) : Interceptor {

    /** null = 尚未从 DataStore 读取过；空串 = 明确未登录 */
    @Volatile
    private var token: String? = null

    fun setToken(newToken: String) {
        token = normalize(newToken)
    }

    fun clearToken() {
        token = ""
    }

    /**
     * 内存里是否还有 token。
     *
     * 只读内存、不触发 DataStore 读取：401 回调可能发生在主线程（业务 code=401 的
     * 响应解析处），不能在这里 runBlocking。真正发请求前 [currentToken] 已把持久化
     * token 懒加载进内存，因此这里的判断对「已登录但 token 失效」是准确的。
     */
    fun hasToken(): Boolean = !token.isNullOrBlank()

    /** 内存里没有时同步读一次 DataStore，避免冷启动首批请求漏带 Token */
    private fun currentToken(): String =
        token ?: runBlocking {
            runCatching { normalize(userPreferences.getToken()) }.getOrDefault("")
        }.also { token = it }

    /**
     * 兼容后端曾经返回过 `Bearer xxx` 的历史数据：
     * 存储前统一去掉前缀，发请求时只加一次 `Bearer `，避免出现双前缀。
     */
    private fun normalize(raw: String): String =
        raw.removePrefix(Constants.BEARER_PREFIX).trim()

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()

        // 调用方已显式带 Authorization 就不覆盖
        if (original.header(Constants.HEADER_AUTHORIZATION) != null) {
            return chain.proceed(original)
        }

        val current = currentToken()
        if (current.isBlank()) {
            return chain.proceed(original)
        }

        val newRequest = original.newBuilder()
            .header(Constants.HEADER_AUTHORIZATION, Constants.BEARER_PREFIX + current)
            .build()
        return chain.proceed(newRequest)
    }
}
