package com.github.learningplatform.data.remote

import com.github.learningplatform.data.remote.dto.AjaxResultDto
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * 认证模块（匹配后端 v1 接口，Token 认证）。
 *
 * 后端 v1 接口用 Bearer Token 认证：
 *  - POST /api/v1/login    表单 phone/password → AjaxResult（返回 token）
 *  - POST /api/v1/register 表单 phone/password/confirmPassword → AjaxResult
 *  - POST /api/v1/logout   吊销当前 token
 *  - GET  /captcha/captchaImage?type=char → JPEG 图片流（验证码接口不校验，仅展示）
 *
 * 客户端后续请求在 Header 里带 Authorization: Bearer <token>
 */
interface AuthApi {

    /** 图形验证码：直接返回 JPEG 图片字节流 */
    @GET("captcha/captchaImage")
    suspend fun getCaptchaImage(@Query("type") type: String = "char"): Response<ResponseBody>

    /** 手机号密码登录（v1，返回 token） */
    @FormUrlEncoded
    @POST("api/v1/login")
    suspend fun login(
        @Field("phone") phone: String,
        @Field("password") password: String
    ): Response<AjaxResultDto>

    /** 手机号注册（v1） */
    @FormUrlEncoded
    @POST("api/v1/register")
    suspend fun register(
        @Field("phone") phone: String,
        @Field("password") password: String,
        @Field("confirmPassword") confirmPassword: String
    ): Response<AjaxResultDto>

    /** 退出登录（v1，吊销 token） */
    @POST("api/v1/logout")
    suspend fun logout(): Response<AjaxResultDto>

    /**
     * 忘记密码：申请 6 位验证码（匿名，对齐 ApiV1PasswordForgotController）。
     *
     * 无论手机号是否注册都返回同样的成功文案（防枚举）；
     * 联调开关 `PASSWORD_RESET_DEV_RETURN_CODE=true` 时响应额外带 `devCode`。
     */
    @FormUrlEncoded
    @POST("api/v1/password/forgot/code")
    suspend fun sendForgotPasswordCode(
        @Field("phone") phone: String
    ): Response<JsonObject>

    /**
     * 忘记密码：手机号 + 验证码 + 新密码重置（匿名）。
     *
     * 成功后后端会**吊销该账号全部 API Token**，客户端需要回登录页用新密码重新登录。
     */
    @FormUrlEncoded
    @POST("api/v1/password/forgot/reset")
    suspend fun resetPassword(
        @Field("phone") phone: String,
        @Field("code") code: String,
        @Field("newPassword") newPassword: String,
        @Field("confirmPassword") confirmPassword: String
    ): Response<JsonObject>

    /**
     * 修改当前用户密码（后端 v1 新增，对齐 ApiV1UserPasswordController）。
     *
     * 表单字段：oldPassword / newPassword / confirmPassword。
     * 成功返回 `{code:0, msg:"密码修改成功，请重新登录", reLoginRequired:true}`，
     * 且后端会**吊销该账号全部 Token**（含当前设备），客户端必须清本地凭证并回登录页。
     */
    @FormUrlEncoded
    @POST("api/v1/user/password")
    suspend fun changePassword(
        @Field("oldPassword") oldPassword: String,
        @Field("newPassword") newPassword: String,
        @Field("confirmPassword") confirmPassword: String
    ): Response<JsonObject>
}
