package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.viewmodel.*

@Composable
internal fun ChoiceStrip(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, title ->
            FilterChip(selected == index, { onSelect(index) }, label = { Text(title) })
        }
    }
}

@Composable
internal fun MobileSearch(query: String, change: (String) -> Unit, search: (String) -> Unit, clear: () -> Unit) {
    OutlinedTextField(
        query, change, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
        label = { Text(stringResource(R.string.mobile_search)) },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search(query) }),
        trailingIcon = {
            Row {
                if (query.isNotEmpty()) IconButton(onClick = clear) { Icon(Icons.Outlined.Clear, stringResource(R.string.components_close)) }
                IconButton(onClick = { search(query) }) { Icon(Icons.Outlined.Search, stringResource(R.string.mobile_search)) }
            }
        },
    )
}

@Composable
internal fun MobileError(message: String, retry: () -> Unit) {
    ListItem(
        headlineContent = { Text(message, color = MaterialTheme.colorScheme.error) },
        trailingContent = { TextButton(onClick = retry) { Text(stringResource(R.string.home_retry)) } },
    )
}

@Composable
internal fun MobileDialog(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = body) },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.components_close)) } },
    )
}

@Composable
internal fun ToggleRow(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onCheckedChange = change)
    }
}

@Composable
internal fun MobileField(value: String, label: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}

internal fun mobileTime(iso: String): String = java.time.OffsetDateTime.parse(iso)
    .atZoneSameInstant(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("M/d HH:mm"))
