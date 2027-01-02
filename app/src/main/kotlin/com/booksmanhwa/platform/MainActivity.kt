package com.booksmanhwa.platform

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.booksmanhwa.platform.core.designsystem.theme.BooksManhwaTheme
import com.booksmanhwa.platform.core.designsystem.theme.VisualThemeSelection
import com.booksmanhwa.platform.core.model.AppLanguage
import com.booksmanhwa.platform.core.model.ThemeMode
import com.booksmanhwa.platform.ui.AppViewModel
import com.booksmanhwa.platform.ui.navigation.BooksManhwaAppRoot
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as BooksManhwaApplication).container

        setContent {
            val viewModel: AppViewModel = viewModel(
                factory = AppViewModel.provideFactory(container)
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            val targetLocale = remember(uiState.settings.language) {
                when (uiState.settings.language) {
                    AppLanguage.SYSTEM -> Locale.getDefault()
                    AppLanguage.EN -> Locale.forLanguageTag("en")
                    AppLanguage.AR -> Locale.forLanguageTag("ar")
                }
            }

            // Mirror system per-app language on Android 13+ only after DataStore emits real settings
            // so cold start does not wipe a previously persisted locale back to SYSTEM.
            LaunchedEffect(uiState.isSettingsLoaded, uiState.settings.language) {
                if (!uiState.isSettingsLoaded) return@LaunchedEffect
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val manager = getSystemService(LocaleManager::class.java)
                    val tag = uiState.settings.language.tag
                    val desired = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
                    if (manager.applicationLocales != desired) {
                        manager.applicationLocales = desired
                    }
                }
            }

            val baseContext = LocalContext.current
            val baseConfig = LocalConfiguration.current
            val localizedContextAndConfig = remember(baseContext, baseConfig, targetLocale) {
                createLocalizedContextAndConfig(baseContext, baseConfig, targetLocale)
            }
            val layoutDirection = if (localizedContextAndConfig.second.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            val visualTheme = when (uiState.settings.themeMode) {
                ThemeMode.SYSTEM -> VisualThemeSelection.SYSTEM
                ThemeMode.LIGHT -> VisualThemeSelection.LIGHT
                ThemeMode.DARK -> VisualThemeSelection.DARK
                ThemeMode.AMOLED -> VisualThemeSelection.AMOLED
            }

            // Overriding LocalContext with createConfigurationContext strips the ComponentActivity
            // wrapper, so explicitly preserve ActivityResultRegistryOwner & OnBackPressedDispatcherOwner
            // for rememberLauncherForActivityResult (e.g. Library local document import).
            CompositionLocalProvider(
                LocalContext provides localizedContextAndConfig.first,
                LocalConfiguration provides localizedContextAndConfig.second,
                LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                BooksManhwaTheme(
                    themeSelection = visualTheme,
                    dynamicColor = uiState.settings.dynamicColor
                ) {
                    BooksManhwaAppRoot(viewModel = viewModel, uiState = uiState)
                }
            }
        }
    }

    private fun createLocalizedContextAndConfig(
        baseContext: Context,
        baseConfig: Configuration,
        locale: Locale
    ): Pair<Context, Configuration> {
        val config = Configuration(baseConfig)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return baseContext.createConfigurationContext(config) to config
    }
}
