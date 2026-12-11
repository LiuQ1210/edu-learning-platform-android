package com.github.learningplatform.data.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 积分余额的前端单一数据源。
 *
 * 商城、兑换确认页、任务中心原先各自拿路由参数 / 接口快照展示，兑换成功后
 * 商城和兑换页仍停在旧数字。这里保存最近一次服务端确认的余额：
 *
 *  - `/checkin/status`、`/points/account`、签到结果、积分明细都会回写；
 *  - `/shop/exchange` 返回的 `balance` 会立即回写；
 *  - 上述页面统一订阅 [balance]，兑换成功回到商城 / 任务中心时无需等下一次接口。
 *
 * `null` 表示还没有拿到过余额（首次进入或已退出登录），UI 显示 `--`。
 */
@Singleton
class PointsBalanceStore @Inject constructor() {

    private val _balance = MutableStateFlow<Int?>(null)
    val balance: StateFlow<Int?> = _balance.asStateFlow()

    fun update(value: Int) {
        if (value < 0) return
        _balance.value = value
    }

    /** 退出登录 / 会话失效时清空，避免下一个账号看到上一个账号的余额 */
    fun clear() {
        _balance.value = null
    }
}
