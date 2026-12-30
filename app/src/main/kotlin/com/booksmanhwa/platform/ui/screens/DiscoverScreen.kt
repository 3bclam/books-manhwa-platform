package com.booksmanhwa.platform.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.EditorialSectionHeader
import com.booksmanhwa.platform.core.designsystem.components.EmptyStateCard
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.SortOrder
import com.booksmanhwa.platform.ui.AppUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(
    uiState: AppUiState,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?) -> Unit,
    onCategorySelected: (ContentType?) -> Unit,
    onLanguageSelected: (String?) -> Unit,
    onSortSelected: (SortOrder) -> Unit,
    onDeleteHistory: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onOpenRepositories: () -> Unit,
    onOpenExtensions: () -> Unit
) {
    val filter = uiState.discoverFilter

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = stringResource(R.string.discover_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    placeholder = { Text(stringResource(R.string.discover_search_placeholder)) },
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
                filter.lastSubmittedQuery?.let { lastQuery ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.discover_query_saved, lastQuery),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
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

        item {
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.discover_filters_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.filter_language),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = filter.languageFilter == null,
                            onClick = { onLanguageSelected(null) },
                            label = { Text(stringResource(R.string.lang_all)) }
                        )
                        FilterChip(
                            selected = filter.languageFilter == "ar",
                            onClick = { onLanguageSelected("ar") },
                            label = { Text(stringResource(R.string.lang_ar)) }
                        )
                        FilterChip(
                            selected = filter.languageFilter == "en",
                            onClick = { onLanguageSelected("en") },
                            label = { Text(stringResource(R.string.lang_en)) }
                        )
                    }
                    Text(
                        text = stringResource(R.string.filter_sort),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SortOrder.entries.forEach { order ->
                            val labelRes = when (order) {
                                SortOrder.RECENT -> R.string.sort_recent
                                SortOrder.TITLE_ASC -> R.string.sort_title_asc
                                SortOrder.TITLE_DESC -> R.string.sort_title_desc
                                SortOrder.UPDATED -> R.string.sort_updated
                            }
                            FilterChip(
                                selected = filter.sortOrder == order,
                                onClick = { onSortSelected(order) },
                                label = { Text(stringResource(labelRes)) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${stringResource(R.string.filter_genre)}: ${stringResource(R.string.discover_no_genres)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "${stringResource(R.string.filter_source)}: ${
                            if (uiState.extensions.isEmpty()) stringResource(R.string.discover_no_sources)
                            else uiState.extensions.count { it.isEnabled }.toString()
                        }",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (uiState.searchHistory.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        uiState.searchHistory.forEach { entry ->
                            InputChip(
                                selected = false,
                                onClick = { onSubmitSearch(entry.query) },
                                label = { Text(entry.query) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                trailingIcon = {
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
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.Extension,
                    title = stringResource(R.string.discover_no_extensions_title),
                    message = stringResource(R.string.discover_no_extensions_msg),
                    actionLabel = stringResource(R.string.action_open_extensions),
                    onActionClick = onOpenExtensions
                )
                OutlinedButton(
                    onClick = onOpenRepositories,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.action_open_repositories))
                }
            }
        }
    }
}
