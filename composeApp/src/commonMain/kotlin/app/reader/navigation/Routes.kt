package app.reader.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.reflect.KClass
import kotlinx.serialization.Serializable

sealed interface ReaderRoute

@Serializable
data object LibraryRoute : ReaderRoute

@Serializable
data object DiscoveryRoute : ReaderRoute

@Serializable
data object HistoryRoute : ReaderRoute

@Serializable
data object SettingsRoute : ReaderRoute

@Serializable
data object OfflineDownloadsRoute : ReaderRoute

@Serializable
data class MangaReaderRoute(val bookId: String) : ReaderRoute

@Serializable
data class NovelReaderRoute(val bookId: String) : ReaderRoute

data class TopLevelDestination(
    val routeClass: KClass<out ReaderRoute>,
    val route: ReaderRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

val topLevelDestinations: List<TopLevelDestination> = listOf(
    TopLevelDestination(
        routeClass = LibraryRoute::class,
        route = LibraryRoute,
        label = "书架",
        selectedIcon = Icons.Rounded.AutoStories,
        unselectedIcon = Icons.Outlined.AutoStories,
    ),
    TopLevelDestination(
        routeClass = DiscoveryRoute::class,
        route = DiscoveryRoute,
        label = "发现",
        selectedIcon = Icons.Rounded.Explore,
        unselectedIcon = Icons.Outlined.Explore,
    ),
    TopLevelDestination(
        routeClass = HistoryRoute::class,
        route = HistoryRoute,
        label = "历史",
        selectedIcon = Icons.Rounded.History,
        unselectedIcon = Icons.Outlined.History,
    ),
    TopLevelDestination(
        routeClass = SettingsRoute::class,
        route = SettingsRoute,
        label = "设置",
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
)
