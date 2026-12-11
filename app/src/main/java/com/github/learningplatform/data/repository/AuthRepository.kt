package com.github.learningplatform.data.repository

import android.util.Base64
import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.core.network.AuthInterceptor
import com.github.learningplatform.core.network.int
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.core.session.SessionManager
import com.github.learningplatform.data.local.PointsBalanceStore
import com.github.learningplatform.data.local.TaskCenterStore
import com.github.learningplatform.data.local.UserPreferences
import com.github.learningplatform.data.remote.AuthApi
import com.github.learningplatform.domain.model.User
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 认证仓库（v1 Token 版）。
 *
 * 后端 v1 用 Bearer Token 认证：
 *  - POST /api/v1/login    表单 phone/password → AjaxResult（返回 token）
 *  - POST /api/v1/register 表单 phone/password/confirmPassword → AjaxResult
 *  - POST /api/v1/logout   吊销 token
 *  - GET  /captcha/captchaImage?type=char → JPEG 图片流
 */
@Singleton
class AuthRepository @Inject constructor(
    private val authApi: AuthApi,
    private val userPreferences: UserPreferences,
    private val authInterceptor: AuthInterceptor,
    private val taskCenterStore: TaskCenterStore,
    private val sessionManager: SessionManager,
    private val pointsBalanceStore: PointsBalanceStore
) {

    /** 图形验证码：下载 JPEG 字节流，转 base64 返回给 UI */
    suspend fun getCaptchaImage(): String {
        val resp = authApi.getCaptchaImage("char")
        if (!resp.isSuccessful) throw ApiException(resp.code(), "验证码加载失败: ${resp.code()}")
        val bytes = resp.body()?.bytes() ?: throw ApiException(-1, "验证码响应为空")
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    /**
     * 手机号密码登录（v1，返回 token）。
     *
     * @param rememberMe true=持久化登录态到 DataStore，下次冷启动自动登录；
     *                  false=token 只放内存拦截器，本次会话有效，进程结束后需重新登录。
     */
    suspend fun login(phone: String, password: String, rememberMe: Boolean): User {
        val resp = authApi.login(phone, password)
        if (!resp.isSuccessful) throw ApiException(resp.code(), "HTTP错误: ${resp.code()}")
        val body = resp.body() ?: throw ApiException(-1, "响应体为空")
        if (body.code != 0) throw ApiException(body.code, body.msg.ifBlank { "登录失败" })

        val token = body.token.orEmpty().trim()
        // code=0 但没有 token 时不能继续：否则 UI 会进入主界面，
        // 而所有鉴权接口都没带 Authorization，个人主页会直接显示 401。
        if (token.isBlank()) throw ApiException(-1, "登录响应缺少 token，请稍后重试")
        val userId = body.userId?.toString().orEmpty()
        val userName = body.userName.orEmpty().ifBlank { phone }
        val phoneNumber = body.phonenumber.orEmpty().ifBlank { phone }

        // token 先放内存，保证本次会话的请求都带鉴权
        authInterceptor.setToken(token)
        // 重新布防会话失效处理：上一次 401 的去重标记不能影响这次新登录
        sessionManager.reset()
        // 上一个账号的积分余额不能带进新会话
        pointsBalanceStore.clear()
        // 仅「记住我」才把登录态写入 DataStore；不记住时不落盘，冷启动回到登录页。
        // 同时清掉上一次可能残留的持久化登录资料，避免冷启动读到旧账号。
        if (rememberMe) {
            userPreferences.saveLoginInfo(
                token = token,
                userId = userId,
                userName = userName,
                phone = phoneNumber,
                nickname = userName
            )
        } else {
            // 清掉上一次可能残留的登录态资料，但保留手机号用于下次回填历史账号
            userPreferences.clearLoginInfo()
            userPreferences.saveLastPhone(phoneNumber)
        }

        return User(id = body.userId ?: 0, username = userName, nickname = userName, phone = phoneNumber)
    }

    /** 手机号注册（v1）。注册成功后回填手机号到登录页，密码不落盘 */
    suspend fun register(phone: String, password: String, confirmPassword: String): User {
        val resp = authApi.register(phone, password, confirmPassword)
        if (!resp.isSuccessful) throw ApiException(resp.code(), "HTTP错误: ${resp.code()}")
        val body = resp.body() ?: throw ApiException(-1, "响应体为空")
        if (body.code != 0) throw ApiException(body.code, body.msg.ifBlank { "注册失败" })
        // 记住本次注册的手机号：注册成功回登录页后自动回填，无需重复输入；密码不保存
        userPreferences.saveLastPhone(phone)
        return User(id = 0, username = phone, nickname = phone, phone = phone)
    }

    /** 登出：调后端吊销 token，清空本地登录态；保留最近手机号用于下次回填 */
    suspend fun logout() {
        try {
            authApi.logout()
        } catch (_: Exception) {
            // 后端吊销失败也不影响本地退出
        }
        authInterceptor.clearToken()
        userPreferences.clearOnLogout()
        taskCenterStore.clear()
        pointsBalanceStore.clear()
    }

    /**
     * 忘记密码：申请 6 位验证码。
     *
     * 后端对「手机号未注册 / 已停用」也返回同样的成功文案，这里不做额外判断；
     * 联调开关打开时响应里的 `devCode` 会原样带回，方便没接短信时自测。
     */
    suspend fun sendForgotPasswordCode(phone: String): ForgotPasswordCodeResult {
        val body = authApi.sendForgotPasswordCode(phone).okBody()
        // 兼容后端两种返回风格：字段平铺在顶层，或包在 data 下
        val payload = body.payload()
        return ForgotPasswordCodeResult(
            expireIn = payload.int("expireIn", 600),
            devCode = payload.str("devCode").ifBlank { body.str("devCode") }.ifBlank { null }
        )
    }

    /**
     * 忘记密码：验证码 + 新密码重置。
     *
     * 后端成功后已吊销该账号全部 Token（含其它设备），本地登录态必须一并清掉，
     * 否则残留 token 会让 UI 误以为仍处于登录状态。手机号保留，便于回登录页回填。
     */
    suspend fun resetPassword(
        phone: String,
        code: String,
        newPassword: String,
        confirmPassword: String
    ) {
        authApi.resetPassword(phone, code, newPassword, confirmPassword).okBody()
        // 等价于一次强制下线：清本地凭证、收货地址、兑换记录与任务中心进度，
        // 保留主题 / 协议同意 / 最近手机号（回登录页回填）
        authInterceptor.clearToken()
        userPreferences.clearOnLogout()
        taskCenterStore.clear()
        pointsBalanceStore.clear()
        userPreferences.saveLastPhone(phone)
    }

    /**
     * 修改密码（后端 v1 新增）。
     *
     * 后端改密成功后会在同一事务里吊销该账号**全部 Token**（含当前设备），
     * 所以这里不论返回什么都要清掉本地登录态，让 UI 回登录页重新登录。
     */
    suspend fun changePassword(
        oldPassword: String,
        newPassword: String,
        confirmPassword: String
    ) {
        try {
            authApi.changePassword(oldPassword, newPassword, confirmPassword).okBody()
        } finally {
            authInterceptor.clearToken()
            userPreferences.clear()
            pointsBalanceStore.clear()
        }
    }
}

/**
 * 忘记密码验证码申请结果。
 *
 * @param expireIn 验证码有效期（秒），后端返回 `expireIn`
 * @param devCode  联调验证码，仅后端 `PASSWORD_RESET_DEV_RETURN_CODE=true` 时非空
 */
data class ForgotPasswordCodeResult(
    val expireIn: Int,
    val devCode: String? = null
)
