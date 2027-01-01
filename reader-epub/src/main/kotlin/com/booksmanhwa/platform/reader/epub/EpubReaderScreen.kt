package com.booksmanhwa.platform.reader.epub

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class ReaderPaperTheme(val bg: Color, val fg: Color, val label: String) {
    PAPER(Color(0xFFFAF6EE), Color(0xFF231F1B), "Light"),
    SEPIA(Color(0xFFF1E6CF), Color(0xFF3A2D1F), "Sepia"),
    DARK(Color(0xFF17181B), Color(0xFFE7E2D8), "Dark"),
    AMOLED(Color(0xFF000000), Color(0xFFDCD6C9), "AMOLED")
}

/**
 * Real offline EPUB and online sanitized-text reader in pure Jetpack Compose.
 * Supports Arabic RTL/English LTR per chapter, TOC bottom sheet, font size, line height,
 * paper/sepia/dark/AMOLED themes, and reading progress persistence callbacks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubOrTextReaderScreen(
    title: String,
    sourcePathOrUri: String? = null,
    inlinePlainText: String? = null,
    inlineIsRtl: Boolean = false,
    initialChapterIndex: Int = 0,
    initialFontSizeSp: Float = 18f,
    initialLineHeight: Float = 1.55f,
    onFontSizeChanged: (Float) -> Unit = {},
    onLineHeightChanged: (Float) -> Unit = {},
    onProgressChanged: (chapterIndex: Int, totalChapters: Int) -> Unit,
    onBack: () -> Unit,
    tocTitle: String = "Chapters",
    typographyTitle: String = "Reading appearance",
    errorLabel: String = "Unable to open book"
) {
    val context = LocalContext.current
    var book by remember(sourcePathOrUri, inlinePlainText) { mutableStateOf<ParsedEpubBook?>(null) }
    var isLoading by remember(sourcePathOrUri, inlinePlainText) { mutableStateOf(true) }
    var errorText by remember(sourcePathOrUri, inlinePlainText) { mutableStateOf<String?>(null) }
    var chapterIndex by remember(sourcePathOrUri, inlinePlainText) { mutableIntStateOf(initialChapterIndex.coerceAtLeast(0)) }

    var showToc by remember { mutableStateOf(false) }
    var showStyleSheet by remember { mutableStateOf(false) }
    var fontSizeSp by remember(initialFontSizeSp) { mutableFloatStateOf(initialFontSizeSp.coerceIn(14f, 30f)) }
    var lineHeightMult by remember(initialLineHeight) { mutableFloatStateOf(initialLineHeight.coerceIn(1.2f, 2.2f)) }
    var paperTheme by remember { mutableStateOf(ReaderPaperTheme.PAPER) }

    LaunchedEffect(sourcePathOrUri, inlinePlainText) {
        isLoading = true
        errorText = null
        if (!inlinePlainText.isNullOrBlank()) {
            book = ParsedEpubBook(
                title = title,
                author = null,
                languageTag = if (inlineIsRtl) "ar" else "en",
                isRtl = inlineIsRtl,
                chapters = listOf(EpubChapter("inline_1", title, inlinePlainText, inlineIsRtl))
            )
            chapterIndex = 0
        } else if (!sourcePathOrUri.isNullOrBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    if (sourcePathOrUri.startsWith("content://")) {
                        context.contentResolver.openInputStream(Uri.parse(sourcePathOrUri))?.use { stream ->
                            EpubBookParser.parseFromBytes(stream.readBytes()).getOrThrow()
                        } ?: error("Cannot open EPUB URI")
                    } else {
                        EpubBookParser.parseFromFile(File(sourcePathOrUri)).getOrThrow()
                    }
                }
            }
            loaded.fold(
                onSuccess = { parsed ->
                    book = parsed
                    chapterIndex = initialChapterIndex.coerceIn(0, (parsed.chapters.size - 1).coerceAtLeast(0))
                },
                onFailure = { e -> errorText = e.message ?: errorLabel }
            )
        } else {
            errorText = errorLabel
        }
        isLoading = false
    }

    val activeBook = book
    val activeChapter = activeBook?.chapters?.getOrNull(chapterIndex)
    val scrollState = rememberScrollState()

    LaunchedEffect(activeBook, chapterIndex) {
        if (activeBook != null && activeBook.chapters.isNotEmpty()) {
            scrollState.scrollTo(0)
            onProgressChanged(chapterIndex, activeBook.chapters.size)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(activeChapter?.title ?: title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if ((activeBook?.chapters?.size ?: 0) > 1) {
                        IconButton(onClick = { showToc = true }) {
                            Icon(Icons.AutoMirrored.Rounded.List, contentDescription = tocTitle)
                        }
                    }
                    IconButton(onClick = { showStyleSheet = true }) {
                        Icon(Icons.Rounded.TextFields, contentDescription = typographyTitle)
                    }
                }
            )
        },
        bottomBar = {
            if (activeBook != null && activeBook.chapters.size > 1) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            enabled = chapterIndex > 0,
                            onClick = { chapterIndex = (chapterIndex - 1).coerceAtLeast(0) }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null)
                        }
                        Text(
                            text = "${chapterIndex + 1} / ${activeBook.chapters.size}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        IconButton(
                            enabled = chapterIndex < activeBook.chapters.lastIndex,
                            onClick = { chapterIndex = (chapterIndex + 1).coerceAtMost(activeBook.chapters.lastIndex) }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null)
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
                .background(paperTheme.bg),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> CircularProgressIndicator()
                errorText != null -> Text(
                    text = errorText ?: errorLabel,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(24.dp)
                )
                activeChapter != null -> {
                    val dir = if (activeChapter.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                    CompositionLocalProvider(LocalLayoutDirection provides dir) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(horizontal = 22.dp, vertical = 20.dp)
                        ) {
                            Text(
                                text = activeChapter.title,
                                color = paperTheme.fg,
                                fontSize = (fontSizeSp + 4f).sp,
                                lineHeight = ((fontSizeSp + 4f) * 1.35f).sp,
                                fontFamily = FontFamily.Serif
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = activeChapter.plainText,
                                color = paperTheme.fg,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * lineHeightMult).sp,
                                fontFamily = FontFamily.Serif
                            )
                            Spacer(modifier = Modifier.height(48.dp))
                        }
                    }
                }
            }
        }
    }

    if (showToc && activeBook != null) {
        ModalBottomSheet(onDismissRequest = { showToc = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    text = tocTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider()
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    itemsIndexed(activeBook.chapters) { idx, ch ->
                        Text(
                            text = "${idx + 1}. ${ch.title}",
                            color = if (idx == chapterIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    chapterIndex = idx
                                    showToc = false
                                }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }
    }

    if (showStyleSheet) {
        ModalBottomSheet(onDismissRequest = { showStyleSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(text = typographyTitle, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderPaperTheme.entries.forEach { t ->
                        FilterChip(
                            selected = paperTheme == t,
                            onClick = { paperTheme = t },
                            label = { Text(t.label) }
                        )
                    }
                }
                Text("Font size: ${fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = fontSizeSp,
                    onValueChange = { fontSizeSp = it },
                    onValueChangeFinished = { onFontSizeChanged(fontSizeSp) },
                    valueRange = 14f..30f
                )
                Text("Line spacing: ${"%.2f".format(lineHeightMult)}×", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = lineHeightMult,
                    onValueChange = { lineHeightMult = it },
                    onValueChangeFinished = { onLineHeightChanged(lineHeightMult) },
                    valueRange = 1.2f..2.2f
                )
            }
        }
    }
}
