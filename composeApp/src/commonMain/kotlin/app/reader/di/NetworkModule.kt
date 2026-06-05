package app.reader.di

import app.reader.core.network.buildHttpClient
import io.ktor.client.HttpClient
import org.koin.dsl.module

/** 网络层 DI：全局共享 HttpClient（M7 引入，供远程书源使用）。 */
val networkModule = module {
    single<HttpClient> { buildHttpClient() }
}
