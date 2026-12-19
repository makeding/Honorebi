package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun SaveQueueDialog(onSave: suspend (String) -> Result<Unit>, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!pending) onDismiss() },
        title = { Text("キューをプレイリストに保存") },
        text = {
            androidx.compose.foundation.layout.Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, enabled = !pending, label = { Text("プレイリスト名") }, singleLine = true)
                error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !pending, onClick = {
                pending = true
                error = null
                scope.launch {
                    onSave(name.trim()).fold(
                        onSuccess = { pending = false; onSaved() },
                        onFailure = { pending = false; error = "保存できませんでした: ${it.localizedMessage}" },
                    )
                }
            }) { if (pending) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp) else Text("保存") }
        },
        dismissButton = { TextButton(enabled = !pending, onClick = onDismiss) { Text("キャンセル") } },
    )
}
