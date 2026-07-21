package app.reader.di

import app.reader.feature.discovery.DiscoveryViewModel
import app.reader.feature.history.HistoryViewModel
import app.reader.feature.library.LibraryViewModel
import app.reader.feature.reader.manga.MangaReaderViewModel
import app.reader.feature.reader.novel.NovelReaderViewModel
import app.reader.feature.settings.SettingsViewModel
import app.reader.feature.settings.OfflineDownloadsViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val viewModelModule = module {
    viewModelOf(::DiscoveryViewModel)
    viewModelOf(::HistoryViewModel)
    viewModelOf(::LibraryViewModel)
    viewModelOf(::MangaReaderViewModel)
    viewModelOf(::NovelReaderViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::OfflineDownloadsViewModel)
}
