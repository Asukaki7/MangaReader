package app.reader.navigation

import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.reader.feature.discovery.DiscoveryScreen
import app.reader.feature.discovery.DiscoveryViewModel
import app.reader.feature.history.HistoryScreen
import app.reader.feature.history.HistoryViewModel
import app.reader.feature.library.LibraryScreen
import app.reader.feature.library.LibraryViewModel
import app.reader.feature.reader.manga.MangaReaderScreen
import app.reader.feature.reader.manga.MangaReaderViewModel
import app.reader.feature.reader.novel.NovelReaderScreen
import app.reader.feature.reader.novel.NovelReaderViewModel
import app.reader.feature.settings.SettingsScreen
import app.reader.feature.settings.SettingsViewModel
import app.reader.feature.settings.OfflineDownloadsScreen
import app.reader.feature.settings.OfflineDownloadsViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun RootNav(navController: NavHostController = rememberNavController()) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val destination = currentEntry?.destination
    val showBottomBar = remember(destination) {
        destination?.let { d -> topLevelDestinations.any { d.matches(it) } } == true
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                ReaderBottomBar(
                    currentDestination = destination,
                    onNavigate = { dest ->
                        navController.navigate(dest.route) {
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

private fun NavDestination.matches(destination: TopLevelDestination): Boolean =
    hierarchy.any { it.hasRoute(destination.routeClass) }

@Composable
private fun ReaderBottomBar(
    currentDestination: NavDestination?,
    onNavigate: (TopLevelDestination) -> Unit,
) {
    NavigationBar {
        topLevelDestinations.forEach { destination ->
            val selected = currentDestination?.matches(destination) == true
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
        startDestination = LibraryRoute,
        modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        enterTransition = {
            slideIntoContainer(SlideDirection.Start, animationSpec = tween(280)) + fadeIn(tween(280))
        },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = {
            slideOutOfContainer(SlideDirection.End, animationSpec = tween(280)) + fadeOut(tween(220))
        },
    ) {
        composable<LibraryRoute> {
            val viewModel = koinViewModel<LibraryViewModel>()
            LibraryScreen(
                viewModel = viewModel,
                onOpenManga = { id -> navController.navigate(MangaReaderRoute(id)) },
                onOpenNovel = { id -> navController.navigate(NovelReaderRoute(id)) },
                onOpenOfflineDownloads = { navController.navigate(OfflineDownloadsRoute) },
            )
        }
        composable<DiscoveryRoute> {
            val viewModel = koinViewModel<DiscoveryViewModel>()
            DiscoveryScreen(
                viewModel = viewModel,
                onOpenManga = { id -> navController.navigate(MangaReaderRoute(id)) },
                onOpenNovel = { id -> navController.navigate(NovelReaderRoute(id)) },
            )
        }
        composable<HistoryRoute> {
            val viewModel = koinViewModel<HistoryViewModel>()
            HistoryScreen(
                viewModel = viewModel,
                onOpenManga = { id -> navController.navigate(MangaReaderRoute(id)) },
                onOpenNovel = { id -> navController.navigate(NovelReaderRoute(id)) },
            )
        }
        composable<SettingsRoute> {
            val viewModel = koinViewModel<SettingsViewModel>()
            SettingsScreen(
                viewModel = viewModel,
                onOpenOfflineDownloads = { navController.navigate(OfflineDownloadsRoute) },
            )
        }
        composable<OfflineDownloadsRoute> {
            val viewModel = koinViewModel<OfflineDownloadsViewModel>()
            OfflineDownloadsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }
        composable<MangaReaderRoute> { entry ->
            val route: MangaReaderRoute = entry.toRoute()
            val viewModel = koinViewModel<MangaReaderViewModel> { parametersOf(route.bookId) }
            MangaReaderScreen(viewModel = viewModel, onClose = { navController.popBackStack() })
        }
        composable<NovelReaderRoute> { entry ->
            val route: NovelReaderRoute = entry.toRoute()
            val viewModel = koinViewModel<NovelReaderViewModel> { parametersOf(route.bookId) }
            NovelReaderScreen(viewModel = viewModel, onClose = { navController.popBackStack() })
        }
    }
}
