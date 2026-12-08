package com.github.learningplatform.data.local

import android.content.Context
import com.github.learningplatform.core.network.AppJson
import com.github.learningplatform.data.remote.dto.AdConfigDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 广告配置本地缓存。
 *
 * 用 SharedPreferences 而不是 DataStore：开屏广告在首帧之后马上要读配置，
 * DataStore 首次异步读取会多等一拍；配置 JSON 很小，且允许同步读取。
 */
@Singleton
class AdConfigStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): AdConfigDto? {
        val json = prefs.getString(KEY_JSON, null) ?: return null
        return runCatching { AppJson.decodeFromString<AdConfigDto>(json) }
            .onFailure { prefs.edit().remove(KEY_JSON).apply() }
            .getOrNull()
    }

    fun save(config: AdConfigDto, etag: String?) {
        prefs.edit()
            .putString(KEY_JSON, AppJson.encodeToString(config))
            .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
            .putString(KEY_ETAG, etag)
            .apply()
    }

    fun fetchedAt(): Long = prefs.getLong(KEY_FETCHED_AT, 0L)

    fun isFresh(ttlSeconds: Int): Boolean {
        val fetchedAt = fetchedAt()
        if (fetchedAt <= 0L) return false
        val ttl = ttlSeconds.coerceAtLeast(60) * 1000L
        return System.currentTimeMillis() - fetchedAt < ttl
    }

    fun etag(): String? = prefs.getString(KEY_ETAG, null)

    private companion object {
        const val PREFS_NAME = "ad_config"
        const val KEY_JSON = "config_json"
        const val KEY_FETCHED_AT = "fetched_at"
        const val KEY_ETAG = "etag"
    }
}
