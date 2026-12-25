package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import com.example.R
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.PermissionStatus
import com.example.ui.screens.RecordingDetailScreen
import com.example.ui.screens.RecordingsScreen
import com.example.ui.screens.SettingsScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.service.CallCaptureAccessibilityService
import com.example.ui.theme.SedaYarTheme
import com.example.ui.viewmodel.MainViewModel

private const val ROUTE_DASHBOARD = "dashboard"
private const val ROUTE_RECORDINGS = "recordings"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_DETAIL = "detail/{recordingId}"

private data class NavDestinationItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topDestinations = listOf(
    NavDestinationItem(
        route = ROUTE_DASHBOARD,
        labelRes = R.string.nav_dashboard,
        selectedIcon = Icons.Filled.GraphicEq,
        unselectedIcon = Icons.Outlined.GraphicEq,
        testTag = "nav_dashboard"
    ),
    NavDestinationItem(
        route = ROUTE_RECORDINGS,
        labelRes = R.string.nav_recordings,
        selectedIcon = Icons.Filled.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
        testTag = "nav_recordings"
    ),
    NavDestinationItem(
        route = ROUTE_SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

@Composable
fun SedaYarRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val allRecordings by viewModel.allRecordings.collectAsStateWithLifecycle()
    val filteredRecordings by viewModel.filteredRecordings.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()

    var permissionStatus by remember { mutableStateOf(checkPermissions(context)) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val savedMsg = stringResource(R.string.saved_toast)
    val recordingSavedMsg = stringResource(R.string.recording_saved_toast)

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionStatus = checkPermissions(context)
        if (permissionStatus.hasMicrophone) {
            viewModel.syncMonitoringIfNeeded()
        }
    }

    val openAccessibilitySettings = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        Unit
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = checkPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestAllPermissions = {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                add(Manifest.permission.PROCESS_OUTGOING_CALLS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionsLauncher.launch(perms.toTypedArray())
    }

    LaunchedEffect(Unit) {
        viewModel.recordingSavedEvents.collect {
            snackbarHostState.showSnackbar(recordingSavedMsg)
        }
    }

    LaunchedEffect(settings.autoRecordEnabled, permissionStatus.hasMicrophone) {
        if (settings.autoRecordEnabled && permissionStatus.hasMicrophone) {
            viewModel.syncMonitoringIfNeeded()
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isDetailRoute = currentDestination?.route?.startsWith("detail/") == true

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        SedaYarTheme(themeMode = settings.themeMode) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            Column(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                            ) {
                                AnimatedVisibility(
                                    visible = playbackState.activeRecordingId != null && !isDetailRoute,
                                    enter = slideInVertically { it } + fadeIn(),
                                    exit = slideOutVertically { it } + fadeOut()
                                ) {
                                    MiniPlayerBar(
                                        playbackState = playbackState,
                                        onTogglePlay = {
                                            val activeId = playbackState.activeRecordingId
                                            val item = allRecordings.firstOrNull { it.id == activeId }
                                            if (item != null) viewModel.togglePlay(item)
                                        },
                                        onOpenDetail = {
                                            playbackState.activeRecordingId?.let { id ->
                                                navController.navigate("detail/$id")
                                            }
                                        }
                                    )
                                }
                                if (!isDetailRoute) {
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ) {
                                        topDestinations.forEach { dest ->
                                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = {
                                                    navController.navigate(dest.route) {
                                                        popUpTo(navController.graph.findStartDestination().id) {
                                                            saveState = true
                                                        }
                                                        launchSingleTop = true
                                                        restoreState = true
                                                    }
                                                },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                        contentDescription = stringResource(dest.labelRes)
                                                    )
                                                },
                                                label = { Text(stringResource(dest.labelRes)) },
                                                modifier = Modifier.testTag(dest.testTag)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail && !isDetailRoute) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                topDestinations.forEach { dest ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = {
                                            navController.navigate(dest.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes)) },
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_DASHBOARD
                            ) {
                                composable(ROUTE_DASHBOARD) {
                                    DashboardScreen(
                                        settings = settings,
                                        engineState = engineState,
                                        stats = stats,
                                        recentRecordings = allRecordings,
                                        playbackState = playbackState,
                                        permissionStatus = permissionStatus,
                                        onRequestPermissions = requestAllPermissions,
                                        onOpenAccessibilitySettings = openAccessibilitySettings,
                                        onToggleAutoRecord = viewModel::setAutoRecordEnabled,
                                        onStartManualRecording = viewModel::startManualRecording,
                                        onTogglePauseRecording = viewModel::togglePauseRecording,
                                        onStopRecording = viewModel::stopActiveRecording,
                                        onViewAllRecordings = {
                                            navController.navigate(ROUTE_RECORDINGS) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        onOpenRecording = { id -> navController.navigate("detail/$id") },
                                        onTogglePlayItem = viewModel::togglePlay,
                                        onToggleFavoriteItem = viewModel::toggleFavorite
                                    )
                                }

                                composable(ROUTE_RECORDINGS) {
                                    RecordingsScreen(
                                        recordings = filteredRecordings,
                                        totalCount = allRecordings.size,
                                        searchQuery = searchQuery,
                                        selectedFilter = selectedFilter,
                                        playbackState = playbackState,
                                        onSearchChange = viewModel::setSearchQuery,
                                        onFilterChange = viewModel::setSelectedFilter,
                                        onOpenRecording = { id -> navController.navigate("detail/$id") },
                                        onTogglePlayItem = viewModel::togglePlay,
                                        onToggleFavoriteItem = viewModel::toggleFavorite
                                    )
                                }

                                composable(ROUTE_SETTINGS) {
                                    SettingsScreen(
                                        settings = settings,
                                        isAccessibilityEnabled = permissionStatus.isAccessibilityEnabled,
                                        onOpenAccessibilitySettings = openAccessibilitySettings,
                                        onMonitorSimChange = viewModel::setMonitorSimCalls,
                                        onMonitorVoipChange = viewModel::setMonitorVoipCalls,
                                        onQualityChange = viewModel::setQualityPreset,
                                        onInputSourceChange = viewModel::setInputSource,
                                        onNoiseSuppressionChange = viewModel::setNoiseSuppression,
                                        onEchoCancellationChange = viewModel::setEchoCancellation,
                                        onAutoGainChange = viewModel::setAutoGainControl,
                                        onShowSpeakerTipChange = viewModel::setShowSpeakerTip,
                                        onThemeModeChange = viewModel::setThemeMode
                                    )
                                }

                                composable(
                                    route = ROUTE_DETAIL,
                                    arguments = listOf(
                                        navArgument("recordingId") { type = NavType.LongType }
                                    )
                                ) { backStack ->
                                    val recId = backStack.arguments?.getLong("recordingId") ?: -1L
                                    val item by viewModel.observeRecording(recId)
                                        .collectAsStateWithLifecycle(initialValue = null)
                                    RecordingDetailScreen(
                                        item = item,
                                        playbackState = playbackState,
                                        onBack = { navController.popBackStack() },
                                        onTogglePlay = viewModel::togglePlay,
                                        onSeekTo = viewModel::seekTo,
                                        onSkipBy = viewModel::skipBy,
                                        onSetSpeed = viewModel::setPlaybackSpeed,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onSaveDetails = { id, title, notes, tag ->
                                            viewModel.updateRecordingDetails(id, title, notes, tag)
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(savedMsg)
                                            }
                                        },
                                        onDelete = viewModel::deleteRecording
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun checkPermissions(context: Context): PermissionStatus {
    val mic = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    val phone = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_PHONE_STATE
    ) == PackageManager.PERMISSION_GRANTED
    val callLog = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CALL_LOG
    ) == PackageManager.PERMISSION_GRANTED
    val contacts = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CONTACTS
    ) == PackageManager.PERMISSION_GRANTED
    val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else true
    val a11y = CallCaptureAccessibilityService.isServiceEnabledInSettings(context)
    return PermissionStatus(
        hasMicrophone = mic,
        hasPhoneState = phone,
        hasCallLog = callLog,
        hasContacts = contacts,
        hasNotifications = notif,
        isAccessibilityEnabled = a11y
    )
}
