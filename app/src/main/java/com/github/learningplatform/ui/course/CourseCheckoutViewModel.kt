package com.github.learningplatform.ui.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.domain.model.CartConfirm
import com.github.learningplatform.domain.model.CartPaymentResult
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CourseCheckoutUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val confirm: CartConfirm? = null,
    val paying: Boolean = false,
    /** checkout 已生成、但 mock-pay 还没成功的批次，重试时直接支付它 */
    val pendingBatchNo: String = "",
    val paid: CartPaymentResult? = null,
    val paidTotal: Double = 0.0,
    val message: String? = null
) {
    val hasPendingOrder: Boolean get() = confirm?.hasPendingOrder == true
    val enabledPaymentMethods get() = confirm?.paymentMethods.orEmpty().filter { it.enabled }
    val canPay: Boolean
        get() = confirm != null && !hasPendingOrder &&
            (confirm.mockPayEnabled || enabledPaymentMethods.isNotEmpty())
}

/**
 * 订单确认页。
 *
 * 进入时只调 `cart/confirm` 算价，不写库；点「立即支付」后才
 * `cart/checkout` 生成待支付订单，再 `cart/mock-pay` 按批次支付。
 */
@HiltViewModel
class CourseCheckoutViewModel @Inject constructor(
    private val courseRepository: CourseRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CourseCheckoutUiState())
    val uiState: StateFlow<CourseCheckoutUiState> = _uiState.asStateFlow()

    private var courseIds: List<Long> = emptyList()

    fun load(ids: List<Long>) {
        val cleanIds = ids.filter { it > 0 }.distinct()
        courseIds = cleanIds
        if (cleanIds.isEmpty()) {
            _uiState.value = CourseCheckoutUiState(
                loading = false,
                error = "没有选择要结算的课程"
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(loading = true, error = null, message = null)
            try {
                val confirm = courseRepository.confirmCourseCart(cleanIds)
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    confirm = confirm
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = e.readableMessage()
                )
            }
        }
    }

    fun pay() {
        val state = _uiState.value
        val confirm = state.confirm ?: return
        if (state.paying) return
        if (state.hasPendingOrder) {
            _uiState.value = state.copy(
                message = "存在 ${confirm.pendingOrderCount.coerceAtLeast(1)} 笔待支付订单，请先到订单列表支付或取消"
            )
            return
        }
        if (!state.canPay) {
            _uiState.value = state.copy(message = "当前环境未开启可用支付方式")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(paying = true, message = null)
            var batchNo = _uiState.value.pendingBatchNo
            try {
                // 上一次 checkout 成功但支付失败：直接重试同一批次，避免重复下单
                if (batchNo.isBlank()) {
                    val checkout = courseRepository.checkoutCourseCart(courseIds)
                    batchNo = checkout.payBatchNo
                    if (batchNo.isBlank()) {
                        throw com.github.learningplatform.core.network.ApiException(-1, "结算失败，未生成支付批次")
                    }
                    _uiState.value = _uiState.value.copy(pendingBatchNo = batchNo)
                }
                val paid = courseRepository.payCourseCart(batchNo)
                // 后端支付只发课程权益、不保证清购物车，这里主动把已购课程移出，
                // 否则点「完成」返回购物车还会看到刚买过的课。
                courseRepository.removeCoursesFromCart(courseIds)
                _uiState.value = _uiState.value.copy(
                    paying = false,
                    pendingBatchNo = "",
                    paid = paid,
                    paidTotal = confirm.payAmount,
                    message = if (paid.alreadyPaid) "该批次已支付，课程已解锁" else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val hasBatch = batchNo.isNotBlank()
                _uiState.value = _uiState.value.copy(
                    paying = false,
                    pendingBatchNo = batchNo,
                    message = if (hasBatch) {
                        "订单已生成，支付未完成；可点“继续支付”重试，或到订单列表处理。${e.readableMessage()}"
                    } else {
                        e.readableMessage()
                    }
                )
            }
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    fun consumePaid() {
        _uiState.value = _uiState.value.copy(paid = null)
    }
}
