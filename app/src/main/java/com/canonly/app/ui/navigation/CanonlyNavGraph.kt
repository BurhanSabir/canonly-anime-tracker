package com.canonly.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.canonly.app.data.CanonlyContainer
import com.canonly.app.ui.components.AlertOffer
import com.canonly.app.ui.screens.AboutScreen
import com.canonly.app.ui.screens.AnimeBotScreen
import com.canonly.app.ui.screens.AnimeDetailScreen
import com.canonly.app.ui.screens.CalendarScreen
import com.canonly.app.ui.screens.ForYouScreen
import com.canonly.app.ui.screens.HomeScreen
import com.canonly.app.ui.screens.MyListScreen
import com.canonly.app.ui.screens.OpenSourceLicensesScreen
import com.canonly.app.ui.screens.ProfileScreen
import com.canonly.app.ui.screens.SearchScreen
import com.canonly.app.ui.screens.WatchOrderScreen
import com.canonly.app.ui.theme.CanonlyTheme
import com.canonly.app.ui.viewmodel.AnimeDetailViewModel
import com.canonly.app.ui.viewmodel.BotViewModel
import com.canonly.app.ui.viewmodel.CalendarViewModel
import com.canonly.app.ui.viewmodel.ForYouViewModel
import com.canonly.app.ui.viewmodel.HomeViewModel
import com.canonly.app.ui.viewmodel.MyListViewModel
import com.canonly.app.ui.viewmodel.ProfileViewModel
import com.canonly.app.ui.viewmodel.SearchViewModel
import com.canonly.app.ui.viewmodel.WatchOrderViewModel

object CanonlyRoutes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val MY_LIST = "my_list"
    const val CALENDAR = "calendar"
    const val ANIMEBOT = "animebot"
    const val PROFILE = "profile"
    const val FOR_YOU = "for_you"
    const val ANIME_DETAIL = "anime_detail/{animeId}"
    const val WATCH_ORDER = "watch_order/{animeId}"
    const val ABOUT = "about"
    const val OPEN_SOURCE_LICENSES = "open_source_licenses"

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
    MY_LIST(CanonlyRoutes.MY_LIST, "My list", Icons.Rounded.Bookmark, Icons.Outlined.BookmarkBorder),
    CALENDAR(CanonlyRoutes.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    ANIMEBOT(CanonlyRoutes.ANIMEBOT, "AnimeBot", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    PROFILE(CanonlyRoutes.PROFILE, "Profile", Icons.Rounded.Person, Icons.Outlined.Person)
}

private const val SCREEN_FADE_MS = 140
private const val SCREEN_SLIDE_MS = 220

private val tabRoutes = CanonlyTab.entries.mapTo(HashSet()) { it.route }

/** Tabs fade. Detail screens also slide in from the side, so "back" feels natural. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.screenEnter(): EnterTransition {
    val fade = fadeIn(tween(SCREEN_FADE_MS))
    return if (targetState.destination.route in tabRoutes) {
        fade
    } else {
        fade + slideInHorizontally(tween(SCREEN_SLIDE_MS)) { width -> width / 8 }
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.screenLeave(): ExitTransition {
    val fade = fadeOut(tween(SCREEN_FADE_MS))
    return if (initialState.destination.route in tabRoutes) {
        fade
    } else {
        fade + slideOutHorizontally(tween(SCREEN_SLIDE_MS)) { width -> width / 8 }
    }
}

@Composable
fun CanonlyApp(
    deepLinkAnimeId: String? = null,
    onDeepLinkConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    LaunchedEffect(deepLinkAnimeId) {
        val targetId = deepLinkAnimeId?.takeIf { it.isNotBlank() }
        if (targetId != null) {
            navController.navigate(CanonlyRoutes.animeDetail(targetId)) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    val showBottomBar = currentRoute in tabRoutes

    AlertOffer()

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
        // A tab always opens its own first screen, not a show page that was left open in it
        navController.popBackStack(route, inclusive = false)
    }

    val openSearch: () -> Unit = {
        navController.navigate(CanonlyRoutes.SEARCH) { launchSingleTop = true }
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
            // The library default is a 0.7 second fade, which makes the whole app feel slow
            enterTransition = { screenEnter() },
            exitTransition = { fadeOut(tween(SCREEN_FADE_MS)) },
            popEnterTransition = { fadeIn(tween(SCREEN_FADE_MS)) },
            popExitTransition = { screenLeave() },
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .consumeWindowInsets(PaddingValues(bottom = innerPadding.calculateBottomPadding()))
                .imePadding() // Keeps text boxes, such as AnimeBot's, above the keyboard
        ) {
            composable(CanonlyRoutes.HOME) {
                val vm: HomeViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                LifecycleResumeEffect(vm) {
                    vm.onScreenShown()
                    onPauseOrDispose { }
                }
                val state by vm.uiState.collectAsStateWithLifecycle()
                HomeScreen(
                    uiState = state,
                    events = vm.events,
                    onOpenSearch = openSearch,
                    onOpenCalendar = { navigateToTab(CanonlyRoutes.CALENDAR) },
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onOpenForYou = {
                        navController.navigate(CanonlyRoutes.FOR_YOU)
                    },
                    onOpenImport = { navigateToTab(CanonlyRoutes.PROFILE) },
                    onMarkNextWatched = vm::markNextEpisodeWatched,
                    onOfferCompletion = vm::offerCompletion,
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
                    onDismissRecommendation = vm::dismissRecommendation,
                    onRetrySuggestions = vm::retrySuggestions,
                    onSaveQuickRating = vm::saveQuickRating,
                    onSkipQuickRating = vm::skipQuickRating,
                    onSignInWithGoogle = vm::signInWithGoogle,
                    onDismissSyncBanner = vm::dismissSyncBanner
                )
            }

            composable(CanonlyRoutes.FOR_YOU) {
                val vm: ForYouViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                ForYouScreen(
                    uiState = state,
                    events = vm.events,
                    onBack = { navController.popBackStack() },
                    onRefresh = vm::refresh,
                    onOpenSearch = openSearch,
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onOpenWatchlistSheet = vm::openWatchlistSheet,
                    onDismissNotInterested = vm::dismissNotInterested,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissWatchlistSheet = vm::dismissWatchlistSheet,
                    onSaveQuickRating = vm::saveQuickRating,
                    onSkipQuickRating = vm::skipQuickRating
                )
            }

            composable(CanonlyRoutes.SEARCH) {
                val vm: SearchViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                SearchScreen(
                    uiState = state,
                    onBack = { navController.popBackStack() },
                    onQueryChange = vm::onQueryChange,
                    onRememberSearch = vm::rememberCurrentSearch,
                    onClearRecentSearches = vm::clearRecentSearches,
                    onSelectChip = vm::selectChip,
                    onRetry = vm::retry,
                    onLoadMore = vm::loadMore,
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onOpenWatchlistSheet = vm::openWatchlistSheet,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissWatchlistSheet = vm::dismissWatchlistSheet,
                    onSaveQuickRating = vm::saveQuickRating,
                    onSkipQuickRating = vm::skipQuickRating,
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.MY_LIST) {
                val vm: MyListViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                MyListScreen(
                    uiState = state,
                    events = vm.events,
                    onSelectTab = vm::selectTab,
                    onSelectSort = vm::selectSort,
                    onOpenSearch = openSearch,
                    onOpenProfile = { navigateToTab(CanonlyRoutes.PROFILE) },
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onMarkNextWatched = vm::markNextEpisodeWatched,
                    onUndoProgress = vm::undoProgress,
                    onConfirmMarkCompleted = vm::confirmMarkCompleted,
                    onDismissMarkCompleted = vm::dismissMarkCompleted,
                    onSaveQuickRating = vm::saveQuickRating,
                    onSkipQuickRating = vm::skipQuickRating,
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.CALENDAR) {
                val vm: CalendarViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                LifecycleResumeEffect(vm) {
                    vm.retry(force = false)
                    onPauseOrDispose { }
                }
                val state by vm.uiState.collectAsStateWithLifecycle()
                CalendarScreen(
                    uiState = state,
                    events = vm.events,
                    onSelectDay = vm::selectDay,
                    onSelectFilterMode = vm::selectFilterMode,
                    onLoadMoreDays = vm::loadMoreDays,
                    onToggleBell = vm::toggleBellForEntry,
                    onEnableBell = vm::enableBellForEntry,
                    onPermissionDenied = vm::onNotificationPermissionDenied,
                    onRetry = { vm.retry(force = true) },
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.ANIMEBOT) {
                val vm: BotViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                AnimeBotScreen(
                    uiState = state,
                    events = vm.events,
                    onDraftChange = vm::onDraftChange,
                    onSendDraft = vm::sendCurrentDraft,
                    onSendSuggestion = vm::sendSuggestion,
                    onReportAnswer = vm::reportAnswer,
                    onSignInWithGoogle = vm::signInWithGoogle,
                    onOpenAnimeDetail = { animeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(animeId))
                    },
                    onAddAnimeCard = vm::openAnimeCardSheet,
                    onAddRecommendation = vm::openRecommendationSheet,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissWatchlistSheet = vm::dismissWatchlistSheet,
                    onSaveQuickRating = vm::saveQuickRating,
                    onSkipQuickRating = vm::skipQuickRating,
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.PROFILE) {
                val vm: ProfileViewModel = viewModel(factory = CanonlyContainer.viewModelFactory())
                val state by vm.uiState.collectAsStateWithLifecycle()
                ProfileScreen(
                    uiState = state,
                    events = vm.events,
                    onToggleNightMode = vm::toggleNightMode,
                    onToggleSkipFiller = vm::toggleSkipFiller,
                    onToggleHideTitles = vm::toggleHideEpisodeTitles,
                    onSignInWithGoogle = vm::signInWithGoogle,
                    onRequestSignOut = vm::requestSignOut,
                    onConfirmSignOutAnyway = vm::confirmSignOutAnyway,
                    onDismissSignOutDialog = vm::dismissSignOutDialog,
                    onRequestDeleteAccount = vm::requestDeleteAccount,
                    onConfirmDeleteAccount = vm::confirmDeleteAccount,
                    onDismissDeleteAccountDialog = vm::dismissDeleteAccountDialog,
                    onRetrySync = vm::retrySyncNow,
                    onToggleEpisodeNotifications = vm::setEpisodeNotificationsEnabled,
                    onNotificationPermissionDenied = vm::onNotificationPermissionDenied,
                    onSendDebugTestNotification = vm::sendDebugTestNotification,
                    onOpenImportSheet = vm::openImportSheet,
                    onDismissImportSheet = vm::dismissImportSheet,
                    onDismissImportBanner = vm::dismissImportBanner,
                    onSelectImportSource = vm::selectImportSource,
                    onAniListUsernameChanged = vm::onAniListUsernameChanged,
                    onStartAniListImport = vm::startAniListImport,
                    onMalFilePicked = vm::onMalFilePicked,
                    onStartMalImport = vm::startMalImport,
                    onOpenAbout = { navController.navigate(CanonlyRoutes.ABOUT) },
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable(CanonlyRoutes.ABOUT) {
                AboutScreen(
                    onBack = { navController.popBackStack() },
                    onOpenLicenses = { navController.navigate(CanonlyRoutes.OPEN_SOURCE_LICENSES) }
                )
            }

            composable(CanonlyRoutes.OPEN_SOURCE_LICENSES) {
                OpenSourceLicensesScreen(
                    onBack = { navController.popBackStack() }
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
                    onOpenAnimeDetail = { targetAnimeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(targetAnimeId))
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
                    onSaveQuickRating = vm::saveQuickRating,
                    onSkipQuickRating = vm::skipQuickRating,
                    onSetStoryOnly = vm::setStoryOnly,
                    onRetryGuide = vm::retryGuide,
                    onToggleBlockExpanded = vm::toggleBlockExpanded,
                    onOpenStatusSheet = vm::openStatusSheet,
                    onSaveWatchlistSheet = vm::saveWatchlistSheet,
                    onRequestRemoveFromSheet = vm::requestRemoveFromSheet,
                    onConfirmRemoveFromSheet = vm::confirmRemoveFromSheet,
                    onDismissRemoveConfirm = vm::dismissRemoveConfirm,
                    onDismissStatusSheet = vm::dismissStatusSheet,
                    onShowFillerGuide = vm::showFillerGuideDialog,
                    onDismissFillerGuide = vm::dismissFillerGuideDialog,
                    onOpenReportMistake = vm::openReportMistakeDialog,
                    onDismissReportMistake = vm::dismissReportMistakeDialog,
                    onNotifyMessage = vm::notifyMessage,
                    onToggleNotificationBell = vm::toggleNotificationBell,
                    onEnableNotificationBell = vm::enableNotificationBell,
                    onNotificationPermissionDenied = vm::onNotificationPermissionDenied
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
                    events = vm.events,
                    onBack = { navController.popBackStack() },
                    onRetry = vm::retry,
                    onSetIncludeSideStories = vm::setIncludeSideStories,
                    onSetOrderMode = vm::setOrderMode,
                    onOpenAnimeDetail = { targetAnimeId ->
                        navController.navigate(CanonlyRoutes.animeDetail(targetAnimeId))
                    },
                    onAskBot = {
                        vm.askBotAboutWatchOrder()
                        navigateToTab(CanonlyRoutes.ANIMEBOT)
                    },
                    onRequestAddAllPlanToWatch = vm::requestAddAllMainToPlanToWatch,
                    onConfirmAddAllPlanToWatch = vm::confirmAddAllMainToPlanToWatch,
                    onDismissAddAllPlanToWatch = vm::dismissAddAllConfirm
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
    val fontScale = LocalDensity.current.fontScale
    val labelScale = fontScale.coerceAtMost(1.2f) / fontScale

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = colors.lines, thickness = 1.dp)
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
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = null,
                        tint = if (selected) colors.primary else colors.mutedText,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            // Five labels share one row, so very large text would cut them off
                            fontSize = MaterialTheme.typography.labelSmall.fontSize * labelScale,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) colors.text else colors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
