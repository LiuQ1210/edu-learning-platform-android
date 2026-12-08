package com.github.learningplatform.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * App 广告配置（`GET /api/v1/ad/config`）。
 *
 * 后端返回的是**已发布版本**：广告位列表 + 全局开关 + 频控/灰度。
 * 客户端只消费公开字段；Taku AppID/AppKey 仍留在 BuildConfig。
 */
@Serializable
data class AdConfigDto(
    val schemaVersion: Int = 1,
    val version: Int = 0,
    val ttlSeconds: Int = 300,
    val serverTime: String = "",
    val global: AdGlobalDto = AdGlobalDto(),
    val rollout: AdRolloutDto? = null,
    val slots: List<AdSlotConfigDto> = emptyList()
)

@Serializable
data class AdGlobalDto(
    val enabled: Boolean = true,
    val autoPlayEnabled: Boolean = true,
    val frequency: AdFrequencyDto = AdFrequencyDto()
)

@Serializable
data class AdFrequencyDto(
    val minIntervalSeconds: Int = 60,
    val maxPerSession: Int = 3,
    val maxPerDay: Int = 10
)

@Serializable
data class AdRolloutDto(
    val minAppVersion: String? = null,
    val maxAppVersion: String? = null,
    val channel: String? = null,
    val percent: Int = 100
)

@Serializable
data class AdSlotConfigDto(
    val slotCode: String = "",
    val slotName: String = "",
    val takuPlacementId: String = "",
    val type: String = "",
    val scene: String = "",
    val enabled: Boolean = true,
    val sort: Int = 0,
    val policy: AdSlotPolicyDto = AdSlotPolicyDto()
)

/**
 * 广告位策略。
 *
 * 后端按形态只下发自己关心的字段，其余字段走默认值：
 *  - reward：points / dailyLimit / minWatchSeconds / intervalVideos / autoPlay / ...
 *  - splash：waitTimeoutMs / minShowMs / safetyTimeoutMs / maxPerDay / ...
 *  - native：position / heightDp / refreshSeconds
 */
@Serializable
data class AdSlotPolicyDto(
    // 激励视频
    val points: Int = 10,
    val dailyLimit: Int = 3,
    val minWatchSeconds: Int = 15,
    val intervalVideos: Int = 5,
    val autoPlay: Boolean = true,
    val countdownSeconds: Int = 3,
    val readyTimeoutMs: Int = 5000,
    val allowSkip: Boolean = true,
    val maxAutoPerSession: Int = 3,
    val wifiOnlyAutoPlay: Boolean = false,
    val showWhenLimitReached: Boolean = false,
    // 开屏
    val waitTimeoutMs: Int = 3500,
    val minShowMs: Int = 900,
    val safetyTimeoutMs: Int = 8000,
    val maxPerDay: Int = 2,
    val firstLaunchOnly: Boolean = false,
    val wifiOnly: Boolean = false,
    // 原生
    val position: Int = 1,
    val heightDp: Int = 96,
    val refreshSeconds: Int = 0
)
