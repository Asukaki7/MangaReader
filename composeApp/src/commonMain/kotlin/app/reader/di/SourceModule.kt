package app.reader.di

import app.reader.data.source.SourceImporter
import app.reader.data.source.SourceRegistry
import app.reader.data.source.mock.MockMangaSource
import app.reader.data.source.mock.MockNovelSource
import app.reader.data.source.remote.GutendexApi
import app.reader.data.source.remote.GutendexSource
import app.reader.data.source.remote.OpdsSource
import org.koin.dsl.module

/**
 * 书源相关 DI 模块。
 *
 * Mock 源在前（离线即可演示），M7 起追加真实远程源 Gutendex；
 * SourceImporter 依赖 importModule 的 ImportOrchestrator，GutendexApi 依赖 networkModule 的 HttpClient。
 */
val sourceModule = module {
    single { MockNovelSource() }
    single { MockMangaSource() }
    single { GutendexApi(get()) }
    single { GutendexSource(get()) }
    single { OpdsSource(get(), get()) }
    single {
        SourceRegistry(
            listOf(
                get<MockNovelSource>(),
                get<MockMangaSource>(),
                get<GutendexSource>(),
                get<OpdsSource>(),
            ),
        )
    }
    single { SourceImporter(get(), get()) }
}
