package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.GeoPoint
import com.example.ui.AppTab
import com.example.ui.MainViewModel
import com.example.ui.screens.Analysis2DScreen
import com.example.ui.screens.BookmarkSaveDialog
import com.example.ui.screens.BookmarksListSheet
import com.example.ui.screens.CandidateCardSheet
import com.example.ui.screens.ExportSheet
import com.example.ui.screens.MapApiSettingsSheet
import com.example.ui.screens.MapExplorerScreen
import com.example.ui.screens.NewScanSheet
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.ScientificGuideScreen
import com.example.ui.screens.ServerSettingsSheet
import com.example.ui.screens.Viewer3DScreen
import com.example.ui.theme.ZeminNegarTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            ZeminNegarTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val projects by viewModel.projects.collectAsStateWithLifecycle()
                val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                val importLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) {
                        val fileName = resolveDisplayName(uri) ?: "imported.csv"
                        viewModel.importFileFromUri(uri, fileName)
                    }
                }

                val createDocLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("*/*")
                ) { uri: Uri? ->
                    if (uri != null) {
                        viewModel.writeExportToUri(uri)
                    } else {
                        viewModel.clearPendingExport()
                    }
                }

                LaunchedEffect(state.pendingExportFileName, state.pendingExportContent) {
                    val fileName = state.pendingExportFileName
                    if (fileName != null && state.pendingExportContent != null) {
                        createDocLauncher.launch(fileName)
                    }
                }

                LaunchedEffect(state.userMessage) {
                    val msg = state.userMessage ?: return@LaunchedEffect
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearUserMessage()
                }

                BackHandler(enabled = state.activeTab != AppTab.MAP_EXPLORER) {
                    viewModel.selectTab(AppTab.MAP_EXPLORER)
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        androidx.compose.foundation.layout.Column {
                            androidx.compose.material3.HorizontalDivider(
                                thickness = 0.8.dp,
                                color = com.example.ui.theme.CyanSecondary.copy(alpha = 0.24f)
                            )
                            val navItemColors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                                selectedIconColor = com.example.ui.theme.CopperPrimaryBright,
                                selectedTextColor = com.example.ui.theme.CopperPrimaryBright,
                                indicatorColor = com.example.ui.theme.CopperPrimary.copy(alpha = 0.20f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            NavigationBar(
                                containerColor = com.example.ui.theme.GlassSurfaceDark,
                                tonalElevation = 0.dp,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                NavigationBarItem(
                                    selected = state.activeTab == AppTab.MAP_EXPLORER,
                                    onClick = { viewModel.selectTab(AppTab.MAP_EXPLORER) },
                                    colors = navItemColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (state.activeTab == AppTab.MAP_EXPLORER) Icons.Rounded.Public else Icons.Outlined.Public,
                                            contentDescription = AppTab.MAP_EXPLORER.labelFa
                                        )
                                    },
                                    label = { Text("نقشه", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("nav_map_explorer")
                                )
                                NavigationBarItem(
                                    selected = state.activeTab == AppTab.ANALYSIS_2D,
                                    onClick = { viewModel.selectTab(AppTab.ANALYSIS_2D) },
                                    colors = navItemColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (state.activeTab == AppTab.ANALYSIS_2D) Icons.Rounded.Analytics else Icons.Outlined.Analytics,
                                            contentDescription = AppTab.ANALYSIS_2D.labelFa
                                        )
                                    },
                                    label = { Text("تحلیل", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("nav_analysis_2d")
                                )
                                NavigationBarItem(
                                    selected = state.activeTab == AppTab.VIEWER_3D,
                                    onClick = { viewModel.selectTab(AppTab.VIEWER_3D) },
                                    colors = navItemColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (state.activeTab == AppTab.VIEWER_3D) Icons.Rounded.ViewInAr else Icons.Outlined.ViewInAr,
                                            contentDescription = AppTab.VIEWER_3D.labelFa
                                        )
                                    },
                                    label = { Text("۳بعدی", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("nav_viewer_3d")
                                )
                                NavigationBarItem(
                                    selected = state.activeTab == AppTab.PROJECTS,
                                    onClick = { viewModel.selectTab(AppTab.PROJECTS) },
                                    colors = navItemColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (state.activeTab == AppTab.PROJECTS) Icons.Rounded.FolderOpen else Icons.Outlined.FolderOpen,
                                            contentDescription = AppTab.PROJECTS.labelFa
                                        )
                                    },
                                    label = { Text("پروژه", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("nav_projects")
                                )
                                NavigationBarItem(
                                    selected = state.activeTab == AppTab.GUIDE,
                                    onClick = { viewModel.selectTab(AppTab.GUIDE) },
                                    colors = navItemColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (state.activeTab == AppTab.GUIDE) Icons.Rounded.Science else Icons.Outlined.Science,
                                            contentDescription = AppTab.GUIDE.labelFa
                                        )
                                    },
                                    label = { Text("علمی", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("nav_guide")
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (state.activeTab == AppTab.MAP_EXPLORER) {
                            MapExplorerScreen(
                                state = state,
                                bookmarks = bookmarks,
                                onMoveCamera = viewModel::updateMapCamera,
                                onFlyCameraTo = viewModel::flyCameraTo,
                                onPanByPixels = viewModel::panMapByPixels,
                                onAdjustZoom = viewModel::adjustMapZoom,
                                onMapLibreReady = viewModel::onMapLibreReady,
                                onMapLibreError = viewModel::onMapLibreError,
                                onRetryMapLibre3D = viewModel::retryMapLibre3D,
                                onMapLibreCameraChanged = viewModel::onMapLibreCameraChanged,
                                onToggle3DPitch = viewModel::toggle3DPitch,
                                onTerrainExaggerationChange = viewModel::setTerrainExaggeration,
                                onResetNorth = viewModel::resetMapNorth,
                                onSelectBasemap = viewModel::setMapBasemap,
                                onSelectScanWidth = viewModel::setMapScanWidth,
                                onOverlayOpacityChange = viewModel::setMapOverlayOpacity,
                                onToggleOverlay = viewModel::toggleMapOverlay,
                                onToggleOsmContext = viewModel::toggleOsmContext,
                                onSearchQueryChange = viewModel::onMapSearchQueryChange,
                                onSubmitSearch = viewModel::submitPlaceSearch,
                                onSelectSearchResult = viewModel::selectSearchResult,
                                onClearSearch = viewModel::clearMapSearch,
                                onMapTap = viewModel::onMapTapped,
                                onMapLongPress = { lat, lon -> viewModel.openSaveBookmarkDialog(GeoPoint(lat, lon)) },
                                onRetryPointTelemetry = { state.selectedMapPoint?.let { viewModel.inspectMapPoint(it) } },
                                onDismissPointCard = viewModel::dismissSelectedMapPoint,
                                onBookmarkSelectedPoint = { state.selectedMapPoint?.let { viewModel.openSaveBookmarkDialog(it) } },
                                onScanSelectedPoint = viewModel::scanAroundSelectedPoint,
                                onSelectDrawMode = viewModel::setDrawToolMode,
                                onUndoPolygonVertex = viewModel::undoPolygonVertex,
                                onClearPolygonDraft = viewModel::clearPolygonDraft,
                                onAnalyzePolygon = viewModel::scanPolygonDraft,
                                onOpenBookmarksSheet = { viewModel.setShowBookmarksSheet(true) },
                                onBookmarkMarkerClick = viewModel::jumpToBookmark,
                                onScanCurrentCenter = { viewModel.scanCurrentMapCenter() },
                                onOpenManualScanSheet = { viewModel.setShowNewScanSheet(true) },
                                onOpenCandidateCard = viewModel::openCandidateCard,
                                onOpenMapApiSettings = { viewModel.setShowMapApiSheet(true) },
                                onSwitchToFreeMap = viewModel::switchToFreeMap,
                                onOpenServerSettings = { viewModel.setShowServerSheet(true) },
                                onOpen3DBlock = { viewModel.selectTab(AppTab.VIEWER_3D) }
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 760.dp)
                                    .fillMaxSize()
                            ) {
                                when (state.activeTab) {
                                    AppTab.ANALYSIS_2D -> Analysis2DScreen(
                                        state = state,
                                        onSelectLayer = viewModel::setActiveLayer,
                                        onSelectColormap = viewModel::setColormap,
                                        onToggleContours = viewModel::toggleContours,
                                        onToggleAnomalies = viewModel::toggleAnomalies,
                                        onToggleProfileTool = viewModel::toggleProfileTool,
                                        onFilterRadiusChange = viewModel::updateFilterRadius,
                                        onContourLevelsChange = viewModel::updateContourLevels,
                                        onAnomalySigmaChange = viewModel::updateAnomalySigma,
                                        onInspectPoint = viewModel::inspectAtFraction,
                                        onSetProfileSegment = viewModel::setProfileSegment,
                                        onOpenExport = { viewModel.setShowExportSheet(true) },
                                        onOpenCandidateCard = viewModel::openCandidateCard,
                                        onRefreshContext = viewModel::refreshContextLayers,
                                        onRunCloudJob = viewModel::runRemoteSatelliteJob,
                                        onOpenServerSettings = { viewModel.setShowServerSheet(true) },
                                        onGoToProjects = { viewModel.selectTab(AppTab.MAP_EXPLORER) }
                                    )

                                    AppTab.VIEWER_3D -> Viewer3DScreen(
                                        state = state,
                                        onVerticalExaggerationChange = viewModel::updateVerticalExaggeration,
                                        onToggleSatelliteDrape = viewModel::toggleDrapeSatelliteOn3D,
                                        onGoToProjects = { viewModel.selectTab(AppTab.MAP_EXPLORER) }
                                    )

                                    AppTab.PROJECTS -> ProjectsScreen(
                                        projects = projects,
                                        selectedProjectId = state.selectedSurvey?.summary?.id,
                                        onOpenProject = { viewModel.openProject(it, targetTab = AppTab.MAP_EXPLORER) },
                                        onDeleteProject = { viewModel.deleteProject(it) },
                                        onNewOnlineScan = { viewModel.setShowNewScanSheet(true) },
                                        onImportFile = { importLauncher.launch(arrayOf("*/*")) },
                                        onOpenGuide = { viewModel.selectTab(AppTab.GUIDE) }
                                    )

                                    AppTab.GUIDE -> ScientificGuideScreen()
                                    AppTab.MAP_EXPLORER -> Unit
                                }
                            }
                        }
                    }

                    if (state.showNewScanSheet) {
                        NewScanSheet(
                            fetchState = state.scanFetchState,
                            initialLat = state.mapCenterLat,
                            initialLon = state.mapCenterLon,
                            initialWidthMeters = state.mapScanWidthMeters,
                            onDismiss = { viewModel.setShowNewScanSheet(false) },
                            onStartScan = { name, lat, lon, w ->
                                viewModel.startOnlineDemScan(name, lat, lon, w, AppTab.MAP_EXPLORER)
                            }
                        )
                    }

                    if (state.showExportSheet) {
                        ExportSheet(
                            onDismiss = { viewModel.setShowExportSheet(false) },
                            onSelectFormat = viewModel::prepareExport,
                            onShareReportText = {
                                val text = viewModel.buildShareReportText()
                                if (text.isNotBlank()) {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "گزارش زمین‌نگار میراث")
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    runCatching {
                                        startActivity(Intent.createChooser(shareIntent, "اشتراک‌گذاری گزارش"))
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            this@MainActivity,
                                            "برنامه‌ای برای اشتراک‌گذاری یافت نشد.",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        )
                    }

                    val activeCandidate = state.activeCandidateKey?.let { key ->
                        state.candidates.firstOrNull { it.key == key }
                    }
                    if (activeCandidate != null) {
                        CandidateCardSheet(
                            candidate = activeCandidate,
                            existingReports = state.fieldReports.filter { it.candidateKey == activeCandidate.key },
                            onDismiss = { viewModel.openCandidateCard(null) },
                            onSaveReview = { decision, reason ->
                                viewModel.saveCandidateReview(decision, reason)
                            },
                            onSaveFieldReport = { findingType, observation ->
                                viewModel.saveOfflineFieldReport(findingType, observation)
                            }
                        )
                    }

                    if (state.showMapApiSheet) {
                        MapApiSettingsSheet(
                            currentConfig = state.mapApiConfig,
                            lastError = state.mapEngineError,
                            onDismiss = { viewModel.setShowMapApiSheet(false) },
                            onSave = viewModel::saveMapApiConfig,
                            onClearKey = viewModel::clearGoogleMapsApiKey
                        )
                    }

                    if (state.showServerSheet) {
                        ServerSettingsSheet(
                            currentConfig = state.serverConfig,
                            healthStatusText = state.serverHealthText,
                            healthIsSuccess = state.serverHealthOk,
                            onDismiss = { viewModel.setShowServerSheet(false) },
                            onTestConnection = viewModel::testExternalServer,
                            onSaveConfig = viewModel::saveExternalServerConfig,
                            onDisconnect = viewModel::disconnectExternalServer
                        )
                    }

                    if (state.showBookmarksSheet) {
                        BookmarksListSheet(
                            bookmarks = bookmarks,
                            onDismiss = { viewModel.setShowBookmarksSheet(false) },
                            onJumpTo = viewModel::jumpToBookmark,
                            onScanBookmark = viewModel::scanBookmark,
                            onDelete = viewModel::deleteBookmark
                        )
                    }

                    state.pendingBookmarkPoint?.let { pendingPt ->
                        val samePt = state.selectedMapPoint == pendingPt
                        BookmarkSaveDialog(
                            point = pendingPt,
                            elevationMeters = if (samePt) state.selectedPointTelemetry?.elevationMeters else null,
                            slopeDeg = if (samePt) state.selectedPointTelemetry?.slopeDeg else null,
                            onDismiss = viewModel::dismissSaveBookmarkDialog,
                            onSave = viewModel::saveBookmark
                        )
                    }
                }
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }
}
