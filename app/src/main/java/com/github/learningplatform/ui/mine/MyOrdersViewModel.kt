package com.github.learningplatform.ui.mine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.ShopOrderDto
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.data.repository.ShopRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MyOrdersUiState(
    val courseLoading: Boolean = true,
    val courseError: String? = null,
    val courseOrders: List<CourseOrder> = emptyList(),
    val exchangeLoading: Boolean = false,
    val exchangeError: String? = null,
    val exchangeOrders: List<ShopOrderDto> = emptyList()
)

/**
 * 我的订单：
 *  - 课程：GET /api/v1/mall/course/order/list（后端只返回当前用户，前端不再造演示数据）
 *  - 积分兑换：GET /api/v1/shop/order/list（只返回当前用户）
 */
@HiltViewModel
class MyOrdersViewModel @Inject constructor(
    private val courseRepository: CourseRepository,
    private val shopRepository: ShopRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MyOrdersUiState())
    val uiState: StateFlow<MyOrdersUiState> = _uiState.asStateFlow()

    init { load() }

    fun load() {
        loadCourseOrders()
        loadExchangeOrders()
    }

    private fun loadCourseOrders() {
        viewModelScope.launch {
            _uiState.update { it.copy(courseLoading = true, courseError = null) }
            try {
                val orders = courseRepository.getCourseOrders().list.map { it.toCourseOrder() }
                _uiState.update {
                    it.copy(courseLoading = false, courseOrders = orders)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(courseLoading = false, courseError = e.readableMessage())
                }
            }
        }
    }

    private fun loadExchangeOrders() {
        viewModelScope.launch {
            _uiState.update { it.copy(exchangeLoading = true, exchangeError = null) }
            try {
                val orders = shopRepository.getOrders().list
                _uiState.update {
                    it.copy(exchangeLoading = false, exchangeOrders = orders)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(exchangeLoading = false, exchangeError = e.readableMessage())
                }
            }
        }
    }
}
