package com.watchwebhooks.network

import com.watchwebhooks.data.HttpMethod
import com.watchwebhooks.data.WebhookItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

sealed interface WebhookResult {
    data class Success(val code: Int, val elapsedMs: Long) : WebhookResult
    data class Failure(val message: String, val code: Int? = null) : WebhookResult
}

class WebhookClient(
    private val client: OkHttpClient = defaultOkHttpClient()
) {
    private val insecureClient: OkHttpClient by lazy { buildInsecureOkHttpClient(client) }

    suspend fun trigger(item: WebhookItem): WebhookResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        try {
            val requestBuilder = Request.Builder().url(item.url)
            when (item.method) {
                HttpMethod.POST -> {
                    val bodyBytes = item.body.trim()
                    val requestBody = if (bodyBytes.isNotEmpty()) {
                        bodyBytes.toRequestBody(JSON_MEDIA_TYPE)
                    } else {
                        ByteArray(0).toRequestBody(null)
                    }
                    requestBuilder.post(requestBody)
                }

                HttpMethod.GET -> {
                    requestBuilder.get()
                }
            }

            val activeClient = if (item.allowInsecureTls) insecureClient else client
            activeClient.newCall(requestBuilder.build()).execute().use { response ->
                val elapsed = System.currentTimeMillis() - startMs
                if (response.isSuccessful) {
                    WebhookResult.Success(response.code, elapsed)
                } else {
                    WebhookResult.Failure(
                        message = "HTTP ${response.code}",
                        code = response.code
                    )
                }
            }
        } catch (e: IOException) {
            val msg = e.message?.take(40) ?: "Network error"
            WebhookResult.Failure(msg)
        } catch (e: IllegalArgumentException) {
            WebhookResult.Failure(e.message ?: "Invalid URL")
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        private fun buildInsecureOkHttpClient(base: OkHttpClient): OkHttpClient {
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
            }
            return base.newBuilder()
                .sslSocketFactory(sslContext.socketFactory, trustAll)
                .hostnameVerifier { _, _ -> true }
                .build()
        }
    }
}
