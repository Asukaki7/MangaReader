package app.reader.core.network

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * 构建全局共享的 Ktor [HttpClient]。
 *
 * 引擎不显式指定：Android sourceSet 提供 OkHttp、iOS 提供 Darwin，
 * `HttpClient { }` 从 classpath 自动发现对应引擎，无需 expect/actual。
 */
fun buildHttpClient(): HttpClient = HttpClient {
    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                isLenient = true
            },
        )
    }
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        requestTimeoutMillis = 30_000
        socketTimeoutMillis = 30_000
    }
}
