package com.booksmanhwa.platform.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Offline PDF reader backed by Android's platform [PdfRenderer].
 * Note: Platform `PdfRenderer` on API < 35 renders raster bitmaps without a text-selection layer.
 * Provides an honest page-anchored Quote / Note / Translate sheet rather than simulated selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    title: String,
    sourcePathOrUri: String,
    initialPageIndex: Int = 0,
    onSavePageQuote: ((pageIndex: Int, text: String) -> Unit)? = null,
    onSavePageNote: ((pageIndex: Int, passage: String, note: String) -> Unit)? = null,
    onRequestTranslate: ((text: String) -> Unit)? = null,
    onProgressChanged: (pageIndex: Int, totalPages: Int) -> Unit,
    onBack: () -> Unit,
    previousLabel: String = "Prev",
    nextLabel: String = "Next",
    invertLabel: String = "Invert",
    pageToolsLabel: String = "Page quotes & notes",
    pageLabelProvider: (current: Int, total: Int) -> String = { c, t -> "$c / $t" },
    errorLabel: String = "Unable to open PDF file"
) {
    val context = LocalContext.current
    val mutex = remember { Mutex() }

    var pfd by remember(sourcePathOrUri) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var renderer by remember(sourcePathOrUri) { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember(sourcePathOrUri) { mutableIntStateOf(0) }
    var currentPage by remember(sourcePathOrUri) { mutableIntStateOf(initialPageIndex.coerceAtLeast(0)) }
    var pageBitmap by remember(sourcePathOrUri) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(sourcePathOrUri) { mutableStateOf(true) }
    var errorMessage by remember(sourcePathOrUri) { mutableStateOf<String?>(null) }
    var invertColors by remember { mutableStateOf(false) }

    var showPageTools by remember { mutableStateOf(false) }
    var passageText by remember { mutableStateOf("") }
    var noteDraft by remember { mutableStateOf("") }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    DisposableEffect(sourcePathOrUri) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            renderer = null
            pfd = null
        }
    }

    LaunchedEffect(sourcePathOrUri) {
        isLoading = true
        errorMessage = null
        val opened = withContext(Dispatchers.IO) {
            runCatching { openPdfDescriptor(context, sourcePathOrUri) }
        }
        opened.fold(
            onSuccess = { descriptor ->
                try {
                    val pdf = PdfRenderer(descriptor)
                    if (pdf.pageCount <= 0) {
                        pdf.close()
                        descriptor.close()
                        errorMessage = errorLabel
                    } else {
                        pfd = descriptor
                        renderer = pdf
                        pageCount = pdf.pageCount
                        currentPage = initialPageIndex.coerceIn(0, pdf.pageCount - 1)
                    }
                } catch (e: Exception) {
                    runCatching { descriptor.close() }
                    errorMessage = e.message ?: errorLabel
                }
            },
            onFailure = { e ->
                errorMessage = e.message ?: errorLabel
            }
        )
        isLoading = false
    }

    LaunchedEffect(renderer, currentPage) {
        val activeRenderer = renderer ?: return@LaunchedEffect
        val total = pageCount
        if (total <= 0) return@LaunchedEffect
        val safeIndex = currentPage.coerceIn(0, total - 1)
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        val rendered = withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    activeRenderer.openPage(safeIndex).use { page ->
                        val targetWidth = 1440
                        val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val targetHeight = (targetWidth * aspect).roundToInt().coerceIn(200, 3200)
                        val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }.getOrNull()
            }
        }
        if (rendered != null) {
            pageBitmap = rendered
            onProgressChanged(safeIndex, total)
        } else {
            errorMessage = errorLabel
        }
    }

    val invertMatrix = remember {
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    if (onSavePageQuote != null || onSavePageNote != null || onRequestTranslate != null) {
                        IconButton(onClick = { showPageTools = true }) {
                            Icon(Icons.Rounded.EditNote, contentDescription = pageToolsLabel)
                        }
                    }
                    IconButton(onClick = { invertColors = !invertColors }) {
                        Icon(
                            Icons.Rounded.Contrast,
                            contentDescription = invertLabel,
                            tint = if (invertColors) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (pageCount > 0) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                enabled = currentPage > 0,
                                onClick = { currentPage = (currentPage - 1).coerceAtLeast(0) }
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = previousLabel)
                            }
                            Text(
                                text = pageLabelProvider(currentPage + 1, pageCount),
                                style = MaterialTheme.typography.labelLarge
                            )
                            IconButton(
                                enabled = currentPage < pageCount - 1,
                                onClick = { currentPage = (currentPage + 1).coerceAtMost(pageCount - 1) }
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = nextLabel)
                            }
                        }
                        if (pageCount > 1) {
                            Slider(
                                value = currentPage.toFloat(),
                                onValueChange = { currentPage = it.roundToInt().coerceIn(0, pageCount - 1) },
                                valueRange = 0f..(pageCount - 1).toFloat()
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
                .background(if (invertColors) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> CircularProgressIndicator()
                errorMessage != null -> Text(
                    text = errorMessage ?: errorLabel,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(24.dp)
                )
                pageBitmap != null -> {
                    Image(
                        bitmap = pageBitmap!!.asImageBitmap(),
                        contentDescription = pageLabelProvider(currentPage + 1, pageCount),
                        contentScale = ContentScale.Fit,
                        colorFilter = if (invertColors) ColorFilter.colorMatrix(invertMatrix) else null,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(currentPage) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    scale = newScale
                                    if (newScale > 1f) {
                                        offsetX += pan.x
                                        offsetY += pan.y
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
            }
        }
    }

    if (showPageTools) {
        ModalBottomSheet(onDismissRequest = { showPageTools = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "$pageToolsLabel · ${pageLabelProvider(currentPage + 1, pageCount.coerceAtLeast(1))}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Android's PdfRenderer renders pages as bitmaps without a text-selection layer on API < 35. Type or paste a passage from this page to save a Quote, add a Note, or Translate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passageText,
                    onValueChange = { passageText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    label = { Text("Selected passage / quote") }
                )
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    label = { Text("Optional personal note") }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onSavePageQuote != null) {
                        OutlinedButton(
                            enabled = passageText.trim().isNotEmpty(),
                            onClick = {
                                onSavePageQuote(currentPage, passageText.trim())
                                passageText = ""
                                showPageTools = false
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FormatQuote, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Quote", maxLines = 1)
                        }
                    }
                    if (onRequestTranslate != null) {
                        OutlinedButton(
                            enabled = passageText.trim().isNotEmpty(),
                            onClick = {
                                val text = passageText.trim()
                                showPageTools = false
                                onRequestTranslate(text)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Translate, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Translate", maxLines = 1)
                        }
                    }
                    if (onSavePageNote != null) {
                        Button(
                            enabled = noteDraft.trim().isNotEmpty(),
                            onClick = {
                                onSavePageNote(currentPage, passageText.trim(), noteDraft.trim())
                                passageText = ""
                                noteDraft = ""
                                showPageTools = false
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Note", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private fun openPdfDescriptor(context: Context, sourcePathOrUri: String): ParcelFileDescriptor {
    return if (sourcePathOrUri.startsWith("content://") || sourcePathOrUri.startsWith("file://")) {
        context.contentResolver.openFileDescriptor(Uri.parse(sourcePathOrUri), "r")
            ?: throw IllegalStateException("Cannot open PDF URI")
    } else {
        val file = File(sourcePathOrUri)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
