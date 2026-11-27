package com.tripnavigator.app.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message) {
    /** The request itself was refused (bad or restricted key, API not enabled): retrying won't help. */
    val isPermanent: Boolean get() = code in 400..499 && code != 408 && code != 429
}

object Http {
    /**
     * Wikimedia asks API clients to identify themselves. If you publish the app, add a contact
     * URL or email here (https://meta.wikimedia.org/wiki/User-Agent_policy).
     */
    const val USER_AGENT = "TripNavigator/0.1 (Android; offline trip planner)"

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()
}

/** Runs the call on the IO dispatcher and returns the body, throwing [ApiException] on HTTP errors. */
suspend fun OkHttpClient.fetch(request: Request): String = withContext(Dispatchers.IO) {
    newCall(request).execute().use { response: Response ->
        val body = response.body.string()
        if (!response.isSuccessful) {
            throw ApiException(response.code, googleErrorMessage(body) ?: "HTTP ${response.code}")
        }
        body
    }
}

suspend fun OkHttpClient.fetchBytes(request: Request, maxBytes: Long): ByteArray = withContext(Dispatchers.IO) {
    newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw ApiException(response.code, "HTTP ${response.code}")
        val body = response.body
        if (body.contentLength() > maxBytes) throw IOException("Image too large")
        body.bytes().also { if (it.size > maxBytes) throw IOException("Image too large") }
    }
}

/** Pulls `error.message` out of a Google API error body. */
private fun googleErrorMessage(body: String): String? = runCatching {
    Http.json.parseToJsonElement(body).let { root ->
        (root as? kotlinx.serialization.json.JsonObject)?.get("error")
            ?.let { it as? kotlinx.serialization.json.JsonObject }
            ?.get("message")?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
    }
}.getOrNull()
