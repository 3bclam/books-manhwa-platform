package com.booksmanhwa.platform.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.EmptyStateCard
import com.booksmanhwa.platform.core.model.HighlightSortOrder
import com.booksmanhwa.platform.core.model.SavedNote
import com.booksmanhwa.platform.core.model.SavedQuote
import com.booksmanhwa.platform.database.repository.HighlightsExporter
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HighlightsScreen(
    quotes: List<SavedQuote>,
    notes: List<SavedNote>,
    onBack: () -> Unit,
    onOpenQuoteLocation: (SavedQuote) -> Unit,
    onOpenNoteLocation: (SavedNote) -> Unit,
    onDeleteQuote: (String) -> Unit,
    onUpdateNote: (String, String) -> Unit,
    onDeleteNote: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Quotes, 1 = Notes
    var query by rememberSaveable { mutableStateOf("") }
    var bookFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var sortOrder by rememberSaveable { mutableStateOf(HighlightSortOrder.NEWEST) }
    var showExportMenu by remember { mutableStateOf(false) }

    var editingNote by remember { mutableStateOf<SavedNote?>(null) }
    var editDraft by remember { mutableStateOf("") }

    val allBooks = remember(quotes, notes) {
        (quotes.map { it.itemId to it.bookTitle } + notes.map { it.itemId to it.bookTitle })
            .distinctBy { it.first }
            .sortedBy { it.second }
    }

    val filteredQuotes = remember(quotes, query, bookFilter, sortOrder) {
        val q = query.trim().lowercase()
        val base = quotes.filter { item ->
            (bookFilter == null || item.itemId == bookFilter) &&
                (q.isEmpty() || item.selectedText.lowercase().contains(q) || item.bookTitle.lowercase().contains(q))
        }
        if (sortOrder == HighlightSortOrder.NEWEST) base.sortedByDescending { it.createdAtEpochMs }
        else base.sortedBy { it.createdAtEpochMs }
    }

    val filteredNotes = remember(notes, query, bookFilter, sortOrder) {
        val q = query.trim().lowercase()
        val base = notes.filter { item ->
            (bookFilter == null || item.itemId == bookFilter) &&
                (q.isEmpty() || item.noteText.lowercase().contains(q) || item.selectedText.lowercase().contains(q) || item.bookTitle.lowercase().contains(q))
        }
        if (sortOrder == HighlightSortOrder.NEWEST) base.sortedByDescending { it.updatedAtEpochMs }
        else base.sortedBy { it.updatedAtEpochMs }
    }

    val shareText: (String, String) -> Unit = { title, content ->
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, content)
        }
        val chooser = Intent.createChooser(intent, title)
        val activity = context.findActivity()
        runCatching {
            if (activity != null) {
                activity.startActivity(chooser)
            } else {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
            }
        }.onFailure {
            Toast.makeText(context, it.message ?: "Unable to open share sheet", Toast.LENGTH_SHORT).show()
        }
    }

    val copyText: (String) -> Unit = { content ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Highlight", content))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.highlights_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { showExportMenu = true }) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.highlights_export))
                    }
                    DropdownMenu(expanded = showExportMenu, onDismissRequest = { showExportMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.highlights_export_md)) },
                            onClick = {
                                showExportMenu = false
                                shareText("Books & Manhwa Highlights", HighlightsExporter.toMarkdown(quotes, notes))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.highlights_export_json)) },
                            onClick = {
                                showExportMenu = false
                                shareText("Books & Manhwa Backup (JSON)", HighlightsExporter.toJson(quotes, notes))
                            }
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("${stringResource(R.string.highlights_tab_quotes)} (${quotes.size})") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("${stringResource(R.string.highlights_tab_notes)} (${notes.size})") }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        placeholder = { Text(stringResource(R.string.highlights_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = sortOrder == HighlightSortOrder.NEWEST,
                                onClick = {
                                    sortOrder = if (sortOrder == HighlightSortOrder.NEWEST) {
                                        HighlightSortOrder.OLDEST
                                    } else {
                                        HighlightSortOrder.NEWEST
                                    }
                                },
                                label = {
                                    Text(
                                        stringResource(
                                            if (sortOrder == HighlightSortOrder.NEWEST) R.string.highlights_sort_newest
                                            else R.string.highlights_sort_oldest
                                        )
                                    )
                                }
                            )
                        }
                        if (allBooks.isNotEmpty()) {
                            item {
                                FilterChip(
                                    selected = bookFilter == null,
                                    onClick = { bookFilter = null },
                                    label = { Text(stringResource(R.string.category_all)) }
                                )
                            }
                            items(allBooks, key = { it.first }) { (id, title) ->
                                FilterChip(
                                    selected = bookFilter == id,
                                    onClick = { bookFilter = if (bookFilter == id) null else id },
                                    label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }

                if (selectedTab == 0) {
                    if (filteredQuotes.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.FormatQuote,
                                title = stringResource(R.string.highlights_empty_quotes_title),
                                message = stringResource(R.string.highlights_empty_quotes_msg),
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }
                    } else {
                        items(filteredQuotes, key = { it.quoteId }) { q ->
                            QuoteCard(
                                quote = q,
                                onOpen = { onOpenQuoteLocation(q) },
                                onCopy = { copyText("\"${q.selectedText}\" — ${q.bookTitle}") },
                                onShare = { shareText(q.bookTitle, "\"${q.selectedText}\"\n— ${q.bookTitle}${q.author?.let { a -> " ($a)" }.orEmpty()}") },
                                onDelete = { onDeleteQuote(q.quoteId) }
                            )
                        }
                    }
                } else {
                    if (filteredNotes.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.EditNote,
                                title = stringResource(R.string.highlights_empty_notes_title),
                                message = stringResource(R.string.highlights_empty_notes_msg),
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }
                    } else {
                        items(filteredNotes, key = { it.noteId }) { n ->
                            NoteCard(
                                note = n,
                                onOpen = { onOpenNoteLocation(n) },
                                onEdit = {
                                    editingNote = n
                                    editDraft = n.noteText
                                },
                                onCopy = { copyText("${n.noteText}\n\n\"${n.selectedText}\" — ${n.bookTitle}") },
                                onShare = { shareText(n.bookTitle, "${n.noteText}\n\n> ${n.selectedText}\n— ${n.bookTitle}") },
                                onDelete = { onDeleteNote(n.noteId) }
                            )
                        }
                    }
                }
            }
        }
    }

    editingNote?.let { target ->
        AlertDialog(
            onDismissRequest = { editingNote = null },
            title = { Text(stringResource(R.string.highlights_edit_note)) },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
            },
            confirmButton = {
                Button(
                    enabled = editDraft.trim().isNotEmpty(),
                    onClick = {
                        onUpdateNote(target.noteId, editDraft.trim())
                        editingNote = null
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingNote = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun QuoteCard(
    quote: SavedQuote,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val dateText = remember(quote.createdAtEpochMs) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(quote.createdAtEpochMs))
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides if (quote.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Text(
                    text = "“${quote.selectedText}”",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            Text(
                text = listOfNotNull(quote.bookTitle, quote.author, quote.chapterTitle, dateText).distinct().joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onOpen) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.highlights_open_book))
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun NoteCard(
    note: SavedNote,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val dateText = remember(note.updatedAtEpochMs) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(note.updatedAtEpochMs))
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (note.selectedText.isNotBlank()) {
                CompositionLocalProvider(LocalLayoutDirection provides if (note.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = note.selectedText,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
            Text(text = note.noteText, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = listOfNotNull(note.bookTitle, note.author, note.chapterTitle, dateText).distinct().joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onOpen) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.highlights_open_book))
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.highlights_edit_note), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
