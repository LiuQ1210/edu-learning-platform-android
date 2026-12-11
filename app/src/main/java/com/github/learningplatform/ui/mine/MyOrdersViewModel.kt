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
    /** 正在支付/取消的订单，防连点 */
    val courseActionOrderId: Long? = null,
    val courseMessage: String? = null,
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

    private fun loadCourseOrders(showLoading: Boolean = true) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    courseLoading = showLoading && it.courseOrders.isEmpty(),
                    courseError = null
                )
            }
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

    /** 待支付订单：批次订单走整批支付，单课旧订单走单笔支付。 */
    fun payCourseOrder(order: CourseOrder) {
        if (!order.isPendingPayment || _uiState.value.courseActionOrderId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(courseActionOrderId = order.orderId, courseMessage = null) }
            try {
                // 列表理论上带 payBatchNo；老接口没回时用详情补齐，避免把批次当单课支付
                val detail = runCatching {
                    courseRepository.getCourseOrderDetail(order.orderId)
                }.getOrNull()
                val batchNo = detail?.payBatchNo?.takeIf { it.isNotBlank() }
                    ?: order.payBatchNo
                if (batchNo.isNotBlank()) {
                    val result = courseRepository.payCourseCart(batchNo)
                    // 已购课程不能留在购物车：后端支付不清购物车，客户端按批次收集课程主动移除。
                    // 支付返回的 orders 偶尔不回 courseId，用列表里同批次的订单补齐。
                    courseRepository.removeCoursesFromCart(
                        (
                            listOf(order.courseId) +
                                result.orders.map { it.courseId } +
                                _uiState.value.courseOrders
                                    .filter { it.payBatchNo == batchNo }
                                    .map { it.courseId }
                            ).filter { it > 0 }.distinct()
                    )
                    _uiState.update {
                        it.copy(
                            courseActionOrderId = null,
                            courseMessage = if (result.alreadyPaid) "该批次已支付，课程已解锁" else "支付成功"
                        )
                    }
                } else {
                    courseRepository.payCourseOrder(order.orderId)
                    // 单课旧订单同理：支付成功后把课程移出购物车
                    courseRepository.removeCoursesFromCart(listOf(order.courseId))
                    _uiState.update {
                        it.copy(courseActionOrderId = null, courseMessage = "支付成功")
                    }
                }
                loadCourseOrders(showLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        courseActionOrderId = null,
                        courseMessage = e.readableMessage()
                    )
                }
                loadCourseOrders(showLoading = false)
            }
        }
    }

    /**
     * 取消待支付订单。
     *
     * 只对单课旧订单开放；合并批次若只取消一单，整批支付会被后端拒绝，
     * 所以批次订单在 UI 上只给「去支付」，要取消需整批处理。
     */
    fun cancelCourseOrder(order: CourseOrder) {
        if (!order.isPendingPayment || order.isBatchOrder) return
        if (_uiState.value.courseActionOrderId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(courseActionOrderId = order.orderId, courseMessage = null) }
            try {
                courseRepository.cancelCourseOrder(order.orderId)
                _uiState.update {
                    it.copy(courseActionOrderId = null, courseMessage = "订单已取消")
                }
                loadCourseOrders(showLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        courseActionOrderId = null,
                        courseMessage = e.readableMessage()
                    )
                }
            }
        }
    }

    fun consumeCourseMessage() {
        _uiState.update { it.copy(courseMessage = null) }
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
