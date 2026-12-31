package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.HeritagePresets
import com.example.ui.ScanFetchState
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CyanSecondary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewScanSheet(
    fetchState: ScanFetchState,
    initialLat: Double = 29.9352,
    initialLon: Double = 52.8916,
    initialWidthMeters: Double = 1200.0,
    onDismiss: () -> Unit,
    onStartScan: (name: String, lat: String, lon: String, widthMeters: Double) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val matchedPreset = remember(initialLat, initialLon) {
        HeritagePresets.sites.firstOrNull {
            kotlin.math.abs(it.lat - initialLat) < 0.005 && kotlin.math.abs(it.lon - initialLon) < 0.005
        }
    }
    var siteName by remember(initialLat, initialLon) {
        mutableStateOf(matchedPreset?.nameFa ?: "محدوده انتخابی نقشه")
    }
    var latText by remember(initialLat) {
        mutableStateOf(String.format(Locale.US, "%.5f", initialLat))
    }
    var lonText by remember(initialLon) {
        mutableStateOf(String.format(Locale.US, "%.5f", initialLon))
    }
    var areaWidth by remember(initialWidthMeters) {
        mutableDoubleStateOf(initialWidthMeters.coerceIn(300.0, 3500.0))
    }
    var gpsNotice by remember { mutableStateOf<String?>(null) }

    fun applyLastKnownGps() {
        val loc = readLastKnownLocation(context)
        if (loc != null) {
            latText = String.format(Locale.US, "%.6f", loc.first)
            lonText = String.format(Locale.US, "%.6f", loc.second)
            siteName = "موقعیت میدانی GPS"
            gpsNotice = null
        } else {
            gpsNotice = "آخرین موقعیت GPS در دسترس نبود؛ لطفاً مختصات را دستی وارد کنید."
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            applyLastKnownGps()
        } else {
            gpsNotice = "مجوز موقعیت داده نشد. مختصات را دستی یا از سایت‌های آماده انتخاب کنید."
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!fetchState.isLoading) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                Text(
                    text = "اسکن ارتفاعی آنلاین (DEM)",
                    style = MaterialTheme.typography.headlineSmall
                )
                IconButton(
                    onClick = onDismiss,
                    enabled = !fetchState.isLoading
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "بستن"
                    )
                }
            }

            Text(
                text = "داده مستقیم از تایل‌های AWS Open Data Terrarium دریافت شده و با Open-Meteo (Copernicus GLO-90) راستی‌آزمایی می‌شود.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Quick real-world heritage site presets
            Text(
                text = "مختصات واقعی آماده (سایت‌های میراث ایران):",
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                HeritagePresets.sites.forEach { preset ->
                    FilterChip(
                        selected = latText.startsWith(String.format(Locale.US, "%.3f", preset.lat)),
                        onClick = {
                            siteName = preset.nameFa
                            latText = String.format(Locale.US, "%.5f", preset.lat)
                            lonText = String.format(Locale.US, "%.5f", preset.lon)
                            areaWidth = preset.recommendedWidthMeters
                            gpsNotice = null
                        },
                        label = { Text("${preset.nameFa} (${preset.regionFa})") },
                        modifier = Modifier.testTag("preset_${preset.regionFa}")
                    )
                }
            }

            OutlinedTextField(
                value = siteName,
                onValueChange = { siteName = it },
                label = { Text("نام پروژه / محدوده") },
                singleLine = true,
                enabled = !fetchState.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_name_input")
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text("عرض جغرافیایی (Lat)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        singleLine = true,
                        enabled = !fetchState.isLoading,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("scan_lat_input")
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("طول جغرافیایی (Lon)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        singleLine = true,
                        enabled = !fetchState.isLoading,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("scan_lon_input")
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val hasFine = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    val hasCoarse = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasFine || hasCoarse) {
                        applyLastKnownGps()
                    } else {
                        locationLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                },
                enabled = !fetchState.isLoading,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("use_gps_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = null,
                    tint = CyanSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("استفاده از مختصات فعلی GPS", color = CyanSecondary)
            }

            gpsNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Area width slider
            Column {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("عرض محدوده بررسی", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${areaWidth.toInt()} × ${areaWidth.toInt()} متر",
                        style = MaterialTheme.typography.labelLarge,
                        color = CopperPrimary
                    )
                }
                Slider(
                    value = areaWidth.toFloat(),
                    onValueChange = { areaWidth = it.toDouble() },
                    valueRange = 300f..3500f,
                    steps = 15,
                    enabled = !fetchState.isLoading,
                    modifier = Modifier.testTag("area_width_slider")
                )
            }

            if (fetchState.isLoading) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { fetchState.progress.coerceIn(0.05f, 1f) },
                        color = CopperPrimary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = fetchState.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (fetchState.errorMessage != null) {
                Surface(
                    color = CoralContainer,
                    border = BorderStroke(0.5.dp, CoralAlert.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = fetchState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralAlert,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = { onStartScan(siteName, latText, lonText, areaWidth) },
                enabled = !fetchState.isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("start_dem_fetch_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (fetchState.isLoading) "در حال دریافت…" else "دریافت و تحلیل داده واقعی")
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun readLastKnownLocation(context: Context): Pair<Double, Double>? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER
    )
    for (p in providers) {
        val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        if (loc != null && loc.latitude.isFinite() && loc.longitude.isFinite()) {
            return loc.latitude to loc.longitude
        }
    }
    return null
}
