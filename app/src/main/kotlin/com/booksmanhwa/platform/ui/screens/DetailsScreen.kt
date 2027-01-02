package com.booksmanhwa.platform.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.StatusPill
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.extensions.api.ChapterSummary
import com.booksmanhwa.platform.extensions.api.WorkDetails
import com.booksmanhwa.platform.repository.catalog.LanguageDetector

data class DetailsUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val work: WorkDetails? = null,
    val isInLibrary: Boolean = false,
    val isFavorite: Boolean = false,
    val localDownload: DownloadItem? = null,
    val isOpeningChapter: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailsScreen(
    state: DetailsUiState,
    onBack: () -> Unit,
    onToggleLibrary: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRetryLoad: () -> Unit,
    onReadOnline: (ChapterSummary) -> Unit,
    onDownloadChapter: (ChapterSummary) -> Unit,
    onOpenOffline: (DownloadItem) -> Unit
) {
    var summaryExpanded by remember(state.work?.externalId) { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.work?.title ?: stringResource(R.string.details_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (state.work != null) {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = stringResource(R.string.filter_favorites),
                                tint = if (state.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            state.errorMessage != null && state.work == null -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onRetryLoad) {
                    Text(stringResource(R.string.action_retry))
                }
            }
            state.work != null -> {
                val work = state.work
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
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
                                if (!work.coverUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = work.coverUrl,
                                        contentDescription = work.title,
                                        contentScale = if (work.contentType == ContentType.BOOK) ContentScale.Crop else ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.MenuBook,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = work.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                work.creator?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatusPill(label = work.languageTag.uppercase())
                                    if (work.contentType != ContentType.BOOK) {
                                        StatusPill(
                                            label = stringResource(
                                                if (work.contentType == ContentType.MANGA) R.string.category_manga
                                                else R.string.category_manhwa
                                            )
                                        )
                                    }
                                    work.availableFormats.forEach { fmt ->
                                        StatusPill(
                                            label = when (fmt) {
                                                BookFormat.EPUB -> "EPUB"
                                                BookFormat.PDF -> "PDF"
                                                BookFormat.ONLINE_TEXT -> stringResource(R.string.format_online_text)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onToggleLibrary,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (state.isInLibrary) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (state.isInLibrary) R.string.details_in_library else R.string.details_add_to_library
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val dl = state.localDownload
                            if (dl != null && dl.status == DownloadStatus.COMPLETED && dl.localRelativePath != null) {
                                OutlinedButton(
                                    onClick = { onOpenOffline(dl) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.details_open_offline), maxLines = 1)
                                }
                            }
                        }
                    }

                    if (!work.description.isNullOrBlank()) {
                        item {
                            val summaryText = work.description.orEmpty()
                            val isRtlSummary = work.languageTag.startsWith("ar", ignoreCase = true) ||
                                LanguageDetector.detect(summaryText) == "ar"
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.details_summary),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                CompositionLocalProvider(LocalLayoutDirection provides if (isRtlSummary) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                                    Text(
                                        text = summaryText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = if (summaryExpanded) Int.MAX_VALUE else 6,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (summaryText.length > 260) {
                                    TextButton(onClick = { summaryExpanded = !summaryExpanded }) {
                                        Text(stringResource(if (summaryExpanded) R.string.action_show_less else R.string.action_show_more))
                                    }
                                }
                            }
                        }
                    }

                    if (work.genres.isNotEmpty()) {
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                work.genres.take(8).forEach { genre ->
                                    StatusPill(label = genre)
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = stringResource(R.string.details_editions_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    if (state.isOpeningChapter) {
                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                                Text(stringResource(R.string.details_loading_reader), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    items(work.chapters, key = { it.externalId }) { chapter ->
                        val isImageChapter = chapter.format == null && work.contentType != ContentType.BOOK
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = chapter.title,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    val subLabel = chapter.format?.let { fmt ->
                                        when (fmt) {
                                            BookFormat.EPUB -> "EPUB"
                                            BookFormat.PDF -> "PDF"
                                            BookFormat.ONLINE_TEXT -> stringResource(R.string.format_online_text)
                                        }
                                    } ?: chapter.languageTag?.uppercase()
                                    subLabel?.let {
                                        Text(
                                            text = it,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (chapter.format == BookFormat.ONLINE_TEXT || isImageChapter) {
                                        Button(
                                            enabled = !state.isOpeningChapter,
                                            onClick = { onReadOnline(chapter) }
                                        ) {
                                            Text(stringResource(R.string.details_read_online))
                                        }
                                    }
                                    if (chapter.downloadPermitted && !chapter.sourceUrl.isNullOrBlank()) {
                                        OutlinedButton(onClick = { onDownloadChapter(chapter) }) {
                                            Icon(Icons.Rounded.Download, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.details_download))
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
}
