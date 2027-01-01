package com.booksmanhwa.platform.core.security

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.nio.charset.StandardCharsets

/**
 * Deterministic JSON canonicalizer following RFC 8785 (JSON Canonicalization Scheme / JCS)
 * for repository manifests, extension manifests, and cryptographic signature verification.
 *
 * - Object keys are sorted lexicographically by UTF-16 code units (Java/Kotlin [String.compareTo]).
 * - Non-finite numbers (NaN, Infinity, -Infinity) are rejected.
 * - Output is emitted without insignificant whitespace in UTF-8.
 */
object JsonCanonicalizer {

    fun canonicalize(element: JsonElement): String = buildString {
        appendCanonical(element, this)
    }

    fun canonicalizeBytes(element: JsonElement): ByteArray =
        canonicalize(element).toByteArray(StandardCharsets.UTF_8)

    fun canonicalizeObjectWithoutKey(obj: JsonObject, excludedKey: String): ByteArray {
        val filtered = JsonObject(obj.filterKeys { it != excludedKey })
        return canonicalizeBytes(filtered)
    }

    private fun appendCanonical(element: JsonElement, out: StringBuilder) {
        when (element) {
            is JsonNull -> out.append("null")
            is JsonPrimitive -> appendPrimitive(element, out)
            is JsonArray -> {
                out.append('[')
                element.forEachIndexed { index, item ->
                    if (index > 0) out.append(',')
                    appendCanonical(item, out)
                }
                out.append(']')
            }
            is JsonObject -> {
                out.append('{')
                val sortedKeys = element.keys.sortedWith { a, b -> a.compareTo(b) }
                sortedKeys.forEachIndexed { index, key ->
                    if (index > 0) out.append(',')
                    appendJsonString(key, out)
                    out.append(':')
                    appendCanonical(element.getValue(key), out)
                }
                out.append('}')
            }
        }
    }

    private fun appendPrimitive(primitive: JsonPrimitive, out: StringBuilder) {
        if (primitive.isString) {
            appendJsonString(primitive.content, out)
            return
        }
        val raw = primitive.content
        when (raw) {
            "true", "false", "null" -> out.append(raw)
            else -> appendCanonicalNumber(raw, out)
        }
    }

    private fun appendCanonicalNumber(raw: String, out: StringBuilder) {
        if (raw.equals("NaN", ignoreCase = true) || raw.contains("Infinity", ignoreCase = true)) {
            throw IllegalArgumentException("Non-finite JSON number rejected: $raw")
        }
        val bd = try {
            BigDecimal(raw)
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("Invalid JSON number: $raw", e)
        }
        val asDouble = bd.toDouble()
        if (!asDouble.isFinite()) {
            throw IllegalArgumentException("JSON number overflows IEEE-754 double: $raw")
        }
        if (asDouble == 0.0) {
            out.append('0')
            return
        }
        val stripped = bd.stripTrailingZeros()
        val exp = stripped.precision() - stripped.scale() - 1
        // Match ECMAScript Number.prototype.toString() formatting per RFC 8785 Section 3.2.2.3
        if (stripped.scale() <= 0 && exp in 0..20) {
            out.append(stripped.toPlainString())
        } else if (exp in -6..20) {
            out.append(stripped.toPlainString())
        } else {
            val unscaled = stripped.unscaledValue().abs().toString()
            if (stripped.signum() < 0) out.append('-')
            out.append(unscaled[0])
            if (unscaled.length > 1) {
                out.append('.').append(unscaled.substring(1))
            }
            out.append('e')
            if (exp >= 0) out.append('+')
            out.append(exp)
        }
    }

    private fun appendJsonString(value: String, out: StringBuilder) {
        out.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> {
                    if (ch.code in 0..0x1F) {
                        out.append("\\u")
                        out.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        out.append('"')
    }
}
