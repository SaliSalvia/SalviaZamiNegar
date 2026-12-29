package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.ExportFormat
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.SlateSurfaceHigh

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    onDismiss: () -> Unit,
    onSelectFormat: (ExportFormat) -> Unit,
    onShareReportText: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("خروجی و تبدیل فرمت استاندارد", style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "بستن")
                }
            }

            ExportOptionCard(Icons.Rounded.DataObject, ExportFormat.GEOJSON_CANDIDATES, { onSelectFormat(ExportFormat.GEOJSON_CANDIDATES) }, "export_geojson_button")
            ExportOptionCard(Icons.Rounded.GridOn, ExportFormat.SURFER_GRD, { onSelectFormat(ExportFormat.SURFER_GRD) }, "export_grd_button")
            ExportOptionCard(Icons.Rounded.TableChart, ExportFormat.CSV_XYZ, { onSelectFormat(ExportFormat.CSV_XYZ) }, "export_csv_button")
            ExportOptionCard(Icons.Rounded.Public, ExportFormat.GOOGLE_EARTH_KML, { onSelectFormat(ExportFormat.GOOGLE_EARTH_KML) }, "export_kml_button")
            ExportOptionCard(Icons.Rounded.Description, ExportFormat.REPORT_TXT, { onSelectFormat(ExportFormat.REPORT_TXT) }, "export_txt_button")

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onShareReportText()
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("share_report_button")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, tint = CyanSecondary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("اشتراک‌گذاری سریع گزارش متنی", color = CyanSecondary)
            }
        }
    }
}

@Composable
private fun ExportOptionCard(
    icon: ImageVector,
    format: ExportFormat,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = SlateSurfaceHigh,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = CopperPrimaryBright, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(format.labelFa, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = format.subtitleFa,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
