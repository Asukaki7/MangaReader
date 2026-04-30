package app.reader.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector

object Routes {
    const val LIBRARY = "library"
    const val HISTORY = "history"
    const val SETTINGS = "settings"

    const val READER_MANGA = "reader/manga/{bookId}"
    const val READER_NOVEL = "reader/novel/{bookId}"

    fun mangaReader(bookId: String) = "reader/manga/$bookId"
    fun novelReader(bookId: String) = "reader/novel/$bookId"
}

data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

val topLevelDestinations: List<TopLevelDestination> = listOf(
    TopLevelDestination(
        route = Routes.LIBRARY,
        label = "书架",
        selectedIcon = Icons.Rounded.AutoStories,
        unselectedIcon = Icons.Outlined.AutoStories,
    ),
    TopLevelDestination(
        route = Routes.HISTORY,
        label = "历史",
        selectedIcon = Icons.Rounded.History,
        unselectedIcon = Icons.Outlined.History,
    ),
    TopLevelDestination(
        route = Routes.SETTINGS,
        label = "设置",
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
)
