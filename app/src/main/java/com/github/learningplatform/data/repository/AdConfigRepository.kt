package com.github.learningplatform.data.repository

import com.github.learningplatform.BuildConfig
import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.data.ad.AdConfig
import com.github.learningplatform.data.ad.AdFrequency
import com.github.learningplatform.data.ad.AdSlotConfig
import com.github.learningplatform.data.ad.AdSlotPolicy
import com.github.learningplatform.data.ad.TakuAds
import com.github.learningplatform.data.local.AdConfigStore
import com.github.learningplatform.data.remote.AdApi
import com.github.learningplatform.data.remote.dto.AdConfigDto
import com.github.learningplatform.data.remote.dto.AdSlotPolicyDto
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 广告配置仓库。
 *
 * 数据来源优先级：
 *   1. 后端已发布配置 `GET /api/v1/ad/config`
 *   2. SharedPreferences 里的 last-known-good
 *   3. [AdConfig.defaults]（BuildConfig + 本地常量）
 *
 * 拉取失败不阻塞启动；开屏/短视频/原生位都从 [TakuAds.config] 读当前配置。
 */
@Singleton
class AdConfigRepository @Inject constructor(
    private val api: AdApi,
    private val store: AdConfigStore
) {

    /** 同步读取缓存（没有则默认值），并立即应用到 TakuAds */
    fun cached(): AdConfig {
        val config = store.read()?.toDomain() ?: AdConfig.defaults()
        TakuAds.applyConfig(config)
        return config
    }

    /**
     * 拉取已发布配置。
     *
     * 后端支持 ETag：304 时直接复用缓存；网络异常时用缓存/默认值，不向 UI 抛错。
     */
    suspend fun refresh(): AdConfig {
        val cachedDto = store.read()
        return try {
            val response = api.getConfig(
                appVersion = BuildConfig.VERSION_NAME,
                channel = null,
                scene = "all",
                etag = store.etag()
            )
            if (response.code() == 304) {
                return apply(cachedDto)
            }

            val body = response.body()
            if (!response.isSuccessful || body == null) {
                throw ApiException(response.code(), "广告配置请求失败（HTTP ${response.code()}）")
            }
            if (body.code != Constants.CODE_SUCCESS) {
                throw ApiException(body.code, body.message)
            }
            val dto = body.data ?: throw ApiException(-1, "广告配置为空")
            store.save(dto, response.headers()["ETag"])
            val config = dto.toDomain()
            TakuAds.applyConfig(config)
            Timber.d(
                "广告配置已更新 version=%d slots=%d",
                config.version,
                config.slots.size
            )
            config
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.w(e, "广告配置拉取失败，使用缓存/默认配置")
            apply(cachedDto)
        }
    }

    private fun apply(dto: AdConfigDto?): AdConfig {
        val config = dto?.toDomain() ?: AdConfig.defaults()
        TakuAds.applyConfig(config)
        return config
    }
}

private fun AdConfigDto.toDomain(): AdConfig {
    val slotMap = slots
        .filter { it.slotCode.isNotBlank() }
        .associate { slot ->
            slot.slotCode to AdSlotConfig(
                slotCode = slot.slotCode,
                takuPlacementId = slot.takuPlacementId,
                type = slot.type,
                scene = slot.scene,
                enabled = slot.enabled,
                sort = slot.sort,
                policy = slot.policy.toDomain()
            )
        }
    return AdConfig(
        schemaVersion = schemaVersion,
        version = version,
        ttlSeconds = ttlSeconds,
        globalEnabled = global.enabled,
        autoPlayEnabled = global.autoPlayEnabled,
        frequency = AdFrequency(
            minIntervalSeconds = global.frequency.minIntervalSeconds,
            maxPerSession = global.frequency.maxPerSession,
            maxPerDay = global.frequency.maxPerDay
        ),
        slots = slotMap
    )
}

private fun AdSlotPolicyDto.toDomain(): AdSlotPolicy = AdSlotPolicy(
    points = points,
    dailyLimit = dailyLimit,
    minWatchSeconds = minWatchSeconds,
    intervalVideos = intervalVideos,
    autoPlay = autoPlay,
    countdownSeconds = countdownSeconds,
    readyTimeoutMs = readyTimeoutMs,
    allowSkip = allowSkip,
    maxAutoPerSession = maxAutoPerSession,
    wifiOnlyAutoPlay = wifiOnlyAutoPlay,
    showWhenLimitReached = showWhenLimitReached,
    waitTimeoutMs = waitTimeoutMs,
    minShowMs = minShowMs,
    safetyTimeoutMs = safetyTimeoutMs,
    maxPerDay = maxPerDay,
    firstLaunchOnly = firstLaunchOnly,
    wifiOnly = wifiOnly,
    position = position,
    heightDp = heightDp,
    refreshSeconds = refreshSeconds
)
