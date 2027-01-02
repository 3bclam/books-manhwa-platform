package com.booksmanhwa.platform

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.booksmanhwa.platform.core.network.IanaIpAddressPolicy
import com.booksmanhwa.platform.core.network.SafeHttpClientFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.URI

class BooksManhwaApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val safeImageClient: OkHttpClient = SafeHttpClientFactory.createUntrustedClient(
            addressPolicy = IanaIpAddressPolicy
        ).newBuilder()
            .addInterceptor(SafeHttpsImageRedirectInterceptor())
            .build()

        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { safeImageClient }))
            }
            .build()
    }
}

/**
 * Allows up to 3 HTTPS-only redirects for remote cover/page images while revalidating
 * every target host against [IanaIpAddressPolicy] and stripping ambient credential headers.
 */
private class SafeHttpsImageRedirectInterceptor : Interceptor {
    private val maxRedirects = 3
    private val credentialHeaders = setOf("cookie", "cookie2", "authorization", "proxy-authorization")

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        if (!request.url.isHttps) {
            throw IOException("Only HTTPS image URLs are allowed")
        }
        var host = request.url.host
        if (IanaIpAddressPolicy.isBlockedLiteralHost(host)) {
            throw IOException("Blocked non-public image host: $host")
        }

        var response = chain.proceed(request)
        var hops = 0
        while (response.code in setOf(301, 302, 303, 307, 308) && hops < maxRedirects) {
            val location = response.header("Location") ?: return response
            val resolved = request.url.resolve(location) ?: return response
            if (!resolved.isHttps) {
                response.close()
                throw IOException("Refused non-HTTPS image redirect")
            }
            val rawUri = runCatching { URI(resolved.toString()) }.getOrNull()
            if (rawUri?.rawUserInfo != null || resolved.username.isNotEmpty() || resolved.password.isNotEmpty()) {
                response.close()
                throw IOException("Refused image redirect with credentials")
            }
            if (IanaIpAddressPolicy.isBlockedLiteralHost(resolved.host)) {
                response.close()
                throw IOException("Blocked non-public image redirect host: ${resolved.host}")
            }
            response.close()
            val reqBuilder = request.newBuilder().url(resolved)
            val originChanged = !resolved.host.equals(request.url.host, ignoreCase = true) ||
                resolved.port != request.url.port
            if (originChanged) {
                credentialHeaders.forEach { reqBuilder.removeHeader(it) }
            }
            request = reqBuilder.build()
            response = chain.proceed(request)
            hops++
        }
        return response
    }
}
