package com.booksmanhwa.platform.translation

import com.booksmanhwa.platform.core.model.TranslationResult
import com.booksmanhwa.platform.reader.epub.ReaderTranslationController
import com.booksmanhwa.platform.repository.catalog.LanguageDetector
import com.booksmanhwa.platform.repository.catalog.MyMemoryOnlineTranslator
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Offline-first reader translation controller:
 * - Uses Google ML Kit on-device translation models (AR ↔ EN, free, no API key) when downloaded.
 * - Falls back to MyMemory HTTPS API strictly AFTER explicit user consent.
 */
class AndroidTranslationManager(
    private val onlineTranslator: MyMemoryOnlineTranslator
) : ReaderTranslationController {

    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }

    override fun detectLanguage(text: String): String = LanguageDetector.detect(text)

    override suspend fun isOfflineModelDownloaded(sourceLang: String, targetLang: String): Boolean {
        val src = mapMlKitLang(sourceLang) ?: return false
        val tgt = mapMlKitLang(targetLang) ?: return false
        val srcModel = TranslateRemoteModel.Builder(src).build()
        val tgtModel = TranslateRemoteModel.Builder(tgt).build()
        return awaitBooleanTask(modelManager.isModelDownloaded(srcModel)) &&
            awaitBooleanTask(modelManager.isModelDownloaded(tgtModel))
    }

    override suspend fun downloadOfflineModel(sourceLang: String, targetLang: String): Result<Unit> {
        val src = mapMlKitLang(sourceLang) ?: return Result.failure(IllegalArgumentException("Unsupported language: $sourceLang"))
        val tgt = mapMlKitLang(targetLang) ?: return Result.failure(IllegalArgumentException("Unsupported language: $targetLang"))
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(src)
            .setTargetLanguage(tgt)
            .build()
        val client = Translation.getClient(options)
        return try {
            val conditions = DownloadConditions.Builder().build()
            suspendCancellableCoroutine { cont ->
                client.downloadModelIfNeeded(conditions)
                    .addOnSuccessListener {
                        if (cont.isActive) cont.resume(Result.success(Unit))
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) cont.resume(Result.failure(e))
                    }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    override suspend fun translateOffline(text: String, sourceLang: String, targetLang: String): Result<TranslationResult> {
        val src = mapMlKitLang(sourceLang) ?: return Result.failure(IllegalArgumentException("Unsupported language: $sourceLang"))
        val tgt = mapMlKitLang(targetLang) ?: return Result.failure(IllegalArgumentException("Unsupported language: $targetLang"))
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(src)
            .setTargetLanguage(tgt)
            .build()
        val client = Translation.getClient(options)
        return try {
            suspendCancellableCoroutine { cont ->
                client.translate(text)
                    .addOnSuccessListener { output ->
                        if (cont.isActive) {
                            cont.resume(
                                Result.success(
                                    TranslationResult(
                                        sourceText = text,
                                        translatedText = output,
                                        sourceLanguage = sourceLang.take(2),
                                        targetLanguage = targetLang.take(2),
                                        providerLabel = "ML Kit",
                                        isOffline = true
                                    )
                                )
                            )
                        }
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) cont.resume(Result.failure(e))
                    }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    override suspend fun translateOnlineWithConsent(
        text: String,
        sourceLang: String,
        targetLang: String
    ): Result<TranslationResult> = onlineTranslator.translate(text, sourceLang, targetLang)

    private suspend fun awaitBooleanTask(task: com.google.android.gms.tasks.Task<Boolean>): Boolean =
        suspendCancellableCoroutine { cont ->
            task.addOnSuccessListener { ok ->
                if (cont.isActive) cont.resume(ok == true)
            }.addOnFailureListener {
                if (cont.isActive) cont.resume(false)
            }
        }

    private fun mapMlKitLang(code: String): String? = when (code.lowercase().take(2)) {
        "ar" -> TranslateLanguage.ARABIC
        "en" -> TranslateLanguage.ENGLISH
        "fr" -> TranslateLanguage.FRENCH
        "de" -> TranslateLanguage.GERMAN
        "es" -> TranslateLanguage.SPANISH
        else -> null
    }
}
