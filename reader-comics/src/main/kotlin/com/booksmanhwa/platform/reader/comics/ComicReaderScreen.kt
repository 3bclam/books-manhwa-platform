package com.booksmanhwa.platform.reader.comics

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.booksmanhwa.platform.core.model.ReadingDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Real Coil-backed Manga / Manhwa reader supporting:
 * - [ReadingDirection.VERTICAL_STRIP] (continuous webtoon/manhwa strip)
 * - [ReadingDirection.RTL] (paged right-to-left manga)
 * - [ReadingDirection.LTR] (paged left-to-right comics)
 * Works seamlessly on local `.cbz`/`.zip` files, SAF `content://` URIs, or HTTPS page URL lists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicReaderScreen(
    title: String,
    sourcePathOrUri: String?,
    remotePageUrls: List<String> = emptyList(),
    defaultDirection: ReadingDirection = ReadingDirection.VERTICAL_STRIP,
    initialPageIndex: Int = 0,
    onProgressChanged: (pageIndex: Int, totalPages: Int) -> Unit,
    onBack: () -> Unit,
    verticalLabel: String = "Vertical",
    rtlLabel: String = "RTL",
    ltrLabel: String = "LTR",
    pageLabelProvider: (current: Int, total: Int) -> String = { c, t -> "$c / $t" },
    errorLabel: String = "Unable to open comic archive"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember(defaultDirection) { mutableStateOf(defaultDirection) }
    var models by remember(sourcePathOrUri, remotePageUrls) { mutableStateOf<List<Any>>(emptyList()) }
    var isLoading by remember(sourcePathOrUri, remotePageUrls) { mutableStateOf(true) }
    var errorText by remember(sourcePathOrUri, remotePageUrls) { mutableStateOf<String?>(null) }

    LaunchedEffect(sourcePathOrUri, remotePageUrls) {
        isLoading = true
        errorText = null
        if (remotePageUrls.isNotEmpty()) {
            models = remotePageUrls
        } else if (!sourcePathOrUri.isNullOrBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    if (sourcePathOrUri.startsWith("content://")) {
                        context.contentResolver.openInputStream(Uri.parse(sourcePathOrUri))?.use { stream ->
                            val bytes = stream.readBytes()
                            CbzArchiveLoader.loadFromBytes(bytes).getOrThrow()
                        } ?: error("Cannot open archive URI")
                    } else {
                        CbzArchiveLoader.loadFromFile(File(sourcePathOrUri)).getOrThrow()
                    }
                }
            }
            loaded.fold(
                onSuccess = { pages -> models = pages.map { it.bytes } },
                onFailure = { e -> errorText = e.message ?: errorLabel }
            )
        } else {
            errorText = errorLabel
        }
        isLoading = false
    }

    val totalPages = models.size
    val safeInitial = if (totalPages > 0) initialPageIndex.coerceIn(0, totalPages - 1) else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitial)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { totalPages.coerceAtLeast(1) })

    val visiblePage by remember(mode, totalPages) {
        derivedStateOf {
            if (totalPages == 0) 0
            else if (mode == ReadingDirection.VERTICAL_STRIP) {
                listState.firstVisibleItemIndex.coerceIn(0, totalPages - 1)
            } else {
                pagerState.currentPage.coerceIn(0, totalPages - 1)
            }
        }
    }

    LaunchedEffect(visiblePage, totalPages) {
        if (totalPages > 0) onProgressChanged(visiblePage, totalPages)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                }
            )
        },
        bottomBar = {
            if (totalPages > 0) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = mode == ReadingDirection.VERTICAL_STRIP,
                                    onClick = { mode = ReadingDirection.VERTICAL_STRIP },
                                    label = { Text(verticalLabel) }
                                )
                                FilterChip(
                                    selected = mode == ReadingDirection.RTL,
                                    onClick = { mode = ReadingDirection.RTL },
                                    label = { Text(rtlLabel) }
                                )
                                FilterChip(
                                    selected = mode == ReadingDirection.LTR,
                                    onClick = { mode = ReadingDirection.LTR },
                                    label = { Text(ltrLabel) }
                                )
                            }
                            Text(
                                text = pageLabelProvider(visiblePage + 1, totalPages),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        if (totalPages > 1) {
                            Slider(
                                value = visiblePage.toFloat(),
                                onValueChange = { raw ->
                                    val idx = raw.roundToInt().coerceIn(0, totalPages - 1)
                                    scope.launch {
                                        if (mode == ReadingDirection.VERTICAL_STRIP) {
                                            listState.scrollToItem(idx)
                                        } else {
                                            pagerState.scrollToPage(idx)
                                        }
                                    }
                                },
                                valueRange = 0f..(totalPages - 1).toFloat()
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> CircularProgressIndicator()
                errorText != null -> Text(
                    text = errorText ?: errorLabel,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(24.dp)
                )
                totalPages == 0 -> Text(text = errorLabel, color = Color.White)
                mode == ReadingDirection.VERTICAL_STRIP -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        itemsIndexed(models) { idx, model ->
                            AsyncImage(
                                model = model,
                                contentDescription = pageLabelProvider(idx + 1, totalPages),
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                else -> {
                    val dir = if (mode == ReadingDirection.RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
                    CompositionLocalProvider(LocalLayoutDirection provides dir) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { idx ->
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                AsyncImage(
                                    model = models[idx],
                                    contentDescription = pageLabelProvider(idx + 1, totalPages),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
