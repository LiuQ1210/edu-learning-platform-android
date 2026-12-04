package com.github.learningplatform.ui.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.domain.model.CartPaymentResult
import com.github.learningplatform.domain.model.CourseCart
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CourseCartUiState(
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    val cart: CourseCart = CourseCart(),
    val selected: Set<Long> = emptySet(),
    val removing: Set<Long> = emptySet(),
    /** 结算 + 支付过程中，防止连点 */
    val submitting: Boolean = false,
    /** 支付成功后的结果，用于结果弹窗 */
    val paid: CartPaymentResult? = null,
    val paidTotal: Double = 0.0,
    val message: String? = null
) {
    val selectedItems get() = cart.items.filter { it.valid && it.courseId in selected }
    val selectedTotal get() = selectedItems.sumOf { it.price }
    val allSelected get() = cart.items.any { it.valid } && cart.items.filter { it.valid }
        .all { it.courseId in selected }
}

@HiltViewModel
class CourseCartViewModel @Inject constructor(
    private val courseRepository: CourseRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CourseCartUiState())
    val uiState: StateFlow<CourseCartUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load(showLoading: Boolean = true) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                loading = showLoading && _uiState.value.cart.items.isEmpty(),
                refreshing = !showLoading,
                error = null
            )
            try {
                val cart = courseRepository.getCourseCart()
                val validIds = cart.items.filter { it.valid }.map { it.courseId }.toSet()
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    cart = cart,
                    // 刷新后只保留仍然有效的勾选
                    selected = _uiState.value.selected intersect validIds
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    error = e.readableMessage()
                )
            }
        }
    }

    fun toggle(courseId: Long) {
        val item = _uiState.value.cart.items.firstOrNull { it.courseId == courseId } ?: return
        if (!item.valid) return
        val next = _uiState.value.selected.toMutableSet()
        if (!next.add(courseId)) next.remove(courseId)
        _uiState.value = _uiState.value.copy(selected = next)
    }

    fun toggleAll() {
        val validIds = _uiState.value.cart.items.filter { it.valid }.map { it.courseId }.toSet()
        _uiState.value = _uiState.value.copy(
            selected = if (_uiState.value.allSelected) emptySet() else validIds
        )
    }

    fun remove(courseId: Long) {
        if (courseId <= 0 || courseId in _uiState.value.removing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(removing = _uiState.value.removing + courseId)
            try {
                courseRepository.removeCourseFromCart(courseId)
                val cart = _uiState.value.cart.copy(
                    items = _uiState.value.cart.items.filterNot { it.courseId == courseId }
                )
                _uiState.value = _uiState.value.copy(
                    removing = _uiState.value.removing - courseId,
                    cart = cart,
                    selected = _uiState.value.selected - courseId,
                    message = "已移出购物车"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    removing = _uiState.value.removing - courseId,
                    message = e.readableMessage()
                )
            }
        }
    }

    /** 勾选的课一起结算并支付；任何一步失败由 message 提示，购物车保持原样。 */
    fun checkoutAndPay() {
        if (_uiState.value.submitting) return
        val items = _uiState.value.selectedItems
        if (items.isEmpty()) {
            _uiState.value = _uiState.value.copy(message = "请选择要结算的课程")
            return
        }
        val total = items.sumOf { it.price }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(submitting = true, message = null)
            try {
                val checkout = courseRepository.checkoutCourseCart(items.map { it.courseId })
                val paid = courseRepository.payCourseCart(checkout.payBatchNo)
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    paid = paid,
                    paidTotal = checkout.totalAmount.takeIf { it > 0 } ?: total,
                    selected = emptySet()
                )
                load(showLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    message = e.readableMessage()
                )
                // 可能是“已有待支付订单”或课程失效，回读一次让 UI 与后端一致
                load(showLoading = false)
            }
        }
    }

    fun consumePaid() {
        _uiState.value = _uiState.value.copy(paid = null)
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }
}
