package com.booksmanhwa.platform.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.StatusPill
import com.booksmanhwa.platform.core.model.BookAvailability
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.CatalogBook
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.LibraryEdition
import com.booksmanhwa.platform.repository.catalog.LanguageDetector

data class CatalogBookDetailsState(
    val isLoading: Boolean = false,
    val book: CatalogBook? = null,
    val isInLibrary: Boolean = false,
    val localDownload: DownloadItem? = null,
    val isOpeningReader: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CatalogBookDetailsScreen(
    state: CatalogBookDetailsState,
    onBack: () -> Unit,
    onToggleLibrary: (CatalogBook) -> Unit,
    onReadOnline: (CatalogBook, LibraryEdition?) -> Unit,
    onDownloadEdition: (CatalogBook, LibraryEdition) -> Unit,
    onOpenOffline: (DownloadItem) -> Unit
) {
    val context = LocalContext.current
    val openExternalUrl: (String) -> Unit = { url ->
        if (url.startsWith("https://", ignoreCase = true)) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }
    var summaryExpanded by remember(state.book?.bookId) { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.book?.title ?: stringResource(R.string.details_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        val book = state.book
        if (book == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                if (state.isLoading) CircularProgressIndicator()
                else Text(stringResource(R.string.error_not_found, ""))
            }
            return@Scaffold
        }

        val isArabicBook = book.languageTag.startsWith("ar", ignoreCase = true) ||
            LanguageDetector.detect(book.title) == "ar"

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(108.dp)
                            .aspectRatio(0.68f)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!book.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = book.coverUrl,
                                contentDescription = book.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = book.title, style = MaterialTheme.typography.titleLarge)
                        if (book.alternativeTitles.isNotEmpty()) {
                            Text(
                                text = book.alternativeTitles.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (book.authors.isNotEmpty()) {
                            Text(
                                text = book.authors.joinToString(", "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AvailabilityBadge(availability = book.availability)
                            StatusPill(label = book.languageTag.uppercase())
                            book.primaryFormat?.let { fmt ->
                                StatusPill(label = if (fmt == BookFormat.ONLINE_TEXT) stringResource(R.string.format_online_text) else fmt.name)
                            }
                        }
                    }
                }
            }

            // Explicit availability explanation banner — NEVER shows fake Read button
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = when (book.availability) {
                        BookAvailability.FULL_READABLE, BookAvailability.USER_IMPORTED -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        BookAvailability.LEGAL_LENDING, BookAvailability.PREVIEW_ONLY -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                        BookAvailability.PURCHASE_REQUIRED -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                    }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = availabilityTitle(book.availability),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = book.rightsNote ?: book.license,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Provider: ${book.sourceProvider} · License: ${book.license}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Primary actions strictly gated by legal availability
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val dl = state.localDownload
                    if (dl != null && dl.status == DownloadStatus.COMPLETED && dl.localRelativePath != null) {
                        Button(onClick = { onOpenOffline(dl) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.details_open_offline))
                        }
                    }

                    if (book.availability == BookAvailability.FULL_READABLE) {
                        val readableEdition = book.editions.firstOrNull { it.bookFormat == BookFormat.ONLINE_TEXT && !it.readableUrl.isNullOrBlank() }
                        val downloadableEdition = book.editions.firstOrNull { !it.downloadUrl.isNullOrBlank() }
                        if (readableEdition != null || downloadableEdition != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (readableEdition != null) {
                                    Button(
                                        enabled = !state.isOpeningReader,
                                        onClick = { onReadOnline(book, readableEdition) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(stringResource(R.string.details_read_online))
                                    }
                                }
                                if (downloadableEdition != null) {
                                    OutlinedButton(
                                        onClick = { onDownloadEdition(book, downloadableEdition) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.details_download))
                                    }
                                }
                            }
                        }
                    } else {
                        book.previewUrl?.let { preview ->
                            Button(
                                onClick = { openExternalUrl(preview) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.library_open_preview))
                            }
                        }
                        book.lendingUrl?.let { lending ->
                            OutlinedButton(
                                onClick = { openExternalUrl(lending) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.LocalLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.library_borrow_open_library))
                            }
                        }
                    }

                    if (state.isOpeningReader) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.details_loading_reader), style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    OutlinedButton(
                        onClick = { onToggleLibrary(book) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            if (state.isInLibrary) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(if (state.isInLibrary) R.string.details_in_library else R.string.details_add_to_library))
                    }
                }
            }

            // Metadata grid
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.library_metadata_title), style = MaterialTheme.typography.titleSmall)
                        book.publisher?.let { MetaRow("Publisher", it) }
                        book.publicationDate?.let { MetaRow("Published", it) }
                        book.isbn?.let { MetaRow("ISBN", it) }
                        if (book.editionCount > 1) MetaRow("Editions", "${book.editionCount}")
                        if (book.availableLanguages.isNotEmpty()) {
                            MetaRow("Languages", book.availableLanguages.joinToString(", ") { it.uppercase() })
                        }
                        book.sha256?.let { MetaRow("SHA-256", "${it.take(16)}…") }
                    }
                }
            }

            if (!book.description.isNullOrBlank()) {
                item {
                    val dir = if (isArabicBook || LanguageDetector.detect(book.description.orEmpty()) == "ar") {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.details_summary), style = MaterialTheme.typography.titleMedium)
                        CompositionLocalProvider(LocalLayoutDirection provides dir) {
                            Text(
                                text = book.description.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (summaryExpanded) Int.MAX_VALUE else 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if ((book.description?.length ?: 0) > 260) {
                            TextButton(onClick = { summaryExpanded = !summaryExpanded }) {
                                Text(stringResource(if (summaryExpanded) R.string.action_show_less else R.string.action_show_more))
                            }
                        }
                    }
                }
            }

            if (book.purchaseLinks.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.library_legal_links_title), style = MaterialTheme.typography.titleMedium)
                }
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        book.purchaseLinks.forEach { link ->
                            OutlinedButton(onClick = { openExternalUrl(link.url) }) {
                                Icon(
                                    imageVector = when (link.kind) {
                                        "buy" -> Icons.Rounded.ShoppingBag
                                        "library", "lending" -> Icons.Rounded.LocalLibrary
                                        else -> Icons.AutoMirrored.Rounded.OpenInNew
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(link.label, maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (book.editions.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.details_editions_title), style = MaterialTheme.typography.titleMedium)
                }
                items(book.editions, key = { it.editionId }) { ed ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(ed.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = listOfNotNull(
                                    ed.formatLabel,
                                    ed.languageTag.uppercase(),
                                    ed.publisher,
                                    ed.fileSizeBytes?.let { formatSizeBytes(it) },
                                    ed.license
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ed.sha256?.let {
                                Text(
                                    text = "SHA-256: ${it.take(24)}…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                            ) {
                                if (ed.availability == BookAvailability.FULL_READABLE && ed.bookFormat == BookFormat.ONLINE_TEXT && !ed.readableUrl.isNullOrBlank()) {
                                    Button(enabled = !state.isOpeningReader, onClick = { onReadOnline(book, ed) }) {
                                        Text(stringResource(R.string.details_read_online))
                                    }
                                }
                                if (ed.availability == BookAvailability.FULL_READABLE && !ed.downloadUrl.isNullOrBlank()) {
                                    OutlinedButton(onClick = { onDownloadEdition(book, ed) }) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.details_download))
                                    }
                                }
                                val preview = ed.previewUrl
                                val lending = ed.lendingUrl
                                if (!preview.isNullOrBlank()) {
                                    OutlinedButton(onClick = { openExternalUrl(preview) }) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.library_open_preview))
                                    }
                                } else if (!lending.isNullOrBlank()) {
                                    OutlinedButton(onClick = { openExternalUrl(lending) }) {
                                        Text(stringResource(R.string.library_borrow_open_library))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AvailabilityBadge(availability: BookAvailability) {
    StatusPill(
        label = when (availability) {
            BookAvailability.FULL_READABLE -> stringResource(R.string.avail_full_readable)
            BookAvailability.PREVIEW_ONLY -> stringResource(R.string.avail_preview_only)
            BookAvailability.LEGAL_LENDING -> stringResource(R.string.avail_legal_lending)
            BookAvailability.PURCHASE_REQUIRED -> stringResource(R.string.avail_purchase_required)
            BookAvailability.USER_IMPORTED -> stringResource(R.string.avail_user_imported)
        },
        emphasized = availability == BookAvailability.FULL_READABLE || availability == BookAvailability.USER_IMPORTED
    )
}

@Composable
private fun availabilityTitle(availability: BookAvailability): String = when (availability) {
    BookAvailability.FULL_READABLE -> stringResource(R.string.avail_desc_full)
    BookAvailability.PREVIEW_ONLY -> stringResource(R.string.avail_desc_preview)
    BookAvailability.LEGAL_LENDING -> stringResource(R.string.avail_desc_lending)
    BookAvailability.PURCHASE_REQUIRED -> stringResource(R.string.avail_desc_purchase)
    BookAvailability.USER_IMPORTED -> stringResource(R.string.avail_desc_imported)
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatSizeBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}
