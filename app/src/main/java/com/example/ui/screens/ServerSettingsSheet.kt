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
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.remote.ExternalServerConfig
import com.example.data.remote.parseServerPairingInput
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurfaceHigh

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSettingsSheet(
    currentConfig: ExternalServerConfig,
    healthStatusText: String?,
    healthIsSuccess: Boolean,
    onDismiss: () -> Unit,
    onTestConnection: (url: String, token: String) -> Unit,
    onSaveConfig: (url: String, token: String) -> Unit,
    onDisconnect: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var urlText by remember(currentConfig) { mutableStateOf(currentConfig.baseUrl) }
    var tokenText by remember(currentConfig) { mutableStateOf(currentConfig.accessToken) }
    var showToken by remember { mutableStateOf(false) }
    var quickPairNote by remember { mutableStateOf<String?>(null) }
    var quickPairOk by remember { mutableStateOf(false) }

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
                Text("اتصال سرور پردازش خارجی (فاز ۴)", style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "بستن")
                }
            }

            Surface(
                color = SlateSurfaceHigh,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = if (currentConfig.isConfigured) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = if (currentConfig.isConfigured) EmeraldValid else CyanSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (currentConfig.isConfigured) {
                            "سرور خارجی متصل است (آماده دریافت واقعی لایه‌های Sentinel-2 STAC، InSAR و همگام‌سازی بازبینی و گزارش میدانی)."
                        } else {
                            "حالت فعلی: پردازش ۱۰۰٪ محلی روی گوشی. برای سرور قدرتمندتر (۴ گیگ رم، بدون خواب رفتن و بدون نیاز به باز کردن پورت)، اسکریپت deploy-altare.sh را روی Altare با تونل Cloudflare اجرا کرده و آدرس HTTPS و توکن را اینجا وارد کنید (سازگار با Render و هر سرور HTTPS دیگر)."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val raw = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    val parsed = parseServerPairingInput(raw)
                    if (parsed != null) {
                        urlText = parsed.baseUrl
                        tokenText = parsed.accessToken
                        quickPairOk = true
                        quickPairNote = "آدرس و توکن با موفقیت جای‌گذاری شدند؛ در حال آزمایش /health..."
                        onTestConnection(parsed.baseUrl, parsed.accessToken)
                    } else {
                        quickPairOk = false
                        quickPairNote = "لینک اتصال سریع (zeminegar://connect?...) در کلیپ‌بورد یافت نشد."
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("quick_pair_paste_button")
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("جای‌گذاری سریع لینک اتصال سرور")
            }

            if (quickPairNote != null) {
                Text(
                    text = quickPairNote.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (quickPairOk) CyanSecondary else CoralAlert
                )
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    label = { Text("آدرس HTTPS سرور (مثال: https://xxx.trycloudflare.com)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_url_input")
                )
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = tokenText,
                    onValueChange = { tokenText = it },
                    label = { Text("توکن دسترسی (اختیاری — Bearer)") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showToken) "مخفی کردن توکن" else "نمایش توکن"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_token_input")
                )
            }

            if (healthStatusText != null) {
                Text(
                    text = healthStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (healthIsSuccess) EmeraldValid else CoralAlert
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { onTestConnection(urlText, tokenText) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("آزمایش /health")
                }
                Button(
                    onClick = { onSaveConfig(urlText, tokenText) },
                    colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_server_config_button")
                ) {
                    Text("ذخیره اتصال")
                }
            }

            if (currentConfig.isConfigured) {
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("قطع اتصال و بازگشت به حالت محلی", color = CoralAlert)
                }
            }

            Surface(
                color = SlateSurfaceHigh.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Text("قرارداد API متصل به بک‌اند backend/:", style = MaterialTheme.typography.labelLarge)
                    LtrMonoText("GET  /health  (بررسی سلامت و وضعیت InSAR/Firebase)", color = CyanSecondary)
                    LtrMonoText("POST /projects/areas  ·  GET /areas/{id}/coverage", color = CyanSecondary)
                    LtrMonoText("POST /areas/{id}/jobs  ·  GET /jobs/{id}", color = CyanSecondary)
                    LtrMonoText("GET  /jobs/{id}/layers/{s2_ndmi|s2_smtv|insar_velocity}", color = CyanSecondary)
                    LtrMonoText("POST /candidates/{key}/reviews", color = CyanSecondary)
                    LtrMonoText("POST /field-reports  (client_uuid idempotent)", color = CyanSecondary)
                }
            }
        }
    }
}
