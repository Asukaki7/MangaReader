package app.reader.di

import app.reader.core.FileVault
import app.reader.core.createFileVault
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.dsl.module

val coreModule = module {
    single<FileVault> { createFileVault() }
}

fun initKoin(configure: KoinApplication.() -> Unit = {}) {
    startKoin {
        configure()
        modules(
            coreModule,
            networkModule,
            databaseModule,
            repositoryModule,
            importModule,
            sourceModule,
            viewModelModule,
        )
    }
}
