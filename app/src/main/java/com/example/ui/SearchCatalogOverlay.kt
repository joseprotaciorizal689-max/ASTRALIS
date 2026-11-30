package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.astronomy.AstronomicalObject
import com.example.core.astronomy.ObjectType
import com.example.core.math.CosmicFormatter
import com.example.ui.theme.CosmicBorder
import com.example.ui.theme.CosmicObsidian
import com.example.ui.theme.CosmicPanel
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletNebula

@Composable
fun SearchCatalogOverlay(
    query: String,
    selectedCategory: ObjectType?,
    results: List<AstronomicalObject>,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (ObjectType?) -> Unit,
    onInspectObject: (AstronomicalObject) -> Unit,
    onFlyToObject: (AstronomicalObject) -> Unit,
    onJumpCoordinates: (raDeg: Double, decDeg: Double, distLy: Double) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var raInput by remember { mutableStateOf("266.4") }
    var decInput by remember { mutableStateOf("-29.0") }
    var distLyInput by remember { mutableStateOf("26673") }

    Surface(
        modifier = modifier
            .border(1.dp, CosmicBorder, RoundedCornerShape(8.dp))
            .testTag("search_catalog_overlay"),
        color = CosmicPanel,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.TravelExplore, contentDescription = null, tint = CyanTelemetry)
                    Text("ASTRONOMICAL DATABASE", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("close_search_button")) {
                    Icon(Icons.Default.Close, contentDescription = "Close search", tint = TextSecondary)
                }
            }

            TabRow(
                selectedTabIndex = activeTab,
                containerColor = Color.Transparent,
                contentColor = CyanTelemetry
            ) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    text = { Text("Catalog Search", style = MaterialTheme.typography.titleSmall) }
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    text = { Text("Coordinates", style = MaterialTheme.typography.titleSmall) }
                )
            }

            Spacer(Modifier.height(10.dp))

            if (activeTab == 0) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_query_input"),
                    placeholder = { Text("Search planets, stars, M31, Sgr A*, TRAPPIST-1...", color = TextMuted) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = CyanTelemetry) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanTelemetry,
                        unfocusedBorderColor = CosmicBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = CosmicObsidian,
                        unfocusedContainerColor = CosmicObsidian
                    )
                )

                Spacer(Modifier.height(8.dp))

                val categories = listOf(
                    null to "All",
                    ObjectType.PLANET to "Planets",
                    ObjectType.MOON to "Moons",
                    ObjectType.EXOPLANET to "Exoplanets",
                    ObjectType.STAR to "Stars",
                    ObjectType.BLACK_HOLE to "Black Holes",
                    ObjectType.QUASAR to "Quasars",
                    ObjectType.NEUTRON_STAR to "Pulsars",
                    ObjectType.NEBULA to "Nebulae",
                    ObjectType.STAR_CLUSTER to "Clusters",
                    ObjectType.GALAXY to "Galaxies",
                    ObjectType.COSMIC_STRUCTURE to "Cosmic Web"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { (cat, label) ->
                        val selected = selectedCategory == cat
                        FilterChip(
                            selected = selected,
                            onClick = { onCategoryChange(cat) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanTelemetry.copy(alpha = 0.22f),
                                selectedLabelColor = CyanTelemetry,
                                containerColor = CosmicObsidian,
                                labelColor = TextSecondary
                            ),
                            border = BorderStroke(1.dp, if (selected) CyanTelemetry else CosmicBorder)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = CosmicBorder)

                if (results.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "No matching astronomical object found",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "Try another catalog designation or coordinate jump.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(results, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onInspectObject(item) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp)
                                    .testTag("search_result_${item.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(item.primaryColorHex))
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (item.isProcedural) {
                                            Text(
                                                text = "PROC",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = VioletNebula
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${item.subType} · ${item.catalogId.ifBlank { item.type.displayName }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.distanceFromEarthLy > 0.0) {
                                    Text(
                                        text = CosmicFormatter.formatLightYears(item.distanceFromEarthLy),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanTelemetry
                                    )
                                }
                                IconButton(
                                    onClick = { onInspectObject(item) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = "Inspect ${item.name}", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onFlyToObject(item) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.RocketLaunch, contentDescription = "Fly to ${item.name}", tint = CyanTelemetry, modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = CosmicBorder.copy(alpha = 0.45f))
                        }
                    }
                }
            } else {
                // Coordinate Jump tab
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter J2000 Equatorial Coordinates (Right Ascension, Declination, Distance from Sol):",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = raInput,
                            onValueChange = { raInput = it },
                            label = { Text("RA (0..360°)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanTelemetry,
                                unfocusedBorderColor = CosmicBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )
                        OutlinedTextField(
                            value = decInput,
                            onValueChange = { decInput = it },
                            label = { Text("Dec (-90..90°)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanTelemetry,
                                unfocusedBorderColor = CosmicBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )
                    }
                    OutlinedTextField(
                        value = distLyInput,
                        onValueChange = { distLyInput = it },
                        label = { Text("Distance (Light-Years)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanTelemetry,
                            unfocusedBorderColor = CosmicBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                    Button(
                        onClick = {
                            val ra = (raInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 360.0)
                            val dec = (decInput.toDoubleOrNull() ?: 0.0).coerceIn(-90.0, 90.0)
                            val dist = (distLyInput.toDoubleOrNull() ?: 100.0).coerceAtLeast(0.0001)
                            onJumpCoordinates(ra, dec, dist)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("jump_coordinates_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanTelemetry, contentColor = CosmicObsidian)
                    ) {
                        Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Navigate to Coordinates", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}
