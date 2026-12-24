package com.targetpro.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Compact, shared controls for screens that display searchable lists.
 * Screen-specific filtering remains owned by the caller.
 */
@Composable
fun TargetProListTools(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchHint: String,
    onFilterClick: () -> Unit,
    sortOptions: List<String>,
    onSortSelected: (String) -> Unit,
    onScrollToTop: () -> Unit,
    onScrollToEnd: () -> Unit,
    modifier: Modifier = Modifier,
    addAction: (() -> Unit)? = null
) {
    var searchOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onScrollToTop) { Icon(Icons.Default.ArrowUpward, contentDescription = "الانتقال لأول القائمة", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(onClick = onScrollToEnd) { Icon(Icons.Default.ArrowDownward, contentDescription = "الانتقال لآخر القائمة", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (sortOptions.isNotEmpty()) {
                androidx.compose.foundation.layout.Box {
                    IconButton(onClick = { sortMenuOpen = true }) { Icon(Icons.Default.Sort, contentDescription = "ترتيب", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        sortOptions.forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = {
                                onSortSelected(option)
                                sortMenuOpen = false
                            })
                        }
                    }
                }
            }
            IconButton(onClick = onFilterClick) { Icon(Icons.Default.FilterList, contentDescription = "فلترة", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(onClick = {
                searchOpen = !searchOpen
                if (!searchOpen) onSearchQueryChange("")
            }) { Icon(Icons.Default.Search, contentDescription = "بحث", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (addAction != null) IconButton(onClick = addAction) { Icon(Icons.Default.Add, contentDescription = "إضافة", tint = MaterialTheme.colorScheme.primary) }
        }
        if (searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                singleLine = true,
                placeholder = { Text(searchHint) },
                trailingIcon = {
                    IconButton(onClick = { onSearchQueryChange("") }) { Text("×") }
                }
            )
        }
    }
}
