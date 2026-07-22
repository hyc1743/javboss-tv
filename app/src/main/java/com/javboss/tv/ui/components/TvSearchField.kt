package com.javboss.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * TV 版搜索框：默认是一张不可编辑的卡片（遥控器可以自由经过，不会弹键盘）；
 * 按确认键后才变成可编辑 TextField 并弹出输入法；
 * 按返回键退出编辑态，回到卡片。
 *
 * 直接用 OutlinedTextField 的问题：D-pad 焦点一旦进入就弹 IME，
 * 方向键全被输入法吃掉，用户会被"困"在搜索框里。
 */
@Composable
fun TvSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf(false) }

    if (!editing) {
        Card(onClick = { editing = true }, modifier = modifier) {
            Box(
                Modifier
                    .background(Color(0xFF1E1E2A), RoundedCornerShape(6.dp))
                    .border(1.dp, Color(0xFF55556A), RoundedCornerShape(6.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = value.ifBlank { placeholder },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (value.isBlank()) Color(0xFF77778C) else Color.White,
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
        placeholder = { androidx.compose.material3.Text(placeholder) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            keyboard?.hide()
            editing = false
        }),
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
