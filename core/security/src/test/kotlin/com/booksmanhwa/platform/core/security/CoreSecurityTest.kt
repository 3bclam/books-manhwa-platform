package com.booksmanhwa.platform.core.security

import com.google.crypto.tink.subtle.Ed25519Sign
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreSecurityTest {

    @Test
    fun canonicalizerSortsKeysAndHandlesUnicodeAndEscaping() {
        val rawA = """{"z":1,"a":{"b":true,"a":"مرحبا\n\"world\""},"n":null,"arr":[2.0,0.0,-0.0,1e2]}"""
        val rawB = """{"n": null, "arr": [2, 0, 0, 100], "a": {"a": "مرحبا\n\"world\"", "b": true}, "z": 1.0}"""
        val objA = Json.parseToJsonElement(rawA).jsonObject
        val objB = Json.parseToJsonElement(rawB).jsonObject
        val outA = JsonCanonicalizer.canonicalize(objA)
        val outB = JsonCanonicalizer.canonicalize(objB)
        assertEquals(outA, outB)
        assertEquals("""{"a":{"a":"مرحبا\n\"world\"","b":true},"arr":[2,0,0,100],"n":null,"z":1}""", outA)
        assertArrayEquals(outA.toByteArray(StandardCharsets.UTF_8), JsonCanonicalizer.canonicalizeBytes(objB))
    }

    @Test
    fun canonicalizerMatchesRfc8785AppendixVectors() {
        // RFC 8785 Section 3.2.2.3 number & Section 3.2.3 UTF-16 key ordering vectors
        val numInput = Json.parseToJsonElement("""{"numbers":[333333333.33333329,1E30,4.50,2e-3,0.000000000000000000000000001]}""").jsonObject
        assertEquals(
            """{"numbers":[333333333.33333329,1e+30,4.5,0.002,1e-27]}""",
            JsonCanonicalizer.canonicalize(numInput)
        )
        val keyOrderInput = Json.parseToJsonElement(
            """{"\r":1,"\u20ac":2,"1":3,"\u0080":4,"\u00f6":5,"\ud83d\ude00":6,"\ufb33":7}"""
        ).jsonObject
        assertEquals(
            "{\"\\r\":1,\"1\":3,\"\u0080\":4,\"\u00f6\":5,\"\u20ac\":2,\"\uD83D\uDE00\":6,\"\uFB33\":7}",
            JsonCanonicalizer.canonicalize(keyOrderInput)
        )
    }

    @Test
    fun ed25519VerifyAcceptsValidAndRejectsTamperedOrWrongKey() {
        val keyPair = Ed25519Sign.KeyPair.newKeyPair()
        val signer = Ed25519Sign(keyPair.privateKey)
        val payload = "books-manhwa-test-payload-العربية".toByteArray(StandardCharsets.UTF_8)
        val pubB64 = Base64.getEncoder().encodeToString(keyPair.publicKey)
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign(payload))

        assertTrue(Ed25519SignatureVerifier.verify(payload, sigB64, pubB64))
        assertFalse(Ed25519SignatureVerifier.verify("tampered".toByteArray(StandardCharsets.UTF_8), sigB64, pubB64))

        val otherPair = Ed25519Sign.KeyPair.newKeyPair()
        val otherPubB64 = Base64.getEncoder().encodeToString(otherPair.publicKey)
        assertFalse(Ed25519SignatureVerifier.verify(payload, sigB64, otherPubB64))

        val fp = Ed25519SignatureVerifier.keyFingerprintSha256(pubB64)
        assertNotNull(fp)
        assertTrue(fp!!.startsWith("sha256:") && fp.length == 71)
    }

    @Test
    fun streamingSha256ComputesDigestAndEnforcesByteCap() {
        val bytes = "hello world".toByteArray(StandardCharsets.UTF_8)
        val expected = "b94d27b9934d3e08a52e52d7da7dabfac484efe37a5380ee9088f7ace2efcde9"
        assertEquals(expected, StreamingSha256Digest.sha256Hex(bytes))
        assertTrue(StreamingSha256Digest.matchesSha256(bytes, expected))
        assertFalse(StreamingSha256Digest.matchesSha256(bytes, "0".repeat(64)))

        val thrown = runCatching {
            StreamingSha256Digest.sha256Hex(bytes.inputStream(), maxBytes = 5L)
        }.exceptionOrNull()
        assertTrue(thrown is PayloadTooLargeException)
    }

    @Test
    fun safeArchiveExtractorBlocksTraversalAndDuplicatesAndExtractsValidZip() {
        val validZip = buildZip(
            mapOf(
                "extension.json" to """{"id":"org.example.demo"}""".toByteArray(),
                "pipeline.json" to """{"mode":"JSON_API"}""".toByteArray()
            )
        )
        val ok = SafeArchiveExtractor.extractToMemory(validZip)
        assertTrue(ok is ArchiveExtractResult.Success)
        assertEquals(2, (ok as ArchiveExtractResult.Success).files.size)

        val tempDir = Files.createTempDirectory("safe-extract-test").toFile()
        try {
            val dirRes = SafeArchiveExtractor.extractToDirectory(validZip, tempDir)
            assertTrue(dirRes is ArchiveExtractResult.DirectorySuccess)
            assertTrue(tempDir.resolve("extension.json").exists())
        } finally {
            tempDir.deleteRecursively()
        }

        val slipZip = buildZip(mapOf("../evil.txt" to "nope".toByteArray()))
        val slipRes = SafeArchiveExtractor.extractToMemory(slipZip)
        assertTrue(slipRes is ArchiveExtractResult.Failure && slipRes.code == ArchiveErrorCode.PATH_TRAVERSAL)

        val backslashZip = buildZip(mapOf("a\\b.txt" to "nope".toByteArray()))
        val bsRes = SafeArchiveExtractor.extractToMemory(backslashZip)
        assertTrue(bsRes is ArchiveExtractResult.Failure && bsRes.code == ArchiveErrorCode.PATH_TRAVERSAL)

        val dupZip = buildZipOrdered(
            listOf(
                "File.json" to "1".toByteArray(),
                "file.json" to "2".toByteArray()
            )
        )
        val dupRes = SafeArchiveExtractor.extractToMemory(dupZip)
        assertTrue(dupRes is ArchiveExtractResult.Failure && dupRes.code == ArchiveErrorCode.DUPLICATE_ENTRY)
    }

    @Test
    fun safeArchiveExtractorBlocksCentralDirectorySymlink() {
        val symlinkZip = buildZipWithSingleUnixSymlink("link.txt", "target.txt")
        val res = SafeArchiveExtractor.extractToMemory(symlinkZip)
        assertTrue(res is ArchiveExtractResult.Failure && res.code == ArchiveErrorCode.SYMLINK_FORBIDDEN)
    }

    @Test
    fun safeArchiveExtractorBlocksZipBombCompressionRatio() {
        val compressible = ByteArray(100_000) { 'A'.code.toByte() }
        val bombZip = buildZip(mapOf("bomb.txt" to compressible))
        val res = SafeArchiveExtractor.extractToMemory(bombZip, ArchiveLimits(maxCompressionRatio = 20.0))
        assertTrue(res is ArchiveExtractResult.Failure && res.code == ArchiveErrorCode.COMPRESSION_RATIO_EXCEEDED)
    }

    @Test
    fun manifestValidatorRejectsAuthUserCookieWildcardAndExtraFields() {
        val keyPair = Ed25519Sign.KeyPair.newKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(keyPair.publicKey)
        val fakeSigB64 = Base64.getEncoder().encodeToString(ByteArray(64) { 1 })
        val validSha = "a".repeat(64)

        val validJson = """
            {
              "schemaVersion": 1,
              "repositoryId": "official.books",
              "name": "Official Books Repo",
              "publisher": { "name": "Books & Manhwa" },
              "baseUrl": "https://example.org/repo",
              "signing": { "algorithm": "Ed25519", "keyId": "key-2026-main", "publicKeyBase64": "$pubB64" },
              "generatedAt": "2026-12-31T00:00:00Z",
              "extensions": [{
                "id": "org.booksmanhwa.sample",
                "name": "Sample Books",
                "versionName": "1.0.0",
                "versionCode": 1,
                "apiVersion": 1,
                "runtimeType": "DECLARATIVE_PIPELINE",
                "contentKinds": ["BOOK_EPUB"],
                "languages": ["en", "ar"],
                "packageUrl": "https://example.org/repo/sample.bmext",
                "sha256": "$validSha",
                "sizeBytes": 1024,
                "permissions": { "networkDomains": ["gutendex.com"], "capabilities": ["NETWORK_HTTPS"] },
                "bundleSignatureBase64": "$fakeSigB64"
              }],
              "signature": { "algorithm": "Ed25519", "keyId": "key-2026-main", "canonicalization": "RFC8785-JCS", "sigBase64": "$fakeSigB64" }
            }
        """.trimIndent()
        assertTrue(ManifestSchemaValidator.validateRepositoryManifest(validJson) is ValidationResult.Valid)

        val cookieJson = validJson.replace("\"NETWORK_HTTPS\"", "\"AUTH_USER_COOKIE\"")
        assertTrue(ManifestSchemaValidator.validateRepositoryManifest(cookieJson) is ValidationResult.Invalid)

        val wildcardJson = validJson.replace("\"gutendex.com\"", "\"*\"")
        assertTrue(ManifestSchemaValidator.validateRepositoryManifest(wildcardJson) is ValidationResult.Invalid)

        val extraFieldJson = validJson.replace("\"schemaVersion\": 1,", "\"schemaVersion\": 1, \"evil\": true,")
        assertTrue(ManifestSchemaValidator.validateRepositoryManifest(extraFieldJson) is ValidationResult.Invalid)

        val httpJson = validJson.replace("https://example.org/repo/sample.bmext", "http://example.org/repo/sample.bmext")
        assertTrue(ManifestSchemaValidator.validateRepositoryManifest(httpJson) is ValidationResult.Invalid)
    }

    @Test
    fun htmlSanitizerStripsScriptsAndKeepsRtlMarkup() {
        val raw = """<p dir="rtl" lang="ar">مرحبا <script>alert(1)</script><a href="javascript:alert(2)">bad</a> <a href="https://example.org">ok</a></p><iframe src="https://evil.test"></iframe>"""
        val clean = HtmlSanitizer.sanitize(raw)
        assertTrue(clean.contains("""dir="rtl""""))
        assertTrue(clean.contains("""lang="ar""""))
        assertTrue(clean.contains("مرحبا"))
        assertTrue(clean.contains("https://example.org"))
        assertFalse(clean.contains("<script", ignoreCase = true))
        assertFalse(clean.contains("javascript:", ignoreCase = true))
        assertFalse(clean.contains("<iframe", ignoreCase = true))
    }

    private fun buildZip(files: Map<String, ByteArray>): ByteArray =
        buildZipOrdered(files.entries.map { it.key to it.value })

    private fun buildZipOrdered(files: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            files.forEach { (name, data) ->
                val entry = ZipEntry(name)
                zos.putNextEntry(entry)
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun buildZipWithSingleUnixSymlink(name: String, target: String): ByteArray {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        val dataBytes = target.toByteArray(StandardCharsets.UTF_8)
        val out = ByteArrayOutputStream()
        fun u16(v: Int) {
            out.write(v and 0xFF); out.write((v ushr 8) and 0xFF)
        }
        fun u32(v: Long) {
            out.write((v and 0xFF).toInt())
            out.write(((v ushr 8) and 0xFF).toInt())
            out.write(((v ushr 16) and 0xFF).toInt())
            out.write(((v ushr 24) and 0xFF).toInt())
        }
        u32(0x04034B50L); u16(20); u16(0); u16(0); u16(0); u16(0)
        u32(0L); u32(dataBytes.size.toLong()); u32(dataBytes.size.toLong())
        u16(nameBytes.size); u16(0)
        out.write(nameBytes); out.write(dataBytes)
        val cdOffset = out.size()
        u32(0x02014B50L)
        u16((3 shl 8) or 20)
        u16(20); u16(0); u16(0); u16(0); u16(0)
        u32(0L); u32(dataBytes.size.toLong()); u32(dataBytes.size.toLong())
        u16(nameBytes.size); u16(0); u16(0); u16(0); u16(0)
        u32(0xA1FF0000L)
        u32(0L)
        out.write(nameBytes)
        val cdSize = out.size() - cdOffset
        u32(0x06054B50L); u16(0); u16(0); u16(1); u16(1)
        u32(cdSize.toLong()); u32(cdOffset.toLong()); u16(0)
        return out.toByteArray()
    }
}
