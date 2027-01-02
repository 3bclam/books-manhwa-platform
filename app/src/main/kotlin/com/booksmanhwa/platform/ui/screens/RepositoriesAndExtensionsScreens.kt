package com.booksmanhwa.platform.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Source
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.booksmanhwa.platform.DiscoveredExtensionItem
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.designsystem.components.EditorialSectionHeader
import com.booksmanhwa.platform.core.designsystem.components.EmptyStateCard
import com.booksmanhwa.platform.core.designsystem.components.StatusPill
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppErrorCode
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.repository.OfficialRepositoryConfig
import com.booksmanhwa.platform.ui.PendingTrustPrompt
import com.booksmanhwa.platform.ui.asLocalizedString
import com.booksmanhwa.platform.ui.fallbackText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepositoriesScreen(
    repositories: List<RepositoryRecord>,
    pendingTrustPrompt: PendingTrustPrompt?,
    syncingRepoId: String?,
    onBack: () -> Unit,
    onAddOfficialRepository: () -> Unit,
    onAddRepository: (name: String, url: String, onError: (AppError) -> Unit, onSuccess: () -> Unit) -> Unit,
    onSyncRepository: (RepositoryRecord) -> Unit,
    onConfirmTrust: () -> Unit,
    onDismissTrust: () -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onRemoveRepository: (String) -> Unit
) {
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var nameInput by rememberSaveable { mutableStateOf("") }
    var urlInput by rememberSaveable { mutableStateOf("") }
    var formErrorCode by rememberSaveable { mutableStateOf<String?>(null) }
    var formErrorFallback by rememberSaveable { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var pendingDeleteRepoId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingDelete = pendingDeleteRepoId?.let { id -> repositories.firstOrNull { it.repoId == id } }
    val hasOfficial = repositories.any {
        it.repoId == OfficialRepositoryConfig.REPOSITORY_ID ||
            OfficialRepositoryConfig.isOfficialManifestUrl(it.manifestUrl)
    }
    val formErrorText = when {
        formErrorCode != null -> AppErrorCode.entries
            .firstOrNull { it.name == formErrorCode }
            ?.asLocalizedString(formErrorFallback.orEmpty())
            ?: formErrorFallback
        else -> formErrorFallback
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.repos_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    nameInput = ""
                    urlInput = ""
                    formErrorCode = null
                    formErrorFallback = null
                    isSubmitting = false
                    showAddDialog = true
                }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.repos_add))
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!hasOfficial) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = stringResource(R.string.repos_official_card_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                text = stringResource(R.string.repos_official_card_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = OfficialRepositoryConfig.MANIFEST_URL,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        textDirection = TextDirection.Ltr
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                text = "Key: ${OfficialRepositoryConfig.KEY_ID} (${OfficialRepositoryConfig.KEY_FINGERPRINT_SHA256.take(23)}…)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Button(
                                enabled = syncingRepoId == null,
                                onClick = onAddOfficialRepository
                            ) {
                                if (syncingRepoId == OfficialRepositoryConfig.REPOSITORY_ID) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(stringResource(R.string.repos_official_add_sync))
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = stringResource(R.string.repos_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            if (repositories.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Source,
                        title = stringResource(R.string.repos_empty_title),
                        message = stringResource(R.string.repos_empty_msg),
                        actionLabel = stringResource(R.string.repos_add),
                        onActionClick = {
                            nameInput = ""
                            urlInput = ""
                            formErrorCode = null
                            formErrorFallback = null
                            isSubmitting = false
                            showAddDialog = true
                        }
                    )
                }
            } else {
                items(repositories, key = { it.repoId }) { repo ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = repo.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(
                                    label = stringResource(
                                        if (repo.tier == RepositoryTier.OFFICIAL) R.string.repos_tier_official
                                        else R.string.repos_tier_external
                                    ),
                                    emphasized = repo.tier == RepositoryTier.EXTERNAL
                                )
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = repo.manifestUrl,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Text(
                                text = stringResource(repo.health.labelRes()),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (repo.health == RepositoryHealth.SIGNATURE_MISMATCH) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            repo.lastError?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Switch(
                                        checked = repo.isEnabled,
                                        onCheckedChange = { onToggleEnabled(repo.repoId, it) }
                                    )
                                    TextButton(
                                        enabled = syncingRepoId == null,
                                        onClick = { onSyncRepository(repo) }
                                    ) {
                                        Icon(Icons.Rounded.Sync, contentDescription = null)
                                        Text(
                                            text = " " + stringResource(
                                                if (syncingRepoId == repo.repoId) R.string.repos_syncing
                                                else R.string.repos_verify_sync
                                            )
                                        )
                                    }
                                }
                                IconButton(onClick = { pendingDeleteRepoId = repo.repoId }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.action_remove)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSubmitting) showAddDialog = false },
            title = { Text(stringResource(R.string.repos_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                            formErrorCode = null
                            formErrorFallback = null
                        },
                        enabled = !isSubmitting,
                        singleLine = true,
                        label = { Text(stringResource(R.string.repos_name_hint)) }
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = {
                                urlInput = it
                                formErrorCode = null
                                formErrorFallback = null
                            },
                            enabled = !isSubmitting,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            label = { Text(stringResource(R.string.repos_url_hint)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    formErrorText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSubmitting,
                    onClick = {
                        isSubmitting = true
                        onAddRepository(
                            nameInput,
                            urlInput,
                            { err ->
                                isSubmitting = false
                                formErrorCode = err.code?.name
                                formErrorFallback = err.fallbackText()
                            },
                            {
                                isSubmitting = false
                                showAddDialog = false
                            }
                        )
                    }
                ) {
                    Text(stringResource(R.string.action_add))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSubmitting,
                    onClick = { showAddDialog = false }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingTrustPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = onDismissTrust,
            title = { Text(stringResource(R.string.repos_tofu_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.repos_tofu_msg, prompt.manifestName, prompt.publisherName, prompt.extensionCount))
                    Text(
                        text = "Key ID: ${prompt.signingKeyId}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    Text(
                        text = prompt.fingerprintSha256,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            },
            confirmButton = {
                Button(onClick = onConfirmTrust) {
                    Text(stringResource(R.string.repos_tofu_trust))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissTrust) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDelete?.let { repo ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRepoId = null },
            title = { Text(stringResource(R.string.repos_delete_title)) },
            text = { Text(stringResource(R.string.repos_delete_msg, repo.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveRepository(repo.repoId)
                        pendingDeleteRepoId = null
                    }
                ) {
                    Text(stringResource(R.string.action_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRepoId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private fun RepositoryHealth.labelRes(): Int = when (this) {
    RepositoryHealth.UNKNOWN -> R.string.repos_health_unknown
    RepositoryHealth.HEALTHY -> R.string.repos_health_healthy
    RepositoryHealth.DEGRADED -> R.string.repos_health_degraded
    RepositoryHealth.UNREACHABLE -> R.string.repos_health_unreachable
    RepositoryHealth.SIGNATURE_MISMATCH -> R.string.repos_health_mismatch
    RepositoryHealth.INCOMPATIBLE -> R.string.repos_health_incompatible
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExtensionsScreen(
    extensions: List<ExtensionRecord>,
    discoveredExtensions: List<DiscoveredExtensionItem>,
    installingExtensionId: String?,
    actionError: String?,
    onDismissError: () -> Unit,
    builtInGutendexEnabled: Boolean,
    onToggleBuiltInGutendex: (Boolean) -> Unit,
    onBack: () -> Unit,
    onInstallExtension: (DiscoveredExtensionItem) -> Unit,
    onUninstallExtension: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onOpenRepositories: () -> Unit
) {
    val installedById = remember(extensions) { extensions.associateBy { it.extensionId } }

    val arabicBooks = discoveredExtensions.filter { item ->
        item.entry.contentKinds.any { it.startsWith("BOOK_") } && "ar" in item.entry.languages
    }
    val englishBooks = discoveredExtensions.filter { item ->
        item.entry.contentKinds.any { it.startsWith("BOOK_") } && "en" in item.entry.languages && item !in arabicBooks
    }
    val mangaManhwa = discoveredExtensions.filter { item ->
        "MANGA" in item.entry.contentKinds || "MANHWA" in item.entry.contentKinds
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.extensions_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.extensions_security_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            if (actionError != null) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Text(
                                text = actionError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissError) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
            }

            if (arabicBooks.isNotEmpty()) {
                item { EditorialSectionHeader(title = stringResource(R.string.ext_cat_arabic_books)) }
                items(arabicBooks, key = { "ar_${it.entry.id}" }) { item ->
                    CatalogExtensionCard(
                        item = item,
                        installed = installedById[item.entry.id],
                        isInstalling = installingExtensionId == item.entry.id,
                        onInstall = { onInstallExtension(item) },
                        onToggleEnabled = { onToggleEnabled(item.entry.id, it) },
                        onUninstall = { onUninstallExtension(item.entry.id) }
                    )
                }
            }

            if (englishBooks.isNotEmpty()) {
                item { EditorialSectionHeader(title = stringResource(R.string.ext_cat_english_books)) }
                items(englishBooks, key = { "en_${it.entry.id}" }) { item ->
                    CatalogExtensionCard(
                        item = item,
                        installed = installedById[item.entry.id],
                        isInstalling = installingExtensionId == item.entry.id,
                        onInstall = { onInstallExtension(item) },
                        onToggleEnabled = { onToggleEnabled(item.entry.id, it) },
                        onUninstall = { onUninstallExtension(item.entry.id) }
                    )
                }
            }

            if (mangaManhwa.isNotEmpty()) {
                item { EditorialSectionHeader(title = stringResource(R.string.ext_cat_manga_manhwa)) }
                items(mangaManhwa, key = { "mm_${it.entry.id}" }) { item ->
                    CatalogExtensionCard(
                        item = item,
                        installed = installedById[item.entry.id],
                        isInstalling = installingExtensionId == item.entry.id,
                        onInstall = { onInstallExtension(item) },
                        onToggleEnabled = { onToggleEnabled(item.entry.id, it) },
                        onUninstall = { onUninstallExtension(item.entry.id) }
                    )
                }
            }

            item { EditorialSectionHeader(title = stringResource(R.string.extension_builtin_badge)) }
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Project Gutenberg (Gutendex)",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(label = stringResource(R.string.extension_builtin_badge))
                            }
                            Text(
                                text = stringResource(R.string.extension_gutendex_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = builtInGutendexEnabled,
                            onCheckedChange = onToggleBuiltInGutendex
                        )
                    }
                }
            }

            if (discoveredExtensions.isEmpty() && extensions.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Extension,
                        title = stringResource(R.string.extensions_empty_external_title),
                        message = stringResource(R.string.extensions_empty_external_msg),
                        actionLabel = stringResource(R.string.action_open_repositories),
                        onActionClick = onOpenRepositories,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogExtensionCard(
    item: DiscoveredExtensionItem,
    installed: ExtensionRecord?,
    isInstalling: Boolean,
    onInstall: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onUninstall: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    label = stringResource(
                        if (item.repoTier == RepositoryTier.OFFICIAL) R.string.repos_tier_official
                        else R.string.repos_tier_external
                    )
                )
            }
            item.entry.summary?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(label = stringResource(R.string.extension_version_api, item.entry.versionName, item.entry.apiVersion))
                item.entry.languages.forEach { StatusPill(label = it.uppercase()) }
                item.entry.contentKinds.forEach { kind ->
                    StatusPill(label = kind.replace("_", " "))
                }
            }
            Text(
                text = stringResource(R.string.ext_source_label, item.repoName, item.entry.permissions.networkDomains.joinToString(", ")),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!item.isCompatible) {
                Text(
                    text = stringResource(R.string.ext_status_incompatible, item.entry.apiVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (item.requiresPermissionReview) {
                Text(
                    text = stringResource(R.string.ext_status_perm_review),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (installed != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Switch(checked = installed.isEnabled, onCheckedChange = onToggleEnabled)
                        if (item.isUpdateAvailable && item.isCompatible) {
                            OutlinedButton(enabled = !isInstalling, onClick = onInstall) {
                                Text(stringResource(R.string.ext_action_update))
                            }
                        } else {
                            StatusPill(label = stringResource(R.string.ext_status_installed))
                        }
                    }
                    TextButton(onClick = onUninstall) {
                        Text(stringResource(R.string.action_remove))
                    }
                } else {
                    Button(
                        enabled = item.isCompatible && !isInstalling,
                        onClick = onInstall
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.ext_action_installing))
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.ext_action_install))
                        }
                    }
                }
            }
        }
    }
}
