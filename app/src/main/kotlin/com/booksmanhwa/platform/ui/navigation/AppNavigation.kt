package com.booksmanhwa.platform.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.reader.comics.ComicReaderScreen
import com.booksmanhwa.platform.reader.epub.EpubOrTextReaderScreen
import com.booksmanhwa.platform.reader.epub.ReaderTranslateBottomSheet
import com.booksmanhwa.platform.reader.epub.ReaderTranslationState
import com.booksmanhwa.platform.reader.pdf.PdfReaderScreen
import com.booksmanhwa.platform.ui.AppUiState
import com.booksmanhwa.platform.ui.AppViewModel
import com.booksmanhwa.platform.ui.ReaderLaunchSpec
import com.booksmanhwa.platform.ui.asLocalizedString
import com.booksmanhwa.platform.ui.screens.CatalogBookDetailsScreen
import com.booksmanhwa.platform.ui.screens.DetailsScreen
import com.booksmanhwa.platform.ui.screens.DiscoverScreen
import com.booksmanhwa.platform.ui.screens.DownloadsScreen
import com.booksmanhwa.platform.ui.screens.ExtensionsScreen
import com.booksmanhwa.platform.ui.screens.HighlightsScreen
import com.booksmanhwa.platform.ui.screens.HomeScreen
import com.booksmanhwa.platform.ui.screens.LibraryScreen
import com.booksmanhwa.platform.ui.screens.RepositoriesScreen
import com.booksmanhwa.platform.ui.screens.SettingsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object DiscoverRoute

@Serializable
data object LibraryRoute

@Serializable
data object DownloadsRoute

@Serializable
data object SettingsRoute

@Serializable
data object RepositoriesRoute

@Serializable
data object ExtensionsRoute

@Serializable
data object HighlightsRoute

@Serializable
data object CatalogBookDetailsRoute

@Serializable
data class DetailsRoute(val extensionId: String, val externalId: String)

@Serializable
data object ReaderRoute

private data class TopDestination(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val matches: (androidx.navigation.NavDestination?) -> Boolean
)

@Composable
fun BooksManhwaAppRoot(
    viewModel: AppViewModel,
    uiState: AppUiState
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }

    val resolvedTransientMessage = uiState.transientMessage?.asLocalizedString()
    LaunchedEffect(uiState.transientMessage, resolvedTransientMessage) {
        val msg = resolvedTransientMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeTransientMessage()
    }

    val topDestinations = remember {
        listOf(
            TopDestination(
                route = HomeRoute,
                labelRes = R.string.nav_home,
                selectedIcon = Icons.Rounded.Home,
                unselectedIcon = Icons.Outlined.Home,
                matches = { it?.hasRoute<HomeRoute>() == true }
            ),
            TopDestination(
                route = DiscoverRoute,
                labelRes = R.string.nav_discover,
                selectedIcon = Icons.Rounded.Explore,
                unselectedIcon = Icons.Outlined.Explore,
                matches = { it?.hasRoute<DiscoverRoute>() == true }
            ),
            TopDestination(
                route = LibraryRoute,
                labelRes = R.string.nav_library,
                selectedIcon = Icons.AutoMirrored.Rounded.LibraryBooks,
                unselectedIcon = Icons.AutoMirrored.Outlined.LibraryBooks,
                matches = { it?.hasRoute<LibraryRoute>() == true }
            ),
            TopDestination(
                route = DownloadsRoute,
                labelRes = R.string.nav_downloads,
                selectedIcon = Icons.Rounded.Download,
                unselectedIcon = Icons.Outlined.Download,
                matches = { it?.hasRoute<DownloadsRoute>() == true }
            ),
            TopDestination(
                route = SettingsRoute,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Rounded.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                matches = {
                    it?.hasRoute<SettingsRoute>() == true ||
                        it?.hasRoute<RepositoriesRoute>() == true ||
                        it?.hasRoute<ExtensionsRoute>() == true
                }
            )
        )
    }

    val navigateTop: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val showChrome = currentDestination?.let { dest ->
        !dest.hasRoute<RepositoriesRoute>() &&
            !dest.hasRoute<ExtensionsRoute>() &&
            !dest.hasRoute<HighlightsRoute>() &&
            !dest.hasRoute<CatalogBookDetailsRoute>() &&
            !dest.hasRoute<DetailsRoute>() &&
            !dest.hasRoute<ReaderRoute>()
    } ?: true

    val unsupportedMsg = stringResource(R.string.library_unsupported_file)
    val downloadQueuedMsg = stringResource(R.string.details_download_queued)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showChrome && !useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        topDestinations.forEach { dest ->
                            val selected = dest.matches(currentDestination)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(text = stringResource(dest.labelRes), maxLines = 1) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (showChrome && useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        topDestinations.forEach { dest ->
                            val selected = dest.matches(currentDestination)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(text = stringResource(dest.labelRes), maxLines = 1) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    enterTransition = { fadeIn(tween(180)) },
                    exitTransition = { fadeOut(tween(140)) }
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            uiState = uiState,
                            onSearchClick = {
                                viewModel.onDiscoverTabSelected(1)
                                viewModel.onDiscoverCategorySelected(null)
                                navigateTop(DiscoverRoute)
                            },
                            onOpenLibraryCatalog = {
                                viewModel.onDiscoverTabSelected(0)
                                navigateTop(DiscoverRoute)
                            },
                            onOpenHighlights = { navController.navigate(HighlightsRoute) },
                            onCategoryClick = { type: ContentType ->
                                viewModel.onDiscoverTabSelected(if (type == ContentType.BOOK) 0 else 1)
                                viewModel.onDiscoverCategorySelected(type)
                                navigateTop(DiscoverRoute)
                            },
                            onLibraryItemClick = { item ->
                                viewModel.openLibraryItem(
                                    item = item,
                                    onOpenReader = { navController.navigate(ReaderRoute) },
                                    onOpenDetails = { extId, id ->
                                        viewModel.loadWorkDetails(extId, id)
                                        navController.navigate(DetailsRoute(extId, id))
                                    }
                                )
                            },
                            onOpenRepositories = { navController.navigate(RepositoriesRoute) }
                        )
                    }
                    composable<DiscoverRoute> {
                        DiscoverScreen(
                            uiState = uiState,
                            onTabSelected = viewModel::onDiscoverTabSelected,
                            onOpenLibQueryChange = viewModel::onOpenLibraryQueryChanged,
                            onOpenLibSearch = { viewModel.searchOpenLibrary(it) },
                            onOpenLibCategorySelected = viewModel::onOpenLibraryCategorySelected,
                            onOpenLibLanguageSelected = viewModel::onOpenLibraryLanguageSelected,
                            onOpenLibLoadMore = viewModel::loadMoreOpenLibrary,
                            onOpenLibBookClick = { book ->
                                viewModel.openCatalogBookDetails(book)
                                navController.navigate(CatalogBookDetailsRoute)
                            },
                            onQueryChange = viewModel::onSearchQueryChanged,
                            onSubmitSearch = { viewModel.submitSearch(it) },
                            onCategorySelected = viewModel::onDiscoverCategorySelected,
                            onLanguageSelected = viewModel::onDiscoverLanguageSelected,
                            onSortSelected = viewModel::onDiscoverSortSelected,
                            onDeleteHistory = viewModel::deleteSearchHistoryItem,
                            onClearHistory = { viewModel.clearSearchHistory() },
                            onResultClick = { result ->
                                viewModel.loadWorkDetails(result.extensionId, result.externalId)
                                navController.navigate(DetailsRoute(result.extensionId, result.externalId))
                            },
                            onOpenRepositories = { navController.navigate(RepositoriesRoute) },
                            onOpenExtensions = { navController.navigate(ExtensionsRoute) }
                        )
                    }
                    composable<LibraryRoute> {
                        LibraryScreen(
                            uiState = uiState,
                            onFilterSelected = viewModel::onLibraryFilterSelected,
                            onCreateCollection = viewModel::createCollection,
                            onDeleteCollection = viewModel::deleteCollection,
                            onOpenDiscover = {
                                viewModel.onDiscoverTabSelected(0)
                                navigateTop(DiscoverRoute)
                            },
                            onOpenHighlights = { navController.navigate(HighlightsRoute) },
                            onImportLocalDocument = { uriStr ->
                                viewModel.importLocalDocument(
                                    context = context,
                                    uriString = uriStr,
                                    unsupportedMessage = unsupportedMsg,
                                    onOpenReader = { navController.navigate(ReaderRoute) }
                                )
                            },
                            onLibraryItemClick = { item ->
                                viewModel.openLibraryItem(
                                    item = item,
                                    onOpenReader = { navController.navigate(ReaderRoute) },
                                    onOpenDetails = { extId, id ->
                                        viewModel.loadWorkDetails(extId, id)
                                        navController.navigate(DetailsRoute(extId, id))
                                    }
                                )
                            },
                            onHistoryEntryClick = { entry ->
                                viewModel.openHighlightAnchor(
                                    itemId = entry.itemId,
                                    locatorJson = entry.locatorJson,
                                    fallbackTitle = entry.title,
                                    fallbackAuthor = entry.creator,
                                    onOpenReader = { navController.navigate(ReaderRoute) }
                                )
                            }
                        )
                    }
                    composable<HighlightsRoute> {
                        HighlightsScreen(
                            quotes = uiState.quotes,
                            notes = uiState.notes,
                            onBack = { navController.popBackStack() },
                            onOpenQuoteLocation = { q ->
                                viewModel.openHighlightAnchor(q.itemId, q.locatorJson, q.bookTitle, q.author) {
                                    navController.navigate(ReaderRoute)
                                }
                            },
                            onOpenNoteLocation = { n ->
                                viewModel.openHighlightAnchor(n.itemId, n.locatorJson, n.bookTitle, n.author) {
                                    navController.navigate(ReaderRoute)
                                }
                            },
                            onDeleteQuote = viewModel::deleteQuote,
                            onUpdateNote = viewModel::updateNote,
                            onDeleteNote = viewModel::deleteNote
                        )
                    }
                    composable<CatalogBookDetailsRoute> {
                        CatalogBookDetailsScreen(
                            state = uiState.catalogDetailsState,
                            onBack = { navController.popBackStack() },
                            onToggleLibrary = viewModel::toggleCatalogBookInLibrary,
                            onReadOnline = { book, edition ->
                                viewModel.openCatalogBookOnline(book, edition) {
                                    navController.navigate(ReaderRoute)
                                }
                            },
                            onDownloadEdition = { book, edition ->
                                viewModel.downloadCatalogEdition(book, edition, downloadQueuedMsg)
                            },
                            onOpenOffline = { dl ->
                                viewModel.openOfflineDownload(dl) {
                                    navController.navigate(ReaderRoute)
                                }
                            }
                        )
                    }
                    composable<DownloadsRoute> {
                        DownloadsScreen(
                            uiState = uiState,
                            onFilterSelected = viewModel::onDownloadFilterSelected,
                            onCancelDownload = viewModel::cancelDownload,
                            onRetryDownload = viewModel::retryDownload,
                            onDeleteDownload = viewModel::deleteDownload,
                            onOpenOffline = { dl ->
                                viewModel.openOfflineDownload(dl) {
                                    navController.navigate(ReaderRoute)
                                }
                            },
                            onRefreshStorage = viewModel::refreshStorageSnapshot
                        )
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            uiState = uiState,
                            onThemeSelected = viewModel::setThemeMode,
                            onDynamicColorChanged = viewModel::setDynamicColor,
                            onLanguageSelected = viewModel::setLanguage,
                            onWifiOnlyChanged = viewModel::setDownloadWifiOnly,
                            onAutoUpdateChanged = viewModel::setAutoUpdateExtensions,
                            onComicDirectionSelected = viewModel::setDefaultComicDirection,
                            onEpubFontSizeChanged = viewModel::setEpubFontSizeSp,
                            onEpubLineHeightChanged = viewModel::setEpubLineHeight,
                            onClearHistory = { msg -> viewModel.clearSearchHistory(msg) },
                            onOpenRepositories = { navController.navigate(RepositoriesRoute) },
                            onOpenExtensions = { navController.navigate(ExtensionsRoute) }
                        )
                    }
                    composable<RepositoriesRoute> {
                        RepositoriesScreen(
                            repositories = uiState.repositories,
                            pendingTrustPrompt = uiState.pendingTrustPrompt,
                            syncingRepoId = uiState.syncingRepoId,
                            onBack = { navController.popBackStack() },
                            onAddOfficialRepository = viewModel::addOfficialRepository,
                            onAddRepository = viewModel::addExternalRepository,
                            onSyncRepository = viewModel::syncRepository,
                            onConfirmTrust = viewModel::confirmTrustPendingRepository,
                            onDismissTrust = viewModel::dismissTrustPendingRepository,
                            onToggleEnabled = viewModel::setRepositoryEnabled,
                            onRemoveRepository = viewModel::removeRepository
                        )
                    }
                    composable<ExtensionsRoute> {
                        ExtensionsScreen(
                            extensions = uiState.extensions,
                            discoveredExtensions = uiState.discoveredExtensions,
                            installingExtensionId = uiState.installingExtensionId,
                            actionError = uiState.extensionActionError,
                            onDismissError = viewModel::clearExtensionActionError,
                            builtInGutendexEnabled = uiState.builtInGutendexEnabled,
                            onToggleBuiltInGutendex = viewModel::setBuiltInGutendexEnabled,
                            onBack = { navController.popBackStack() },
                            onInstallExtension = viewModel::installExtension,
                            onUninstallExtension = viewModel::uninstallExtension,
                            onToggleEnabled = viewModel::setExtensionEnabled,
                            onOpenRepositories = { navController.navigate(RepositoriesRoute) }
                        )
                    }
                    composable<DetailsRoute> { entry ->
                        val args = entry.toRoute<DetailsRoute>()
                        LaunchedEffect(args.extensionId, args.externalId) {
                            if (uiState.detailsState.work?.externalId != args.externalId &&
                                !uiState.detailsState.isLoading
                            ) {
                                viewModel.loadWorkDetails(args.extensionId, args.externalId)
                            }
                        }
                        DetailsScreen(
                            state = uiState.detailsState,
                            onBack = { navController.popBackStack() },
                            onToggleLibrary = viewModel::toggleWorkInLibrary,
                            onToggleFavorite = viewModel::toggleWorkFavorite,
                            onRetryLoad = { viewModel.loadWorkDetails(args.extensionId, args.externalId) },
                            onReadOnline = { chapter ->
                                val work = uiState.detailsState.work ?: return@DetailsScreen
                                viewModel.openOnlineChapter(work, chapter) {
                                    navController.navigate(ReaderRoute)
                                }
                            },
                            onDownloadChapter = { chapter ->
                                val work = uiState.detailsState.work ?: return@DetailsScreen
                                viewModel.downloadChapter(work, chapter, downloadQueuedMsg)
                            },
                            onOpenOffline = { dl ->
                                viewModel.openOfflineDownload(dl) {
                                    navController.navigate(ReaderRoute)
                                }
                            }
                        )
                    }
                    composable<ReaderRoute> {
                        val scope = rememberCoroutineScope()
                        var pdfTranslateText by remember { mutableStateOf<String?>(null) }
                        var pdfTranslateState by remember { mutableStateOf(ReaderTranslationState()) }
                        val quotesLabel = stringResource(R.string.reader_action_quotes)
                        val translateLabel = stringResource(R.string.reader_action_translate)
                        val noteLabel = stringResource(R.string.reader_action_note)
                        val saveLabel = stringResource(R.string.action_save)
                        val cancelLabel = stringResource(R.string.action_cancel)

                        when (val spec = uiState.activeReader) {
                            is ReaderLaunchSpec.Pdf -> {
                                PdfReaderScreen(
                                    title = spec.title,
                                    sourcePathOrUri = spec.sourcePathOrUri,
                                    initialPageIndex = spec.initialPageIndex,
                                    onSavePageQuote = { pageIdx, text -> viewModel.savePdfPageQuote(spec, pageIdx, text) },
                                    onSavePageNote = { pageIdx, passage, note -> viewModel.savePdfPageNote(spec, pageIdx, passage, note) },
                                    onRequestTranslate = { text ->
                                        val ctrl = viewModel.translationController
                                        val src = ctrl?.detectLanguage(text) ?: "en"
                                        val tgt = if (src == "ar") "en" else "ar"
                                        pdfTranslateState = ReaderTranslationState(sourceText = text, sourceLang = src, targetLang = tgt)
                                        pdfTranslateText = text
                                        if (ctrl != null) {
                                            scope.launch {
                                                val ready = ctrl.isOfflineModelDownloaded(src, tgt)
                                                pdfTranslateState = pdfTranslateState.copy(isOfflineModelReady = ready)
                                                if (ready) {
                                                    pdfTranslateState = pdfTranslateState.copy(isTranslating = true)
                                                    val res = ctrl.translateOffline(text, src, tgt)
                                                    pdfTranslateState = res.fold(
                                                        onSuccess = { pdfTranslateState.copy(isTranslating = false, result = it) },
                                                        onFailure = { pdfTranslateState.copy(isTranslating = false, errorMessage = it.message) }
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onProgressChanged = { page, total ->
                                        viewModel.recordReaderProgress(spec, page, total)
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                                if (pdfTranslateText != null) {
                                    val ctrl = viewModel.translationController
                                    ReaderTranslateBottomSheet(
                                        state = pdfTranslateState,
                                        translateLabel = translateLabel,
                                        controller = ctrl,
                                        onSwapLanguages = {
                                            val newSrc = pdfTranslateState.targetLang
                                            val newTgt = pdfTranslateState.sourceLang
                                            pdfTranslateState = pdfTranslateState.copy(sourceLang = newSrc, targetLang = newTgt, result = null, errorMessage = null)
                                        },
                                        onDownloadOfflineModel = {
                                            if (ctrl != null) {
                                                pdfTranslateState = pdfTranslateState.copy(isDownloadingModel = true, errorMessage = null)
                                                scope.launch {
                                                    val dl = ctrl.downloadOfflineModel(pdfTranslateState.sourceLang, pdfTranslateState.targetLang)
                                                    if (dl.isSuccess) {
                                                        val tr = ctrl.translateOffline(pdfTranslateState.sourceText, pdfTranslateState.sourceLang, pdfTranslateState.targetLang)
                                                        pdfTranslateState = tr.fold(
                                                            onSuccess = { pdfTranslateState.copy(isDownloadingModel = false, isOfflineModelReady = true, result = it) },
                                                            onFailure = { pdfTranslateState.copy(isDownloadingModel = false, errorMessage = it.message) }
                                                        )
                                                    } else {
                                                        pdfTranslateState = pdfTranslateState.copy(isDownloadingModel = false, errorMessage = dl.exceptionOrNull()?.message)
                                                    }
                                                }
                                            }
                                        },
                                        onConsentOnlineTranslate = {
                                            if (ctrl != null) {
                                                pdfTranslateState = pdfTranslateState.copy(isTranslating = true, consentGrantedForOnline = true, errorMessage = null)
                                                scope.launch {
                                                    val tr = ctrl.translateOnlineWithConsent(pdfTranslateState.sourceText, pdfTranslateState.sourceLang, pdfTranslateState.targetLang)
                                                    pdfTranslateState = tr.fold(
                                                        onSuccess = { pdfTranslateState.copy(isTranslating = false, result = it) },
                                                        onFailure = { pdfTranslateState.copy(isTranslating = false, errorMessage = it.message) }
                                                    )
                                                }
                                            }
                                        },
                                        onCopyText = { copied ->
                                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Translation", copied))
                                        },
                                        onDismiss = { pdfTranslateText = null }
                                    )
                                }
                            }
                            is ReaderLaunchSpec.Epub -> EpubOrTextReaderScreen(
                                title = spec.title,
                                sourcePathOrUri = spec.sourcePathOrUri,
                                inlinePlainText = spec.inlinePlainText,
                                inlineIsRtl = spec.inlineIsRtl,
                                initialChapterIndex = spec.initialChapterIndex,
                                initialAnchorOffset = spec.initialAnchorOffset,
                                initialFontSizeSp = uiState.settings.epubFontSizeSp,
                                initialLineHeight = uiState.settings.epubLineHeight,
                                highlights = viewModel.highlightsForItem(spec.itemId),
                                translationController = viewModel.translationController,
                                onSaveQuote = { sel -> viewModel.saveReaderQuote(spec, sel) },
                                onSaveNote = { sel, note -> viewModel.saveReaderNote(spec, sel, note) },
                                onFontSizeChanged = viewModel::setEpubFontSizeSp,
                                onLineHeightChanged = viewModel::setEpubLineHeight,
                                onProgressChanged = { ch, total ->
                                    viewModel.recordReaderProgress(spec, ch, total)
                                },
                                onBack = { navController.popBackStack() },
                                quotesLabel = quotesLabel,
                                translateLabel = translateLabel,
                                noteLabel = noteLabel,
                                saveLabel = saveLabel,
                                cancelLabel = cancelLabel
                            )
                            is ReaderLaunchSpec.Comic -> ComicReaderScreen(
                                title = spec.title,
                                sourcePathOrUri = spec.sourcePathOrUri,
                                remotePageUrls = spec.remotePageUrls,
                                defaultDirection = if (spec.remotePageUrls.isNotEmpty()) spec.defaultDirection else uiState.settings.defaultComicDirection,
                                initialPageIndex = spec.initialPageIndex,
                                onProgressChanged = { page, total ->
                                    viewModel.recordReaderProgress(spec, page, total)
                                },
                                onBack = { navController.popBackStack() }
                            )
                            null -> LaunchedEffect(Unit) { navController.popBackStack() }
                        }
                    }
                }
            }
        }
    }
}
