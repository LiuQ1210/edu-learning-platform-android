package com.github.learningplatform.ui.mall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.local.PointsBalanceStore
import com.github.learningplatform.data.remote.dto.ShopCategoryDto
import com.github.learningplatform.data.repository.CheckinRepository
import com.github.learningplatform.data.repository.ShopRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MallUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val products: List<MallPrize> = emptyList(),
    val categories: List<ShopCategoryDto> = emptyList()
)

/** 积分商城首页：商品列表 + 分类字典 + 服务端实时余额。 */
@HiltViewModel
class MallViewModel @Inject constructor(
    private val shopRepository: ShopRepository,
    private val checkinRepository: CheckinRepository,
    private val pointsBalanceStore: PointsBalanceStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(MallUiState())
    val uiState: StateFlow<MallUiState> = _uiState.asStateFlow()

    /** 商城顶部余额：与兑换页 / 任务中心共用同一份，兑换成功会立即更新 */
    val balance: StateFlow<Int?> = pointsBalanceStore.balance

    init {
        load()
    }

    /**
     * 用 `/points/account` 校准余额。
     *
     * 路由参数只是进入商城时的快照；兑换成功、在别处签到后回到商城时，
     * 必须再拉一次账户接口，UI 才能拿到服务端的真实余额（如 8）。
     */
    fun refreshBalance() {
        viewModelScope.launch {
            runCatching { checkinRepository.getAccount() }
        }
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val products = shopRepository.getProducts().list.map { it.toMallPrize() }
                val categories = runCatching { shopRepository.getCategories() }.getOrDefault(emptyList())
                _uiState.value = MallUiState(isLoading = false, products = products, categories = categories)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.readableMessage()
                )
            }
        }
    }
}
