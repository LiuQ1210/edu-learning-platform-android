package com.github.learningplatform.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.core.network.AppJson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 全局 Preferences DataStore。
 *
 * 任务中心进度也放在同一个文件里：退出登录 / 改密时 [UserPreferences.clear]
 * 会一并清掉任务进度，避免切换账号后继承上一个账号的视频 / 文章计分记录。
 */
internal val Context.appDataStore: DataStore<Preferences> by
    preferencesDataStore(name = Constants.DATASTORE_NAME)

/**
 * 本地登录态（v1 Token 版）。
 *
 * 后端用 Bearer Token 认证，DataStore 存 token + 用户基本信息。
 */
@Singleton
class UserPreferences @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private object Keys {
        val TOKEN = stringPreferencesKey("token")
        val USER_ID = stringPreferencesKey("user_id")
        val USER_NAME = stringPreferencesKey("user_name")
        val NICKNAME = stringPreferencesKey("nickname")
        val AVATAR = stringPreferencesKey("avatar")
        val PHONE = stringPreferencesKey("phone")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHIP_RECEIVER = stringPreferencesKey("ship_receiver")
        val SHIP_PHONE = stringPreferencesKey("ship_phone")
        val SHIP_REGION = stringPreferencesKey("ship_region")
        val SHIP_DETAIL = stringPreferencesKey("ship_detail")
        /** 是否已同意《用户协议》《隐私政策》：勾选过一次后不再重复要求 */
        val AGREED = booleanPreferencesKey("agreement_agreed")
        /** 搜索历史（JSON 字符串），后端没有该接口，只存本机 */
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
    }

    val token: Flow<String> = context.appDataStore.data.map { it[Keys.TOKEN] ?: "" }
    val userId: Flow<String> = context.appDataStore.data.map { it[Keys.USER_ID] ?: "" }
    val userName: Flow<String> = context.appDataStore.data.map { it[Keys.USER_NAME] ?: "" }
    val nickname: Flow<String> = context.appDataStore.data.map { it[Keys.NICKNAME] ?: "" }
    val avatar: Flow<String> = context.appDataStore.data.map { it[Keys.AVATAR] ?: "" }
    val phone: Flow<String> = context.appDataStore.data.map { it[Keys.PHONE] ?: "" }

    /** 是否已同意协议；勾选过一次后默认勾选，不重复要求 */
    val agreementAgreed: Flow<Boolean> = context.appDataStore.data.map { it[Keys.AGREED] ?: false }

    /** 搜索历史，最新在前；最多保留 [SEARCH_HISTORY_MAX] 条 */
    val searchHistory: Flow<List<String>> = context.appDataStore.data.map { prefs ->
        decodeSearchHistory(prefs[Keys.SEARCH_HISTORY])
    }

    /** 登录态判断：有 token 即视为已登录 */
    val isLoggedIn: Flow<Boolean> = token.map { it.isNotBlank() }

    /** 主题模式：只有浅色/深色两态，未设置时默认浅色，不跟随系统 */
    val themeMode: Flow<ThemeMode> = context.appDataStore.data.map { prefs ->
        when (prefs[Keys.THEME_MODE]) {
            "dark" -> ThemeMode.DARK
            "light" -> ThemeMode.LIGHT
            else -> ThemeMode.LIGHT
        }
    }

    /** 兑换奖品用的收货信息 */
    val shippingAddress: Flow<ShippingAddress> = context.appDataStore.data.map { prefs ->
        ShippingAddress(
            receiver = prefs[Keys.SHIP_RECEIVER].orEmpty(),
            phone = prefs[Keys.SHIP_PHONE].orEmpty(),
            region = prefs[Keys.SHIP_REGION].orEmpty(),
            detail = prefs[Keys.SHIP_DETAIL].orEmpty()
        )
    }

    /** 保存兑换奖品用的收货信息 */
    suspend fun saveShippingAddress(address: ShippingAddress) {
        context.appDataStore.edit {
            it[Keys.SHIP_RECEIVER] = address.receiver
            it[Keys.SHIP_PHONE] = address.phone
            it[Keys.SHIP_REGION] = address.region
            it[Keys.SHIP_DETAIL] = address.detail
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.appDataStore.edit {
            it[Keys.THEME_MODE] = when (mode) {
                ThemeMode.LIGHT -> "light"
                ThemeMode.DARK -> "dark"
                ThemeMode.SYSTEM -> "system"
            }
        }
    }

    /** 记录一次搜索：已存在的关键词移到最前，超出上限丢弃最旧的。 */
    suspend fun recordSearchHistory(keyword: String) {
        context.appDataStore.edit { prefs ->
            prefs[Keys.SEARCH_HISTORY] = encodeSearchHistory(
                mergeSearchHistory(
                    current = decodeSearchHistory(prefs[Keys.SEARCH_HISTORY]),
                    keyword = keyword,
                    maxSize = SEARCH_HISTORY_MAX
                )
            )
        }
    }

    /** 删除单条搜索历史（去重时忽略大小写）。 */
    suspend fun removeSearchHistory(keyword: String) {
        context.appDataStore.edit { prefs ->
            prefs[Keys.SEARCH_HISTORY] = encodeSearchHistory(
                decodeSearchHistory(prefs[Keys.SEARCH_HISTORY])
                    .filterNot { it.equals(keyword.trim(), ignoreCase = true) }
            )
        }
    }

    /** 清空全部搜索历史。 */
    suspend fun clearSearchHistory() {
        context.appDataStore.edit { it.remove(Keys.SEARCH_HISTORY) }
    }

    /** 一次性读取 token（供拦截器同步调用） */
    suspend fun getToken(): String = token.first()

    /** 一次性读取 userId */
    suspend fun currentUserId(): String = userId.first()

    /** 登录成功后写入 token + 用户信息 */
    suspend fun saveLoginInfo(
        token: String,
        userId: String,
        userName: String,
        phone: String,
        avatar: String = "",
        nickname: String = ""
    ) {
        context.appDataStore.edit {
            it[Keys.TOKEN] = token
            it[Keys.USER_ID] = userId
            it[Keys.USER_NAME] = userName
            it[Keys.PHONE] = phone
            it[Keys.AVATAR] = avatar
            // 昵称单独存一份，个人主页首屏缓存与后端资料保持一致
            if (nickname.isNotBlank()) it[Keys.NICKNAME] = nickname
        }
    }

    suspend fun clear() {
        // 协议同意属于一次性法律偏好，登出/改密清空登录态后仍保留，不重复要求勾选
        val agreed = runCatching { agreementAgreed.first() }.getOrDefault(false)
        context.appDataStore.edit { it.clear() }
        if (agreed) setAgreed(true)
    }

    /** 记录协议同意状态 */
    suspend fun setAgreed(agreed: Boolean) {
        context.appDataStore.edit { it[Keys.AGREED] = agreed }
    }

    /**
     * 仅清除登录态字段（token + 用户资料），保留手机号与主题、收货地址、兑换记录等本地偏好。
     * 手机号保留是为了下次登录回填历史账号；密码从不落盘。
     * 用于「不记住我」登录时清掉上一次持久化残留，避免冷启动读到旧账号。
     */
    suspend fun clearLoginInfo() {
        context.appDataStore.edit {
            it.remove(Keys.TOKEN)
            it.remove(Keys.USER_ID)
            it.remove(Keys.USER_NAME)
            it.remove(Keys.NICKNAME)
            it.remove(Keys.AVATAR)
        }
    }

    /** 单独持久化最近登录的手机号（历史账号回填用，不涉及密码与登录态） */
    suspend fun saveLastPhone(phone: String) {
        if (phone.isBlank()) return
        context.appDataStore.edit { it[Keys.PHONE] = phone }
    }

    /**
     * 退出登录时清除：登录态资料、收货地址、搜索历史；
     * 保留最近手机号（下次登录回填）、主题模式、协议同意标记。
     */
    suspend fun clearOnLogout() {
        context.appDataStore.edit { p ->
            p.remove(Keys.TOKEN)
            p.remove(Keys.USER_ID)
            p.remove(Keys.USER_NAME)
            p.remove(Keys.NICKNAME)
            p.remove(Keys.AVATAR)
            p.remove(Keys.SHIP_RECEIVER)
            p.remove(Keys.SHIP_PHONE)
            p.remove(Keys.SHIP_REGION)
            p.remove(Keys.SHIP_DETAIL)
            // 搜索历史属于个人使用痕迹，退出登录一并清掉，避免下个账号看到
            p.remove(Keys.SEARCH_HISTORY)
        }
    }
}

/** 搜索历史最多保留条数 */
private const val SEARCH_HISTORY_MAX = 10

/**
 * 合并一条新搜索词：去重（忽略大小写）、置顶、截断。
 *
 * 抽成纯函数便于单测，不依赖 Android DataStore。
 */
internal fun mergeSearchHistory(
    current: List<String>,
    keyword: String,
    maxSize: Int = SEARCH_HISTORY_MAX
): List<String> {
    val word = keyword.trim()
    if (word.isEmpty()) return current.take(maxSize.coerceAtLeast(0))
    if (maxSize <= 0) return emptyList()
    return buildList {
        add(word)
        current.forEach { old ->
            if (old.isNotBlank() && !old.equals(word, ignoreCase = true)) add(old)
        }
    }.take(maxSize)
}

private fun decodeSearchHistory(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        AppJson.decodeFromString(ListSerializer(String.serializer()), raw)
    }.getOrDefault(emptyList())
}

private fun encodeSearchHistory(words: List<String>): String =
    AppJson.encodeToString(ListSerializer(String.serializer()), words)

/** 主题模式：跟随系统 / 强制浅色 / 强制深色 */
enum class ThemeMode {
    SYSTEM, LIGHT, DARK;

    fun label(): String = when (this) {
        ThemeMode.SYSTEM -> "跟随系统"
        ThemeMode.LIGHT -> "浅色"
        ThemeMode.DARK -> "深色"
    }
}
