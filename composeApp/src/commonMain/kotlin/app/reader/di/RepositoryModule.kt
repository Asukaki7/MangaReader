package app.reader.di

import app.reader.data.repository.BookRepository
import app.reader.data.repository.CopyMangaPreferencesRepository
import app.reader.data.repository.CopyMangaTokenProvider
import app.reader.data.repository.MangaReaderPreferencesRepository
import app.reader.data.repository.NovelReaderPreferencesRepository
import app.reader.data.repository.OpdsPreferencesRepository
import app.reader.data.repository.ReaderDeviceControlsRepository
import app.reader.data.repository.ReadingExperienceRepository
import app.reader.data.repository.RemoteMangaDownloadRepository
import app.reader.data.repository.RemoteMangaUpdateRepository
import app.reader.data.repository.SourceAuthPreferencesRepository
import app.reader.data.repository.SourceTokenProvider
import org.koin.dsl.module

val repositoryModule = module {
    single { BookRepository(get(), get(), get()) }
    single { MangaReaderPreferencesRepository(get()) }
    single { NovelReaderPreferencesRepository(get()) }
    single { OpdsPreferencesRepository(get()) }
    single { CopyMangaPreferencesRepository(get()) }
    single<CopyMangaTokenProvider> { get<CopyMangaPreferencesRepository>() }
    single { SourceAuthPreferencesRepository(get()) }
    single<SourceTokenProvider> { get<SourceAuthPreferencesRepository>() }
    single { ReaderDeviceControlsRepository(get()) }
    single { ReadingExperienceRepository(get(), get()) }
    single { RemoteMangaDownloadRepository(get(), get(), get(), get()) }
    single { RemoteMangaUpdateRepository(get(), get(), get()) }
}
