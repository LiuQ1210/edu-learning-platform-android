package com.github.learningplatform.data.ad

import com.github.learningplatform.BuildConfig
import com.github.learningplatform.domain.model.TaskCenterRules

/**
 * 客户端广告运行时配置。
 *
 * 默认值来自 BuildConfig + 本地常量，只在后端配置尚未拉取/拉取失败时兜底；
 * 正常情况下以 [com.github.learningplatform.data.repository.AdConfigRepository]
 * 拉到的已发布配置为准。
 */
data class AdConfig(
    val schemaVersion: Int = 1,
    val version: Int = 0,
    val ttlSeconds: Int = 300,
    val globalEnabled: Boolean = true,
    val autoPlayEnabled: Boolean = true,
    val frequency: AdFrequency = AdFrequency(),
    val slots: Map<String, AdSlotConfig> = emptyMap()
) {
    /** 已启用且 placementId 有效的广告位；全局开关关闭时一律返回 null */
    fun slot(code: String): AdSlotConfig? {
        if (!globalEnabled) return null
        return slots[code]?.takeIf { it.enabled && it.takuPlacementId.isNotBlank() }
    }

    val splash: AdSlotConfig? get() = slot(SLOT_STARTUP_SPLASH)
    val reward: AdSlotConfig? get() = slot(SLOT_VIDEO_REWARD)
    val homeNative: AdSlotConfig? get() = slot(SLOT_HOME_NATIVE)
    val communityNative: AdSlotConfig? get() = slot(SLOT_COMMUNITY_NATIVE)

    val rewardPolicy: AdSlotPolicy get() = reward?.policy ?: AdSlotPolicy()

    /** 自动播需要全局/广告位两层都打开 */
    val autoPlayEffective: Boolean
        get() = globalEnabled && autoPlayEnabled && reward?.policy?.autoPlay == true

    companion object {
        const val SLOT_STARTUP_SPLASH = "startup_splash"
        const val SLOT_VIDEO_REWARD = "video_feed_reward"
        const val SLOT_HOME_NATIVE = "home_feed_native"
        const val SLOT_COMMUNITY_NATIVE = "community_feed_native"

        /** 后端未下发时的兜底配置：placement 仍用 BuildConfig，保证旧版本可用 */
        fun defaults(): AdConfig = AdConfig(
            slots = listOf(
                AdSlotConfig(
                    slotCode = SLOT_STARTUP_SPLASH,
                    takuPlacementId = BuildConfig.TAKU_SPLASH_PLACEMENT_ID,
                    type = "splash",
                    scene = "startup",
                    enabled = BuildConfig.TAKU_SPLASH_PLACEMENT_ID.isNotBlank(),
                    sort = 10,
                    policy = AdSlotPolicy(
                        waitTimeoutMs = 3500,
                        minShowMs = 900,
                        safetyTimeoutMs = 8000,
                        maxPerDay = 2,
                        firstLaunchOnly = false,
                    )
                ),
                AdSlotConfig(
                    slotCode = SLOT_VIDEO_REWARD,
                    takuPlacementId = BuildConfig.TAKU_REWARD_PLACEMENT_ID,
                    type = "reward",
                    scene = "video",
                    enabled = BuildConfig.TAKU_REWARD_PLACEMENT_ID.isNotBlank(),
                    sort = 20,
                    policy = AdSlotPolicy(
                        points = TaskCenterRules.AD_REWARD,
                        dailyLimit = TaskCenterRules.AD_DAILY_LIMIT,
                        minWatchSeconds = TaskCenterRules.AD_WATCH_SECONDS,
                        intervalVideos = 5,
                        // 拿不到后端配置时保守处理：保留手动入口，不自动拉起
                        autoPlay = false,
                        countdownSeconds = 3,
                        readyTimeoutMs = 5000,
                        allowSkip = true,
                        maxAutoPerSession = 3,
                        showWhenLimitReached = false,
                    )
                ),
                AdSlotConfig(
                    slotCode = SLOT_HOME_NATIVE,
                    takuPlacementId = BuildConfig.TAKU_HOME_NATIVE_PLACEMENT_ID,
                    type = "native",
                    scene = "home",
                    enabled = BuildConfig.TAKU_HOME_NATIVE_PLACEMENT_ID.isNotBlank(),
                    sort = 30,
                    policy = AdSlotPolicy(position = 1, heightDp = 96)
                ),
                AdSlotConfig(
                    slotCode = SLOT_COMMUNITY_NATIVE,
                    takuPlacementId = BuildConfig.TAKU_COMMUNITY_NATIVE_PLACEMENT_ID,
                    type = "native",
                    scene = "community",
                    enabled = BuildConfig.TAKU_COMMUNITY_NATIVE_PLACEMENT_ID.isNotBlank(),
                    sort = 40,
                    policy = AdSlotPolicy(position = 3, heightDp = 96)
                ),
            ).associateBy { it.slotCode }
        )
    }
}

data class AdFrequency(
    val minIntervalSeconds: Int = 60,
    val maxPerSession: Int = 3,
    val maxPerDay: Int = 10
)

data class AdSlotConfig(
    val slotCode: String,
    val takuPlacementId: String,
    val type: String,
    val scene: String,
    val enabled: Boolean,
    val sort: Int,
    val policy: AdSlotPolicy
)

/**
 * 广告位策略；不同形态只用其中一部分字段。
 *
 * 保持一个扁平结构是为了和后端 `policy_json` 直接对应，避免为四种形态各建一套 DTO。
 */
data class AdSlotPolicy(
    // 激励视频
    val points: Int = TaskCenterRules.AD_REWARD,
    val dailyLimit: Int = TaskCenterRules.AD_DAILY_LIMIT,
    val minWatchSeconds: Int = TaskCenterRules.AD_WATCH_SECONDS,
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
