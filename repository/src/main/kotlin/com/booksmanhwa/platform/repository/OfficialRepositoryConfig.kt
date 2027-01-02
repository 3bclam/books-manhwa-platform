package com.booksmanhwa.platform.repository

import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.common.UrlValidationResult

/**
 * Immutable trust anchor for the Books & Manhwa Official Extension Repository.
 * Only the PUBLIC Ed25519 key belongs here; private signing keys live strictly in GitHub Actions Secrets.
 */
object OfficialRepositoryConfig {
    const val REPOSITORY_ID = "org.booksmanhwa.official"
    const val DISPLAY_NAME = "Books & Manhwa Official Repository"
    const val BASE_URL = "https://3bclam.github.io/books-manhwa-platform/official/v1/"
    const val MANIFEST_URL = "https://3bclam.github.io/books-manhwa-platform/official/v1/repository.json"
    const val HEALTH_URL = "https://3bclam.github.io/books-manhwa-platform/official/v1/health.json"
    const val KEY_ID = "official-2027-01"
    const val PINNED_PUBLIC_KEY_BASE64 = "ot9C7FRNw8lupkfMvIN7OgT15XOHifNAzy/mX9z92L8="
    const val KEY_FINGERPRINT_SHA256 = "sha256:e8adb04d5fa7c54fdf1d8143dea356709db5e2863f017cbf76f6395ccb534cdf"

    val PINNED_PUBLIC_KEYS: Set<String> = setOf(PINNED_PUBLIC_KEY_BASE64)

    fun isOfficialManifestUrl(rawUrl: String): Boolean {
        val normalizedInput = (InputValidators.validateRepositoryUrl(rawUrl) as? UrlValidationResult.Valid)
            ?.normalizedUrl ?: return false
        val normalizedOfficial = (InputValidators.validateRepositoryUrl(MANIFEST_URL) as? UrlValidationResult.Valid)
            ?.normalizedUrl ?: return false
        return normalizedInput.equals(normalizedOfficial, ignoreCase = true)
    }
}
