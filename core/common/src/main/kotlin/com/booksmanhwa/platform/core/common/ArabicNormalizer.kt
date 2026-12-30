package com.booksmanhwa.platform.core.common

object ArabicNormalizer {
    private val diacriticsRegex = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val whitespaceRegex = Regex("\\s+")
    private val ftsUnsafeRegex = Regex("[\"*:^()\\-+~]")
    private val ftsReservedWords = setOf("AND", "OR", "NOT", "NEAR")

    fun normalize(input: String): String {
        val stripped = diacriticsRegex.replace(input.trim().lowercase(), "")
        val mapped = buildString(stripped.length) {
            for (ch in stripped) {
                when (ch) {
                    'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                    'ى' -> append('ي')
                    'ة' -> append('ه')
                    'ؤ' -> append('و')
                    'ئ' -> append('ي')
                    else -> append(ch)
                }
            }
        }
        return whitespaceRegex.replace(mapped, " ").trim()
    }

    /**
     * Converts free-form user input into safe space-separated terms suitable for
     * prefix/tokenized SQLite matching without exposing FTS operator syntax.
     */
    fun sanitizeSearchTokens(input: String): List<String> {
        val normalized = normalize(input)
        val cleaned = ftsUnsafeRegex.replace(normalized, " ")
        return cleaned.split(whitespaceRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.uppercase() !in ftsReservedWords }
    }
}
