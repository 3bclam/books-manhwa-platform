package com.booksmanhwa.platform.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Source
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.booksmanhwa.platform.BuildConfig
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.model.AppLanguage
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.ThemeMode
import com.booksmanhwa.platform.ui.AppUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: AppUiState,
    onThemeSelected: (ThemeMode) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onWifiOnlyChanged: (Boolean) -> Unit,
    onAutoUpdateChanged: (Boolean) -> Unit,
    onComicDirectionSelected: (ReadingDirection) -> Unit,
    onEpubFontSizeChanged: (Float) -> Unit,
    onEpubLineHeightChanged: (Float) -> Unit,
    onClearHistory: (String) -> Unit,
    onOpenRepositories: () -> Unit,
    onOpenExtensions: () -> Unit
) {
    val settings = uiState.settings
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var sliderFontSize by remember(settings.epubFontSizeSp) { mutableFloatStateOf(settings.epubFontSizeSp) }
    var sliderLineHeight by remember(settings.epubLineHeight) { mutableFloatStateOf(settings.epubLineHeight) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }

        // Appearance
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_group_appearance)) {
                Text(
                    text = stringResource(R.string.settings_theme_title),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        val labelRes = when (mode) {
                            ThemeMode.SYSTEM -> R.string.theme_system
                            ThemeMode.LIGHT -> R.string.theme_light
                            ThemeMode.DARK -> R.string.theme_dark
                            ThemeMode.AMOLED -> R.string.theme_amoled
                        }
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onThemeSelected(mode) },
                            label = { Text(stringResource(labelRes)) }
                        )
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        subtitle = stringResource(R.string.settings_dynamic_color_desc),
                        checked = settings.dynamicColor,
                        onCheckedChange = onDynamicColorChanged
                    )
                }
            }
        }

        // Language
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_group_language)) {
                Text(
                    text = stringResource(R.string.settings_language_title),
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = stringResource(R.string.settings_language_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.language == AppLanguage.SYSTEM,
                        onClick = { onLanguageSelected(AppLanguage.SYSTEM) },
                        label = { Text(stringResource(R.string.lang_system)) }
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.EN,
                        onClick = { onLanguageSelected(AppLanguage.EN) },
                        label = { Text(stringResource(R.string.lang_en)) }
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.AR,
                        onClick = { onLanguageSelected(AppLanguage.AR) },
                        label = { Text(stringResource(R.string.lang_ar)) }
                    )
                }
            }
        }

        // Reading Settings
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_group_reading)) {
                Text(
                    text = stringResource(
                        R.string.settings_epub_font_size,
                        sliderFontSize.roundToInt()
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = sliderFontSize,
                    onValueChange = { sliderFontSize = it },
                    onValueChangeFinished = { onEpubFontSizeChanged(sliderFontSize) },
                    valueRange = 12f..32f,
                    steps = 19
                )
                Text(
                    text = stringResource(
                        R.string.settings_epub_line_height,
                        sliderLineHeight
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = sliderLineHeight,
                    onValueChange = { sliderLineHeight = it },
                    onValueChangeFinished = { onEpubLineHeightChanged(sliderLineHeight) },
                    valueRange = 1.2f..2.2f,
                    steps = 9
                )
                Text(
                    text = stringResource(R.string.settings_comic_direction),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadingDirection.entries.forEach { dir ->
                        val labelRes = when (dir) {
                            ReadingDirection.VERTICAL_STRIP -> R.string.dir_vertical
                            ReadingDirection.RTL -> R.string.dir_rtl
                            ReadingDirection.LTR -> R.string.dir_ltr
                        }
                        FilterChip(
                            selected = settings.defaultComicDirection == dir,
                            onClick = { onComicDirectionSelected(dir) },
                            label = { Text(stringResource(labelRes)) }
                        )
                    }
                }
            }
        }

        // Repositories & Extensions
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_group_sources)) {
                SettingsNavRow(
                    icon = Icons.Rounded.Source,
                    title = stringResource(R.string.settings_repositories_title),
                    subtitle = "${stringResource(R.string.settings_repositories_desc)} · ${
                        pluralStringResource(
                            R.plurals.repo_count,
                            uiState.repositories.size,
                            uiState.repositories.size
                        )
                    }",
                    onClick = onOpenRepositories
                )
                SettingsNavRow(
                    icon = Icons.Rounded.Extension,
                    title = stringResource(R.string.settings_extensions_title),
                    subtitle = "${stringResource(R.string.settings_extensions_desc)} · ${
                        pluralStringResource(
                            R.plurals.extension_count,
                            uiState.extensions.size,
                            uiState.extensions.size
                        )
                    }",
                    onClick = onOpenExtensions
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_update_ext),
                    subtitle = stringResource(R.string.settings_auto_update_ext_desc),
                    checked = settings.autoUpdateExtensions,
                    onCheckedChange = onAutoUpdateChanged
                )
            }
        }

        // Download Settings
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_group_downloads)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_wifi_only),
                    subtitle = stringResource(R.string.settings_wifi_only_desc),
                    checked = settings.downloadWifiOnly,
                    onCheckedChange = onWifiOnlyChanged
                )
            }
        }

        // Privacy
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_group_privacy)) {
                Text(
                    text = stringResource(R.string.settings_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { showClearDialog = true }) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                    Text(
                        text = stringResource(R.string.settings_clear_history),
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }

        // About
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_group_about)) {
                Text(
                    text = stringResource(
                        R.string.settings_about_version,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE
                    ),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = stringResource(R.string.settings_about_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.settings_clear_history_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_history_confirm_msg)) },
            confirmButton = {
                val clearedMsg = stringResource(R.string.settings_history_cleared)
                Button(
                    onClick = {
                        onClearHistory(clearedMsg)
                        showClearDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
