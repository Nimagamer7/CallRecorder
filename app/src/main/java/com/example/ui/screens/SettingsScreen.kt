package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WifiCalling3
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppThemeMode
import com.example.data.model.AudioInputSource
import com.example.data.model.AudioQualityPreset
import com.example.data.model.RecordingSettings

@Composable
fun SettingsScreen(
    settings: RecordingSettings,
    isAccessibilityEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onMonitorSimChange: (Boolean) -> Unit,
    onMonitorVoipChange: (Boolean) -> Unit,
    onQualityChange: (AudioQualityPreset) -> Unit,
    onInputSourceChange: (AudioInputSource) -> Unit,
    onNoiseSuppressionChange: (Boolean) -> Unit,
    onEchoCancellationChange: (Boolean) -> Unit,
    onAutoGainChange: (Boolean) -> Unit,
    onShowSpeakerTipChange: (Boolean) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            // Triggers Section
            SettingsSectionCard(
                title = stringResource(R.string.settings_triggers),
                icon = Icons.Filled.Call
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_sim_title),
                    subtitle = stringResource(R.string.settings_sim_desc),
                    checked = settings.monitorSimCalls,
                    onCheckedChange = onMonitorSimChange,
                    testTag = "switch_monitor_sim"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_voip_title),
                    subtitle = stringResource(R.string.settings_voip_desc),
                    checked = settings.monitorVoipCalls,
                    onCheckedChange = onMonitorVoipChange,
                    testTag = "switch_monitor_voip"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_speaker_hint_title),
                    subtitle = stringResource(R.string.settings_speaker_hint_desc),
                    checked = settings.showSpeakerTip,
                    onCheckedChange = onShowSpeakerTipChange,
                    testTag = "switch_speaker_tip"
                )
            }

            AccessibilityServiceCard(
                enabled = isAccessibilityEnabled,
                onOpenSettings = onOpenAccessibilitySettings
            )

            // Quality Preset Section
            SettingsSectionCard(
                title = stringResource(R.string.settings_audio_quality),
                icon = Icons.Filled.GraphicEq
            ) {
                SettingsRadioRow(
                    title = stringResource(R.string.quality_ultra),
                    selected = settings.qualityPreset == AudioQualityPreset.ULTRA_CLEAR,
                    onClick = { onQualityChange(AudioQualityPreset.ULTRA_CLEAR) }
                )
                SettingsRadioRow(
                    title = stringResource(R.string.quality_balanced),
                    selected = settings.qualityPreset == AudioQualityPreset.BALANCED,
                    onClick = { onQualityChange(AudioQualityPreset.BALANCED) }
                )
                SettingsRadioRow(
                    title = stringResource(R.string.quality_compact),
                    selected = settings.qualityPreset == AudioQualityPreset.COMPACT,
                    onClick = { onQualityChange(AudioQualityPreset.COMPACT) }
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_ns_title),
                    subtitle = stringResource(R.string.settings_ns_desc),
                    checked = settings.noiseSuppression,
                    onCheckedChange = onNoiseSuppressionChange,
                    testTag = "switch_ns"
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_aec_title),
                    subtitle = stringResource(R.string.settings_aec_desc),
                    checked = settings.echoCancellation,
                    onCheckedChange = onEchoCancellationChange,
                    testTag = "switch_aec"
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_agc_title),
                    subtitle = stringResource(R.string.settings_agc_desc),
                    checked = settings.autoGainControl,
                    onCheckedChange = onAutoGainChange,
                    testTag = "switch_agc"
                )
            }

            // Input Source Section
            SettingsSectionCard(
                title = stringResource(R.string.settings_input_source),
                icon = Icons.Filled.Tune
            ) {
                SettingsRadioRow(
                    title = stringResource(R.string.input_voice_call),
                    selected = settings.inputSource == AudioInputSource.VOICE_CALL,
                    onClick = { onInputSourceChange(AudioInputSource.VOICE_CALL) }
                )
                SettingsRadioRow(
                    title = stringResource(R.string.input_voice_comm),
                    selected = settings.inputSource == AudioInputSource.VOICE_COMMUNICATION,
                    onClick = { onInputSourceChange(AudioInputSource.VOICE_COMMUNICATION) }
                )
                SettingsRadioRow(
                    title = stringResource(R.string.input_mic),
                    selected = settings.inputSource == AudioInputSource.MIC,
                    onClick = { onInputSourceChange(AudioInputSource.MIC) }
                )
                SettingsRadioRow(
                    title = stringResource(R.string.input_voice_rec),
                    selected = settings.inputSource == AudioInputSource.VOICE_RECOGNITION,
                    onClick = { onInputSourceChange(AudioInputSource.VOICE_RECOGNITION) }
                )
                SettingsRadioRow(
                    title = stringResource(R.string.input_unprocessed),
                    selected = settings.inputSource == AudioInputSource.UNPROCESSED,
                    onClick = { onInputSourceChange(AudioInputSource.UNPROCESSED) }
                )
            }

            // Appearance Section
            SettingsSectionCard(
                title = stringResource(R.string.settings_appearance),
                icon = Icons.Filled.Palette
            ) {
                val modes = listOf(
                    AppThemeMode.DARK to R.string.theme_dark,
                    AppThemeMode.LIGHT to R.string.theme_light,
                    AppThemeMode.SYSTEM to R.string.theme_system
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    modes.forEachIndexed { index, (mode, labelRes) ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                            selected = settings.themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }
            }

            // Transparency & Privacy Notice
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_notice_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_notice_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsRadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (selected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
