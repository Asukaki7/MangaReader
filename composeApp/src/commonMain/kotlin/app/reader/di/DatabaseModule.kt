package app.reader.di

import app.reader.data.db.ReaderDatabase
import app.reader.data.db.buildReaderDatabase
import org.koin.dsl.module

val databaseModule = module {
    single<ReaderDatabase> { buildReaderDatabase() }
    single { get<ReaderDatabase>().bookDao() }
    single { get<ReaderDatabase>().chapterDao() }
    single { get<ReaderDatabase>().progressDao() }
    single { get<ReaderDatabase>().bookmarkDao() }
    single { get<ReaderDatabase>().readingHistoryDao() }
}
