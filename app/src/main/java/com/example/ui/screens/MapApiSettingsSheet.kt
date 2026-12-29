package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.remote.MapApiConfig
import com.example.data.remote.MapProvider
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurfaceHigh

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapApiSettingsSheet(
    currentConfig: MapApiConfig,
    lastError: String?,
    onDismiss: () -> Unit,
    onSave: (MapProvider, String) -> Unit,
    onClearKey: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedProvider by remember(currentConfig) { mutableStateOf(currentConfig.provider) }
    var apiKeyText by remember(currentConfig) { mutableStateOf(currentConfig.googleMapsApiKey) }
    var showKey by remember { mutableStateOf(false) }

    val cleanKey = apiKeyText.trim()
    val canActivateGoogle = cleanKey.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VpnKey,
                        contentDescription = null,
                        tint = CopperPrimaryBright
                    )
                    Text("تنظیمات کلید نقشه (Maps API)", style = MaterialTheme.typography.headlineSmall)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "بستن")
                }
            }

            // Current status banner
            val statusColor = when {
                !lastError.isNullOrBlank() && currentConfig.useGoogleMaps -> CoralAlert
                currentConfig.useGoogleMaps -> EmeraldValid
                else -> CyanSecondary
            }
            val statusMessage = when {
                !lastError.isNullOrBlank() && currentConfig.useGoogleMaps ->
                    "خطای اتصال نقشه: $lastError"
                currentConfig.useGoogleMaps ->
                    "Google Maps با کلید شخصی شما فعال است و فقط روی همین دستگاه ذخیره شده."
                else ->
                    "حالت فعلی: نقشه رایگان و بدون نیاز به کلید (MapLibre 3D / Esri)."
            }
            Surface(
                color = statusColor.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.7.dp, statusColor.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = if (currentConfig.useGoogleMaps) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(statusMessage, style = MaterialTheme.typography.bodySmall, color = statusColor)
                }
            }

            // Provider selector
            Text("انتخاب موتور نقشه:", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MapProvider.entries.forEach { provider ->
                    val isSelected = selectedProvider == provider
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedProvider = provider },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CopperPrimary.copy(alpha = 0.28f)
                        ),
                        label = {
                            Text(
                                text = if (provider == MapProvider.GOOGLE_MAPS) "Google Maps" else "رایگان (MapLibre)",
                                color = if (isSelected) CopperPrimaryBright else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("select_map_provider_${provider.name.lowercase()}")
                    )
                }
            }

            // Google Maps API key input (LTR so keys render cleanly)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = apiKeyText,
                    onValueChange = { apiKeyText = it },
                    label = { Text("Google Maps API Key (AIza...)") },
                    placeholder = { Text("AIzaSy...") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showKey) "مخفی کردن کلید" else "نمایش کلید"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("google_maps_api_key_input")
                )
            }

            if (selectedProvider == MapProvider.GOOGLE_MAPS && !canActivateGoogle) {
                Text(
                    text = "برای فعال‌سازی Google Maps، کلید API را وارد کنید یا گزینه رایگان را انتخاب نمایید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberCaution
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (currentConfig.hasGoogleKey) {
                    OutlinedButton(
                        onClick = onClearKey,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.7f)
                            .height(48.dp)
                            .testTag("clear_maps_api_key_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "حذف کلید",
                            tint = CoralAlert,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("حذف", color = CoralAlert)
                    }
                }
                Button(
                    onClick = {
                        val targetProvider = if (selectedProvider == MapProvider.GOOGLE_MAPS && canActivateGoogle) {
                            MapProvider.GOOGLE_MAPS
                        } else {
                            MapProvider.FREE_MAPLIBRE
                        }
                        onSave(targetProvider, cleanKey)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("save_maps_api_key_button")
                ) {
                    Text(
                        text = if (selectedProvider == MapProvider.GOOGLE_MAPS && canActivateGoogle) {
                            "ذخیره و فعال‌سازی گوگل مپس"
                        } else {
                            "ذخیره و استفاده از نقشه رایگان"
                        },
                        maxLines = 1
                    )
                }
            }

            // Helpful setup & security notes
            Surface(
                color = SlateSurfaceHigh,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = CopperPrimaryBright,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("راهنما و امنیت کلید", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        text = "۱. در Google Cloud Console گزینه Maps JavaScript API را فعال کنید و کلید خود را بسازید.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "۲. اگر کلید را محدود به دامنه می‌کنید، این آدرس را مجاز کنید:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    LtrMonoText("https://zeminegar.app/*", color = CyanSecondary)
                    Text(
                        text = "۳. کلید فقط به‌صورت محلی روی همین گوشی ذخیره می‌شود و در فایل APK قرار نمی‌گیرد. از اشتراک‌گذاری کلید خودداری کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
