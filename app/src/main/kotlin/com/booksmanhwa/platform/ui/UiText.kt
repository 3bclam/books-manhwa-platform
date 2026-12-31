package com.booksmanhwa.platform.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.booksmanhwa.platform.R
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppErrorCode

sealed interface UiMessage {
    data class Dynamic(val text: String) : UiMessage
    data class Error(val error: AppError) : UiMessage
}

@Composable
fun UiMessage.asLocalizedString(): String = when (this) {
    is UiMessage.Dynamic -> text
    is UiMessage.Error -> error.asLocalizedString()
}

@Composable
fun AppErrorCode.asLocalizedString(fallback: String): String = when (this) {
    AppErrorCode.COLLECTION_NAME_TOO_SHORT -> stringResource(R.string.error_collection_name_too_short)
    AppErrorCode.COLLECTION_DUPLICATE -> stringResource(R.string.error_collection_duplicate)
    AppErrorCode.REPO_NAME_TOO_SHORT -> stringResource(R.string.error_repo_name_too_short)
    AppErrorCode.REPO_DUPLICATE -> stringResource(R.string.error_repo_duplicate)
    AppErrorCode.REPO_HAS_EXTENSIONS -> stringResource(R.string.error_repo_has_extensions)
    AppErrorCode.URL_EMPTY -> stringResource(R.string.error_url_empty)
    AppErrorCode.URL_MALFORMED -> stringResource(R.string.error_url_malformed)
    AppErrorCode.URL_HTTPS_REQUIRED -> stringResource(R.string.error_url_https_required)
    AppErrorCode.URL_USERINFO_FORBIDDEN -> stringResource(R.string.error_url_userinfo_forbidden)
    AppErrorCode.URL_MISSING_HOST -> stringResource(R.string.error_url_missing_host)
    AppErrorCode.URL_INVALID_PORT -> stringResource(R.string.error_url_invalid_port)
    AppErrorCode.URL_BLOCKED_HOST -> stringResource(R.string.error_url_blocked_host)
    AppErrorCode.NOT_FOUND -> stringResource(R.string.error_not_found, fallback)
    AppErrorCode.STORAGE_ERROR -> stringResource(R.string.error_storage)
    AppErrorCode.UNKNOWN_ERROR -> stringResource(R.string.error_unknown)
}

@Composable
fun AppError.asLocalizedString(): String {
    val fallback = when (this) {
        is AppError.Validation -> reason
        is AppError.Conflict -> reason
        is AppError.Security -> reason
        is AppError.Storage -> reason
        is AppError.NotFound -> entity
        is AppError.Network -> message
        is AppError.Unknown -> message
    }
    return code?.asLocalizedString(fallback) ?: when (this) {
        is AppError.NotFound -> stringResource(R.string.error_not_found, entity)
        else -> fallback
    }
}

fun AppError.fallbackText(): String = when (this) {
    is AppError.Validation -> reason
    is AppError.Conflict -> reason
    is AppError.Security -> reason
    is AppError.Storage -> reason
    is AppError.NotFound -> entity
    is AppError.Network -> message
    is AppError.Unknown -> message
}
