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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlightLand
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.astronomy.AstronomicalObject
import com.example.core.astronomy.DataQuality
import com.example.core.astronomy.ObjectType
import com.example.core.astronomy.VisualizationType
import com.example.core.math.CosmicConstants
import com.example.core.math.CosmicFormatter
import com.example.ui.theme.AmberStar
import com.example.ui.theme.CosmicBorder
import com.example.ui.theme.CosmicObsidian
import com.example.ui.theme.CosmicPanel
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.EmeraldConfirmed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletNebula
import java.util.Locale

@Composable
fun ObjectInspectorPanel(
    obj: AstronomicalObject,
    children: List<AstronomicalObject>,
    liveDistanceText: String,
    onFlyTo: (AstronomicalObject) -> Unit,
    onOrbit: (AstronomicalObject) -> Unit,
    onLand: (AstronomicalObject) -> Unit,
    onBookmark: () -> Unit,
    onSelectChild: (AstronomicalObject) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .border(1.dp, CosmicBorder, RoundedCornerShape(8.dp))
            .testTag("object_inspector_panel"),
        color = CosmicPanel,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(Color(obj.primaryColorHex))
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = obj.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            obj.subType,
                            obj.catalogId.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanTelemetry,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_inspector_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close inspector", tint = TextSecondary)
                }
            }

            // Data provenance / scientific integrity badge + visualization mode
            val qualityColor = when (obj.dataQuality) {
                DataQuality.CONFIRMED -> EmeraldConfirmed
                DataQuality.ESTIMATED -> AmberStar
                DataQuality.PROCEDURAL -> VioletNebula
            }
            val vizColor = when (obj.visualizationType) {
                VisualizationType.OBSERVED_DATA -> EmeraldConfirmed
                VisualizationType.MODEL_BASED -> CyanTelemetry
                VisualizationType.SIMPLIFIED_VISUALIZATION -> AmberStar
                VisualizationType.PROCEDURAL_SIMULATION -> VioletNebula
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(qualityColor.copy(alpha = 0.10f), RoundedCornerShape(4.dp))
                    .border(0.5.dp, qualityColor.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = obj.dataQuality.label.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        color = qualityColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = obj.dataSource,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "VISUALIZATION",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Text(
                        text = obj.visualizationType.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = vizColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                obj.uncertaintyNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            if (obj.description.isNotBlank()) {
                Text(
                    text = obj.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            // Primary Navigation Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onFlyTo(obj) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inspector_fly_to_button"),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanTelemetry, contentColor = CosmicObsidian)
                ) {
                    Icon(Icons.Default.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Fly To", style = MaterialTheme.typography.titleSmall)
                }
                OutlinedButton(
                    onClick = { onOrbit(obj) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inspector_orbit_button"),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, CosmicBorder)
                ) {
                    Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("Orbit", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                }
                OutlinedButton(
                    onClick = onBookmark,
                    modifier = Modifier.testTag("inspector_bookmark_button"),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, CosmicBorder)
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = "Bookmark object", modifier = Modifier.size(18.dp), tint = AmberStar)
                }
            }

            val isLandable = obj.type == ObjectType.PLANET ||
                obj.type == ObjectType.DWARF_PLANET ||
                obj.type == ObjectType.MOON ||
                obj.type == ObjectType.EXOPLANET ||
                obj.type == ObjectType.ASTEROID ||
                obj.type == ObjectType.COMET
            if (isLandable) {
                OutlinedButton(
                    onClick = { onLand(obj) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inspector_land_button"),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, CyanTelemetry)
                ) {
                    Icon(Icons.Default.FlightLand, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanTelemetry)
                    Spacer(Modifier.width(8.dp))
                    Text("Descend & Land on Surface", style = MaterialTheme.typography.titleSmall, color = CyanTelemetry)
                }
            }

            HorizontalDivider(color = CosmicBorder, thickness = 1.dp)

            // Telemetry & Physical Properties
            DataRow("Live Distance", liveDistanceText)
            DataRow("Type", obj.type.displayName)
            DataRow(
                "Radius",
                if (obj.radiusKm > CosmicConstants.KM_PER_LY * 0.1) {
                    CosmicFormatter.formatLightYears(obj.radiusKm / CosmicConstants.KM_PER_LY)
                } else {
                    String.format(Locale.US, "%,.1f km", obj.radiusKm)
                }
            )
            if (obj.type == ObjectType.PLANET || obj.type == ObjectType.DWARF_PLANET ||
                obj.type == ObjectType.MOON || obj.type == ObjectType.EXOPLANET ||
                obj.type == ObjectType.STAR || obj.type == ObjectType.BLACK_HOLE ||
                obj.type == ObjectType.QUASAR || obj.type == ObjectType.NEUTRON_STAR
            ) {
                DataRow("Mass", CosmicFormatter.formatMassKg(obj.massKg))
            }
            if (obj.type == ObjectType.PLANET || obj.type == ObjectType.DWARF_PLANET ||
                obj.type == ObjectType.MOON || obj.type == ObjectType.EXOPLANET
            ) {
                DataRow("Surface Gravity", obj.gravityMs2?.let { String.format(Locale.US, "%.2f m/s²", it) } ?: "Unknown")
                DataRow("Mean Temperature", CosmicFormatter.formatTemperature(obj.meanTempK))
                DataRow(
                    "Rotation Period",
                    obj.rotationPeriodHours?.let { String.format(Locale.US, "%.2f hrs", it) } ?: "Unknown"
                )
                DataRow("Orbital Period", CosmicFormatter.formatPeriodDays(obj.orbitalPeriodDays))
                obj.semiMajorAxisKm?.let {
                    DataRow("Semi-Major Axis", String.format(Locale.US, "%.4f AU", it / CosmicConstants.KM_PER_AU))
                }
                obj.eccentricity?.let {
                    DataRow("Eccentricity", String.format(Locale.US, "%.4f", it))
                }
                DataRow("Atmosphere", obj.atmosphereDesc)
                DataRow("Surface", obj.surfaceDesc)
            } else if (obj.type == ObjectType.STAR || obj.type == ObjectType.NEUTRON_STAR) {
                DataRow("Spectral Class", obj.spectralClass ?: "Unknown")
                DataRow("Effective Temp", CosmicFormatter.formatTemperature(obj.meanTempK))
                DataRow("Luminosity", obj.luminositySolar?.let { String.format(Locale.US, "%.3g L☉", it) } ?: "Unknown")
                DataRow("Apparent Mag", obj.apparentMagnitude?.let { String.format(Locale.US, "%.2f", it) } ?: "Unknown")
                DataRow("Coordinates", String.format(Locale.US, "RA %.2f° · Dec %.2f°", obj.raDeg, obj.decDeg))
            } else {
                DataRow("Structure / Surface", obj.surfaceDesc)
                obj.luminositySolar?.let {
                    DataRow("Luminosity", String.format(Locale.US, "%.3g L☉", it))
                }
                obj.redshift?.let {
                    DataRow("Redshift (z)", String.format(Locale.US, "%.4f", it))
                }
                DataRow("Coordinates", String.format(Locale.US, "RA %.2f° · Dec %.2f°", obj.raDeg, obj.decDeg))
                if (obj.distanceFromEarthLy > 0.0) {
                    DataRow("Dist from Earth", CosmicFormatter.formatLightYears(obj.distanceFromEarthLy))
                }
            }
            obj.morphology?.let { morph ->
                DataRow("Morphology", morph)
            }
            val discoveryLabel = buildString {
                append(obj.discoveryInfo)
                obj.discoveryMethod?.let { m ->
                    if (!obj.discoveryInfo.contains(m, ignoreCase = true)) {
                        append(" · ").append(m)
                    }
                }
            }
            DataRow("Discovery", discoveryLabel)

            // Children (Moons / Orbiting Exoplanets)
            if (children.isNotEmpty()) {
                HorizontalDivider(color = CosmicBorder, thickness = 1.dp)
                Text(
                    text = if (obj.type == ObjectType.STAR) "PLANETARY SYSTEM (${children.size})" else "SATELLITES (${children.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanTelemetry
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    children.forEach { child ->
                        Surface(
                            modifier = Modifier
                                .clickable { onSelectChild(child) }
                                .border(1.dp, CosmicBorder, RoundedCornerShape(4.dp))
                                .testTag("child_chip_${child.id}"),
                            color = CosmicObsidian,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(child.primaryColorHex))
                                )
                                Text(child.name, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}
