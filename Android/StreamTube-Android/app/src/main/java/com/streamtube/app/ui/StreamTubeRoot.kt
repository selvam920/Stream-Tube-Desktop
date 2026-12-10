package com.streamtube.app.ui

import kotlinx.coroutines.delay
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.ui.res.stringResource
import com.streamtube.app.R
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.streamtube.app.AppContainer
import com.streamtube.app.data.ResolvedLink
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.player.PlayerEvent
import com.streamtube.app.ui.components.DownloadDialog
import com.streamtube.app.ui.components.SaveToPlaylistSheet
import com.streamtube.app.ui.components.VideoMenuSheet
import com.streamtube.app.ui.icons.AppIcons
import com.streamtube.app.ui.screens.channel.ChannelScreen
import com.streamtube.app.ui.screens.downloads.DownloadsScreen
import com.streamtube.app.ui.screens.home.HomeScreen
import com.streamtube.app.ui.screens.library.ChannelsScreen
import com.streamtube.app.ui.screens.library.HistoryScreen
import com.streamtube.app.ui.screens.library.LibraryScreen
import com.streamtube.app.ui.screens.library.LocalPlaylistScreen
import com.streamtube.app.ui.screens.playlist.PlaylistScreen
import com.streamtube.app.ui.screens.search.SearchScreen
import com.streamtube.app.ui.screens.settings.SettingsScreen
import com.streamtube.app.ui.screens.shorts.ShortsScreen
import com.streamtube.app.ui.screens.subscriptions.SubscriptionsScreen
import com.streamtube.app.ui.screens.watch.PlayerSheet
import com.streamtube.app.ui.screens.watch.PlayerSheetState
import com.streamtube.app.ui.screens.watch.VideoSurface
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** What the activity does for the UI: fullscreen, picture-in-picture, the media session. */
interface ActivityHooks {
    val isInPictureInPicture: Boolean
    fun setFullscreen(on: Boolean, portraitVideo: Boolean)
    fun ensureMediaSession()
    fun setPipSourceRect(rect: android.graphics.Rect?) {}
    /** Emits when the device is turned upright during landscape fullscreen (#488). */
    val exitFullscreen: kotlinx.coroutines.flow.Flow<Unit> get() = kotlinx.coroutines.flow.emptyFlow()
    /** Emits when the remote's search key (or the voice search button) is pressed. */
    val searchRequests: kotlinx.coroutines.flow.Flow<Unit> get() = kotlinx.coroutines.flow.emptyFlow()
}

private data class MenuTarget(val video: VideoItem, val playlistId: Long?, val fromHistory: Boolean)

data class ShortsSession(val list: List<VideoItem>, val start: Int)

private data class Tab(val route: Any, val label: Int, val icon: ImageVector, val iconSelected: ImageVector)

@Composable
fun StreamTubeRoot(container: AppContainer, hooks: ActivityHooks, links: Flow<String>, openPlayer: Flow<Unit>, openDownloads: Flow<Unit>) {
    val settings by container.settings.settings.collectAsState()
    val isTv = LocalContext.current.let { ctx -> remember { ctx.isTelevision() } }
    StreamTubeTheme(settings) { TvFrame(isTv) {
        val context = LocalContext.current
        val nav = rememberNavController()
        val sheet = remember { PlayerSheetState() }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        var menuFor by remember { mutableStateOf<MenuTarget?>(null) }
        var saveFor by remember { mutableStateOf<VideoItem?>(null) }
        var downloadFor by remember { mutableStateOf<VideoItem?>(null) }
        var shortsSession by remember { mutableStateOf<ShortsSession?>(null) }
        val reselect = remember { kotlinx.coroutines.flow.MutableSharedFlow<Any>(extraBufferCapacity = 4) }
        var activeTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        val manager = container.player
        val playerState by manager.state.collectAsState()
        val music by manager.music.collectAsState()
        val updateState by container.updater.state.collectAsState()
        val showUpdateDialog by container.updater.showDialog.collectAsState()

        LaunchedEffect(Unit) {
            container.updater.cleanupDownloadedApks()
            if (settings.checkUpdates) {
                // A TV gets a banner, not a dialog that takes the remote's next key press.
                container.updater.checkForUpdate(manual = false, prompt = !isTv)
            }
        }

        val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

        val actions = remember(nav) {
            object : AppActions {
                override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) {
                    manager.play(video, queue, queueTitle, startMs)
                    sheet.panel = null
                    // A TV plays full screen straight away; Back closes it. Music mode opens Now playing.
                    if (isTv && !manager.music.value.on) sheet.fullscreen = true
                    scope.launch { sheet.expand() }
                }
                override fun playOffline(video: VideoItem, uri: android.net.Uri) {
                    manager.playOffline(video, uri)
                    sheet.panel = null
                    if (isTv && !manager.music.value.on) sheet.fullscreen = true
                    scope.launch { sheet.expand() }
                }
                override fun openShort(video: VideoItem, list: List<VideoItem>) {
                    val shorts = list.filter { it.isShort }.ifEmpty { listOf(video) }
                    shortsSession = ShortsSession(shorts, shorts.indexOfFirst { it.id == video.id }.coerceAtLeast(0))
                    collapsePlayer()
                    nav.navigate(ShortsViewerRoute)
                }
                override fun openChannel(url: String, name: String?) { collapsePlayer(); nav.navigate(ChannelRoute(url, name)) }
                override fun openPlaylist(url: String) { collapsePlayer(); nav.navigate(PlaylistRoute(url)) }
                override fun openLocalPlaylist(id: Long) { collapsePlayer(); nav.navigate(LocalPlaylistRoute(id)) }
                override fun openSearch(query: String?) { collapsePlayer(); nav.navigate(SearchRoute(query)) }
                override fun openSettings(category: String?) { collapsePlayer(); nav.navigate(SettingsRoute(category)) }
                override fun openHistory() { nav.navigate(HistoryRoute) }
                override fun openAccount() { collapsePlayer(); nav.navigate(AccountRoute) { launchSingleTop = true } }
                override fun openDownloads() { collapsePlayer(); nav.navigate(DownloadsRoute) }
                override fun openSubscriptionsManager() { nav.navigate(ChannelsRoute) }
                override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) { menuFor = MenuTarget(video, playlistId, fromHistory) }
                override fun share(title: String, url: String) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title)
                    context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                override fun openUrl(url: String) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                // Player controls are a media notification, which Android shows without this permission;
                // only download progress needs it, so the app asks when the first download starts.
                override fun askNotifications() {
                    if (!isTv && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                override fun toast(message: String, actionLabel: String?, action: (() -> Unit)?) {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val r = snackbar.showSnackbar(message, actionLabel, duration = SnackbarDuration.Short)
                        if (r == SnackbarResult.ActionPerformed) action?.invoke()
                    }
                }
                override fun back() { nav.popBackStack() }
                override fun handleLink(url: String): Boolean {
                    if (!Regex("(youtube\\.com|youtu\\.be|youtube-nocookie\\.com)", RegexOption.IGNORE_CASE).containsMatchIn(url)) return false
                    scope.launch {
                        when (val r = container.youtube.resolveLink(url)) {
                            is ResolvedLink.Video -> playVideo(VideoItem(r.id, ""), startMs = r.startSec * 1000)
                            is ResolvedLink.Channel -> openChannel(r.url)
                            is ResolvedLink.Playlist -> openPlaylist(r.url)
                            null -> openUrl(url)
                        }
                    }
                    return true
                }
                private fun collapsePlayer() {
                    // TV has no mini player: leaving the player for another page closes it.
                    if (isTv) { if (manager.state.value.current != null) manager.stop(); return }
                    if (sheet.progress.value > 0.5f && manager.state.value.current != null) scope.launch { sheet.collapse() }
                }
            }
        }

        LaunchedEffect(Unit) { links.collect { if (!actions.handleLink(it)) actions.openSearch(it) } }
        LaunchedEffect(Unit) { openPlayer.collect { if (manager.state.value.current != null) sheet.expand() } }
        LaunchedEffect(Unit) { openDownloads.collect { actions.openDownloads() } }
        LaunchedEffect(Unit) {
            hooks.searchRequests.collect {
                if (nav.currentBackStackEntry?.destination?.hasRoute<SearchRoute>() != true) actions.openSearch()
            }
        }
        LaunchedEffect(Unit) { container.accountSync.results.collect { actions.toast(it.summary()) } }
        LaunchedEffect(Unit) {
            manager.events.collect { e ->
                when (e) {
                    is PlayerEvent.Skipped -> actions.toast("Skipped ${e.segment.category.label.lowercase()}", "Undo") { manager.undoSkip(e) }
                    is PlayerEvent.Message -> actions.toast(e.text)
                }
            }
        }
        val hasPlayer = playerState.current != null
        LaunchedEffect(hasPlayer) {
            if (hasPlayer) {
                hooks.ensureMediaSession()
            } else {
                sheet.fullscreen = false
                sheet.progress.snapTo(1f)
            }
        }
        // Fullscreen follows the sheet; rotating to landscape opens it (Settings › Player).
        val portraitVideo = playerState.aspectRatio < 0.95f
        LaunchedEffect(sheet.fullscreen, portraitVideo) { hooks.setFullscreen(sheet.fullscreen, portraitVideo) }
        val orientation = LocalConfiguration.current.orientation
        var autoFullscreen by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { hooks.exitFullscreen.collect { if (sheet.fullscreen) { sheet.fullscreen = false; autoFullscreen = false } } }
        // Tablets and open foldables keep the side-by-side watch page when turned; only phones jump to fullscreen.
        val bigScreen = LocalConfiguration.current.smallestScreenWidthDp >= 600
        LaunchedEffect(orientation) {
            if (orientation == Configuration.ORIENTATION_LANDSCAPE && !bigScreen && hasPlayer && sheet.progress.value > 0.5f && settings.rotateToFullscreen && !sheet.fullscreen) {
                sheet.fullscreen = true; autoFullscreen = true
            } else if (orientation == Configuration.ORIENTATION_PORTRAIT && sheet.fullscreen && autoFullscreen && !portraitVideo) {
                sheet.fullscreen = false; autoFullscreen = false
            }
        }

        CompositionLocalProvider(LocalContainer provides container, LocalSettings provides settings, LocalActions provides actions, LocalTabReselect provides reselect) {
            if (hooks.isInPictureInPicture && hasPlayer) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    VideoSurface(manager.player, Modifier.fillMaxSize(), captionScale = settings.captionScale * 0.8f, captionBackground = settings.captionBackground)
                }
                return@CompositionLocalProvider
            }
            val backStack by nav.currentBackStackEntryAsState()
            val dest = backStack?.destination
            val showNav = dest != null && !((dest.hasRoute<SearchRoute>() && !isTv) || (dest.hasRoute<SettingsRoute>() && !isTv) || dest.hasRoute<ShortsViewerRoute>() || (settings.shortsFullscreen && dest.hasRoute<ShortsRoute>() && !isTv) || dest.hasRoute<WebSignInRoute>() || (dest.hasRoute<AccountRoute>() && !isTv))
            // TV: the tabs sit in a rail on the left, the standard for a remote; phones keep the bottom bar.
            // Wide screens (tablets, open foldables, phones on their side) get a rail on the left instead.
            val wideNav = !isTv && LocalConfiguration.current.screenWidthDp >= 600
            val showBottomBar = showNav && !isTv && !wideNav
            val showRail = showNav && isTv && !sheet.fullscreen
            val showSideRail = showNav && wideNav && !sheet.fullscreen
            val railW = if (showRail) TV_RAIL_WIDTH else if (showSideRail) SIDE_RAIL_WIDTH else 0.dp
            // Landscape: keep pages clear of the camera cutout and a side navigation bar.
            val sideInsets = WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)
            val railScope = rememberCoroutineScope()
            val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            val pageFocusReq = remember { androidx.compose.ui.focus.FocusRequester() }
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val barHeight = if (showBottomBar) 56.dp + navInset else navInset
            val p = if (hasPlayer) sheet.progress.value else 0f
            // The floating mini player sits over the page, as on YouTube; the docked bar takes its own row.
            // A remote can't move or reach the floating one, so TV always docks it.
            val miniSpace = if (hasPlayer && !sheet.fullscreen && !isTv && (settings.miniPlayerStyle != "youtube" || music.on)) 64.dp else 0.dp
            // With the player open on a TV, the remote must not wander onto the hidden page behind it.
            val pageFocus = if (isTv && hasPlayer && p > 0.5f) Modifier.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup() else Modifier

            val tabs = buildList {
                add(Tab(HomeRoute, R.string.nav_home, AppIcons.HomeOutlined, AppIcons.Home))
                if (!settings.hideShortsNavButton) add(Tab(ShortsRoute, R.string.nav_shorts, AppIcons.ShortsOutlined, AppIcons.Shorts))
                add(Tab(SubscriptionsRoute, R.string.nav_subs, AppIcons.SubsOutlined, AppIcons.Subs))
                add(Tab(LibraryRoute, R.string.nav_you, AppIcons.LibraryOutlined, AppIcons.Library))
            }
            val start: Any = remember {
                when (settings.startPage) {
                    "shorts" -> ShortsRoute
                    "subscriptions" -> SubscriptionsRoute
                    "library" -> LibraryRoute
                    else -> HomeRoute
                }
            }

            // The tab whose pages are showing: the last tab root on the way to the current page.
            LaunchedEffect(dest) {
                val d = dest ?: return@LaunchedEffect
                tabs.firstOrNull { d.hasRoute(it.route::class) }?.let { activeTab = it.route::class.qualifiedName }
            }
            val currentTab = activeTab ?: start::class.qualifiedName

            // TV: OK on a rail item opens its page and then moves the remote into it, which closes the rail.
            var railFocused by remember { mutableStateOf(false) }
            fun intoPage() = railScope.launch {
                delay(350)
                if (!railFocused) return@launch // the page took focus itself (Search's box)
                if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)) runCatching { pageFocusReq.requestFocus() }
            }

            fun selectTab(t: Tab) {
                val name = t.route::class.qualifiedName
                val onRoot = dest?.hasRoute(t.route::class) == true
                when {
                    // Already on the tab's main page: scroll it to the top (or refresh), like YouTube.
                    onRoot -> reselect.tryEmit(t.route)
                    // Deeper inside the same tab: back to its main page.
                    currentTab == name -> {
                        if (!nav.popBackStack(t.route, inclusive = false)) {
                            nav.navigate(t.route) {
                                popUpTo(nav.graph.findStartDestination().id)
                                launchSingleTop = true
                            }
                        }
                    }
                    else -> {
                        activeTab = name
                        nav.navigate(t.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            }

            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
              Box(Modifier.fillMaxSize().windowInsetsPadding(sideInsets).then(pageFocus)) {
                NavHost(
                    navController = nav,
                    startDestination = start,
                    modifier = Modifier.fillMaxSize().padding(start = railW, bottom = barHeight + miniSpace).focusRequester(pageFocusReq).focusGroup(),
                    enterTransition = { pushEnter() },
                    exitTransition = { pushExit() },
                    popEnterTransition = { popEnter() },
                    popExitTransition = { popExit() },
                ) {
                    composable<HomeRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { HomeScreen() }
                    composable<ShortsRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { ShortsScreen(session = null) }
                    composable<SubscriptionsRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { SubscriptionsScreen() }
                    composable<LibraryRoute>(enterTransition = { tabEnter() }, exitTransition = { tabExit() }, popEnterTransition = { tabEnter() }, popExitTransition = { tabExit() }) { LibraryScreen() }
                    composable<SearchRoute> { SearchScreen(it.toRoute<SearchRoute>().query) }
                    composable<ChannelRoute> { val r = it.toRoute<ChannelRoute>(); ChannelScreen(r.url, r.name) }
                    composable<PlaylistRoute> { PlaylistScreen(it.toRoute<PlaylistRoute>().url) }
                    composable<LocalPlaylistRoute> { LocalPlaylistScreen(it.toRoute<LocalPlaylistRoute>().id) }
                    composable<HistoryRoute> { HistoryScreen() }
                    composable<DownloadsRoute> { DownloadsScreen() }
                    composable<ChannelsRoute> { ChannelsScreen() }
                    composable<SettingsRoute> { SettingsScreen(it.toRoute<SettingsRoute>().category) }
                    composable<ShortsViewerRoute> { ShortsScreen(session = shortsSession) }
                    composable<AccountRoute> { com.streamtube.app.ui.screens.account.AccountScreen(onWebSignIn = { nav.navigate(WebSignInRoute) }) }
                    composable<WebSignInRoute>(enterTransition = { slideInVertically(tween(DURATION)) { it / 6 } + fadeIn(tween(DURATION)) }, popExitTransition = { slideOutVertically(tween(DURATION)) { it / 6 } + fadeOut(tween(DURATION / 2)) }) {
                        com.streamtube.app.ui.screens.account.WebSignInScreen { message ->
                            nav.popBackStack()
                            message?.let { actions.toast(it) }
                        }
                    }
                }

                // Bottom navigation slides away as the player opens.
                if (showBottomBar && !sheet.fullscreen) {
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().offset(y = barHeight * p)
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(StreamTubeTheme.extra.divider))
                        Row(Modifier.fillMaxWidth().height(56.dp)) {
                            tabs.forEach { t ->
                                val selected = currentTab == t.route::class.qualifiedName
                                BottomItem(t, selected, settings.showNavLabels, Modifier.weight(1f)) { selectTab(t) }
                            }
                        }
                        Spacer(Modifier.height(navInset))
                    }
                }

                if (showSideRail) {
                    NavigationRail(
                        Modifier.align(Alignment.TopStart).width(SIDE_RAIL_WIDTH).padding(bottom = miniSpace),
                        containerColor = MaterialTheme.colorScheme.background,
                        windowInsets = WindowInsets.statusBars.union(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
                    ) {
                        Spacer(Modifier.height(8.dp))
                        tabs.forEach { t ->
                            val selected = currentTab == t.route::class.qualifiedName
                            NavigationRailItem(
                                selected = selected, onClick = { selectTab(t) },
                                icon = { Icon(if (selected) t.iconSelected else t.icon, stringResource(t.label)) },
                                label = if (settings.showNavLabels) ({ Text(stringResource(t.label), maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
                                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onSurface, selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurface, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = StreamTubeTheme.extra.chip,
                                ),
                            )
                        }
                    }
                }

                if (showRail) {
                    TvRail(Modifier.align(Alignment.TopStart).padding(bottom = miniSpace), onFocus = { railFocused = it }) {
                        RailItem(Tab(SearchRoute(null), R.string.action_search, AppIcons.SearchOutlined, AppIcons.SearchOutlined), dest.hasRoute<SearchRoute>()) {
                            if (!dest.hasRoute<SearchRoute>()) actions.openSearch(); intoPage()
                        }
                        tabs.forEach { t -> RailItem(t, currentTab == t.route::class.qualifiedName && !dest.hasRoute<SearchRoute>() && !dest.hasRoute<SettingsRoute>() && !dest.hasRoute<AccountRoute>()) { selectTab(t); intoPage() } }
                        Spacer(Modifier.weight(1f))
                        // Sign in / the account lives here, above Settings (it used to be the first row of Settings).
                        AccountRailItem(dest.hasRoute<AccountRoute>()) { if (!dest.hasRoute<AccountRoute>()) actions.openAccount(); intoPage() }
                        RailItem(Tab(SettingsRoute(null), R.string.action_settings, AppIcons.SettingsOutlined, AppIcons.SettingsOutlined), dest.hasRoute<SettingsRoute>()) {
                            if (!dest.hasRoute<SettingsRoute>()) actions.openSettings(); intoPage()
                        }
                    }
                }
              }

                if (hasPlayer) {
                    PlayerSheet(
                        manager, sheet, bottomBarHeight = barHeight,
                        onDownload = { playerState.current?.let { downloadFor = it } },
                        onSave = { playerState.current?.let { saveFor = it } },
                        onClosed = { hooks.setPipSourceRect(null) },
                        onPipRectChanged = { rect -> hooks.setPipSourceRect(rect) },
                    )
                }

                SnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (p > 0.5f) navInset + 8.dp else barHeight + miniSpace + 8.dp),
                ) { data ->
                    Snackbar(
                        shape = RoundedCornerShape(10.dp),
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 12.dp),
                        action = data.visuals.actionLabel?.let { label -> { TextButton(onClick = { data.performAction() }) { Text(label, color = MaterialTheme.colorScheme.secondary) } } },
                    ) { Text(data.visuals.message, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }

                if (isTv) TvUpdateBanner(updateState, showUpdateDialog, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 32.dp))
            }

            menuFor?.let { (v, pid, fromHistory) ->
                VideoMenuSheet(v, pid, fromHistory = fromHistory, onDismiss = { menuFor = null }, onSave = { saveFor = v }, onDownload = { downloadFor = v })
            }
            saveFor?.let { v -> SaveToPlaylistSheet(v) { saveFor = null } }
            downloadFor?.let { v -> DownloadDialog(v) { downloadFor = null } }

            if (showUpdateDialog) {
                AppUpdateDialog(
                    state = updateState,
                    deleteAfterInstall = settings.deleteApkAfterInstall,
                    onToggleDeleteAfterInstall = { v ->
                        scope.launch { container.settings.set(com.streamtube.app.data.prefs.K.deleteApkAfterInstall, v) }
                    },
                    onUpdate = { rel -> container.updater.downloadAndInstall(rel) },
                    onInstall = { file -> container.updater.launchInstaller(file) },
                    onDismiss = { container.updater.dismissDialog() },
                )
            }
        }
    } }
}

@Composable
private fun AppUpdateDialog(
    state: com.streamtube.app.data.update.UpdateState,
    deleteAfterInstall: Boolean,
    onToggleDeleteAfterInstall: (Boolean) -> Unit,
    onUpdate: (com.streamtube.app.data.update.AppRelease) -> Unit,
    onInstall: (java.io.File) -> Unit,
    onDismiss: () -> Unit,
) {
    val (title, release) = when (state) {
        is com.streamtube.app.data.update.UpdateState.Available -> "New update available" to state.release
        is com.streamtube.app.data.update.UpdateState.Downloading -> "Downloading update" to state.release
        is com.streamtube.app.data.update.UpdateState.ReadyToInstall -> "Ready to install" to state.release
        is com.streamtube.app.data.update.UpdateState.Error -> "Update failed" to state.release
        else -> return
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (state !is com.streamtube.app.data.update.UpdateState.Downloading) onDismiss() },
        title = { Text(title) },
        text = {
            Column {
                if (release != null) {
                    Text("Stream Tube ${release.version} is available.", style = MaterialTheme.typography.bodyMedium)
                    if (release.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        com.streamtube.app.ui.components.ReleaseNotes(
                            release.notes,
                            Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                        )
                    }
                }
                if (state is com.streamtube.app.data.update.UpdateState.Downloading) {
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("${(state.progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                }
                if (state is com.streamtube.app.data.update.UpdateState.Error) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { onToggleDeleteAfterInstall(!deleteAfterInstall) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = deleteAfterInstall, onCheckedChange = onToggleDeleteAfterInstall)
                    Spacer(Modifier.size(6.dp))
                    Text("Delete APK after installation", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            when (state) {
                is com.streamtube.app.data.update.UpdateState.Available ->
                    TextButton(onClick = { onUpdate(state.release) }) { Text("Update") }
                is com.streamtube.app.data.update.UpdateState.ReadyToInstall ->
                    TextButton(onClick = { onInstall(state.file) }) { Text("Install") }
                is com.streamtube.app.data.update.UpdateState.Error ->
                    state.release?.let { rel -> TextButton(onClick = { onUpdate(rel) }) { Text("Retry") } }
                else -> {}
            }
        },
        dismissButton = {
            if (state !is com.streamtube.app.data.update.UpdateState.Downloading) {
                TextButton(onClick = onDismiss) { Text("Update later") }
            }
        },
    )
}

@Composable
private fun BottomItem(tab: Tab, selected: Boolean, showLabel: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = androidx.compose.material3.ripple(bounded = false, radius = 36.dp), onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        androidx.compose.animation.Crossfade(selected, label = "navIcon") { sel ->
            Icon(if (sel) tab.iconSelected else tab.icon, stringResource(tab.label), Modifier.size(if (showLabel) 24.dp else 26.dp))
        }
        if (showLabel) Text(stringResource(tab.label), fontSize = 10.sp, lineHeight = 14.sp, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The slim TV rail: icons only. It widens over the page, with labels, while the remote is in it. */
private val TV_RAIL_WIDTH = 56.dp
/** Touch screens 600dp and wider: Material's navigation rail. */
private val SIDE_RAIL_WIDTH = 80.dp
private val TV_RAIL_OPEN_WIDTH = 188.dp

private val LocalRailOpen = androidx.compose.runtime.compositionLocalOf { false }
/** The rail's selected item takes this, so the remote enters the rail there. */
private val LocalRailSelectedFocus = androidx.compose.runtime.staticCompositionLocalOf { FocusRequester() }

/** TV: the tabs down the left edge, with Search at the top and Settings at the bottom. */
@Composable
private fun TvRail(modifier: Modifier, onFocus: (Boolean) -> Unit = {}, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selectedFocus = remember { FocusRequester() }
    val width by androidx.compose.animation.core.animateDpAsState(if (open) TV_RAIL_OPEN_WIDTH else TV_RAIL_WIDTH, tween(160), label = "rail")
    Row(modifier.fillMaxHeight().width(width)) {
        Column(
            Modifier.weight(1f).fillMaxHeight()
                .background(if (open) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background)
                .statusBarsPadding().padding(vertical = 16.dp, horizontal = 6.dp)
                .onFocusChanged {
                    // Coming in from the page (Left), the remote lands on the page's own tab, not on
                    // whichever item happens to sit level with where it was.
                    if (it.hasFocus && !open) runCatching { selectedFocus.requestFocus() }
                    open = it.hasFocus; onFocus(it.hasFocus)
                }
                .focusGroup(),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
        ) { CompositionLocalProvider(LocalRailOpen provides open, LocalRailSelectedFocus provides selectedFocus) { content() } }
        if (!open) Box(Modifier.width(1.dp).fillMaxHeight().background(StreamTubeTheme.extra.divider))
    }
}

@Composable
private fun RailItem(tab: Tab, selected: Boolean, onClick: () -> Unit) {
    val open = LocalRailOpen.current
    val selectedFocus = LocalRailSelectedFocus.current
    Row(
        Modifier.fillMaxWidth().then(if (selected) Modifier.focusRequester(selectedFocus) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) StreamTubeTheme.extra.chip else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (selected) tab.iconSelected else tab.icon, stringResource(tab.label), Modifier.size(24.dp))
        if (open) {
            Spacer(Modifier.width(16.dp))
            Text(stringResource(tab.label), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Clip, softWrap = false)
        }
    }
}

/** The rail's account item: the avatar and name when signed in, else a Sign in item. */
@Composable
private fun AccountRailItem(selected: Boolean, onClick: () -> Unit) {
    val open = LocalRailOpen.current
    val account by LocalContainer.current.account.account.collectAsState(null)
    val label = account?.name ?: stringResource(R.string.settings_sign_in)
    val selectedFocus = LocalRailSelectedFocus.current
    Row(
        Modifier.fillMaxWidth().then(if (selected) Modifier.focusRequester(selectedFocus) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) StreamTubeTheme.extra.chip else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val avatar = account?.avatar
        if (avatar != null) com.streamtube.app.ui.components.Avatar(avatar, 24.dp)
        else Icon(androidx.compose.material.icons.Icons.Outlined.AccountCircle, label, Modifier.size(24.dp))
        if (open) {
            Spacer(Modifier.width(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Clip, softWrap = false)
        }
    }
}

// Material motion: fade through between tabs, shared X axis for pushed pages.
private const val DURATION = 220
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition =
    fadeIn(tween(DURATION - 70, delayMillis = 70)) + scaleIn(tween(DURATION - 70, delayMillis = 70), initialScale = 0.96f)
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition = fadeOut(tween(90))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.pushEnter(): EnterTransition =
    slideInHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 8 } + fadeIn(tween(DURATION))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.pushExit(): ExitTransition =
    slideOutHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { -it / 8 } + fadeOut(tween(DURATION / 2))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition =
    slideInHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { -it / 8 } + fadeIn(tween(DURATION))
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition =
    slideOutHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 8 } + fadeOut(tween(DURATION / 2))

/**
 * On a TV the update found at startup is announced here for a few seconds, once per version. It takes no
 * focus, so the remote keeps browsing; Settings › About has the Update button.
 */
@Composable
private fun TvUpdateBanner(state: com.streamtube.app.data.update.UpdateState, dialogOpen: Boolean, modifier: Modifier) {
    val version = (state as? com.streamtube.app.data.update.UpdateState.Available)?.release?.version
    var announced by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(version) {
        if (version != null && version != announced) {
            announced = version
            visible = true
            delay(12_000)
            visible = false
        }
    }
    androidx.compose.animation.AnimatedVisibility(visible && !dialogOpen, modifier, enter = fadeIn(), exit = fadeOut()) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(androidx.compose.material.icons.Icons.Outlined.SystemUpdate, null, Modifier.size(28.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Stream Tube $version is available", style = MaterialTheme.typography.titleSmall)
                    Text("Update it from Settings › About", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f))
                }
            }
        }
    }
}