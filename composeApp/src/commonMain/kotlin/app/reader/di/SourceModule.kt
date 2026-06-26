package app.reader.di

import app.reader.data.source.SourceImporter
import app.reader.data.source.RemoteMangaImageLoader
import app.reader.data.source.RemoteMangaManifestRepository
import app.reader.data.source.SourceRegistry
import app.reader.data.source.remote.BaoziManhuaSource
import app.reader.data.source.remote.ChingWinSource
import app.reader.data.source.remote.CopyMangaSource
import app.reader.data.source.remote.GutendexApi
import app.reader.data.source.remote.GutendexSource
import app.reader.data.source.remote.ManwaYuSource
import app.reader.data.source.remote.OpdsSource
import app.reader.data.source.remote.SfacgSource
import app.reader.data.source.remote.VomicMhAuthenticator
import app.reader.data.source.remote.VomicMhSource
import org.koin.dsl.module

/**
 * 书源相关 DI 模块。
 *
 * M7 起接入真实远程源 Gutendex；SF 只导入公开免费章节，中文在线漫画源导入远程章节快照。
 * 中文正版/受限制源只提供外部阅读/购买入口，不导入受版权保护的正文或图片。
 * SourceImporter 依赖 importModule 的 ImportOrchestrator，远程源依赖 networkModule 的 HttpClient。
 */
val sourceModule = module {
    single { GutendexApi(get()) }
    single { GutendexSource(get()) }
    single { SfacgSource(get()) }
    single { ChingWinSource(get()) }
    single { CopyMangaSource(get(), get()) }
    single { ManwaYuSource(get()) }
    single { VomicMhAuthenticator(get()) }
    single { VomicMhSource(get(), get()) }
    single { BaoziManhuaSource(get()) }
    single { OpdsSource(get(), get()) }
    single {
        SourceRegistry(
            listOf(
                get<SfacgSource>(),
                get<ManwaYuSource>(),
                get<CopyMangaSource>(),
                get<VomicMhSource>(),
                get<BaoziManhuaSource>(),
                get<GutendexSource>(),
                get<ChingWinSource>(),
                get<OpdsSource>(),
            ),
        )
    }
    single { SourceImporter(get(), get()) }
    single { RemoteMangaImageLoader(get(), get()) }
    single { RemoteMangaManifestRepository(get()) }
}
