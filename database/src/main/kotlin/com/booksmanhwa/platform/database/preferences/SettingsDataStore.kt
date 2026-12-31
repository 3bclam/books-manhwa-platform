package com.booksmanhwa.platform.database.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.booksmanhwa.platform.core.model.AppLanguage
import com.booksmanhwa.platform.core.model.AppSettings
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setLanguage(language: AppLanguage)
    suspend fun setDownloadWifiOnly(wifiOnly: Boolean)
    suspend fun setAutoUpdateExtensions(enabled: Boolean)
    suspend fun setDefaultComicDirection(direction: ReadingDirection)
    suspend fun setEpubFontSizeSp(sizeSp: Float)
    suspend fun setEpubLineHeight(lineHeight: Float)
}

class DataStoreSettingsRepository(
    context: Context
) : SettingsRepository {
    private val appContext: Context = context.applicationContext

    private object Keys {
        val THEME_MODE = stringPreferencesKey("app_theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("app_dynamic_color")
        val LANGUAGE = stringPreferencesKey("app_language")
        val DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("download_wifi_only")
        val AUTO_UPDATE_EXTENSIONS = booleanPreferencesKey("extension_auto_update")
        val DEFAULT_COMIC_DIR = stringPreferencesKey("default_comic_direction")
        val EPUB_FONT_SIZE = floatPreferencesKey("epub_font_size_sp")
        val EPUB_LINE_HEIGHT = floatPreferencesKey("epub_line_height")
    }

    override val settings: Flow<AppSettings> = appContext.settingsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            AppSettings(
                themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                    ThemeMode.entries.firstOrNull { it.name == name }
                } ?: ThemeMode.SYSTEM,
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
                language = prefs[Keys.LANGUAGE]?.let { name ->
                    AppLanguage.entries.firstOrNull { it.name == name }
                } ?: AppLanguage.SYSTEM,
                downloadWifiOnly = prefs[Keys.DOWNLOAD_WIFI_ONLY] ?: true,
                autoUpdateExtensions = prefs[Keys.AUTO_UPDATE_EXTENSIONS] ?: true,
                defaultComicDirection = prefs[Keys.DEFAULT_COMIC_DIR]?.let { name ->
                    ReadingDirection.entries.firstOrNull { it.name == name }
                } ?: ReadingDirection.VERTICAL_STRIP,
                epubFontSizeSp = (prefs[Keys.EPUB_FONT_SIZE] ?: 18f).coerceIn(12f, 32f),
                epubLineHeight = (prefs[Keys.EPUB_LINE_HEIGHT] ?: 1.55f).coerceIn(1.2f, 2.2f)
            )
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        appContext.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        appContext.settingsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setLanguage(language: AppLanguage) {
        appContext.settingsDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    override suspend fun setDownloadWifiOnly(wifiOnly: Boolean) {
        appContext.settingsDataStore.edit { it[Keys.DOWNLOAD_WIFI_ONLY] = wifiOnly }
    }

    override suspend fun setAutoUpdateExtensions(enabled: Boolean) {
        appContext.settingsDataStore.edit { it[Keys.AUTO_UPDATE_EXTENSIONS] = enabled }
    }

    override suspend fun setDefaultComicDirection(direction: ReadingDirection) {
        appContext.settingsDataStore.edit { it[Keys.DEFAULT_COMIC_DIR] = direction.name }
    }

    override suspend fun setEpubFontSizeSp(sizeSp: Float) {
        appContext.settingsDataStore.edit { it[Keys.EPUB_FONT_SIZE] = sizeSp.coerceIn(12f, 32f) }
    }

    override suspend fun setEpubLineHeight(lineHeight: Float) {
        appContext.settingsDataStore.edit { it[Keys.EPUB_LINE_HEIGHT] = lineHeight.coerceIn(1.2f, 2.2f) }
    }
}
