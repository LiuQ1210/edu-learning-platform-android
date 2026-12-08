package com.github.learningplatform.data.remote.dto

import com.github.learningplatform.core.network.AppJson
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 后端 `/api/v1/ad/config` 响应解析测试。
 *
 * 这里直接用后端已发布配置的 JSON 形态，避免 DTO 字段名/类型和后端 SQL 里的 policy_json 漂移。
 */
class AdConfigDtoTest {

    @Test
    fun `parses published config with reward policy`() {
        val json = """
            {
              "schemaVersion": 1,
              "version": 3,
              "ttlSeconds": 300,
              "serverTime": "2026-12-08T10:00:00+08:00",
              "global": {
                "enabled": true,
                "autoPlayEnabled": true,
                "frequency": {
                  "minIntervalSeconds": 60,
                  "maxPerSession": 3,
                  "maxPerDay": 10
                }
              },
              "slots": [
                {
                  "slotCode": "video_feed_reward",
                  "slotName": "视频激励广告",
                  "takuPlacementId": "tk_reward_xxxxxxxx",
                  "type": "reward",
                  "scene": "video",
                  "enabled": true,
                  "sort": 20,
                  "policy": {
                    "points": 12,
                    "dailyLimit": 4,
                    "minWatchSeconds": 20,
                    "intervalVideos": 6,
                    "autoPlay": true,
                    "countdownSeconds": 3,
                    "readyTimeoutMs": 5000,
                    "allowSkip": true,
                    "maxAutoPerSession": 2,
                    "wifiOnlyAutoPlay": false,
                    "showWhenLimitReached": false
                  }
                }
              ]
            }
        """.trimIndent()

        val dto = AppJson.decodeFromString<AdConfigDto>(json)

        assertEquals(3, dto.version)
        assertTrue(dto.global.enabled)
        assertEquals(1, dto.slots.size)
        val slot = dto.slots.single()
        assertEquals("video_feed_reward", slot.slotCode)
        assertEquals("tk_reward_xxxxxxxx", slot.takuPlacementId)
        assertEquals("reward", slot.type)
        assertEquals(12, slot.policy.points)
        assertEquals(4, slot.policy.dailyLimit)
        assertEquals(20, slot.policy.minWatchSeconds)
        assertEquals(6, slot.policy.intervalVideos)
        assertEquals(2, slot.policy.maxAutoPerSession)
        assertTrue(slot.policy.autoPlay)
    }

    @Test
    fun `missing policy fields use client defaults`() {
        val json = """
            {
              "version": 1,
              "global": { "enabled": true },
              "slots": [
                {
                  "slotCode": "home_feed_native",
                  "takuPlacementId": "tk_home_xxxxxxxx",
                  "type": "native",
                  "enabled": true,
                  "policy": {}
                }
              ]
            }
        """.trimIndent()

        val slot = AppJson.decodeFromString<AdConfigDto>(json).slots.single()
        assertEquals(10, slot.policy.points)
        assertEquals(3, slot.policy.dailyLimit)
        assertEquals(96, slot.policy.heightDp)
    }
}
