package app.reader.di

import app.reader.data.importer.BookImporter
import app.reader.data.importer.CbzImporter
import app.reader.data.importer.ImageFolderImporter
import app.reader.data.importer.ImportOrchestrator
import app.reader.data.importer.PdfImporter
import app.reader.data.importer.TxtImporter
import org.koin.dsl.module

val importModule = module {
    single { ImageFolderImporter(get()) }
    single<List<BookImporter>> {
        listOf(
            PdfImporter(get()),
            CbzImporter(get()),
            get<ImageFolderImporter>(),
            TxtImporter(get()),
        )
    }
    single { ImportOrchestrator(get(), get(), get(), get()) }
}
