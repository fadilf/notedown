package com.notedown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import android.view.Gravity
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.notedown.api.RouterModel

@Composable
internal fun ModelPickerDialog(
    label: String,
    selected: String,
    models: List<RouterModel>,
    query: String,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var sortColumn by remember { mutableStateOf<ModelSortColumn?>(null) }
    var descending by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val filtered = remember(models, query, sortColumn, descending) {
        sortModels(models.filter { it.name.contains(query, true) || it.id.contains(query, true) }, sortColumn, descending)
    }
    LaunchedEffect(sortColumn, descending, query) { listState.scrollToItem(0) }
    fun sort(column: ModelSortColumn) {
        descending = if (sortColumn == column) !descending else false
        sortColumn = column
    }
    var expandedId by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL) }
        Surface(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight(0.93f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp),
                    shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.outlineVariant) {}
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close") }
                }
                TextField(query, onQueryChange, placeholder = { Text("Search models") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search models" },
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                    ))
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        SortHeader("Model", Modifier.weight(2f), sortColumn == ModelSortColumn.MODEL, descending,
                            Alignment.Start) { sort(ModelSortColumn.MODEL) }
                        SortHeader("Input", Modifier.weight(1f), sortColumn == ModelSortColumn.INPUT, descending,
                            Alignment.End) { sort(ModelSortColumn.INPUT) }
                        SortHeader("Output", Modifier.weight(1f), sortColumn == ModelSortColumn.OUTPUT, descending,
                            Alignment.End) { sort(ModelSortColumn.OUTPUT) }
                    }
                    HorizontalDivider()
                    LazyColumn(Modifier.weight(1f), state = listState) {
                        if (filtered.isEmpty()) item {
                            Text(if (models.isEmpty()) "Refresh models in Settings. An internet connection is required."
                                else "No matching models.", Modifier.padding(12.dp))
                        }
                        items(filtered, key = { it.id }) { model ->
                            val isSelected = model.id == selected
                            val details = remember(model.pricing) { model.pricing?.let(::pricingDetails).orEmpty() }
                            Column {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surface)
                                        .selectable(isSelected, role = Role.RadioButton, onClick = { onSelect(model.id) })
                                        .padding(horizontal = 8.dp, vertical = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(2f).padding(end = 8.dp)) {
                                        if (isSelected) Text("✓ Selected", style = MaterialTheme.typography.labelSmall)
                                        Text(model.name, style = MaterialTheme.typography.titleSmall)
                                        Text(model.id, style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    PriceCell(tokenPricePerMillion(model.pricing?.get("prompt")))
                                    PriceCell(tokenPricePerMillion(model.pricing?.get("completion")))
                                }
                                if (details.isNotEmpty()) {
                                    TextButton(onClick = { expandedId = if (expandedId == model.id) null else model.id }) {
                                        Text(if (expandedId == model.id) "Hide pricing details" else "Pricing details")
                                    }
                                    if (expandedId == model.id) Column(Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Other rates use the provider’s original units unless labeled.",
                                            style = MaterialTheme.typography.labelSmall)
                                        details.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
                Text("USD per 1M tokens · catalog rates · tap a heading to sort", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SortHeader(
    label: String,
    modifier: Modifier,
    active: Boolean,
    descending: Boolean,
    alignment: Alignment.Horizontal,
    onClick: () -> Unit
) {
    Column(modifier.heightIn(min = 48.dp)
        .semantics { stateDescription = if (!active) "Not sorted" else if (descending) "Sorted descending" else "Sorted ascending" }
        .clickable(role = Role.Button, onClickLabel = "Sort by $label", onClick = onClick),
        horizontalAlignment = alignment) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        if (active) Text(if (descending) "↓" else "↑", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun RowScope.PriceCell(text: String) {
    Text(text, Modifier.weight(1f).padding(start = 4.dp),
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), textAlign = TextAlign.End)
}
