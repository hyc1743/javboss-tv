package com.javboss.tv.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.javboss.tv.ui.components.TvTextField
import com.javboss.tv.ui.theme.ContentLight

@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    viewModel: LoginViewModel = viewModel(),
) {
    val state = viewModel.uiState

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "JavBoss TV",
            style = MaterialTheme.typography.displaySmall,
            color = ContentLight,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "连接到你的 JavBoss 服务器",
            style = MaterialTheme.typography.bodyMedium,
            color = ContentLight.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(32.dp))

        TvTextField(
            value = state.serverUrl,
            onValueChange = viewModel::onServerUrlChange,
            label = "服务器地址",
            placeholder = "http://192.168.1.10:17654",
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
            modifier = Modifier.width(420.dp),
        )
        Spacer(Modifier.height(16.dp))

        TvTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = "密码",
            isPassword = true,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
            onImeAction = { viewModel.login(onLoginSuccess) },
            modifier = Modifier.width(420.dp),
        )
        Spacer(Modifier.height(24.dp))

        if (state.error != null) {
            Text(
                state.error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
        }

        Button(
            onClick = { viewModel.login(onLoginSuccess) },
            enabled = !state.loading,
            modifier = Modifier.fillMaxWidth(0.3f),
        ) {
            Text(if (state.loading) "登录中…" else "登录")
        }
    }
}
