package com.github.learningplatform.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.ui.common.PrimaryButton
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

/**
 * 找回密码页（后端 `/api/v1/password/forgot` 下的申请验证码与重置两个接口）。
 *
 * 流程：手机号申请 6 位验证码 → 填验证码 + 新密码 → 重置成功回登录页。
 * 与注册页共用 [AuthScaffold] / [AuthField]，从登录页切过来观感一致。
 */
@Composable
fun ForgotPasswordScreen(
    onBack: () -> Unit,
    /** 重置成功：把手机号带回登录页用于回填 */
    onResetSuccess: (String) -> Unit,
    viewModel: ForgotPasswordViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.success) {
        if (uiState.success) onResetSuccess(uiState.phone.trim())
    }

    AuthScaffold {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 页面是边到边绘制，不加状态栏内边距时返回箭头会压到状态栏时钟
                .statusBarsPadding()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(NavIcons.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }
        }

        Spacer(Modifier.height(4.dp))

        AuthBrand(title = "找回密码", subtitle = "验证手机号后设置新密码")

        Spacer(Modifier.height(24.dp))

        AuthField(
            value = uiState.phone,
            onValueChange = viewModel::onPhoneChange,
            placeholder = "手机号",
            icon = NavIcons.Person,
            keyboardType = KeyboardType.Phone,
            isError = uiState.phoneError != null,
            errorMessage = uiState.phoneError.orEmpty()
        )

        Spacer(Modifier.height(12.dp))

        AuthField(
            value = uiState.code,
            onValueChange = viewModel::onCodeChange,
            placeholder = "6 位验证码",
            icon = NavIcons.Community,
            keyboardType = KeyboardType.Number,
            isError = uiState.codeError != null,
            errorMessage = uiState.codeError.orEmpty(),
            trailing = {
                TextButton(
                    onClick = viewModel::sendCode,
                    enabled = uiState.countdown == 0 && !uiState.sendingCode,
                    modifier = Modifier.height(40.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = when {
                            uiState.sendingCode -> "发送中"
                            uiState.countdown > 0 -> "重发(${uiState.countdown}s)"
                            else -> "获取验证码"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (uiState.countdown == 0 && !uiState.sendingCode) Primary else TextHint,
                        maxLines = 1
                    )
                }
            }
        )

        // 后端开启“返回验证码”开关（PASSWORD_RESET_DEV_RETURN_CODE）时，
        // 响应会带 devCode；直接展示给用户，方便没有短信通道时完成验证。
        if (!uiState.devCode.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "验证码",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
                Spacer(Modifier.width(10.dp))
                SelectionContainer {
                    Text(
                        text = uiState.devCode.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        AuthField(
            value = uiState.newPassword,
            onValueChange = viewModel::onNewPasswordChange,
            placeholder = "新密码（5-20 位）",
            icon = NavIcons.Lock,
            isPassword = true,
            isError = uiState.passwordError != null,
            errorMessage = uiState.passwordError.orEmpty()
        )

        Spacer(Modifier.height(12.dp))

        AuthField(
            value = uiState.confirmPassword,
            onValueChange = viewModel::onConfirmPasswordChange,
            placeholder = "确认新密码",
            icon = NavIcons.Lock,
            isPassword = true,
            isError = uiState.confirmError != null,
            errorMessage = uiState.confirmError.orEmpty()
        )

        if (uiState.notice != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = uiState.notice.orEmpty(),
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (uiState.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = uiState.error.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.height(20.dp))

        PrimaryButton(
            text = if (uiState.submitting) "提交中..." else "重置密码",
            onClick = viewModel::reset,
            enabled = !uiState.submitting
        )

        Spacer(Modifier.height(12.dp))

        Text(
            text = "收不到验证码？请确认手机号已注册；验证码连续输错 5 次需重新获取。",
            style = MaterialTheme.typography.bodySmall,
            color = TextHint,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("想起密码了？", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(
                text = "返回登录",
                style = MaterialTheme.typography.bodySmall,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onBack)
            )
        }

        Spacer(Modifier.height(40.dp))
    }
}
