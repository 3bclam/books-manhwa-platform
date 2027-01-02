package com.booksmanhwa.platform.reader.epub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.booksmanhwa.platform.core.model.ReaderTextAnchor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class ReaderPaperTheme(val bg: Color, val fg: Color, val label: String) {
    PAPER(Color(0xFFFAF6EE), Color(0xFF231F1B), "Light"),
    SEPIA(Color(0xFFF1E6CF), Color(0xFF3A2D1F), "Sepia"),
    DARK(Color(0xFF17181B), Color(0xFFE7E2D8), "Dark"),
    AMOLED(Color(0xFF000000), Color(0xFFDCD6C9), "AMOLED")
}

private const val MENU_ID_QUOTE = 9101
private const val MENU_ID_TRANSLATE = 9102
private const val MENU_ID_NOTE = 9103

/**
 * Real offline EPUB and online sanitized-text reader with native ReadEra-inspired contextual
 * text selection toolbar (Quotes · Translate · Note), RTL/LTR support, saved highlight spans,
 * anchor restoration, TOC bottom sheet, typography controls, and consent-gated translation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubOrTextReaderScreen(
    title: String,
    sourcePathOrUri: String? = null,
    inlinePlainText: String? = null,
    inlineIsRtl: Boolean = false,
    initialChapterIndex: Int = 0,
    initialAnchorOffset: Int = 0,
    initialFontSizeSp: Float = 18f,
    initialLineHeight: Float = 1.55f,
    highlights: List<ReaderHighlightRange> = emptyList(),
    translationController: ReaderTranslationController? = null,
    onSaveQuote: (ReaderSelectionAction) -> Unit = {},
    onSaveNote: (ReaderSelectionAction, String) -> Unit = { _, _ -> },
    onFontSizeChanged: (Float) -> Unit = {},
    onLineHeightChanged: (Float) -> Unit = {},
    onProgressChanged: (chapterIndex: Int, totalChapters: Int) -> Unit,
    onBack: () -> Unit,
    tocTitle: String = "Chapters",
    typographyTitle: String = "Reading appearance",
    errorLabel: String = "Unable to open book",
    quotesLabel: String = "Quotes",
    translateLabel: String = "Translate",
    noteLabel: String = "Note",
    saveLabel: String = "Save",
    cancelLabel: String = "Cancel"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var book by remember(sourcePathOrUri, inlinePlainText) { mutableStateOf<ParsedEpubBook?>(null) }
    var isLoading by remember(sourcePathOrUri, inlinePlainText) { mutableStateOf(true) }
    var errorText by remember(sourcePathOrUri, inlinePlainText) { mutableStateOf<String?>(null) }
    var chapterIndex by remember(sourcePathOrUri, inlinePlainText) { mutableIntStateOf(initialChapterIndex.coerceAtLeast(0)) }

    var showToc by remember { mutableStateOf(false) }
    var showStyleSheet by remember { mutableStateOf(false) }
    var fontSizeSp by remember(initialFontSizeSp) { mutableFloatStateOf(initialFontSizeSp.coerceIn(14f, 30f)) }
    var lineHeightMult by remember(initialLineHeight) { mutableFloatStateOf(initialLineHeight.coerceIn(1.2f, 2.2f)) }
    var paperTheme by remember { mutableStateOf(ReaderPaperTheme.PAPER) }

    var pendingNoteSelection by remember { mutableStateOf<ReaderSelectionAction?>(null) }
    var noteDraft by remember { mutableStateOf("") }

    var showTranslateSheet by remember { mutableStateOf(false) }
    var translationState by remember { mutableStateOf(ReaderTranslationState()) }
    var consumedInitialAnchor by remember(sourcePathOrUri, inlinePlainText, initialAnchorOffset) { mutableStateOf(false) }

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
    var bodyTextViewRef by remember { mutableStateOf<TextView?>(null) }

    LaunchedEffect(activeBook, chapterIndex, bodyTextViewRef) {
        if (activeBook != null && activeBook.chapters.isNotEmpty()) {
            if (!consumedInitialAnchor && initialAnchorOffset > 0 && chapterIndex == initialChapterIndex) {
                val tv = bodyTextViewRef
                if (tv != null) {
                    tv.post {
                        val layout = tv.layout
                        if (layout != null) {
                            val clamped = initialAnchorOffset.coerceIn(0, tv.text.length)
                            val line = layout.getLineForOffset(clamped)
                            val targetY = (layout.getLineTop(line) - 120).coerceAtLeast(0)
                            scope.launch { scrollState.scrollTo(targetY) }
                            consumedInitialAnchor = true
                        }
                    }
                }
            } else if (!consumedInitialAnchor && initialAnchorOffset == 0) {
                scrollState.scrollTo(0)
                consumedInitialAnchor = true
            }
            onProgressChanged(chapterIndex, activeBook.chapters.size)
        }
    }

    val openTranslateFor: (ReaderSelectionAction) -> Unit = { selection ->
        val src = translationController?.detectLanguage(selection.selectedText)
            ?: if (selection.isRtl) "ar" else "en"
        val tgt = if (src == "ar") "en" else "ar"
        translationState = ReaderTranslationState(
            sourceText = selection.selectedText,
            sourceLang = src,
            targetLang = tgt,
            isOfflineModelReady = false,
            isTranslating = false,
            result = null,
            errorMessage = null
        )
        showTranslateSheet = true
        if (translationController != null) {
            scope.launch {
                val ready = translationController.isOfflineModelDownloaded(src, tgt)
                translationState = translationState.copy(isOfflineModelReady = ready)
                if (ready) {
                    translationState = translationState.copy(isTranslating = true, errorMessage = null)
                    val res = translationController.translateOffline(selection.selectedText, src, tgt)
                    translationState = res.fold(
                        onSuccess = { translationState.copy(isTranslating = false, result = it) },
                        onFailure = { translationState.copy(isTranslating = false, errorMessage = it.message) }
                    )
                }
            }
        }
    }

    val chapterHighlights = remember(highlights, chapterIndex) {
        highlights.filter { it.chapterIndex == chapterIndex }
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
                            SelectableReaderTextView(
                                text = activeChapter.plainText,
                                isRtl = activeChapter.isRtl,
                                textColor = paperTheme.fg,
                                fontSizeSp = fontSizeSp,
                                lineHeightMult = lineHeightMult,
                                highlights = chapterHighlights,
                                quotesLabel = quotesLabel,
                                translateLabel = translateLabel,
                                noteLabel = noteLabel,
                                onViewReady = { bodyTextViewRef = it },
                                onAction = { actionKind, selected, start, end ->
                                    val payload = ReaderSelectionAction(
                                        selectedText = selected,
                                        chapterIndex = chapterIndex,
                                        chapterTitle = activeChapter.title,
                                        anchor = ReaderTextAnchor(
                                            chapterIndex = chapterIndex,
                                            startOffset = start,
                                            endOffset = end,
                                            pageIndex = 0,
                                            snippet = selected.take(120)
                                        ),
                                        isRtl = activeChapter.isRtl
                                    )
                                    when (actionKind) {
                                        MENU_ID_QUOTE -> onSaveQuote(payload)
                                        MENU_ID_TRANSLATE -> openTranslateFor(payload)
                                        MENU_ID_NOTE -> {
                                            noteDraft = ""
                                            pendingNoteSelection = payload
                                        }
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.height(64.dp))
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

    pendingNoteSelection?.let { selection ->
        ModalBottomSheet(onDismissRequest = { pendingNoteSelection = null }) {
            val dir = if (selection.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(text = noteLabel, style = MaterialTheme.typography.titleLarge)
                CompositionLocalProvider(LocalLayoutDirection provides dir) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = selection.selectedText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    label = { Text("Your thought, explanation, or reminder") }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    TextButton(onClick = { pendingNoteSelection = null }) {
                        Text(cancelLabel)
                    }
                    Button(
                        enabled = noteDraft.trim().isNotEmpty(),
                        onClick = {
                            onSaveNote(selection, noteDraft.trim())
                            pendingNoteSelection = null
                        }
                    ) {
                        Text(saveLabel)
                    }
                }
            }
        }
    }

    if (showTranslateSheet) {
        ReaderTranslateBottomSheet(
            state = translationState,
            translateLabel = translateLabel,
            controller = translationController,
            onSwapLanguages = {
                val newSrc = translationState.targetLang
                val newTgt = translationState.sourceLang
                translationState = translationState.copy(
                    sourceLang = newSrc,
                    targetLang = newTgt,
                    result = null,
                    errorMessage = null,
                    isOfflineModelReady = false
                )
                if (translationController != null) {
                    scope.launch {
                        val ready = translationController.isOfflineModelDownloaded(newSrc, newTgt)
                        translationState = translationState.copy(isOfflineModelReady = ready)
                        if (ready) {
                            translationState = translationState.copy(isTranslating = true)
                            val res = translationController.translateOffline(translationState.sourceText, newSrc, newTgt)
                            translationState = res.fold(
                                onSuccess = { translationState.copy(isTranslating = false, result = it) },
                                onFailure = { translationState.copy(isTranslating = false, errorMessage = it.message) }
                            )
                        }
                    }
                }
            },
            onDownloadOfflineModel = {
                val ctrl = translationController ?: return@ReaderTranslateBottomSheet
                translationState = translationState.copy(isDownloadingModel = true, errorMessage = null)
                scope.launch {
                    val dl = ctrl.downloadOfflineModel(translationState.sourceLang, translationState.targetLang)
                    if (dl.isSuccess) {
                        translationState = translationState.copy(
                            isDownloadingModel = false,
                            isOfflineModelReady = true,
                            isTranslating = true
                        )
                        val tr = ctrl.translateOffline(
                            translationState.sourceText,
                            translationState.sourceLang,
                            translationState.targetLang
                        )
                        translationState = tr.fold(
                            onSuccess = { translationState.copy(isTranslating = false, result = it) },
                            onFailure = { translationState.copy(isTranslating = false, errorMessage = it.message) }
                        )
                    } else {
                        translationState = translationState.copy(
                            isDownloadingModel = false,
                            errorMessage = dl.exceptionOrNull()?.message ?: "Offline model download failed"
                        )
                    }
                }
            },
            onConsentOnlineTranslate = {
                val ctrl = translationController ?: return@ReaderTranslateBottomSheet
                translationState = translationState.copy(
                    consentGrantedForOnline = true,
                    isTranslating = true,
                    errorMessage = null
                )
                scope.launch {
                    val tr = ctrl.translateOnlineWithConsent(
                        translationState.sourceText,
                        translationState.sourceLang,
                        translationState.targetLang
                    )
                    translationState = tr.fold(
                        onSuccess = { translationState.copy(isTranslating = false, result = it) },
                        onFailure = { translationState.copy(isTranslating = false, errorMessage = it.message) }
                    )
                }
            },
            onCopyText = { textToCopy ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Translation", textToCopy))
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showTranslateSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderTranslateBottomSheet(
    state: ReaderTranslationState,
    translateLabel: String = "Translate",
    controller: ReaderTranslationController?,
    onSwapLanguages: () -> Unit,
    onDownloadOfflineModel: () -> Unit,
    onConsentOnlineTranslate: () -> Unit,
    onCopyText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Translate, contentDescription = null)
                    Text(text = translateLabel, style = MaterialTheme.typography.titleLarge)
                }
                OutlinedButton(onClick = onSwapLanguages) {
                    Text(state.sourceLang.uppercase())
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.padding(horizontal = 4.dp).size(18.dp))
                    Text(state.targetLang.uppercase())
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                val srcDir = if (state.sourceLang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                CompositionLocalProvider(LocalLayoutDirection provides srcDir) {
                    Text(
                        text = state.sourceText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            when {
                state.isTranslating || state.isDownloadingModel -> Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = if (state.isDownloadingModel) "Downloading on-device language model…" else "Translating…",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                state.result != null -> {
                    val tr = state.result
                    val tgtDir = if (tr.targetLanguage == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompositionLocalProvider(LocalLayoutDirection provides tgtDir) {
                                Text(text = tr.translatedText, style = MaterialTheme.typography.bodyLarge)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (tr.isOffline) "On-device offline · ${tr.providerLabel}" else tr.providerLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = { onCopyText(tr.translatedText) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy")
                                }
                            }
                        }
                    }
                }
                controller != null && !state.isOfflineModelReady -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Offline ${state.sourceLang.uppercase()} ↔ ${state.targetLang.uppercase()} model is not downloaded yet (~30 MB one-time download, free, no API key). Download it for private offline translation, or consent to send only this passage to MyMemory over HTTPS.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onDownloadOfflineModel, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Download offline model (~30 MB)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(onClick = onConsentOnlineTranslate, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Translate online (MyMemory)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            state.errorMessage?.let { err ->
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (controller != null && !state.consentGrantedForOnline) {
                    OutlinedButton(onClick = onConsentOnlineTranslate) {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Consent & translate online (MyMemory)")
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableReaderTextView(
    text: String,
    isRtl: Boolean,
    textColor: Color,
    fontSizeSp: Float,
    lineHeightMult: Float,
    highlights: List<ReaderHighlightRange>,
    quotesLabel: String,
    translateLabel: String,
    noteLabel: String,
    onViewReady: (TextView) -> Unit,
    onAction: (actionId: Int, selectedText: String, start: Int, end: Int) -> Unit
) {
    val quoteBg = Color(0x45D49B3D).toArgb()
    val noteBg = Color(0x45389186).toArgb()

    val spannable = remember(text, highlights) {
        SpannableStringBuilder(text).apply {
            highlights.forEach { hl ->
                val s = hl.startOffset.coerceIn(0, length)
                val e = hl.endOffset.coerceIn(s, length)
                if (e > s) {
                    setSpan(
                        BackgroundColorSpan(if (hl.isNote) noteBg else quoteBg),
                        s,
                        e,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { ctx ->
            TextView(ctx).apply {
                setTextIsSelectable(true)
                typeface = Typeface.SERIF
                isLongClickable = true
                setTextColor(textColor.toArgb())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
                setLineSpacing(0f, lineHeightMult)
                textDirection = if (isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                onViewReady(this)
            }
        },
        update = { tv ->
            val currentStart = tv.selectionStart
            val currentEnd = tv.selectionEnd
            if (tv.text.toString() != text || tv.text !is Spanned) {
                tv.setText(spannable, TextView.BufferType.SPANNABLE)
                if (currentStart >= 0 && currentEnd > currentStart && currentEnd <= spannable.length) {
                    android.text.Selection.setSelection(tv.text as android.text.Spannable, currentStart, currentEnd)
                }
            } else {
                // Refresh highlight spans without losing active selection
                val sp = tv.text as? android.text.Spannable
                if (sp != null) {
                    sp.getSpans(0, sp.length, BackgroundColorSpan::class.java).forEach { sp.removeSpan(it) }
                    highlights.forEach { hl ->
                        val s = hl.startOffset.coerceIn(0, sp.length)
                        val e = hl.endOffset.coerceIn(s, sp.length)
                        if (e > s) {
                            sp.setSpan(
                                BackgroundColorSpan(if (hl.isNote) noteBg else quoteBg),
                                s,
                                e,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                        }
                    }
                }
            }
            tv.setTextColor(textColor.toArgb())
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
            tv.setLineSpacing(0f, lineHeightMult)
            tv.textDirection = if (isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR

            val callback = object : ActionMode.Callback2() {
                override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                    menu.add(Menu.NONE, MENU_ID_QUOTE, 0, quotesLabel)
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                    menu.add(Menu.NONE, MENU_ID_TRANSLATE, 1, translateLabel)
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                    menu.add(Menu.NONE, MENU_ID_NOTE, 2, noteLabel)
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                    return true
                }

                override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

                override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                    if (item.itemId == MENU_ID_QUOTE || item.itemId == MENU_ID_TRANSLATE || item.itemId == MENU_ID_NOTE) {
                        val s = tv.selectionStart.coerceAtLeast(0)
                        val e = tv.selectionEnd.coerceAtLeast(s)
                        val selected = if (e > s && e <= tv.text.length) {
                            tv.text.subSequence(s, e).toString().trim()
                        } else ""
                        if (selected.isNotEmpty()) {
                            onAction(item.itemId, selected, s, e)
                        }
                        mode.finish()
                        return true
                    }
                    return false
                }

                override fun onDestroyActionMode(mode: ActionMode) = Unit
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                tv.customSelectionActionModeCallback = callback
            }
            onViewReady(tv)
        }
    )
}
