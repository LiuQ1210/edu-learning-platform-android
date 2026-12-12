package com.github.learningplatform.ui.course

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.domain.model.CourseCart
import com.github.learningplatform.domain.model.withoutOwnedItems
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
                // 已购/本人发布的课程不该再出现在购物车：后端支付后不保证清理，
                // 这里先本地过滤掉，避免「付完钱课程还在车里」，再尽力同步删除服务端条目。
                val visibleCart = cart.withoutOwnedItems()
                val ownedIds = cart.items.filter { it.isOwned }.map { it.courseId }
                val validIds = visibleCart.items.filter { it.valid }.map { it.courseId }.toSet()
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    refreshing = false,
                    cart = visibleCart,
                    // 刷新后只保留仍然有效的勾选
                    selected = _uiState.value.selected intersect validIds
                )
                if (ownedIds.isNotEmpty()) {
                    courseRepository.removeCoursesFromCart(ownedIds)
                }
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

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }
}
