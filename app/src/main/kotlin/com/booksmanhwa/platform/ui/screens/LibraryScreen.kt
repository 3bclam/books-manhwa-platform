package com.booksmanhwa.platform.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppErrorCode
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.ReadingHistoryEntry
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import com.booksmanhwa.platform.ui.AppUiState
import com.booksmanhwa.platform.ui.LibraryFilter
import com.booksmanhwa.platform.ui.asLocalizedString
import com.booksmanhwa.platform.ui.fallbackText
import java.text.DateFormat
import java.util.Date

@Composable
fun LibraryScreen(
    uiState: AppUiState,
    onFilterSelected: (LibraryFilter) -> Unit,
    onCreateCollection: (name: String, onError: (AppError) -> Unit, onSuccess: () -> Unit) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenHighlights: () -> Unit,
    onImportLocalDocument: (String) -> Unit,
    onLibraryItemClick: (UnifiedLibraryItem) -> Unit,
    onHistoryEntryClick: (ReadingHistoryEntry) -> Unit
) {
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportLocalDocument(uri.toString())
        }
    }

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var newCollectionName by rememberSaveable { mutableStateOf("") }
    var collectionErrorCode by rememberSaveable { mutableStateOf<String?>(null) }
    var collectionErrorFallback by rememberSaveable { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingDelete = pendingDeleteId?.let { id -> uiState.collections.firstOrNull { it.collectionId == id } }
    val collectionErrorText = when {
        collectionErrorCode != null -> AppErrorCode.entries
            .firstOrNull { it.name == collectionErrorCode }
            ?.asLocalizedString(collectionErrorFallback.orEmpty())
            ?: collectionErrorFallback
        else -> collectionErrorFallback
    }

    val filters = remember {
        listOf(
            LibraryFilter.ALL to R.string.category_all,
            LibraryFilter.BOOKS to R.string.category_books,
            LibraryFilter.MANGA to R.string.category_manga,
            LibraryFilter.MANHWA to R.string.category_manhwa,
            LibraryFilter.FAVORITES to R.string.filter_favorites,
            LibraryFilter.READING to R.string.filter_reading,
            LibraryFilter.COMPLETED to R.string.filter_completed,
            LibraryFilter.HISTORY to R.string.filter_history,
            LibraryFilter.COLLECTIONS to R.string.filter_collections
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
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
                        collectionErrorCode = null
                        collectionErrorFallback = null
                        isSubmitting = false
                        showCreateDialog = true
                    }
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text(stringResource(R.string.library_new_collection))
                }
            }
        }

        // My Highlights shortcut banner
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clickable(onClick = onOpenHighlights),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.FormatQuote, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.highlights_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.home_highlights_counts, uiState.quotes.size, uiState.notes.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    importLauncher.launch(
                        arrayOf("application/pdf", "application/epub+zip", "application/x-cbz", "application/zip", "*/*")
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.library_import_local),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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

        when (uiState.libraryFilter) {
            LibraryFilter.HISTORY -> {
                if (uiState.readingHistory.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.History,
                            title = stringResource(R.string.history_empty_title),
                            message = stringResource(R.string.history_empty_msg),
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                    }
                } else {
                    items(uiState.readingHistory, key = { it.progressId }) { h ->
                        val dateText = remember(h.updatedAtEpochMs) {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(h.updatedAtEpochMs))
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .clickable { onHistoryEntryClick(h) },
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(h.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(h.creator, dateText).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LinearProgressIndicator(
                                    progress = { (h.percentComplete / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = stringResource(R.string.progress_percent, h.percentComplete.toInt()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            LibraryFilter.COLLECTIONS -> {
                if (uiState.collections.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.CreateNewFolder,
                            title = stringResource(R.string.library_collections_empty_title),
                            message = stringResource(R.string.library_collections_empty_msg),
                            actionLabel = stringResource(R.string.library_new_collection),
                            onActionClick = {
                                newCollectionName = ""
                                collectionErrorCode = null
                                collectionErrorFallback = null
                                isSubmitting = false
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
                                IconButton(onClick = { pendingDeleteId = col.collectionId }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.action_delete)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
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
                                .padding(horizontal = 20.dp)
                                .clickable { onLibraryItemClick(item) },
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
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSubmitting) showCreateDialog = false },
            title = { Text(stringResource(R.string.library_new_collection)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newCollectionName,
                        onValueChange = {
                            newCollectionName = it
                            collectionErrorCode = null
                            collectionErrorFallback = null
                        },
                        enabled = !isSubmitting,
                        singleLine = true,
                        label = { Text(stringResource(R.string.library_collection_name_hint)) },
                        isError = collectionErrorText != null
                    )
                    collectionErrorText?.let { err ->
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
                    enabled = !isSubmitting,
                    onClick = {
                        isSubmitting = true
                        onCreateCollection(
                            newCollectionName,
                            { err ->
                                isSubmitting = false
                                collectionErrorCode = err.code?.name
                                collectionErrorFallback = err.fallbackText()
                            },
                            {
                                isSubmitting = false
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
                TextButton(
                    enabled = !isSubmitting,
                    onClick = { showCreateDialog = false }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDelete?.let { col ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.library_delete_collection_title)) },
            text = { Text(stringResource(R.string.library_delete_collection_msg, col.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCollection(col.collectionId)
                        pendingDeleteId = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
