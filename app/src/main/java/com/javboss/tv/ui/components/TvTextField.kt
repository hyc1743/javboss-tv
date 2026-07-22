package com.javboss.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.javboss.tv.ui.theme.ContentLight

private val Accent = Color(0xFFE94560)

/**
 * TV 版文本输入框：默认是不可编辑的卡片（遥控器经过不弹键盘）；
 * 按确认键进入编辑态并弹输入法；按返回键退回卡片态。
 * 解决 TV 上 TextField"焦点一进就弹键盘、方向键被输入法吃掉"的问题。
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
) {
    var editing by remember { mutableStateOf(false) }

    if (!editing) {
        Card(onClick = { editing = true }, modifier = modifier) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E1E2A), RoundedCornerShape(6.dp))
                    .border(1.dp, Color(0xFF55556A), RoundedCornerShape(6.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = ContentLight.copy(alpha = 0.55f),
                )
                Text(
                    text = when {
                        value.isBlank() -> placeholder.ifBlank { "按确认键输入" }
                        isPassword -> "●".repeat(value.length)
                        else -> value
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (value.isBlank()) ContentLight.copy(alpha = 0.35f) else ContentLight,
                    maxLines = 1,
                )
            }
        }
        return
    }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { androidx.compose.material3.Text(label) },
        singleLine = true,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onDone = {
                keyboard?.hide()
                editing = false
                onImeAction?.invoke()
            },
            onNext = {
                keyboard?.hide()
                editing = false
                onImeAction?.invoke()
            },
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = ContentLight,
            unfocusedTextColor = ContentLight,
            cursorColor = Accent,
            focusedBorderColor = Accent,
            unfocusedBorderColor = Color(0xFF55556A),
            focusedLabelColor = Accent,
            unfocusedLabelColor = ContentLight.copy(alpha = 0.6f),
        ),
        modifier = modifier
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                // IME 已关闭后按返回：退出编辑态而不是退出 App
                if (event.key == Key.Back) {
                    editing = false
                    true
                } else {
                    false
                }
            },
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}
