package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.LayerCoverageItem
import com.example.data.model.LayerCoverageStatus
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh

@Composable
fun CoverageGateCard(
    items: List<LayerCoverageItem>,
    isRefreshing: Boolean,
    serverConfigured: Boolean,
    isRunningCloudJob: Boolean,
    cloudJobProgress: Float,
    cloudJobStatusText: String,
    onRefreshContext: () -> Unit,
    onRunCloudJob: () -> Unit,
    onOpenServerSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(0.7.dp, CyanSecondary.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = CyanSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("دروازه پوشش و کیفیت داده‌ها", style = MaterialTheme.typography.titleSmall)
                }
                IconButton(
                    onClick = onRefreshContext,
                    enabled = !isRefreshing
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "به‌روزرسانی لایه زمینه",
                        tint = CyanSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = "«بدون داده» هرگز به معنی «بدون کاندید» نیست؛ هر لایه بر اساس کیفیت و منبع واقعی خود گزارش می‌شود.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (items.isNotEmpty()) {
                val avail = items.count { it.status == LayerCoverageStatus.AVAILABLE }
                val lowQ = items.count { it.status == LayerCoverageStatus.LOW_QUALITY }
                val missing = (items.size - avail - lowQ).coerceAtLeast(0)
                CoverageSegmentedBar(avail = avail, lowQ = lowQ, missing = missing)
            }

            if (isRunningCloudJob) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { cloudJobProgress.coerceIn(0.05f, 1f) },
                        color = CopperPrimary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = cloudJobStatusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanSecondary
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onRunCloudJob,
                    enabled = !isRunningCloudJob,
                    colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("run_cloud_job_button")
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (serverConfigured) "دریافت Sentinel-2 / InSAR" else "اتصال سرور برای Sentinel-2",
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onOpenServerSettings,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("coverage_server_settings_button")
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "تنظیمات سرور", tint = CyanSecondary, modifier = Modifier.size(18.dp))
                }
            }

            items.forEach { item ->
                val tint = when (item.status) {
                    LayerCoverageStatus.AVAILABLE -> EmeraldValid
                    LayerCoverageStatus.LOW_QUALITY -> AmberCaution
                    LayerCoverageStatus.MISSING_NEEDS_SERVER -> CyanSecondary
                    LayerCoverageStatus.UNAVAILABLE -> CoralAlert
                }
                Surface(
                    color = SlateSurfaceHigh,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, tint.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = item.layerNameFa,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = tint.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.5.dp, tint.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = item.status.labelFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tint,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LtrMonoText(item.resolutionLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LtrMonoText(item.dateLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = item.noteFa,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
