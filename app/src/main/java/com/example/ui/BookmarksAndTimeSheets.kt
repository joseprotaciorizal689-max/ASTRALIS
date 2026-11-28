package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.astronomy.OrbitalMechanics
import com.example.data.BookmarkEntity
import com.example.simulation.TimeSpeedPreset
import com.example.ui.theme.AmberStar
import com.example.ui.theme.CosmicBorder
import com.example.ui.theme.CosmicObsidian
import com.example.ui.theme.CosmicPanel
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun BookmarksSheet(
    bookmarks: List<BookmarkEntity>,
    onSaveCurrent: (String) -> Unit,
    onOpenBookmark: (BookmarkEntity) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var titleInput by remember { mutableStateOf("") }

    Surface(
        modifier = modifier
            .border(1.dp, CosmicBorder, RoundedCornerShape(8.dp))
            .testTag("bookmarks_panel"),
        color = CosmicPanel,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Bookmarks, contentDescription = null, tint = AmberStar)
                    Text("SAVED LOCATIONS", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("close_bookmarks_button")) {
                    Icon(Icons.Default.Close, contentDescription = "Close bookmarks", tint = TextSecondary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    placeholder = { Text("Bookmark label (optional)", color = TextMuted) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanTelemetry,
                        unfocusedBorderColor = CosmicBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
                Button(
                    onClick = {
                        onSaveCurrent(titleInput)
                        titleInput = ""
                    },
                    modifier = Modifier.testTag("save_bookmark_button"),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanTelemetry, contentColor = CosmicObsidian)
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }
            }

            HorizontalDivider(color = CosmicBorder)

            if (bookmarks.isEmpty()) {
                Text(
                    text = "No saved locations yet. Capture any planet, deep-space view, or cosmic coordinate offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.5.dp, CosmicBorder, RoundedCornerShape(6.dp))
                                .clickable { onOpenBookmark(bm) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(bm.subtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete bookmark", tint = CrimsonAlert)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TimeSimulationSheet(
    j2000Days: Double,
    currentPreset: TimeSpeedPreset,
    isPaused: Boolean,
    onSelectPreset: (TimeSpeedPreset) -> Unit,
    onTogglePause: () -> Unit,
    onJumpDays: (Double) -> Unit,
    onResetPresent: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .border(1.dp, CosmicBorder, RoundedCornerShape(8.dp))
            .testTag("time_simulation_panel"),
        color = CosmicPanel,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = CyanTelemetry)
                    Text("SIMULATION EPOCH", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("close_time_button")) {
                    Icon(Icons.Default.Close, contentDescription = "Close time panel", tint = TextSecondary)
                }
            }

            Text(
                text = OrbitalMechanics.formatJ2000Date(j2000Days),
                style = MaterialTheme.typography.headlineSmall,
                color = CyanTelemetry
            )
            Text(
                text = "Analytical two-body Keplerian ephemeris (accurate for modern centuries)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isPaused) AmberStar else CyanTelemetry,
                        contentColor = CosmicObsidian
                    )
                ) {
                    Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPaused) "Resume" else "Pause")
                }
                OutlinedButton(
                    onClick = onResetPresent,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, CosmicBorder)
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, tint = TextPrimary)
                    Spacer(Modifier.width(4.dp))
                    Text("Present UTC", color = TextPrimary)
                }
            }

            Text("TIME RATE", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            val row1 = listOf(TimeSpeedPreset.REV_YEAR, TimeSpeedPreset.REV_DAY, TimeSpeedPreset.REALTIME, TimeSpeedPreset.FAST_100)
            val row2 = listOf(TimeSpeedPreset.FAST_10K, TimeSpeedPreset.DAY_PER_SEC, TimeSpeedPreset.MONTH_PER_SEC, TimeSpeedPreset.YEAR_PER_SEC)
            listOf(row1, row2).forEach { rowPresets ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowPresets.forEach { preset ->
                        val sel = !isPaused && currentPreset == preset
                        FilterChip(
                            selected = sel,
                            onClick = { onSelectPreset(preset) },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanTelemetry.copy(alpha = 0.22f),
                                selectedLabelColor = CyanTelemetry,
                                containerColor = CosmicObsidian,
                                labelColor = TextSecondary
                            ),
                            border = BorderStroke(1.dp, if (sel) CyanTelemetry else CosmicBorder)
                        )
                    }
                }
            }

            Text("EPOCH STEP", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onJumpDays(-365.25 * 10.0) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, CosmicBorder)
                ) {
                    Icon(Icons.Default.FastRewind, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                    Text("-10 yr", color = TextPrimary, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = { onJumpDays(30.0) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, CosmicBorder)
                ) {
                    Text("+1 mo", color = TextPrimary, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = { onJumpDays(365.25 * 10.0) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, CosmicBorder)
                ) {
                    Text("+10 yr", color = TextPrimary, style = MaterialTheme.typography.labelSmall)
                    Icon(Icons.Default.FastForward, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
