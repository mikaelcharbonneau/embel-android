package com.embel.android.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.serialization.json.Json

/** The one HTTP client and JSON reader the app's own requests share. */
object Http {
    val client: HttpClient by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 30_000
                socketTimeoutMillis = 30_000
            }
            // Answers other than 2xx are read and turned into WebApiError by the callers.
            expectSuccess = false
        }
    }

    /** Lenient about fields the app does not read, strict about the ones it does. */
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }
}
