package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiCalling3
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.PlaybackUiState
import com.example.data.model.RecordingEngineState
import com.example.data.model.RecordingItem
import com.example.data.model.RecordingSettings
import com.example.ui.components.LiveWaveformCanvas
import com.example.ui.components.RecordingListItemCard
import com.example.ui.components.sourceLabelText
import com.example.ui.viewmodel.RecordingStats
import com.example.util.Formatters

data class PermissionStatus(
    val hasMicrophone: Boolean,
    val hasPhoneState: Boolean,
    val hasCallLog: Boolean,
    val hasContacts: Boolean,
    val hasNotifications: Boolean,
    val isAccessibilityEnabled: Boolean
) {
    val allRuntimeGranted: Boolean
        get() = hasMicrophone && hasPhoneState && hasCallLog && hasContacts && hasNotifications
}

@Composable
fun DashboardScreen(
    settings: RecordingSettings,
    engineState: RecordingEngineState,
    stats: RecordingStats,
    recentRecordings: List<RecordingItem>,
    playbackState: PlaybackUiState,
    permissionStatus: PermissionStatus,
    onRequestPermissions: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleAutoRecord: (Boolean) -> Unit,
    onStartManualRecording: () -> Unit,
    onTogglePauseRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onViewAllRecordings: () -> Unit,
    onOpenRecording: (Long) -> Unit,
    onTogglePlayItem: (RecordingItem) -> Unit,
    onToggleFavoriteItem: (RecordingItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val waveHistory = remember {
        mutableStateListOf<Float>().apply { repeat(34) { add(0.08f) } }
    }

    LaunchedEffect(engineState) {
        if (engineState is RecordingEngineState.Recording) {
            if (!engineState.isPaused) {
                waveHistory.add(engineState.currentAmplitude)
                if (waveHistory.size > 34) {
                    waveHistory.removeAt(0)
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
                        ) {
                            Text(
                                text = when (settings.qualityPreset.sampleRate) {
                                    48000 -> "48 kHz · AAC"
                                    44100 -> "44.1 kHz · AAC"
                                    else -> "32 kHz · AAC"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Studio Hero Status Card
            item {
                StudioHeroCard(
                    settings = settings,
                    engineState = engineState,
                    waveSamples = waveHistory,
                    onToggleAutoRecord = { desired ->
                        if (desired && !permissionStatus.hasMicrophone) {
                            onRequestPermissions()
                        } else {
                            onToggleAutoRecord(desired)
                        }
                    },
                    onStartManual = {
                        if (!permissionStatus.hasMicrophone) {
                            onRequestPermissions()
                        } else {
                            onStartManualRecording()
                        }
                    },
                    onTogglePause = onTogglePauseRecording,
                    onStop = onStopRecording
                )
            }

            // Permissions card (only shown until all runtime permissions granted)
            item {
                AnimatedVisibility(
                    visible = !permissionStatus.allRuntimeGranted,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    PermissionChecklistCard(
                        status = permissionStatus,
                        onGrantClick = onRequestPermissions
                    )
                }
            }

            // Accessibility Service card for enhanced SIM call detection
            item {
                AccessibilityServiceCard(
                    enabled = permissionStatus.isAccessibilityEnabled,
                    onOpenSettings = onOpenAccessibilitySettings
                )
            }

            // Xiaomi / HyperOS optimization card (shown automatically on Xiaomi/Redmi/POCO)
            if (com.example.util.DeviceCompatibilityHelper.isXiaomiDevice()) {
                item {
                    XiaomiSetupCard()
                }
            }

            // Active Trigger & Audio Path Status Pills
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TriggerStatusCard(
                        title = stringResource(R.string.monitor_sim),
                        enabled = settings.autoRecordEnabled && settings.monitorSimCalls && permissionStatus.hasPhoneState,
                        icon = Icons.Filled.Call,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TriggerStatusCard(
                        title = stringResource(R.string.monitor_audio_path),
                        enabled = true,
                        icon = Icons.Filled.Mic,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        badgeText = when (settings.inputSource) {
                            com.example.data.model.AudioInputSource.VOICE_CALL -> "VOICE_CALL"
                            com.example.data.model.AudioInputSource.VOICE_COMMUNICATION -> "تماس صوتی"
                            com.example.data.model.AudioInputSource.VOICE_RECOGNITION -> "تشخیص صدا"
                            com.example.data.model.AudioInputSource.MIC -> "میکروفون"
                            com.example.data.model.AudioInputSource.UNPROCESSED -> "خام"
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Stats Strip
            item {
                StatsStripCard(stats = stats)
            }

            // Recent Recordings Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.section_recent_recordings),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (recentRecordings.isNotEmpty()) {
                        TextButton(
                            onClick = onViewAllRecordings,
                            modifier = Modifier.testTag("view_all_recordings_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_view_all),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            if (recentRecordings.isEmpty()) {
                item {
                    EmptyRecordingsCard(
                        title = stringResource(R.string.empty_recordings_title),
                        description = stringResource(R.string.empty_recordings_desc)
                    )
                }
            } else {
                items(recentRecordings.take(4), key = { it.id }) { item ->
                    val isActive = playbackState.activeRecordingId == item.id
                    RecordingListItemCard(
                        item = item,
                        isActiveTrack = isActive,
                        isPlaying = isActive && playbackState.isPlaying,
                        onCardClick = { onOpenRecording(item.id) },
                        onPlayToggle = { onTogglePlayItem(item) },
                        onFavoriteToggle = { onToggleFavoriteItem(item) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun StudioHeroCard(
    settings: RecordingSettings,
    engineState: RecordingEngineState,
    waveSamples: List<Float>,
    onToggleAutoRecord: (Boolean) -> Unit,
    onStartManual: () -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit
) {
    val isRecording = engineState is RecordingEngineState.Recording
    val isMonitoring = engineState is RecordingEngineState.Monitoring || settings.autoRecordEnabled
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_studio_hero_1798188112763)
    } else null

    val infiniteTransition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulse_alpha"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle decorative studio wave artwork
            AsyncImage(
                model = R.drawable.img_studio_hero_1798188112763,
                contentDescription = null,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(216.dp)
                    .alpha(if (isRecording) 0.42f else 0.28f)
            )
            // Scrim gradient for effortless text contrast
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(216.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.52f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Status Row + Master Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        val dotColor = when {
                            isRecording -> MaterialTheme.colorScheme.error
                            isMonitoring -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        }
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .alpha(if (isRecording && !(engineState).isPaused) pulseAlpha else 1f)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = when (engineState) {
                                    is RecordingEngineState.Recording -> {
                                        if (engineState.isPaused) stringResource(R.string.status_recording_paused)
                                        else stringResource(R.string.status_recording_now)
                                    }
                                    is RecordingEngineState.Error -> engineState.message
                                    else -> {
                                        if (settings.autoRecordEnabled) stringResource(R.string.status_auto_active)
                                        else stringResource(R.string.status_auto_paused)
                                    }
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when (engineState) {
                                    is RecordingEngineState.Recording -> "${sourceLabelText(engineState.sourceType)} · ${engineState.activeEffectsLabel}"
                                    else -> {
                                        if (settings.autoRecordEnabled) stringResource(R.string.status_ready_desc)
                                        else stringResource(R.string.status_paused_desc)
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Switch(
                        checked = settings.autoRecordEnabled,
                        onCheckedChange = onToggleAutoRecord,
                        modifier = Modifier.testTag("auto_record_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            uncheckedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }

                // Live Recording Meter or Action Buttons
                if (engineState is RecordingEngineState.Recording) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = Formatters.formatDuration(engineState.elapsedMs),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LiveWaveformCanvas(
                            samples = waveSamples.toList(),
                            activeColor = if (engineState.isPaused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            mutedColor = MaterialTheme.colorScheme.outline,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onTogglePause,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_recording_button")
                            ) {
                                Icon(
                                    imageVector = if (engineState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (engineState.isPaused) R.string.action_resume_record
                                        else R.string.action_pause_record
                                    )
                                )
                            }
                            Button(
                                onClick = onStop,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("stop_recording_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.action_stop_record))
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = onStartManual,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("quick_record_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_start_manual),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionChecklistCard(
    status: PermissionStatus,
    onGrantClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.perm_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.perm_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PermissionRow(stringResource(R.string.perm_mic), status.hasMicrophone)
            PermissionRow(stringResource(R.string.perm_phone), status.hasPhoneState)
            PermissionRow(stringResource(R.string.perm_call_log), status.hasCallLog)
            PermissionRow(stringResource(R.string.perm_contacts), status.hasContacts)
            PermissionRow(stringResource(R.string.perm_notif), status.hasNotifications)
            FilledTonalButton(
                onClick = onGrantClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("grant_permissions_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(text = stringResource(R.string.perm_grant_action))
            }
        }
    }
}

@Composable
fun AccessibilityServiceCard(
    enabled: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (enabled) Icons.Filled.CheckCircle else Icons.Filled.Security,
                        contentDescription = null,
                        tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.a11y_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (enabled) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = stringResource(if (enabled) R.string.a11y_enabled else R.string.a11y_disabled),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = stringResource(R.string.a11y_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_accessibility_settings_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(text = stringResource(R.string.a11y_open_settings))
            }
        }
    }
}

@Composable
fun XiaomiSetupCard(
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val isXiaomi = remember { com.example.util.DeviceCompatibilityHelper.isXiaomiDevice() }
    var unrestricted by remember {
        androidx.compose.runtime.mutableStateOf(
            com.example.util.DeviceCompatibilityHelper.isIgnoringBatteryOptimizations(context)
        )
    }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                unrestricted = com.example.util.DeviceCompatibilityHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (unrestricted) Icons.Filled.CheckCircle else Icons.Filled.Security,
                        contentDescription = null,
                        tint = if (unrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isXiaomi) R.string.xiaomi_card_title
                            else R.string.battery_card_title
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (unrestricted) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Text(
                        text = stringResource(
                            if (unrestricted) R.string.battery_unrestricted
                            else R.string.battery_restricted
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (unrestricted) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1
                    )
                }
            }
            val baseDesc = stringResource(
                if (isXiaomi) R.string.xiaomi_card_desc
                else R.string.battery_card_desc
            )
            val isPocoX6 = remember { com.example.util.DeviceCompatibilityHelper.isPocoX6Pro() }
            Text(
                text = if (isPocoX6) {
                    "$baseDesc\n• در POCO X6 Pro (HyperOS): برنامه را در لیست برنامه‌های اخیر قفل (Lock) کنید و در تنظیمات صدا منبع «تشخیص صدا (VOICE_RECOGNITION)» را تست نمایید."
                } else {
                    baseDesc
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isXiaomi) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { com.example.util.DeviceCompatibilityHelper.openXiaomiAutostart(context) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("xiaomi_autostart_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.xiaomi_autostart_btn),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = { com.example.util.DeviceCompatibilityHelper.openXiaomiBatterySettings(context) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("xiaomi_battery_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.xiaomi_battery_btn),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { com.example.util.DeviceCompatibilityHelper.openXiaomiPermissionsEditor(context) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("xiaomi_perms_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.xiaomi_perms_btn),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = { com.example.util.DeviceCompatibilityHelper.openAppDetailsSettings(context) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("app_info_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_info_btn),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { com.example.util.DeviceCompatibilityHelper.openXiaomiBatterySettings(context) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("battery_settings_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.xiaomi_battery_btn),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = { com.example.util.DeviceCompatibilityHelper.openAppDetailsSettings(context) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("app_info_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_info_btn),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = stringResource(if (granted) R.string.perm_granted else R.string.perm_needed),
            style = MaterialTheme.typography.labelSmall,
            color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
        )
    }
}

@Composable
private fun TriggerStatusCard(
    title: String,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    badgeText: String? = null
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (enabled) accentColor.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (enabled) accentColor.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = badgeText ?: stringResource(if (enabled) R.string.monitor_active_badge else R.string.monitor_inactive_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StatsStripCard(stats: RecordingStats) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatColumn(
                label = stringResource(R.string.stat_total_count),
                value = Formatters.toPersianDigits(stats.count.toString())
            )
            StatColumn(
                label = stringResource(R.string.stat_total_duration),
                value = Formatters.formatDuration(stats.totalDurationMs)
            )
            StatColumn(
                label = stringResource(R.string.stat_storage_used),
                value = Formatters.formatFileSize(stats.totalBytes)
            )
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun EmptyRecordingsCard(
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_recordings_1798188113977)
    } else null

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsyncImage(
                model = R.drawable.img_empty_recordings_1798188113977,
                contentDescription = null,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
