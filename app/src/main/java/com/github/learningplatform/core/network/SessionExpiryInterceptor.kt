package com.github.learningplatform.core.network

import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.core.session.SessionManager
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 统一拦截 HTTP 401。
 *
 * 账号在其它设备登录、改密或被禁用后，后端会让当前 token 失效。
 * 以前只在各 ViewModel 里把异常展示成「HTTP错误: 401」，用户既不知道要重新登录，
 * 页面也停在原地。这里在网络层统一识别 401，交给 [SessionManager] 清登录态并通知
 * 导航回登录页，业务层不用各写一遍。
 */
@Singleton
class SessionExpiryInterceptor @Inject constructor(
    private val sessionManager: SessionManager
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.code == Constants.CODE_UNAUTHORIZED) {
            sessionManager.onUnauthorized()
        }
        return response
    }
}
