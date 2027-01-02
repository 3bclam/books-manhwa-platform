package com.booksmanhwa.platform.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.EditorialSectionHeader
import com.booksmanhwa.platform.core.designsystem.components.EmptyStateCard
import com.booksmanhwa.platform.core.designsystem.components.StatusPill
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.CatalogBook
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.LibraryCategory
import com.booksmanhwa.platform.core.model.SortOrder
import com.booksmanhwa.platform.extensions.api.SearchResultItem
import com.booksmanhwa.platform.ui.AppUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(
    uiState: AppUiState,
    onTabSelected: (Int) -> Unit,
    onOpenLibQueryChange: (String) -> Unit,
    onOpenLibSearch: (String?) -> Unit,
    onOpenLibCategorySelected: (LibraryCategory?) -> Unit,
    onOpenLibLanguageSelected: (String?) -> Unit,
    onOpenLibLoadMore: () -> Unit,
    onOpenLibBookClick: (CatalogBook) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?) -> Unit,
    onCategorySelected: (ContentType?) -> Unit,
    onLanguageSelected: (String?) -> Unit,
    onSortSelected: (SortOrder) -> Unit,
    onDeleteHistory: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onResultClick: (SearchResultItem) -> Unit,
    onOpenRepositories: () -> Unit,
    onOpenExtensions: () -> Unit
) {
    val filter = uiState.discoverFilter

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
            Text(
                text = stringResource(R.string.discover_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        PrimaryTabRow(selectedTabIndex = uiState.discoverTabIndex) {
            Tab(
                selected = uiState.discoverTabIndex == 0,
                onClick = { onTabSelected(0) },
                text = { Text(stringResource(R.string.okl_title), maxLines = 1) }
            )
            Tab(
                selected = uiState.discoverTabIndex == 1,
                onClick = { onTabSelected(1) },
                text = { Text(stringResource(R.string.discover_tab_extensions), maxLines = 1) }
            )
        }

        if (uiState.discoverTabIndex == 0) {
            OpenKnowledgeLibraryTab(
                state = uiState.openLibraryState,
                onQueryChange = onOpenLibQueryChange,
                onSearch = onOpenLibSearch,
                onCategorySelected = onOpenLibCategorySelected,
                onLanguageSelected = onOpenLibLanguageSelected,
                onLoadMore = onOpenLibLoadMore,
                onBookClick = onOpenLibBookClick
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        Text(
                            text = stringResource(R.string.discover_source_note_multi),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = filter.query,
                            onValueChange = onQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.large,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.discover_search_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                IconButton(onClick = { onSubmitSearch(null) }) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.discover_search_action)
                                    )
                                }
                            },
                            trailingIcon = {
                                if (filter.query.isNotEmpty()) {
                                    IconButton(onClick = { onQueryChange("") }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.action_cancel)
                                        )
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(null) })
                        )
                    }
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = filter.category == null,
                                onClick = { onCategorySelected(null) },
                                label = { Text(stringResource(R.string.category_all)) }
                            )
                        }
                        item {
                            FilterChip(
                                selected = filter.category == ContentType.BOOK,
                                onClick = { onCategorySelected(ContentType.BOOK) },
                                label = { Text(stringResource(R.string.category_books)) }
                            )
                        }
                        item {
                            FilterChip(
                                selected = filter.category == ContentType.MANGA,
                                onClick = { onCategorySelected(ContentType.MANGA) },
                                label = { Text(stringResource(R.string.category_manga)) }
                            )
                        }
                        item {
                            FilterChip(
                                selected = filter.category == ContentType.MANHWA,
                                onClick = { onCategorySelected(ContentType.MANHWA) },
                                label = { Text(stringResource(R.string.category_manhwa)) }
                            )
                        }
                    }
                }

                if (uiState.searchResults.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = filter.languageFilter == null,
                                    onClick = { onLanguageSelected(null) },
                                    label = { Text(stringResource(R.string.lang_all)) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filter.languageFilter == "ar",
                                    onClick = { onLanguageSelected("ar") },
                                    label = { Text(stringResource(R.string.lang_ar)) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filter.languageFilter == "en",
                                    onClick = { onLanguageSelected("en") },
                                    label = { Text(stringResource(R.string.lang_en)) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filter.sortOrder == SortOrder.TITLE_ASC,
                                    onClick = {
                                        onSortSelected(
                                            if (filter.sortOrder == SortOrder.TITLE_ASC) SortOrder.TITLE_DESC
                                            else SortOrder.TITLE_ASC
                                        )
                                    },
                                    label = {
                                        Text(
                                            stringResource(
                                                if (filter.sortOrder == SortOrder.TITLE_ASC) R.string.sort_title_asc
                                                else R.string.sort_title_desc
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                if (uiState.searchHistory.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditorialSectionHeader(
                                title = stringResource(R.string.discover_history_title),
                                actionLabel = stringResource(R.string.action_clear_all),
                                onActionClick = onClearHistory
                            )
                            FlowRow(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                uiState.searchHistory.take(10).forEach { entry ->
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clickable { onSubmitSearch(entry.query) }
                                                .padding(start = 12.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.History,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = entry.query,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            IconButton(
                                                onClick = { onDeleteHistory(entry.id) },
                                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.action_delete),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                when {
                    uiState.isSearching -> {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator()
                                    Text(stringResource(R.string.discover_searching), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    uiState.searchError != null -> {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                        Text(
                                            text = uiState.searchError.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    Button(onClick = { onSubmitSearch(filter.lastSubmittedQuery ?: filter.query) }) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        }
                    }
                    uiState.searchResults.isNotEmpty() -> {
                        item {
                            EditorialSectionHeader(
                                title = stringResource(R.string.discover_results_count, uiState.filteredSearchResults.size)
                            )
                        }
                        items(uiState.filteredSearchResults, key = { "${it.extensionId}:${it.externalId}" }) { item ->
                            SearchResultCard(item = item, onClick = { onResultClick(item) })
                        }
                    }
                    filter.lastSubmittedQuery != null -> {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.Search,
                                title = stringResource(R.string.discover_no_results_title),
                                message = stringResource(R.string.discover_no_results_msg, filter.lastSubmittedQuery),
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }
                    }
                    else -> {
                        item {
                            Column(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                EmptyStateCard(
                                    icon = Icons.Rounded.Extension,
                                    title = stringResource(R.string.discover_ready_title),
                                    message = stringResource(R.string.discover_ready_msg),
                                    actionLabel = stringResource(R.string.action_open_extensions),
                                    onActionClick = onOpenExtensions
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onSubmitSearch("pride") },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(stringResource(R.string.discover_try_sample), maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = onOpenRepositories,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.discover_repositories_short),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .width(66.dp)
                    .aspectRatio(0.68f)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (!item.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.coverUrl,
                        contentDescription = item.title,
                        contentScale = if (item.contentType == ContentType.BOOK) ContentScale.Crop else ContentScale.Fit,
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
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                item.creator?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusPill(label = item.languageTag.uppercase())
                    if (item.contentType != ContentType.BOOK) {
                        StatusPill(
                            label = stringResource(
                                if (item.contentType == ContentType.MANGA) R.string.category_manga
                                else R.string.category_manhwa
                            )
                        )
                    }
                    item.availableFormats.forEach { fmt ->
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
}
