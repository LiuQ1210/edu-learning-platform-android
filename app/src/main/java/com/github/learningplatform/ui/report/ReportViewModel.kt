package com.github.learningplatform.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.ReportReasonDto
import com.github.learningplatform.data.repository.ReportRepository
import com.github.learningplatform.domain.model.ReportTarget
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReportUiState(
    val target: ReportTarget? = null,
    /** 后端下发的举报原因字典 */
    val reasons: List<ReportReasonDto> = emptyList(),
    val reasonsLoading: Boolean = false,
    val reasonsError: String? = null,
    val submitting: Boolean = false,
    /** 提交失败（如重复举报）时在弹窗内展示的服务端文案 */
    val submitError: String? = null,
    /** 提交成功文案；消费后关闭弹窗 */
    val successMessage: String? = null
)

/**
 * 举报弹窗的状态容器。
 *
 * 帖子和评论共用一个 ViewModel：弹窗打开时用 [open] 指定目标，
 * 原因字典只拉一次，之后复用。实际提交按 [ReportTarget.type] 路由到
 * `/report/post` 或 `/report/comment`。
 */
@HiltViewModel
class ReportViewModel @Inject constructor(
    private val reportRepository: ReportRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReportUiState())
    val uiState: StateFlow<ReportUiState> = _uiState.asStateFlow()

    fun open(target: ReportTarget) {
        _uiState.value = _uiState.value.copy(
            target = target,
            submitError = null,
            successMessage = null
        )
        if (_uiState.value.reasons.isEmpty() && !_uiState.value.reasonsLoading) {
            loadReasons()
        }
    }

    /** 原因字典加载失败后手动重试 */
    fun loadReasons() {
        if (_uiState.value.reasonsLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(reasonsLoading = true, reasonsError = null)
            try {
                val reasons = reportRepository.getReasons()
                _uiState.value = _uiState.value.copy(
                    reasons = reasons,
                    reasonsLoading = false,
                    reasonsError = if (reasons.isEmpty()) "暂无可用的举报原因" else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    reasonsLoading = false,
                    reasonsError = e.readableMessage()
                )
            }
        }
    }

    fun submit(reasonCode: String, detail: String) {
        val state = _uiState.value
        val target = state.target ?: return
        if (state.submitting) return
        if (reasonCode.isBlank()) {
            _uiState.value = state.copy(submitError = "请选择举报原因")
            return
        }

        _uiState.value = state.copy(submitting = true, submitError = null)
        viewModelScope.launch {
            try {
                val message = when (target.type) {
                    ReportTarget.Type.POST ->
                        reportRepository.reportPost(target.id, reasonCode, detail)
                    ReportTarget.Type.COMMENT ->
                        reportRepository.reportComment(target.id, reasonCode, detail)
                }
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    successMessage = message
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 重复举报、内容已删除、未登录等都以服务端文案为准，弹窗内直接提示
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    submitError = e.readableMessage()
                )
            }
        }
    }

    fun clearSubmitError() {
        if (_uiState.value.submitError != null) {
            _uiState.value = _uiState.value.copy(submitError = null)
        }
    }

    fun consumeSuccess() {
        _uiState.value = _uiState.value.copy(successMessage = null)
    }

    fun close() {
        _uiState.value = _uiState.value.copy(
            target = null,
            submitError = null,
            successMessage = null
        )
    }
}
