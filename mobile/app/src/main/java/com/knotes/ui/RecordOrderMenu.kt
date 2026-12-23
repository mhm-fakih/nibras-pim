package com.knotes.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.knotes.R
import com.knotes.nibras.RecordField
import com.knotes.nibras.RecordOrder
import com.knotes.nibras.SortKey

@Composable
fun recordFieldLabel(f: RecordField): String = stringResource(
    when (f) {
        RecordField.TYPE -> R.string.server_order_type
        RecordField.CONTEXT -> R.string.server_order_context
        RecordField.STATUS -> R.string.server_order_status
        RecordField.PRIORITY -> R.string.server_order_priority
        RecordField.DEPARTMENT -> R.string.server_order_department
    },
)

/**
 * Top-bar menu: group by one of [fields] (or not at all) and sort by the server's order, the
 * summary A→Z, or one of [fields]. The menu stays open so both can be set in one go.
 */
@Composable
fun RecordOrderMenu(
    order: RecordOrder,
    fields: List<RecordField>,
    canSortByUpdated: Boolean,
    onChange: (RecordOrder) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.server_order_menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Heading(stringResource(R.string.server_order_group_by))
            Choice(stringResource(R.string.server_order_none), order.groupBy == null || order.groupBy !in fields) {
                onChange(order.copy(groupBy = null))
            }
            fields.forEach { f ->
                Choice(recordFieldLabel(f), order.groupBy == f) { onChange(order.copy(groupBy = f)) }
            }
            HorizontalDivider()
            Heading(stringResource(R.string.server_order_sort_by))
            Choice(stringResource(R.string.server_order_server), order.sortBy == SortKey.Server) {
                onChange(order.copy(sortBy = SortKey.Server))
            }
            Choice(stringResource(R.string.server_order_summary), order.sortBy == SortKey.Summary) {
                onChange(order.copy(sortBy = SortKey.Summary))
            }
            if (canSortByUpdated) {
                Choice(stringResource(R.string.server_order_updated), order.sortBy == SortKey.Updated) {
                    onChange(order.copy(sortBy = SortKey.Updated))
                }
            }
            fields.forEach { f ->
                val key = SortKey.Field(f)
                Choice(recordFieldLabel(f), order.sortBy == key) { onChange(order.copy(sortBy = key)) }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    DropdownMenuItem(
        text = {
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
        },
        onClick = {},
        enabled = false,
    )
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
        leadingIcon = {
            if (selected) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            else Box(Modifier.size(18.dp))
        },
        onClick = onClick,
    )
}
