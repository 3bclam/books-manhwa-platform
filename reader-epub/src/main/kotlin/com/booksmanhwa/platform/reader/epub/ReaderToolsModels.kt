package com.booksmanhwa.platform.reader.epub

import com.booksmanhwa.platform.core.model.ReaderTextAnchor
import com.booksmanhwa.platform.core.model.TranslationResult

data class ReaderHighlightRange(
    val chapterIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val isNote: Boolean
)

data class ReaderSelectionAction(
    val selectedText: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val anchor: ReaderTextAnchor,
    val isRtl: Boolean
)

data class ReaderTranslationState(
    val sourceText: String = "",
    val sourceLang: String = "en",
    val targetLang: String = "ar",
    val isOfflineModelReady: Boolean = false,
    val isDownloadingModel: Boolean = false,
    val isTranslating: Boolean = false,
    val result: TranslationResult? = null,
    val errorMessage: String? = null,
    val consentGrantedForOnline: Boolean = false
)

interface ReaderTranslationController {
    fun detectLanguage(text: String): String
    suspend fun isOfflineModelDownloaded(sourceLang: String, targetLang: String): Boolean
    suspend fun downloadOfflineModel(sourceLang: String, targetLang: String): Result<Unit>
    suspend fun translateOffline(text: String, sourceLang: String, targetLang: String): Result<TranslationResult>
    suspend fun translateOnlineWithConsent(text: String, sourceLang: String, targetLang: String): Result<TranslationResult>
}
