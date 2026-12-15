package com.example.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.CanonlyContainer
import com.example.ui.screens.AnimeBotScreen
import com.example.ui.screens.AnimeDetailScreen
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.WatchOrderScreen
import com.example.ui.theme.CanonlyTheme
import com.example.ui.viewmodel.AnimeDetailViewModel
import com.example.ui.viewmodel.BotViewModel
import com.example.ui.viewmodel.CalendarViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.ProfileViewModel
import com.example.ui.viewmodel.SearchViewModel
import com.example.ui.viewmodel.WatchOrderViewModel

object CanonlyRoutes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val CALENDAR = "calendar"
    const val ANIMEBOT = "animebot"
    const val PROFILE = "profile"
    const val ANIME_DETAIL = "anime_detail/{animeId}"
    const val WATCH_ORDER = "watch_order/{animeId}"

    fun animeDetail(animeId: String) = "anime_detail/$animeId"
    fun watchOrder(animeId: String) = "watch_order/$animeId"
}

private enum class CanonlyTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME(CanonlyRoutes.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    SEARCH(CanonlyRoutes.SEARCH, "Search", Icons.Rounded.Search, Icons.Outlined.Search),
    CALENDAR(CanonlyRoutes.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    ANIMEBOT(CanonlyRoutes.ANIMEBOT, "AnimeBot", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    PROFILE(CanonlyRoutes.PROFILE, "Profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

@Composable
fun CanonlyApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val showBottomBar = currentRoute in CanonlyTab.entries.map { it.route }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = CanonlyTheme.colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                CanonlyBottomNavigationBar(
                    currentRoute = currentRoute,
                    onSelectTab = navigateToTab
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = CanonlyRoutes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            composable(CanonlyRoutes.HOME) {
                val vm: HomeViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                HomeScreen(
                    uiState = state,
                    events = vm.events,
                    onOpenSearch = { navigateToTab(CanonlyRoutes.SEARCH) },
                    onOpenCalendar = { navigateToTab(CanonlyRoutes.CALENDAR) },
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onOpenWatchOrder = { animeId ->
                        navController.navigate(CanonlyRoutes.watchOrder(animeId))
                    },
                    onMarkNextWatched = vm::markNextEpisodeWatched,
                    onUndoProgress = vm::undoProgress,
                    onConfirmMarkCompleted = vm::confirmMarkCompleted,
                    onDismissMarkCompleted = vm::dismissMarkCompleted,
                    onToggleSkipFiller = vm::toggleSkipFiller,
                    onOpenWatchlistSheet = vm::openWatchlistSheet,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissWatchlistSheet = vm::dismissWatchlistSheet,
                    onToggleNightMode = vm::toggleNightMode,
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.SEARCH) {
                val vm: SearchViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                SearchScreen(
                    uiState = state,
                    onQueryChange = vm::onQueryChange,
                    onSelectChip = vm::selectChip,
                    onRetry = vm::retry,
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onOpenWatchlistSheet = vm::openWatchlistSheet,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissWatchlistSheet = vm::dismissWatchlistSheet,
                    onToggleNightMode = vm::toggleNightMode,
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.CALENDAR) {
                val vm: CalendarViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                CalendarScreen(
                    uiState = state,
                    onSelectDay = vm::selectDay,
                    onToggleReminder = vm::toggleReminder,
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onToggleNightMode = vm::toggleNightMode,
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.ANIMEBOT) {
                val vm: BotViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                AnimeBotScreen(
                    uiState = state,
                    onDraftChange = vm::onDraftChange,
                    onSendDraft = vm::sendCurrentDraft,
                    onSendSuggestion = vm::sendSuggestion,
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onAddRecommendation = vm::openRecommendationSheet,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissWatchlistSheet = vm::dismissWatchlistSheet,
                    onToggleNightMode = vm::toggleNightMode,
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.PROFILE) {
                val vm: ProfileViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                ProfileScreen(
                    uiState = state,
                    onSelectTab = vm::selectTab,
                    onToggleNightMode = vm::toggleNightMode,
                    onToggleSkipFiller = vm::toggleSkipFiller,
                    onToggleHideTitles = vm::toggleHideEpisodeTitles,
                    onOpenSearch = { navigateToTab(CanonlyRoutes.SEARCH) },
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(
                route = CanonlyRoutes.ANIME_DETAIL,
                arguments = listOf(navArgument("animeId") { type = NavType.StringType })
            ) { entry ->
                val animeId = entry.arguments?.getString("animeId").orEmpty()
                val vm: AnimeDetailViewModel = viewModel(
                    key = "detail_$animeId",
                    factory = CanonlyContainer.viewModelFactory(animeId)
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                AnimeDetailScreen(
                    uiState = state,
                    events = vm.events,
                    onBack = { navController.popBackStack() },
                    onRetry = vm::refreshDetail,
                    onOpenWatchOrder = { id ->
                        navController.navigate(CanonlyRoutes.watchOrder(id))
                    },
                    onAskBot = {
                        vm.askBotAboutAnime()
                        navigateToTab(CanonlyRoutes.ANIMEBOT)
                    },
                    onEpisodeClick = vm::onEpisodeClicked,
                    onConfirmMarkRange = vm::confirmMarkEpisodesRange,
                    onDismissMarkRange = vm::dismissMarkEpisodesRange,
                    onConfirmUnmarkFrom = vm::confirmUnmarkFromEpisode,
                    onDismissUnmarkFrom = vm::dismissUnmarkFromEpisode,
                    onMarkNextWatched = vm::markNextEpisodeWatched,
                    onStepEpisode = vm::stepEpisode,
                    onUndoProgress = vm::undoProgress,
                    onConfirmMarkCompleted = vm::confirmMarkCompleted,
                    onDismissMarkCompleted = vm::dismissMarkCompleted,
                    onToggleBlockExpanded = vm::toggleBlockExpanded,
                    onOpenStatusSheet = vm::openStatusSheet,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissStatusSheet = vm::dismissStatusSheet,
                    onShowFillerGuide = vm::showFillerGuideDialog,
                    onDismissFillerGuide = vm::dismissFillerGuideDialog,
                    onToggleNightMode = vm::toggleNightMode
                )
            }

            composable(
                route = CanonlyRoutes.WATCH_ORDER,
                arguments = listOf(navArgument("animeId") { type = NavType.StringType })
            ) { entry ->
                val animeId = entry.arguments?.getString("animeId").orEmpty()
                val vm: WatchOrderViewModel = viewModel(
                    key = "order_$animeId",
                    factory = CanonlyContainer.viewModelFactory(animeId)
                )
                val state by vm.uiState.collectAsStateWithLifecycle()
                WatchOrderScreen(
                    uiState = state,
                    onBack = { navController.popBackStack() },
                    onSetIncludeSideStories = vm::setIncludeSideStories,
                    onToggleStep = vm::toggleStep,
                    onAdvanceNext = vm::advanceNext,
                    onToggleNightMode = vm::toggleNightMode
                )
            }
        }
    }
}

@Composable
private fun CanonlyBottomNavigationBar(
    currentRoute: String?,
    onSelectTab: (String) -> Unit
) {
    val colors = CanonlyTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = colors.border, thickness = 1.5.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CanonlyTab.entries.forEach { tab ->
                val selected = currentRoute == tab.route
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(bounded = true),
                            role = Role.Tab,
                            onClick = { onSelectTab(tab.route) }
                        )
                        .padding(vertical = 4.dp)
                        .testTag("bottom_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) colors.red else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = if (selected) colors.onRed else colors.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) colors.red else colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
