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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.EditorialSectionHeader
import com.booksmanhwa.platform.core.designsystem.components.EmptyStateCard
import com.booksmanhwa.platform.core.designsystem.components.StatusPill
import com.booksmanhwa.platform.core.model.CatalogBook
import com.booksmanhwa.platform.core.model.LibraryCategory
import com.booksmanhwa.platform.core.model.ProviderQueryStatus
import com.booksmanhwa.platform.core.model.ProviderStatusState

data class OpenLibraryUiState(
    val query: String = "",
    val selectedCategory: LibraryCategory? = null,
    val selectedLanguage: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val books: List<CatalogBook> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val providerStatuses: List<ProviderQueryStatus> = emptyList(),
    val errorMessage: String? = null,
    val lastSubmittedQuery: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenKnowledgeLibraryTab(
    state: OpenLibraryUiState,
    onQueryChange: (String) -> Unit,
    onSearch: (String?) -> Unit,
    onCategorySelected: (LibraryCategory?) -> Unit,
    onLanguageSelected: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onBookClick: (CatalogBook) -> Unit
) {
    val isArabicUi = LocalConfiguration.current.locales.get(0)?.language == "ar"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.okl_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    placeholder = {
                        Text(stringResource(R.string.okl_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    leadingIcon = {
                        IconButton(onClick = { onSearch(null) }) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.discover_search_action))
                        }
                    },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = {
                                onQueryChange("")
                                onSearch("")
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(null) })
                )
            }
        }

        // Quick language & sample query row
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = state.selectedLanguage == null,
                        onClick = { onLanguageSelected(null) },
                        label = { Text(stringResource(R.string.lang_all)) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.selectedLanguage == "ar",
                        onClick = { onLanguageSelected("ar") },
                        label = { Text(stringResource(R.string.lang_ar)) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.selectedLanguage == "en",
                        onClick = { onLanguageSelected("en") },
                        label = { Text(stringResource(R.string.lang_en)) }
                    )
                }
                item {
                    OutlinedButton(onClick = { onSearch("Atomic Habits") }) {
                        Text(stringResource(R.string.okl_try_atomic_habits), maxLines = 1)
                    }
                }
            }
        }

        // 14 requested categories
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = state.selectedCategory == null,
                        onClick = { onCategorySelected(null) },
                        label = { Text(stringResource(R.string.category_all)) }
                    )
                }
                items(LibraryCategory.entries) { cat ->
                    FilterChip(
                        selected = state.selectedCategory == cat,
                        onClick = { onCategorySelected(if (state.selectedCategory == cat) null else cat) },
                        label = { Text(if (isArabicUi) cat.labelAr else cat.labelEn) }
                    )
                }
            }
        }

        if (state.providerStatuses.isNotEmpty()) {
            item {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    state.providerStatuses.filter { it.state != ProviderStatusState.DISABLED }.forEach { ps ->
                        val suffix = when (ps.state) {
                            ProviderStatusState.OK -> "(${ps.resultCount})"
                            ProviderStatusState.RATE_LIMITED -> "429"
                            ProviderStatusState.UNREACHABLE -> "offline"
                            ProviderStatusState.ERROR -> "err"
                            ProviderStatusState.DISABLED -> ""
                        }
                        StatusPill(label = "${ps.displayName} $suffix")
                    }
                }
            }
        }

        when {
            state.isLoading -> item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.discover_searching), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            state.errorMessage != null && state.books.isEmpty() -> item {
                val errMsg = state.errorMessage
                EmptyStateCard(
                    icon = Icons.Rounded.Search,
                    title = stringResource(R.string.okl_title),
                    message = errMsg.orEmpty(),
                    actionLabel = stringResource(R.string.action_retry),
                    onActionClick = { onSearch(state.query) },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
            state.books.isEmpty() -> item {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    title = stringResource(R.string.discover_no_results_title),
                    message = stringResource(R.string.okl_empty_msg),
                    actionLabel = stringResource(R.string.okl_try_atomic_habits),
                    onActionClick = { onSearch("Atomic Habits") },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
            else -> {
                item {
                    EditorialSectionHeader(
                        title = stringResource(R.string.discover_results_count, state.books.size)
                    )
                }
                items(state.books, key = { it.bookId }) { book ->
                    CatalogBookCard(book = book, onClick = { onBookClick(book) })
                }
                if (state.hasMore) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                            OutlinedButton(enabled = !state.isLoadingMore, onClick = onLoadMore) {
                                if (state.isLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(stringResource(R.string.okl_load_more))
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
private fun CatalogBookCard(
    book: CatalogBook,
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
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (book.authors.isNotEmpty()) {
                    Text(
                        text = book.authors.joinToString(", "),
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
                    AvailabilityBadge(availability = book.availability)
                    StatusPill(label = book.languageTag.uppercase())
                    book.primaryFormat?.let { StatusPill(label = it.name) }
                }
                Text(
                    text = listOfNotNull(book.sourceProvider, book.publicationDate).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
