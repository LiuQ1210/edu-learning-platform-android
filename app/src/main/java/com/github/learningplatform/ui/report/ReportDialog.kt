package com.github.learningplatform.ui.report

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.domain.model.ReportTarget
import com.github.learningplatform.ui.common.CommonTextField
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextSecondary
import com.github.learningplatform.ui.theme.surfaceWashBrush

/**
 * 通用举报弹窗（帖子 / 评论共用）。
 *
 * 举报原因是后端 `GET /api/v1/report/reasons` 下发的字典，不在客户端硬编码；
 * 选中原因后可选填补充说明，提交时按 [ReportTarget.type] 调用对应接口。
 * 成功 / 重复举报 / 内容被删除等结果都直接展示后端文案。
 */
@Composable
fun ReportDialog(
    target: ReportTarget,
    onDismiss: () -> Unit,
    viewModel: ReportViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 原因选择和说明按目标重置：从「举报帖子」切到「举报评论」时不会残留上一次的选择
    var selectedReasonCode by remember(target) { mutableStateOf<String?>(null) }
    var detail by remember(target) { mutableStateOf("") }

    LaunchedEffect(target) { viewModel.open(target) }

    // 成功后直接关闭弹窗并 Toast 服务端文案；失败保留弹窗，让用户看到「已举报过」等原因
    LaunchedEffect(uiState.successMessage) {
        val message = uiState.successMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.consumeSuccess()
        viewModel.close()
        onDismiss()
    }

    val dismiss = {
        if (!uiState.submitting) {
            viewModel.close()
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { dismiss() },
        title = { Text("举报${target.typeLabel}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // 回显被举报内容，避免用户点错目标
                if (target.preview.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(surfaceWashBrush())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = target.preview.take(120),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                }

                Text(
                    text = "请选择举报原因",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.size(8.dp))

                when {
                    uiState.reasonsLoading && uiState.reasons.isEmpty() -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "正在加载举报原因…",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextHint
                            )
                        }
                    }

                    uiState.reasonsError != null && uiState.reasons.isEmpty() -> {
                        Column {
                            Text(
                                text = uiState.reasonsError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            TextButton(onClick = viewModel::loadReasons) {
                                Text("重试")
                            }
                        }
                    }

                    else -> {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.reasons.forEach { reason ->
                                FilterChip(
                                    selected = selectedReasonCode == reason.code,
                                    onClick = {
                                        selectedReasonCode = reason.code
                                        viewModel.clearSubmitError()
                                    },
                                    label = { Text(reason.label) }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.size(12.dp))

                CommonTextField(
                    value = detail,
                    onValueChange = {
                        detail = it.take(200)
                        viewModel.clearSubmitError()
                    },
                    label = "补充说明（选填）",
                    placeholder = "可补充具体情况，方便我们核实",
                    singleLine = false,
                    minLines = 3
                )

                if (uiState.submitError != null) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = uiState.submitError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    selectedReasonCode?.let { viewModel.submit(it, detail.trim()) }
                },
                enabled = selectedReasonCode != null && !uiState.submitting
            ) {
                Text(if (uiState.submitting) "提交中…" else "提交举报")
            }
        },
        dismissButton = {
            TextButton(onClick = { dismiss() }, enabled = !uiState.submitting) {
                Text("取消")
            }
        }
    )
}
