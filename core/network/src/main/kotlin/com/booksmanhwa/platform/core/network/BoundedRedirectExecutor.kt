package com.booksmanhwa.platform.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI

sealed interface StreamingDownloadResult {
    data class Success(
        val statusCode: Int,
        val finalUrl: String,
        val bytesWritten: Long,
        val headers: Map<String, List<String>>,
        val redirectCount: Int
    ) : StreamingDownloadResult

    data class Failure(
        val code: NetworkErrorCode,
        val message: String,
        val cause: Throwable? = null
    ) : StreamingDownloadResult
}

/**
 * Executes HTTPS requests with manual bounded redirects, strict per-hop SSRF
 * and domain-allowlist revalidation, origin-based credential stripping,
 * streaming byte limits, ETag support, and per-domain rate limiting.
 */
class BoundedRedirectExecutor(
    private val client: OkHttpClient,
    private val addressPolicy: AddressPolicy = IanaIpAddressPolicy,
    private val rateLimiter: DomainRateLimiter? = null
) {
    private val sensitiveCredentialHeaders = setOf(
        "cookie",
        "cookie2",
        "authorization",
        "proxy-authorization"
    )

    suspend fun execute(requestSpec: NetworkRequest): NetworkResult = withContext(Dispatchers.IO) {
        var currentUrl = when (val initCheck = parseAndValidateHttpsUrl(requestSpec.url, requestSpec.isDomainAllowed)) {
            is UrlCheck.Failure -> return@withContext initCheck.result
            is UrlCheck.Ok -> initCheck.url
        }
        var currentMethod = requestSpec.method.uppercase()
        var currentBody = requestSpec.body
        var currentContentType = requestSpec.contentType
        var currentHeaders = requestSpec.headers.toMutableMap()
        if (!requestSpec.ifNoneMatch.isNullOrBlank()) {
            currentHeaders["If-None-Match"] = requestSpec.ifNoneMatch
        }

        var activeOrigin = NetworkOrigin.of(currentUrl.scheme, currentUrl.host, currentUrl.port)
        var redirects = 0

        for (hop in 0..requestSpec.maxRedirects) {
            rateLimiter?.acquire(currentUrl.host)

            val okReq = buildOkHttpRequest(
                url = currentUrl,
                method = currentMethod,
                headers = currentHeaders,
                body = currentBody,
                contentType = currentContentType
            )

            val response = try {
                client.newCall(okReq).execute()
            } catch (e: BlockedAddressException) {
                return@withContext NetworkResult.Failure(
                    code = NetworkErrorCode.BLOCKED_ADDRESS,
                    message = e.message ?: "Blocked address",
                    cause = e
                )
            } catch (e: java.net.UnknownHostException) {
                return@withContext NetworkResult.Failure(
                    code = NetworkErrorCode.DNS_FAILURE,
                    message = "DNS resolution failed for ${currentUrl.host}",
                    cause = e
                )
            } catch (e: IOException) {
                return@withContext NetworkResult.Failure(
                    code = NetworkErrorCode.IO_FAILURE,
                    message = e.message ?: "Network I/O failure",
                    cause = e
                )
            }

            response.use { resp ->
                when (resp.code) {
                    304 -> return@withContext NetworkResult.NotModified(
                        finalUrl = currentUrl.toString(),
                        etag = resp.header("ETag"),
                        redirectCount = redirects
                    )

                    301, 302, 303, 307, 308 -> {
                        if (redirects >= requestSpec.maxRedirects) {
                            return@withContext NetworkResult.Failure(
                                code = NetworkErrorCode.TOO_MANY_REDIRECTS,
                                message = "Exceeded maximum redirect hops (${requestSpec.maxRedirects})"
                            )
                        }
                        val location = resp.header("Location")
                            ?: return@withContext NetworkResult.Failure(
                                code = NetworkErrorCode.INVALID_REDIRECT,
                                message = "Redirect ${resp.code} missing Location header"
                            )
                        val resolvedTarget = currentUrl.resolve(location)
                            ?: return@withContext NetworkResult.Failure(
                                code = NetworkErrorCode.INVALID_REDIRECT,
                                message = "Malformed redirect Location header"
                            )
                        val nextUrl = when (val check = parseAndValidateHttpsUrl(resolvedTarget.toString(), requestSpec.isDomainAllowed)) {
                            is UrlCheck.Failure -> return@withContext check.result
                            is UrlCheck.Ok -> check.url
                        }
                        val nextOrigin = NetworkOrigin.of(nextUrl.scheme, nextUrl.host, nextUrl.port)
                        if (nextOrigin != activeOrigin) {
                            currentHeaders = currentHeaders
                                .filterKeys { it.lowercase() !in sensitiveCredentialHeaders }
                                .toMutableMap()
                            activeOrigin = nextOrigin
                        }
                        if (resp.code == 303 && currentMethod != "GET" && currentMethod != "HEAD") {
                            currentMethod = "GET"
                            currentBody = null
                            currentContentType = null
                        } else if ((resp.code == 301 || resp.code == 302) && currentMethod == "POST") {
                            currentMethod = "GET"
                            currentBody = null
                            currentContentType = null
                        }
                        currentUrl = nextUrl
                        redirects++
                    }

                    else -> {
                        val contentLen = resp.body.contentLength()
                        if (contentLen > requestSpec.maxResponseBytes) {
                            return@withContext NetworkResult.Failure(
                                code = NetworkErrorCode.RESPONSE_TOO_LARGE,
                                message = "Declared Content-Length ($contentLen) exceeds limit (${requestSpec.maxResponseBytes})"
                            )
                        }
                        val bytes = try {
                            readBoundedBytes(resp.body.byteStream(), requestSpec.maxResponseBytes)
                        } catch (e: ResponseTooLargeException) {
                            return@withContext NetworkResult.Failure(
                                code = NetworkErrorCode.RESPONSE_TOO_LARGE,
                                message = e.message ?: "Response exceeded byte limit",
                                cause = e
                            )
                        } catch (e: IOException) {
                            return@withContext NetworkResult.Failure(
                                code = NetworkErrorCode.IO_FAILURE,
                                message = e.message ?: "Failed reading response stream",
                                cause = e
                            )
                        }
                        return@withContext NetworkResult.Success(
                            statusCode = resp.code,
                            finalUrl = currentUrl.toString(),
                            body = bytes,
                            headers = resp.headers.toMultimap(),
                            redirectCount = redirects
                        )
                    }
                }
            }
        }
        return@withContext NetworkResult.Failure(
            code = NetworkErrorCode.TOO_MANY_REDIRECTS,
            message = "Exceeded maximum redirect hops (${requestSpec.maxRedirects})"
        )
    }

    /**
     * Streams a large HTTPS response directly into [onChunk] without buffering the entire body in RAM,
     * applying the exact same manual redirects, per-hop SSRF/domain checks, credential stripping,
     * and byte-cap enforcement as [execute].
     */
    suspend fun executeToSink(
        requestSpec: NetworkRequest,
        onChunk: suspend (buffer: ByteArray, length: Int, totalRead: Long, declaredContentLength: Long) -> Unit
    ): StreamingDownloadResult = withContext(Dispatchers.IO) {
        var currentUrl = when (val initCheck = parseAndValidateHttpsUrl(requestSpec.url, requestSpec.isDomainAllowed)) {
            is UrlCheck.Failure -> return@withContext StreamingDownloadResult.Failure(
                initCheck.result.code, initCheck.result.message, initCheck.result.cause
            )
            is UrlCheck.Ok -> initCheck.url
        }
        var currentHeaders = requestSpec.headers.toMutableMap()
        var activeOrigin = NetworkOrigin.of(currentUrl.scheme, currentUrl.host, currentUrl.port)
        var redirects = 0

        for (hop in 0..requestSpec.maxRedirects) {
            rateLimiter?.acquire(currentUrl.host)
            val okReq = buildOkHttpRequest(
                url = currentUrl,
                method = "GET",
                headers = currentHeaders,
                body = null,
                contentType = null
            )
            val response = try {
                client.newCall(okReq).execute()
            } catch (e: BlockedAddressException) {
                return@withContext StreamingDownloadResult.Failure(
                    NetworkErrorCode.BLOCKED_ADDRESS, e.message ?: "Blocked address", e
                )
            } catch (e: java.net.UnknownHostException) {
                return@withContext StreamingDownloadResult.Failure(
                    NetworkErrorCode.DNS_FAILURE, "DNS resolution failed for ${currentUrl.host}", e
                )
            } catch (e: IOException) {
                return@withContext StreamingDownloadResult.Failure(
                    NetworkErrorCode.IO_FAILURE, e.message ?: "Network I/O failure", e
                )
            }

            response.use { resp ->
                when (resp.code) {
                    301, 302, 303, 307, 308 -> {
                        if (redirects >= requestSpec.maxRedirects) {
                            return@withContext StreamingDownloadResult.Failure(
                                NetworkErrorCode.TOO_MANY_REDIRECTS,
                                "Exceeded maximum redirect hops (${requestSpec.maxRedirects})"
                            )
                        }
                        val location = resp.header("Location")
                            ?: return@withContext StreamingDownloadResult.Failure(
                                NetworkErrorCode.INVALID_REDIRECT,
                                "Redirect ${resp.code} missing Location header"
                            )
                        val resolvedTarget = currentUrl.resolve(location)
                            ?: return@withContext StreamingDownloadResult.Failure(
                                NetworkErrorCode.INVALID_REDIRECT,
                                "Malformed redirect Location header"
                            )
                        val nextUrl = when (val check = parseAndValidateHttpsUrl(resolvedTarget.toString(), requestSpec.isDomainAllowed)) {
                            is UrlCheck.Failure -> return@withContext StreamingDownloadResult.Failure(
                                check.result.code, check.result.message, check.result.cause
                            )
                            is UrlCheck.Ok -> check.url
                        }
                        val nextOrigin = NetworkOrigin.of(nextUrl.scheme, nextUrl.host, nextUrl.port)
                        if (nextOrigin != activeOrigin) {
                            currentHeaders = currentHeaders
                                .filterKeys { it.lowercase() !in sensitiveCredentialHeaders }
                                .toMutableMap()
                            activeOrigin = nextOrigin
                        }
                        currentUrl = nextUrl
                        redirects++
                    }

                    else -> {
                        val contentLen = resp.body.contentLength()
                        if (contentLen > requestSpec.maxResponseBytes) {
                            return@withContext StreamingDownloadResult.Failure(
                                NetworkErrorCode.RESPONSE_TOO_LARGE,
                                "Declared Content-Length ($contentLen) exceeds limit (${requestSpec.maxResponseBytes})"
                            )
                        }
                        var total = 0L
                        val buf = ByteArray(16 * 1024)
                        try {
                            resp.body.byteStream().use { input ->
                                while (true) {
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    total += read
                                    if (total > requestSpec.maxResponseBytes) {
                                        return@withContext StreamingDownloadResult.Failure(
                                            NetworkErrorCode.RESPONSE_TOO_LARGE,
                                            "Download stream exceeded limit of ${requestSpec.maxResponseBytes} bytes"
                                        )
                                    }
                                    onChunk(buf, read, total, contentLen)
                                }
                            }
                        } catch (e: IOException) {
                            return@withContext StreamingDownloadResult.Failure(
                                NetworkErrorCode.IO_FAILURE, e.message ?: "Failed streaming response", e
                            )
                        }
                        return@withContext StreamingDownloadResult.Success(
                            statusCode = resp.code,
                            finalUrl = currentUrl.toString(),
                            bytesWritten = total,
                            headers = resp.headers.toMultimap(),
                            redirectCount = redirects
                        )
                    }
                }
            }
        }
        return@withContext StreamingDownloadResult.Failure(
            NetworkErrorCode.TOO_MANY_REDIRECTS,
            "Exceeded maximum redirect hops (${requestSpec.maxRedirects})"
        )
    }

    private sealed interface UrlCheck {
        data class Ok(val url: HttpUrl) : UrlCheck
        data class Failure(val result: NetworkResult.Failure) : UrlCheck
    }

    private fun parseAndValidateHttpsUrl(
        rawUrl: String,
        isDomainAllowed: ((String) -> Boolean)?
    ): UrlCheck {
        val trimmed = rawUrl.trim()
        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return UrlCheck.Failure(NetworkResult.Failure(NetworkErrorCode.INVALID_URL, "Malformed URL syntax", e))
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https") {
            return UrlCheck.Failure(
                NetworkResult.Failure(NetworkErrorCode.HTTPS_REQUIRED, "Only HTTPS URLs are allowed (got '${scheme ?: "none"}')")
            )
        }
        if (uri.rawUserInfo != null) {
            return UrlCheck.Failure(
                NetworkResult.Failure(NetworkErrorCode.USERINFO_FORBIDDEN, "Embedded URL credentials are forbidden")
            )
        }
        val httpUrl = trimmed.toHttpUrlOrNull()
            ?: return UrlCheck.Failure(NetworkResult.Failure(NetworkErrorCode.INVALID_URL, "Invalid HTTPS URL"))
        if (httpUrl.username.isNotEmpty() || httpUrl.password.isNotEmpty()) {
            return UrlCheck.Failure(
                NetworkResult.Failure(NetworkErrorCode.USERINFO_FORBIDDEN, "Embedded URL credentials are forbidden")
            )
        }
        val rawHost = uri.rawAuthority?.substringBefore('@')?.let { auth ->
            if (auth.startsWith("[")) auth.substringBefore(']') + "]" else auth.substringBefore(':')
        } ?: httpUrl.host
        if (addressPolicy.isBlockedLiteralHost(rawHost)) {
            return UrlCheck.Failure(
                NetworkResult.Failure(NetworkErrorCode.BLOCKED_ADDRESS, "Blocked host or non-global IP literal: $rawHost")
            )
        }
        if (isDomainAllowed != null && !isDomainAllowed(httpUrl.host.lowercase())) {
            return UrlCheck.Failure(
                NetworkResult.Failure(NetworkErrorCode.DOMAIN_NOT_ALLOWED, "Domain '${httpUrl.host}' is not permitted")
            )
        }
        return UrlCheck.Ok(httpUrl)
    }

    private fun buildOkHttpRequest(
        url: HttpUrl,
        method: String,
        headers: Map<String, String>,
        body: ByteArray?,
        contentType: String?
    ): Request {
        val headerBuilder = Headers.Builder()
        headers.forEach { (k, v) -> headerBuilder.add(k, v) }
        val reqBody = when (method) {
            "GET", "HEAD" -> null
            else -> (body ?: ByteArray(0)).toRequestBody(contentType?.toMediaTypeOrNull())
        }
        return Request.Builder()
            .url(url)
            .headers(headerBuilder.build())
            .method(method, reqBody)
            .build()
    }

    private class ResponseTooLargeException(message: String) : IOException(message)

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        stream.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw ResponseTooLargeException("Response stream exceeded limit of $maxBytes bytes")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }
}
