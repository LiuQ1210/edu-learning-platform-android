package com.github.learningplatform.ui.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.learningplatform.ui.common.PrimaryButton
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextSecondary

/**
 * 注册页（【登录注册联调】按若依 RegisterDTO 适配）。
 *
 * 若依注册无短信/邮箱验证码通道，账号为 username（用户名/手机号）。
 * 协议勾选必须由用户在本次注册中主动勾选：注册页不继承持久化同意状态，
 * 未勾选时点击「注册」会被 [RegisterViewModel.register] 拦下并提示。
 */
@Composable
fun RegisterScreen(
    onRegisterSuccess: () -> Unit,
    onNavigateToLogin: () -> Unit,
    viewModel: RegisterViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showAgreement by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.registerSuccess) {
        if (uiState.registerSuccess) onRegisterSuccess()
    }

    AuthScaffold {
        Spacer(Modifier.height(36.dp))

        AuthBrand(title = "注册", subtitle = "欢迎！请注册后继续")

        Spacer(Modifier.height(10.dp))
        Text(
            text = "使用用户名/手机号注册",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )

        // 原此处有微信第三方登录入口，已按要求移除。
        // 间距从 16dp 收到 12dp，理由同登录页：原值是配微信方块留的。
        Spacer(Modifier.height(12.dp))

        AuthField(
            value = uiState.username,
            onValueChange = viewModel::onUsernameChange,
            placeholder = "用户名/手机号",
            icon = NavIcons.Person,
            keyboardType = KeyboardType.Text,
            isError = uiState.usernameError != null,
            errorMessage = uiState.usernameError.orEmpty()
        )
        Spacer(Modifier.height(12.dp))

        AuthField(
            value = uiState.password,
            onValueChange = viewModel::onPasswordChange,
            placeholder = "密码（6-20 位）",
            icon = NavIcons.Lock,
            isPassword = true,
            isError = uiState.passwordError != null,
            errorMessage = uiState.passwordError.orEmpty()
        )
        Spacer(Modifier.height(12.dp))

        AuthField(
            value = uiState.confirmPassword,
            onValueChange = viewModel::onConfirmPasswordChange,
            placeholder = "确认密码",
            icon = NavIcons.Lock,
            isPassword = true,
            isError = uiState.confirmError != null,
            errorMessage = uiState.confirmError.orEmpty()
        )
        Spacer(Modifier.height(12.dp))

        // 协议勾选：注册页每次都要求主动勾选，未勾选不允许注册
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            AuthCheckbox(
                checked = uiState.agreed,
                onCheckedChange = viewModel::onAgreedChange
            )
            Spacer(Modifier.width(4.dp))
            Text("我已阅读并同意", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(
                "《用户协议》",
                style = MaterialTheme.typography.bodySmall,
                color = Primary,
                modifier = Modifier.clickable { showAgreement = true }
            )
            Text("和", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(
                "《隐私政策》",
                style = MaterialTheme.typography.bodySmall,
                color = Primary,
                modifier = Modifier.clickable { showPrivacy = true }
            )
        }

        if (uiState.agreementError != null) {
            Text(
                text = uiState.agreementError.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 18.dp, top = 4.dp)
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

        Spacer(Modifier.height(18.dp))

        PrimaryButton(
            text = if (uiState.isLoading) "注册中..." else "注册",
            onClick = viewModel::register,
            enabled = !uiState.isLoading
        )

        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            Text("已有账号？", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(
                text = "立即登录",
                style = MaterialTheme.typography.bodySmall,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onNavigateToLogin)
            )
        }

        Spacer(Modifier.height(40.dp))
    }

    if (showAgreement) {
        AuthInfoDialog(
            title = "用户协议",
            text = "欢迎使用本学习平台。使用本应用即表示您同意：\n\n1. 您应妥善保管账号，因账号泄露造成的损失由您自行承担；\n2. 平台内容仅供个人学习使用，未经许可不得商用或二次分发；\n3. 我们有权根据运营需要调整课程内容与功能，重要变更会提前通知。",
            onDismiss = { showAgreement = false }
        )
    }

    if (showPrivacy) {
        AuthInfoDialog(
            title = "隐私政策",
            text = "我们重视您的隐私：\n\n1. 仅收集学习行为（观看历史、进度、点赞收藏）用于改进推荐与记录学习进度；\n2. 不会向第三方共享您的个人身份信息；\n3. 您可在「设置-清除缓存」中清除本地缓存数据。",
            onDismiss = { showPrivacy = false }
        )
    }
}
