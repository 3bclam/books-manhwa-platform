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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
 * Real offline PDF reader backed by Android's platform [PdfRenderer].
 * Supports local files and Storage Access Framework (`content://`) URIs, pinch-zoom/pan,
 * inverted dark-reading mode, page scrubbing, and reading progress persistence callbacks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    title: String,
    sourcePathOrUri: String,
    initialPageIndex: Int = 0,
    onProgressChanged: (pageIndex: Int, totalPages: Int) -> Unit,
    onBack: () -> Unit,
    previousLabel: String = "Prev",
    nextLabel: String = "Next",
    invertLabel: String = "Invert",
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
