package app.reader.di

import app.reader.data.source.SourceImporter
import app.reader.data.source.SourceRegistry
import app.reader.data.source.mock.MockMangaSource
import app.reader.data.source.mock.MockNovelSource
import org.koin.dsl.module

/**
 * 书源相关 DI 模块。
 *
 * M6 骨架仅注册 Mock 源；SourceImporter 依赖 importModule 提供的 ImportOrchestrator。
 */
val sourceModule = module {
    single { MockNovelSource() }
    single { MockMangaSource() }
    single { SourceRegistry(listOf(get<MockNovelSource>(), get<MockMangaSource>())) }
    single { SourceImporter(get()) }
}
