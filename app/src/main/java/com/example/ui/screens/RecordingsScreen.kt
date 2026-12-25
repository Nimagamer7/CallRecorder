package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.PlaybackUiState
import com.example.data.model.RecordingFilter
import com.example.data.model.RecordingItem
import com.example.ui.components.RecordingListItemCard
import com.example.util.Formatters

@Composable
fun RecordingsScreen(
    recordings: List<RecordingItem>,
    totalCount: Int,
    searchQuery: String,
    selectedFilter: RecordingFilter,
    playbackState: PlaybackUiState,
    onSearchChange: (String) -> Unit,
    onFilterChange: (RecordingFilter) -> Unit,
    onOpenRecording: (Long) -> Unit,
    onTogglePlayItem: (RecordingItem) -> Unit,
    onToggleFavoriteItem: (RecordingItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = stringResource(R.string.nav_recordings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${Formatters.toPersianDigits(recordings.size.toString())} مورد",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_hint),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_clear_search)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_recordings_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipItem(
                    label = stringResource(R.string.filter_all),
                    selected = selectedFilter == RecordingFilter.ALL,
                    onClick = { onFilterChange(RecordingFilter.ALL) },
                    testTag = "filter_all"
                )
                FilterChipItem(
                    label = stringResource(R.string.filter_sim),
                    selected = selectedFilter == RecordingFilter.SIM_CALL,
                    onClick = { onFilterChange(RecordingFilter.SIM_CALL) },
                    testTag = "filter_sim"
                )
                FilterChipItem(
                    label = stringResource(R.string.filter_voip),
                    selected = selectedFilter == RecordingFilter.VOIP_CALL,
                    onClick = { onFilterChange(RecordingFilter.VOIP_CALL) },
                    testTag = "filter_voip"
                )
                FilterChipItem(
                    label = stringResource(R.string.filter_manual),
                    selected = selectedFilter == RecordingFilter.MANUAL,
                    onClick = { onFilterChange(RecordingFilter.MANUAL) },
                    testTag = "filter_manual"
                )
                FilterChipItem(
                    label = stringResource(R.string.filter_favorites),
                    selected = selectedFilter == RecordingFilter.FAVORITES,
                    onClick = { onFilterChange(RecordingFilter.FAVORITES) },
                    testTag = "filter_favorites"
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (recordings.isEmpty()) {
                val isSearchOrFilter = totalCount > 0
                EmptyRecordingsCard(
                    title = stringResource(
                        if (isSearchOrFilter) R.string.empty_search_title
                        else R.string.empty_recordings_title
                    ),
                    description = stringResource(
                        if (isSearchOrFilter) R.string.empty_search_desc
                        else R.string.empty_recordings_desc
                    ),
                    modifier = Modifier.padding(top = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recordings, key = { it.id }) { item ->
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
            }
        }
    }
}

@Composable
private fun FilterChipItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, style = MaterialTheme.typography.labelMedium) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier.testTag(testTag)
    )
}
