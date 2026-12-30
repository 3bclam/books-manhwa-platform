package com.booksmanhwa.platform.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.EmptyStateCard
import com.booksmanhwa.platform.core.designsystem.components.StatusPill
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.ui.AppUiState
import com.booksmanhwa.platform.ui.LibraryFilter

@Composable
fun LibraryScreen(
    uiState: AppUiState,
    onFilterSelected: (LibraryFilter) -> Unit,
    onCreateCollection: (name: String, onError: (String) -> Unit, onSuccess: () -> Unit) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onOpenDiscover: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newCollectionName by remember { mutableStateOf("") }
    var collectionError by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<UserCollection?>(null) }

    val filters = remember {
        listOf(
            LibraryFilter.ALL to R.string.category_all,
            LibraryFilter.BOOKS to R.string.category_books,
            LibraryFilter.MANGA to R.string.category_manga,
            LibraryFilter.MANHWA to R.string.category_manhwa,
            LibraryFilter.FAVORITES to R.string.filter_favorites,
            LibraryFilter.READING to R.string.filter_reading,
            LibraryFilter.COMPLETED to R.string.filter_completed,
            LibraryFilter.COLLECTIONS to R.string.filter_collections
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        newCollectionName = ""
                        collectionError = null
                        showCreateDialog = true
                    }
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text(stringResource(R.string.library_new_collection))
                }
            }
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filters) { (filter, labelRes) ->
                    FilterChip(
                        selected = uiState.libraryFilter == filter,
                        onClick = { onFilterSelected(filter) },
                        label = { Text(stringResource(labelRes)) }
                    )
                }
            }
        }

        if (uiState.libraryFilter == LibraryFilter.COLLECTIONS) {
            if (uiState.collections.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.CreateNewFolder,
                        title = stringResource(R.string.library_collections_empty_title),
                        message = stringResource(R.string.library_collections_empty_msg),
                        actionLabel = stringResource(R.string.library_new_collection),
                        onActionClick = {
                            newCollectionName = ""
                            collectionError = null
                            showCreateDialog = true
                        },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            } else {
                items(uiState.collections, key = { it.collectionId }) { col ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = col.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.collection_item_count,
                                        col.itemCount,
                                        col.itemCount
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { pendingDelete = col }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val itemsToDisplay = uiState.filteredLibraryItems
            if (itemsToDisplay.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                        title = stringResource(R.string.library_empty_title),
                        message = stringResource(R.string.library_empty_msg),
                        actionLabel = stringResource(R.string.action_browse_discover),
                        onActionClick = onOpenDiscover,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            } else {
                items(itemsToDisplay, key = { it.itemId }) { item ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(
                                    label = when (item.contentType) {
                                        ContentType.BOOK -> stringResource(R.string.category_books)
                                        ContentType.MANGA -> stringResource(R.string.category_manga)
                                        ContentType.MANHWA -> stringResource(R.string.category_manhwa)
                                    }
                                )
                            }
                            item.creator?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (item.progressPercent > 0f) {
                                Spacer(modifier = Modifier.height(2.dp))
                                LinearProgressIndicator(
                                    progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = stringResource(R.string.progress_percent, item.progressPercent.toInt()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(stringResource(R.string.library_new_collection)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newCollectionName,
                        onValueChange = {
                            newCollectionName = it
                            collectionError = null
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.library_collection_name_hint)) },
                        isError = collectionError != null
                    )
                    collectionError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateCollection(
                            newCollectionName,
                            { err -> collectionError = err },
                            {
                                showCreateDialog = false
                                onFilterSelected(LibraryFilter.COLLECTIONS)
                            }
                        )
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDelete?.let { col ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.library_delete_collection_title)) },
            text = { Text(stringResource(R.string.library_delete_collection_msg, col.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCollection(col.collectionId)
                        pendingDelete = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
