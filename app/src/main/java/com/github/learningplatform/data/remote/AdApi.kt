package com.github.learningplatform.data.remote

import com.github.learningplatform.core.network.ApiResponse
import com.github.learningplatform.data.remote.dto.AdConfigDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

/**
 * App 广告配置接口（对齐后端 ApiV1AdController）。
 *
 * `GET /api/v1/ad/config` 匿名可访问，后端支持 ETag/304。
 */
interface AdApi {

    @GET("api/v1/ad/config")
    suspend fun getConfig(
        @Query("appVersion") appVersion: String,
        @Query("channel") channel: String? = null,
        @Query("scene") scene: String = "all",
        @Header("If-None-Match") etag: String? = null
    ): Response<ApiResponse<AdConfigDto>>
}
