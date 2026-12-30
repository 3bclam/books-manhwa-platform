package com.booksmanhwa.platform.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.ui.AppUiState
import com.booksmanhwa.platform.ui.AppViewModel
import com.booksmanhwa.platform.ui.asLocalizedString
import com.booksmanhwa.platform.ui.screens.DiscoverScreen
import com.booksmanhwa.platform.ui.screens.DownloadsScreen
import com.booksmanhwa.platform.ui.screens.ExtensionsScreen
import com.booksmanhwa.platform.ui.screens.HomeScreen
import com.booksmanhwa.platform.ui.screens.LibraryScreen
import com.booksmanhwa.platform.ui.screens.RepositoriesScreen
import com.booksmanhwa.platform.ui.screens.SettingsScreen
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
        !dest.hasRoute<RepositoriesRoute>() && !dest.hasRoute<ExtensionsRoute>()
    } ?: true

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
                                viewModel.onDiscoverCategorySelected(null)
                                navigateTop(DiscoverRoute)
                            },
                            onCategoryClick = { type: ContentType ->
                                viewModel.onDiscoverCategorySelected(type)
                                navigateTop(DiscoverRoute)
                            },
                            onOpenRepositories = { navController.navigate(RepositoriesRoute) }
                        )
                    }
                    composable<DiscoverRoute> {
                        DiscoverScreen(
                            uiState = uiState,
                            onQueryChange = viewModel::onSearchQueryChanged,
                            onSubmitSearch = { viewModel.submitSearch(it) },
                            onCategorySelected = viewModel::onDiscoverCategorySelected,
                            onLanguageSelected = viewModel::onDiscoverLanguageSelected,
                            onSortSelected = viewModel::onDiscoverSortSelected,
                            onDeleteHistory = viewModel::deleteSearchHistoryItem,
                            onClearHistory = { viewModel.clearSearchHistory() },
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
                            onOpenDiscover = { navigateTop(DiscoverRoute) }
                        )
                    }
                    composable<DownloadsRoute> {
                        DownloadsScreen(
                            uiState = uiState,
                            onFilterSelected = viewModel::onDownloadFilterSelected,
                            onCancelDownload = viewModel::cancelDownload,
                            onRetryDownload = viewModel::retryDownload,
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
                            onBack = { navController.popBackStack() },
                            onAddRepository = viewModel::addExternalRepository,
                            onToggleEnabled = viewModel::setRepositoryEnabled,
                            onRemoveRepository = viewModel::removeRepository
                        )
                    }
                    composable<ExtensionsRoute> {
                        ExtensionsScreen(
                            extensions = uiState.extensions,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = viewModel::setExtensionEnabled,
                            onOpenRepositories = { navController.navigate(RepositoriesRoute) }
                        )
                    }
                }
            }
        }
    }
}
