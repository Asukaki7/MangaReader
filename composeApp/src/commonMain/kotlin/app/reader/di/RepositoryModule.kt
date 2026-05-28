package app.reader.di

import app.reader.data.repository.BookRepository
import app.reader.data.repository.MangaReaderPreferencesRepository
import org.koin.dsl.module

val repositoryModule = module {
    single { BookRepository(get(), get(), get()) }
    single { MangaReaderPreferencesRepository(get()) }
}
