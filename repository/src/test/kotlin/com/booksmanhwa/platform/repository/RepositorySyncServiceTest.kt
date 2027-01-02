package com.booksmanhwa.platform.repository

import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.network.AddressPolicy
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.SafeHttpClientFactory
import com.booksmanhwa.platform.core.security.Ed25519SignatureVerifier
import com.booksmanhwa.platform.core.security.JsonCanonicalizer
import com.booksmanhwa.platform.core.security.StreamingSha256Digest
import com.booksmanhwa.platform.extensions.api.ExtensionCapability
import com.booksmanhwa.platform.extensions.api.ExtensionPermissions
import com.google.crypto.tink.subtle.Ed25519Sign
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Dns
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RepositorySyncServiceTest {

    private fun signedManifestJson(
        keyPair: Ed25519Sign.KeyPair,
        repoId: String = "official.books",
        versionCode: Int = 2,
        apiVersion: Int = 1,
        domains: List<String> = listOf("gutendex.com"),
        capabilities: List<String> = listOf("NETWORK_HTTPS"),
        bundleBytes: ByteArray = buildSampleBundle("org.booksmanhwa.sample", versionCode, apiVersion, domains, capabilities),
        bundleSignerKeyPair: Ed25519Sign.KeyPair = keyPair
    ): Pair<String, ByteArray> {
        val pubB64 = Base64.getEncoder().encodeToString(keyPair.publicKey)
        val bundleSha = StreamingSha256Digest.sha256Hex(bundleBytes)
        val bundleSigB64 = Base64.getEncoder().encodeToString(
            Ed25519Sign(bundleSignerKeyPair.privateKey).sign(bundleBytes)
        )
        val domainsJson = domains.joinToString(",") { "\"$it\"" }
        val capsJson = capabilities.joinToString(",") { "\"$it\"" }
        val unsignedJson = """
            {
              "schemaVersion": 1,
              "repositoryId": "$repoId",
              "name": "Test Repo",
              "publisher": { "name": "Test Publisher" },
              "baseUrl": "https://repo.example.org",
              "signing": { "algorithm": "Ed25519", "keyId": "key-2026-test", "publicKeyBase64": "$pubB64" },
              "generatedAt": "2026-12-31T00:00:00Z",
              "extensions": [{
                "id": "org.booksmanhwa.sample",
                "name": "Sample Books",
                "versionName": "1.$versionCode.0",
                "versionCode": $versionCode,
                "apiVersion": $apiVersion,
                "runtimeType": "DECLARATIVE_PIPELINE",
                "contentKinds": ["BOOK_EPUB"],
                "languages": ["en", "ar"],
                "packageUrl": "https://repo.example.org/sample.bmext",
                "sha256": "$bundleSha",
                "sizeBytes": ${bundleBytes.size},
                "permissions": { "networkDomains": [$domainsJson], "capabilities": [$capsJson] },
                "bundleSignatureBase64": "$bundleSigB64"
              }]
            }
        """.trimIndent()
        val canonical = JsonCanonicalizer.canonicalizeBytes(Json.parseToJsonElement(unsignedJson).jsonObject)
        val sigB64 = Base64.getEncoder().encodeToString(Ed25519Sign(keyPair.privateKey).sign(canonical))
        val signedJson = unsignedJson.dropLast(1) + ""","signature":{"algorithm":"Ed25519","keyId":"key-2026-test","canonicalization":"RFC8785-JCS","sigBase64":"$sigB64"}}"""
        return signedJson to bundleBytes
    }

    private fun buildSampleBundle(
        id: String,
        versionCode: Int,
        apiVersion: Int,
        domains: List<String>,
        capabilities: List<String>
    ): ByteArray {
        val domainsJson = domains.joinToString(",") { "\"$it\"" }
        val capsJson = capabilities.joinToString(",") { "\"$it\"" }
        val extManifest = """
            {
              "manifestVersion": 1,
              "id": "$id",
              "name": "Sample Books",
              "versionName": "1.$versionCode.0",
              "versionCode": $versionCode,
              "apiVersion": $apiVersion,
              "runtimeType": "DECLARATIVE_PIPELINE",
              "entrypoint": "pipeline.json",
              "contentKinds": ["BOOK_EPUB"],
              "languages": ["en", "ar"],
              "permissions": { "networkDomains": [$domainsJson], "capabilities": [$capsJson] },
              "author": { "name": "Tester" }
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val pipeline = """{"mode":"JSON_API","searchUrlTemplate":"https://gutendex.com/books/?search={query}"}"""
            .toByteArray(StandardCharsets.UTF_8)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("extension.json")); zos.write(extManifest); zos.closeEntry()
            zos.putNextEntry(ZipEntry("pipeline.json")); zos.write(pipeline); zos.closeEntry()
        }
        return baos.toByteArray()
    }

    private fun loopbackExecutor(): Triple<MockWebServer, BoundedRedirectExecutor, String> {
        val cert = HeldCertificate.Builder()
            .addSubjectAlternativeName("repo.example.test")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val server = MockWebServer().apply {
            useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory())
            start()
        }
        val allowAll = object : AddressPolicy {
            override fun isBlockedLiteralHost(host: String): Boolean = host.isBlank()
            override fun isGloballyRoutable(address: InetAddress): Boolean = true
        }
        val localDns = Dns { listOf(InetAddress.getByName("127.0.0.1")) }
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = SafeHttpClientFactory.createUntrustedClient(
            dnsDelegate = localDns,
            addressPolicy = allowAll,
            sslSocketFactory = clientCerts.sslSocketFactory(),
            trustManager = clientCerts.trustManager
        )
        return Triple(server, BoundedRedirectExecutor(client, allowAll), "https://repo.example.test:${server.port}/repository.json")
    }

    @Test
    fun officialRepositoryConfigPinnedKeyMatchesFingerprintAndUrl() {
        assertTrue(Ed25519SignatureVerifier.isValidPublicKeyBase64(OfficialRepositoryConfig.PINNED_PUBLIC_KEY_BASE64))
        assertEquals(
            OfficialRepositoryConfig.KEY_FINGERPRINT_SHA256,
            Ed25519SignatureVerifier.keyFingerprintSha256(OfficialRepositoryConfig.PINNED_PUBLIC_KEY_BASE64)
        )
        assertTrue(OfficialRepositoryConfig.isOfficialManifestUrl(OfficialRepositoryConfig.MANIFEST_URL))
        assertTrue(OfficialRepositoryConfig.isOfficialManifestUrl("HTTPS://3BCLAM.GITHUB.IO/books-manhwa-platform/official/v1/repository.json/"))
        assertFalse(OfficialRepositoryConfig.isOfficialManifestUrl("https://evil.example.org/repository.json"))
    }

    @Test
    fun officialRepoSyncVerifiesSignatureSupportsEtagAndDetectsTampering() = runTest {
        val (server, executor, url) = loopbackExecutor()
        try {
            val keyPair = Ed25519Sign.KeyPair.newKeyPair()
            val otherKey = Ed25519Sign.KeyPair.newKeyPair()
            val pubB64 = Base64.getEncoder().encodeToString(keyPair.publicKey)
            val (manifestJson, bundleBytes) = signedManifestJson(keyPair)
            val (wrongSignerManifest, wrongSignerBundle) = signedManifestJson(keyPair, bundleSignerKeyPair = otherKey)

            server.enqueue(MockResponse.Builder().code(200).addHeader("ETag", "\"v1\"").body(manifestJson).build())
            server.enqueue(MockResponse.Builder().code(304).addHeader("ETag", "\"v1\"").build())
            server.enqueue(MockResponse.Builder().code(200).body(manifestJson.replace("Sample Books", "Evil Books")).build())
            server.enqueue(MockResponse.Builder().code(200).body("""{"status":"ok"}""").build())
            server.enqueue(MockResponse.Builder().code(503).build())

            val service = RepositorySyncService(executor, officialPinnedPublicKeysBase64 = setOf(pubB64))
            val res1 = service.syncRepository(RepositoryTrustState(url, RepositoryTier.OFFICIAL))
            assertTrue(res1 is RepositorySyncResult.Verified)
            val verified = res1 as RepositorySyncResult.Verified
            assertEquals(RepositoryHealth.HEALTHY, verified.health)
            assertEquals("\"v1\"", verified.etag)

            val res2 = service.syncRepository(RepositoryTrustState(url, RepositoryTier.OFFICIAL, cachedEtag = "\"v1\""))
            assertTrue(res2 is RepositorySyncResult.NotModified)

            val res3 = service.syncRepository(RepositoryTrustState(url, RepositoryTier.OFFICIAL))
            assertTrue(res3 is RepositorySyncResult.Failed && res3.health == RepositoryHealth.SIGNATURE_MISMATCH)

            val healthUrl = url.replace("repository.json", "health.json")
            assertEquals(RepositoryHealth.HEALTHY, service.checkHealthEndpoint(healthUrl))
            assertEquals(RepositoryHealth.DEGRADED, service.checkHealthEndpoint(healthUrl))

            val entry = verified.manifest.extensions.first()
            assertTrue(service.verifyExtensionBundle(bundleBytes, entry, pubB64) is BundleVerificationResult.Verified)
            val tamperedBundle = bundleBytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
            assertTrue(service.verifyExtensionBundle(tamperedBundle, entry, pubB64) is BundleVerificationResult.Rejected)

            // Reject invalid bundle signature even when SHA-256 matches index entry.
            val wrongVerified = service.verifyManifestJson(wrongSignerManifest, RepositoryTrustState(url, RepositoryTier.OFFICIAL), null) as RepositorySyncResult.Verified
            assertTrue(service.verifyExtensionBundle(wrongSignerBundle, wrongVerified.manifest.extensions.first(), pubB64) is BundleVerificationResult.Rejected)
        } finally {
            server.close()
        }
    }

    @Test
    fun externalRepoRequiresTofuAndRejectsKeyRotationAndFlagsIncompatibleApiAndEscalation() = runTest {
        val (server, executor, url) = loopbackExecutor()
        try {
            val keyA = Ed25519Sign.KeyPair.newKeyPair()
            val keyB = Ed25519Sign.KeyPair.newKeyPair()
            val pubA = Base64.getEncoder().encodeToString(keyA.publicKey)
            val (manifestA, _) = signedManifestJson(
                keyPair = keyA,
                repoId = "community.repo",
                versionCode = 3,
                domains = listOf("gutendex.com", "extra.example.org"),
                capabilities = listOf("NETWORK_HTTPS", "EXTENSION_KV_STORE")
            )
            val (manifestB, _) = signedManifestJson(keyPair = keyB, repoId = "community.repo", versionCode = 1)
            val (futureApiManifest, _) = signedManifestJson(keyPair = keyA, repoId = "community.repo", versionCode = 4, apiVersion = 99)

            val service = RepositorySyncService(executor, currentAppVersionCode = 1)
            val tofu = service.verifyManifestJson(manifestA, RepositoryTrustState(url, RepositoryTier.EXTERNAL), null)
            assertTrue(tofu is RepositorySyncResult.PendingTrustConfirmation)

            val pinnedState = RepositoryTrustState(url, RepositoryTier.EXTERNAL, pinnedPublicKeyBase64 = pubA)
            val installed = mapOf(
                "org.booksmanhwa.sample" to InstalledExtensionState(
                    extensionId = "org.booksmanhwa.sample",
                    versionCode = 2,
                    permissions = ExtensionPermissions(setOf("gutendex.com"), setOf(ExtensionCapability.NETWORK_HTTPS))
                )
            )
            val verified = service.verifyManifestJson(manifestA, pinnedState, null, installed) as RepositorySyncResult.Verified
            val eval = verified.extensionEvaluations.first()
            assertTrue(eval.isUpdateAvailable)
            assertFalse(eval.isRollbackBlocked)
            assertTrue(eval.requiresPermissionReview)

            val futureVerified = service.verifyManifestJson(futureApiManifest, pinnedState, null) as RepositorySyncResult.Verified
            assertFalse(futureVerified.extensionEvaluations.first().isCompatible)

            val rotated = service.verifyManifestJson(manifestB, pinnedState, null)
            assertTrue(rotated is RepositorySyncResult.Failed && rotated.health == RepositoryHealth.SIGNATURE_MISMATCH)

            val olderInstalled = mapOf(
                "org.booksmanhwa.sample" to InstalledExtensionState(
                    extensionId = "org.booksmanhwa.sample",
                    versionCode = 5,
                    permissions = ExtensionPermissions(setOf("gutendex.com"), setOf(ExtensionCapability.NETWORK_HTTPS))
                )
            )
            val rollbackCheck = service.verifyManifestJson(manifestA, pinnedState, null, olderInstalled) as RepositorySyncResult.Verified
            assertTrue(rollbackCheck.extensionEvaluations.first().isRollbackBlocked)
            assertFalse(rollbackCheck.extensionEvaluations.first().isUpdateAvailable)
        } finally {
            server.close()
        }
    }
}
