package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BookmarkCategory
import com.example.data.model.BookmarkedPoint
import com.example.data.model.DrawToolMode
import com.example.data.model.GeoPoint
import com.example.data.model.PlaceSearchResult
import com.example.data.model.PointTelemetry
import com.example.domain.GeoPolygonUtils
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import java.util.Locale

@Composable
fun MapSearchBar(
    query: String,
    results: List<PlaceSearchResult>,
    isSearching: Boolean,
    errorMessage: String?,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectResult: (PlaceSearchResult) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier.fillMaxWidth()) {
        Surface(
            color = SlateSurface.copy(alpha = 0.92f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.9.dp, SlateOutline.copy(alpha = 0.85f))
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = "جست‌وجوی شهر، روستا، مکان یا مختصات…",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = CyanSecondary, modifier = Modifier.size(20.dp))
                },
                trailingIcon = {
                    if (isSearching) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = CyanSecondary, modifier = Modifier.size(18.dp))
                    } else if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                onClear()
                                focusManager.clearFocus()
                            },
                            modifier = Modifier.testTag("clear_search_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "پاک کردن جست‌وجو", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    onSubmitSearch()
                    focusManager.clearFocus()
                }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("map_search_input")
            )
        }

        if (errorMessage != null) {
            Surface(
                color = SlateSurface.copy(alpha = 0.95f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.6.dp, CoralAlert.copy(alpha = 0.6f))
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralAlert,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        } else if (results.isNotEmpty()) {
            Surface(
                color = SlateSurface.copy(alpha = 0.97f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, CyanSecondary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
            ) {
                LazyColumn {
                    items(results) { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    focusManager.clearFocus()
                                    onSelectResult(item)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Rounded.Place, null, tint = CopperPrimaryBright, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.shortName,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                color = CyanSecondary.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = item.typeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = SlateOutline.copy(alpha = 0.35f), thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
fun PointTelemetryCard(
    point: GeoPoint,
    telemetry: PointTelemetry?,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onBookmark: () -> Unit,
    onScanAround: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SlateSurfaceHigh.copy(alpha = 0.96f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.9.dp, CyanSecondary.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("نقطه انتخاب‌شده روی نقشه", style = MaterialTheme.typography.titleSmall)
                    LtrMonoText(
                        text = String.format(Locale.US, "%.5f, %.5f", point.lat, point.lon),
                        color = CyanSecondary
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_point_card_button")) {
                    Icon(Icons.Rounded.Close, contentDescription = "بستن کارت نقطه", modifier = Modifier.size(18.dp))
                }
            }

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = CyanSecondary, modifier = Modifier.size(16.dp))
                    Text("در حال محاسبه ارتفاع و شیب محلی…", style = MaterialTheme.typography.bodySmall, color = CyanSecondary)
                }
            } else if (errorMessage != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(errorMessage, style = MaterialTheme.typography.labelSmall, color = CoralAlert, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تلاش مجدد")
                    }
                }
            } else if (telemetry != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MetricBox("ارتفاع", String.format(Locale.US, "%.1f m", telemetry.elevationMeters), CyanSecondary, Modifier.weight(1f))
                    MetricBox("شیب", String.format(Locale.US, "%.1f°", telemetry.slopeDeg), CopperPrimaryBright, Modifier.weight(1f))
                    MetricBox("جهت شیب", telemetry.aspectLabelFa, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                }
                Text(
                    text = "منبع خوانش آنی: ${telemetry.sourceLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onBookmark,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.9.dp, CopperPrimary.copy(alpha = 0.7f)),
                    modifier = Modifier.weight(0.9f).height(48.dp).testTag("bookmark_point_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, null, tint = CopperPrimaryBright, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("نشانه‌گذاری", color = CopperPrimaryBright, maxLines = 1)
                }
                Button(
                    onClick = onScanAround,
                    colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.1f).height(48.dp).testTag("scan_selected_point_button")
                ) {
                    Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("تحلیل اطراف", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = SlateSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.6.dp, SlateOutline.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1)
        }
    }
}

@Composable
fun PolygonDrawBar(
    mode: DrawToolMode,
    pointCount: Int,
    areaSqM: Double,
    perimeterM: Double,
    isScanning: Boolean,
    onSelectMode: (DrawToolMode) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onAnalyzePolygon: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SlateSurfaceHigh.copy(alpha = 0.96f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.9.dp, CopperPrimary.copy(alpha = 0.65f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (mode == DrawToolMode.POLYGON) "رسم چندضلعی دلخواه ($pointCount رأس)" else "کادر مربعی قابل تنظیم",
                    style = MaterialTheme.typography.titleSmall,
                    color = CopperPrimaryBright
                )
                IconButton(onClick = onExit, modifier = Modifier.testTag("exit_draw_mode_button")) {
                    Icon(Icons.Rounded.Close, contentDescription = "خروج از حالت رسم", modifier = Modifier.size(18.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == DrawToolMode.BOX,
                    onClick = { onSelectMode(DrawToolMode.BOX) },
                    label = { Text("کادر مربعی") }
                )
                FilterChip(
                    selected = mode == DrawToolMode.POLYGON,
                    onClick = { onSelectMode(DrawToolMode.POLYGON) },
                    label = { Text("چندضلعی آزاد") }
                )
            }

            if (mode == DrawToolMode.POLYGON) {
                Text(
                    text = if (pointCount < 3) {
                        "برای ساخت محدوده حداقل ۳ نقطه روی نقشه لمس کنید."
                    } else {
                        "مساحت: ${GeoPolygonUtils.formatAreaFa(areaSqM)} · محیط: ${GeoPolygonUtils.formatDistanceFa(perimeterM)}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (pointCount < 3) MaterialTheme.colorScheme.onSurfaceVariant else CyanSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onUndo,
                        enabled = pointCount > 0 && !isScanning,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "واگردانی", modifier = Modifier.size(18.dp))
                    }
                    OutlinedButton(
                        onClick = onClear,
                        enabled = pointCount > 0 && !isScanning,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("پاک کردن")
                    }
                    Button(
                        onClick = onAnalyzePolygon,
                        enabled = pointCount >= 3 && !isScanning,
                        colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("analyze_polygon_button")
                    ) {
                        Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isScanning) "در حال پردازش…" else "تحلیل محدوده", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun BookmarkSaveDialog(
    point: GeoPoint,
    elevationMeters: Float?,
    slopeDeg: Float?,
    onDismiss: () -> Unit,
    onSave: (name: String, note: String, category: BookmarkCategory) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(BookmarkCategory.HISTORIC) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = { Text("ذخیره نقطه نشانه‌گذاری‌شده", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LtrMonoText(
                    text = String.format(Locale.US, "%.5f, %.5f", point.lat, point.lon) +
                        (elevationMeters?.takeIf { it.isFinite() }?.let { String.format(Locale.US, " · %.0fm", it) } ?: "") +
                        (slopeDeg?.takeIf { it.isFinite() }?.let { String.format(Locale.US, " · %.1f°", it) } ?: ""),
                    color = CyanSecondary
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام نقطه") },
                    placeholder = { Text("مثلاً: تپه شمالی") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("bookmark_name_input")
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("یادداشت (اختیاری)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                ) {
                    BookmarkCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(cat.colorHex).copy(alpha = 0.25f)
                            ),
                            label = { Text(cat.labelFa, color = Color(cat.colorHex)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, note, category) },
                colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                modifier = Modifier.testTag("confirm_save_bookmark_button")
            ) {
                Text("ذخیره نشان")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksListSheet(
    bookmarks: List<BookmarkedPoint>,
    onDismiss: () -> Unit,
    onJumpTo: (BookmarkedPoint) -> Unit,
    onScanBookmark: (BookmarkedPoint) -> Unit,
    onDelete: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateSurface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp)
                .navigationBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("نقاط نشانه‌گذاری‌شده (${bookmarks.size})", style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "بستن")
                }
            }

            if (bookmarks.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp)
                ) {
                    Icon(Icons.Rounded.BookmarkBorder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                    Text("هنوز نقطه‌ای نشانه‌گذاری نشده است", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "روی نقشه ضربه بزنید یا انگشت خود را کمی نگه دارید تا نقطه دلخواه را ذخیره کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        val catColor = Color(bm.category.colorHex)
                        Surface(
                            color = SlateSurfaceHigh,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.7.dp, catColor.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().clickable { onJumpTo(bm) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(bm.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = bm.category.labelFa + (bm.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = catColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    LtrMonoText(
                                        text = String.format(Locale.US, "%.4f, %.4f", bm.lat, bm.lon) +
                                            (bm.elevationMeters?.let { String.format(Locale.US, " · %.0fm", it) } ?: ""),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onJumpTo(bm) }) {
                                    Icon(Icons.Rounded.Navigation, contentDescription = "رفتن به نقطه", tint = CyanSecondary, modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { onScanBookmark(bm) }) {
                                    Icon(Icons.Rounded.Radar, contentDescription = "تحلیل این نقطه", tint = CopperPrimaryBright, modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { onDelete(bm.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف نشان", tint = CoralAlert, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
