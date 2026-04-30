package app.reader.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideIntoContainer
import androidx.compose.animation.slideOutOfContainer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.reader.feature.history.HistoryScreen
import app.reader.feature.library.LibraryScreen
import app.reader.feature.reader.manga.MangaReaderScreen
import app.reader.feature.reader.novel.NovelReaderScreen
import app.reader.feature.settings.SettingsScreen

@Composable
fun RootNav(navController: NavHostController = rememberNavController()) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route
    val showBottomBar = currentRoute in topLevelDestinations.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                ReaderBottomBar(
                    currentEntry = currentEntry,
                    onNavigate = { destination ->
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { padding ->
        ReaderNavHost(
            navController = navController,
            padding = padding,
        )
    }
}

@Composable
private fun ReaderBottomBar(
    currentEntry: NavBackStackEntry?,
    onNavigate: (TopLevelDestination) -> Unit,
) {
    NavigationBar {
        topLevelDestinations.forEach { destination ->
            val selected = currentEntry?.destination?.hierarchy?.any { it.route == destination.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(destination) },
                icon = {
                    Icon(
                        imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                        contentDescription = destination.label,
                    )
                },
                label = { Text(destination.label) },
                alwaysShowLabel = true,
            )
        }
    }
}

@Composable
private fun ReaderNavHost(
    navController: NavHostController,
    padding: PaddingValues,
) {
    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY,
        modifier = Modifier.padding(padding),
        enterTransition = {
            slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.Start,
                animationSpec = tween(280),
            ) + fadeIn(tween(280))
        },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = {
            slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.End,
                animationSpec = tween(280),
            ) + fadeOut(tween(220))
        },
    ) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                onOpenManga = { id -> navController.navigate(Routes.mangaReader(id)) },
                onOpenNovel = { id -> navController.navigate(Routes.novelReader(id)) },
            )
        }
        composable(Routes.HISTORY) { HistoryScreen() }
        composable(Routes.SETTINGS) { SettingsScreen() }
        composable(Routes.READER_MANGA) { entry ->
            val bookId = entry.arguments?.getString("bookId").orEmpty()
            MangaReaderScreen(bookId = bookId, onClose = { navController.popBackStack() })
        }
        composable(Routes.READER_NOVEL) { entry ->
            val bookId = entry.arguments?.getString("bookId").orEmpty()
            NovelReaderScreen(bookId = bookId, onClose = { navController.popBackStack() })
        }
    }
}
