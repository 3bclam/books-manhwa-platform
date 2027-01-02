package com.booksmanhwa.platform.repository.catalog

import com.booksmanhwa.platform.core.model.TranslationResult
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.NetworkRequest
import com.booksmanhwa.platform.core.network.NetworkResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure deterministic script-based language detector for Arabic and English text.
 * Never makes network calls.
 */
object LanguageDetector {
    fun detect(text: String): String {
        var arabic = 0
        var latin = 0
        for (ch in text.take(1000)) {
            when {
                ch in '\u0600'..'\u06FF' ||
                    ch in '\u0750'..'\u077F' ||
                    ch in '\u08A0'..'\u08FF' ||
                    ch in '\uFB50'..'\uFDFF' ||
                    ch in '\uFE70'..'\uFEFF' -> arabic++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }
        return when {
            arabic > 0 && arabic >= latin -> "ar"
            latin > 0 -> "en"
            else -> "en"
        }
    }

    fun defaultTargetFor(sourceLang: String): String =
        if (sourceLang.startsWith("ar", ignoreCase = true)) "en" else "ar"
}

/**
 * Consent-gated optional online translator backed by the free MyMemory HTTPS API.
 * Must NEVER be invoked without explicit user consent to send the selected passage externally.
 */
class MyMemoryOnlineTranslator(
    private val httpExecutor: BoundedRedirectExecutor,
    private val baseUrl: String = "https://api.mymemory.translated.net"
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun translate(
        text: String,
        sourceLang: String,
        targetLang: String
    ): Result<TranslationResult> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("No text selected"))
        val safeText = trimmed.take(500) // MyMemory anonymous query safe length
        val encQ = URLEncoder.encode(safeText, StandardCharsets.UTF_8.name())
        val pair = "${sourceLang.lowercase().take(2)}%7C${targetLang.lowercase().take(2)}"
        val url = "$baseUrl/get?q=$encQ&langpair=$pair"

        val res = httpExecutor.execute(
            NetworkRequest(
                url = url,
                headers = mapOf("User-Agent" to DigitalLibraryConfig.USER_AGENT),
                maxResponseBytes = 256L * 1024L,
                isDomainAllowed = { host ->
                    host.equals("api.mymemory.translated.net", ignoreCase = true) ||
                        baseUrl.startsWith("https://127.0.0.1") ||
                        baseUrl.startsWith("https://localhost")
                }
            )
        )
        return when (res) {
            is NetworkResult.Failure -> Result.failure(IllegalStateException(res.message))
            is NetworkResult.NotModified -> Result.failure(IllegalStateException("Unexpected 304 response"))
            is NetworkResult.Success -> if (res.statusCode !in 200..299) {
                Result.failure(IllegalStateException("Online translation HTTP ${res.statusCode}"))
            } else runCatching {
                val root = json.parseToJsonElement(res.body.toString(StandardCharsets.UTF_8)).jsonObject
                val status = root["responseStatus"]?.jsonPrimitive?.intOrNull ?: 0
                val translated = root["responseData"]?.jsonObject?.get("translatedText")?.jsonPrimitive?.content.orEmpty()
                if (status != 200 || translated.isBlank()) {
                    error("Online translation unavailable (status $status)")
                }
                TranslationResult(
                    sourceText = trimmed,
                    translatedText = translated,
                    sourceLanguage = sourceLang.take(2),
                    targetLanguage = targetLang.take(2),
                    providerLabel = "MyMemory (Online HTTPS)",
                    isOffline = false
                )
            }
        }
    }
}
