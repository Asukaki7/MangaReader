package app.reader.di

import app.reader.data.repository.BookRepository
import app.reader.data.repository.CopyMangaPreferencesRepository
import app.reader.data.repository.CopyMangaTokenProvider
import app.reader.data.repository.MangaReaderPreferencesRepository
import app.reader.data.repository.NovelReaderPreferencesRepository
import app.reader.data.repository.OpdsPreferencesRepository
import app.reader.data.repository.ReaderDeviceControlsRepository
import app.reader.data.repository.ReadingExperienceRepository
import org.koin.dsl.module

val repositoryModule = module {
    single { BookRepository(get(), get(), get()) }
    single { MangaReaderPreferencesRepository(get()) }
    single { NovelReaderPreferencesRepository(get()) }
    single { OpdsPreferencesRepository(get()) }
    single { CopyMangaPreferencesRepository(get()) }
    single<CopyMangaTokenProvider> { get<CopyMangaPreferencesRepository>() }
    single { ReaderDeviceControlsRepository(get()) }
    single { ReadingExperienceRepository(get(), get()) }
}
