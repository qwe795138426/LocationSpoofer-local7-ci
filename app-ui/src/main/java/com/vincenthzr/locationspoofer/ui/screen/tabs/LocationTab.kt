package com.vincenthzr.locationspoofer.ui.screen.tabs

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Button
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vincenthzr.locationspoofer.mapless.SearchRequestGate
import com.vincenthzr.locationspoofer.ui.R
import com.vincenthzr.locationspoofer.data.model.AppState
import com.vincenthzr.locationspoofer.data.model.SearchMode
import com.vincenthzr.locationspoofer.ui.components.AppMapController
import com.vincenthzr.locationspoofer.ui.components.supportsMapSurface
import com.vincenthzr.locationspoofer.ui.components.LocalEnvironmentDataDialog
import com.vincenthzr.locationspoofer.ui.components.mapless.ManualCoordinateForMainViewModel
import com.vincenthzr.locationspoofer.ui.screen.*
import com.vincenthzr.locationspoofer.ui.screen.spoofing.SpoofingIntent
import com.vincenthzr.locationspoofer.ui.theme.AccentBlue
import com.vincenthzr.locationspoofer.ui.theme.noRippleClickable
import com.vincenthzr.locationspoofer.viewmodel.FavoriteToggleResult
import com.vincenthzr.locationspoofer.viewmodel.MainViewModel
import com.vincenthzr.locationspoofer.viewmodel.fetchCurrentLocation
import com.vincenthzr.locationspoofer.viewmodel.handleSpoofingIntent
import com.vincenthzr.locationspoofer.viewmodel.importEnvironmentData
import com.vincenthzr.locationspoofer.viewmodel.isDomesticEnvironment
import com.vincenthzr.locationspoofer.viewmodel.confirmMapPoint
import com.vincenthzr.locationspoofer.viewmodel.undoMapPoint
import com.vincenthzr.locationspoofer.data.model.acceptsDragPick
import com.vincenthzr.locationspoofer.data.model.availableMapUndo
import com.vincenthzr.locationspoofer.data.model.canPickMapPoint
import com.vincenthzr.locationspoofer.data.model.validMapPoint
import com.vincenthzr.locationspoofer.data.model.SavedLocation
import com.vincenthzr.locationspoofer.viewmodel.performLocalSearch
import com.vincenthzr.locationspoofer.viewmodel.removeSavedLocation
import com.vincenthzr.locationspoofer.viewmodel.saveCurrentLocation
import com.vincenthzr.locationspoofer.data.model.RouteSource
import com.vincenthzr.locationspoofer.ui.components.routeLoadAction
import com.vincenthzr.locationspoofer.viewmodel.setAltitude
import com.vincenthzr.locationspoofer.viewmodel.setAltitudeVariation
import com.vincenthzr.locationspoofer.viewmodel.setMapEngine
import com.vincenthzr.locationspoofer.viewmodel.setMapType
import com.vincenthzr.locationspoofer.viewmodel.setSatelliteCount
import com.vincenthzr.locationspoofer.viewmodel.setSearchMode
import com.vincenthzr.locationspoofer.viewmodel.startSpoofing
import com.vincenthzr.locationspoofer.viewmodel.stopSpoofing
import com.vincenthzr.locationspoofer.viewmodel.toggleCollectedLocationFavorite
import com.vincenthzr.locationspoofer.viewmodel.toggleEnableJitter
import com.vincenthzr.locationspoofer.viewmodel.toggleMockBluetooth
import com.vincenthzr.locationspoofer.viewmodel.toggleMockCell
import com.vincenthzr.locationspoofer.viewmodel.toggleMockWifi
import com.vincenthzr.locationspoofer.viewmodel.toggleRestartAppsOnSpoof
import kotlinx.coroutines.launch
import com.vincenthzr.locationspoofer.ui.screen.tabs.location.*
import java.util.Locale

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LocationTab(
    viewModel: MainViewModel,
    uiState: AppState,
    mapController: AppMapController?,
    tabBarHeight: Dp = 90.dp,
    isActive: Boolean = true,
    onCollectionRouteSelected: () -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val spoofingUiState by viewModel.spoofingUiState.collectAsState()
    val isDark = isSystemInDarkTheme()
    val coroutineScope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }
    val isSearching = spoofingUiState.isSearchActive
    val onIntent = { intent: SpoofingIntent -> viewModel.handleSpoofingIntent(intent) }
    val searchCacheDurationMs = 30_000L
    var searchBounds by remember { mutableStateOf(Rect.Zero) }
    var searchResultBounds by remember { mutableStateOf(Rect.Zero) }
    var showLocalDataDialog by remember { mutableStateOf(false) }
    var showManualWgs84Dialog by remember { mutableStateOf(false) }
    var locationRequestId by remember { mutableIntStateOf(0) }
    val searchGate = remember { SearchRequestGate() }
    DisposableEffect(Unit) { onDispose { searchGate.invalidate() } }
    LaunchedEffect(isActive) {
        if (!isActive) {
            searchGate.invalidate()
            onIntent(SpoofingIntent.HideSearchResults)
            onIntent(SpoofingIntent.SetSearchActive(false))
            showManualWgs84Dialog = false
            locationRequestId++
        }
    }

    // Never restore an unlocked camera after switching tabs, maps, or sessions.
    val editable = isActive && !isSearching && uiState.canPickMapPoint
    var dragEdit by remember(mapController, editable, uiState.isSpoofingActive) { mutableStateOf(false) }
    val currentMap by rememberUpdatedState(if (isActive) mapController else null)
    val tabIsActive by rememberUpdatedState(isActive)
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(mapController, editable, dragEdit, owner) {
        val controller = mapController
        if (controller != null && editable && dragEdit) {
            var attached = true
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) dragEdit = false
            }
            owner.lifecycle.addObserver(observer)
            controller.setOnCameraChangeListener { _, _ ->
                // Read the current target, never replay a delayed intermediate callback.
                if (attached && viewModel.uiState.value.acceptsDragPick(dragEdit)) {
                    val lat = controller.cameraTargetLat
                    val lng = controller.cameraTargetLng
                    if (lat != null && lng != null) viewModel.confirmMapPoint(lat, lng)
                }
            }
            onDispose {
                attached = false
                owner.lifecycle.removeObserver(observer)
                controller.setOnCameraChangeListener { _, _ -> }
            }
        } else onDispose { }
    }

    fun choose(lat: Double?, lng: Double?, saved: SavedLocation? = null, pin: Long? = null, label: String? = null): Boolean {
        dragEdit = false
        locationRequestId++
        if (isActive && lat != null && lng != null && viewModel.confirmMapPoint(lat, lng, pin, label, saved)) return true
        Toast.makeText(context, if (validMapPoint(lat, lng)) R.string.map_pick_busy else R.string.map_pick_invalid, Toast.LENGTH_SHORT).show()
        return false
    }

    fun chooseSaved(location: SavedLocation) {
        if (!choose(location.lat, location.lng, saved = location)) return
        mapController?.animateCamera(location.lat, location.lng, 17.5f)
        Toast.makeText(context, context.getString(R.string.located_to_saved_point, location.name), Toast.LENGTH_SHORT).show()
    }

    // 在页面顶层持久记录测量高度，绝不随搜索页面切换而重置为 0，彻底消除返回时“先回高位再跳动”的测量延迟
    var persistentSavedCardHeightPx by remember { mutableIntStateOf(0) }
    var persistentCoordCardHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    val savedCardHeightDp = if (persistentSavedCardHeightPx > 0) {
        with(density) { persistentSavedCardHeightPx.toDp() }
    } else {
        180.dp
    }

    val coordCardHeightDp = if (persistentCoordCardHeightPx > 0) {
        with(density) { persistentCoordCardHeightPx.toDp() }
    } else {
        210.dp
    }

    var panelState by remember {
        mutableStateOf(
            if (uiState.isSpoofingActive) LocationPanelState.COLLAPSED else LocationPanelState.DEFAULT
        )
    }

    LaunchedEffect(uiState.isSpoofingActive) {
        if (uiState.isSpoofingActive) {
            panelState = LocationPanelState.COLLAPSED
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            viewModel.importEnvironmentData(it) { success ->
                Toast.makeText(context, context.getString(when (success) {
                            com.vincenthzr.locationspoofer.data.db.ImportResult.SUCCESS -> R.string.import_merge_success
                            com.vincenthzr.locationspoofer.data.db.ImportResult.PARTIAL -> R.string.import_partial
                            com.vincenthzr.locationspoofer.data.db.ImportResult.FAILURE -> R.string.import_failed_no_confirmation
                        }), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val submitSearch: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
        val query = spoofingUiState.searchQuery
        val token = searchGate.start()
        onIntent(SpoofingIntent.HideSearchResults)
        fun accept(results: List<AppPoiItem>) {
            val current = viewModel.spoofingUiState.value
            if (!searchGate.accepts(token) || !tabIsActive || !current.isSearchActive || current.searchQuery != query) return
            onIntent(SpoofingIntent.SetSearchResults(results = results, show = true, query = query))
        }
        val now = System.currentTimeMillis()
        val hasRecentSearchCache =
            spoofingUiState.searchResults.isNotEmpty() &&
                    spoofingUiState.cachedSearchQuery == query &&
                    now - spoofingUiState.cachedSearchAt <= searchCacheDurationMs

        if (hasRecentSearchCache) {
            accept(spoofingUiState.searchResults)
        } else if (uiState.searchMode == SearchMode.LOCAL) {
            coroutineScope.launch { accept(viewModel.performLocalSearch()) }
        } else if (query.isNotBlank()) {
            performPoiSearch(
                context = context,
                mapEngine = uiState.mapEngine,
                keyword = query,
                isDomestic = viewModel.isDomesticEnvironment(),
                onResult = ::accept
            )
        }
    }

    LaunchedEffect(isSearching) {
        if (isSearching) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    BackHandler(enabled = isSearching) {
        searchGate.invalidate()
        onIntent(SpoofingIntent.HideSearchResults)
        focusManager.clearFocus()
        keyboardController?.hide()
        onIntent(SpoofingIntent.SetSearchActive(false))
    }

    // 悬浮卡片避让底部控制栏高度：
    // COLLAPSED（仅搜索）：避让搜索框，停留在 tabBarHeight + 74dp
    // DEFAULT（展示坐标卡片）：避让坐标卡片与搜索框顶部，停留在 tabBarHeight + coordCardHeightDp + 82dp
    // EXPANDED（完全展开收藏卡片）：保持 DEFAULT 状态高度，无需进一步顶至屏幕最上方
    val rawFabBottomPadding by animateDpAsState(
        targetValue = when (panelState) {
            LocationPanelState.EXPANDED -> tabBarHeight + coordCardHeightDp + 82.dp
            LocationPanelState.DEFAULT -> tabBarHeight + coordCardHeightDp + 82.dp
            LocationPanelState.COLLAPSED -> tabBarHeight + 74.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "location_fab_bottom_padding"
    )
    val fabBottomPadding = rawFabBottomPadding.coerceAtLeast(0.dp)

    SharedTransitionLayout {
        AnimatedContent(
            targetState = isSearching,
            transitionSpec = {
                androidx.compose.animation.EnterTransition.None togetherWith
                        androidx.compose.animation.ExitTransition.None
            },
            label = "location_search_transition"
        ) content@{ searchActive ->
            val searchModifier = Modifier
                .sharedElement(
                    sharedContentState = rememberSharedContentState(key = "location_search_bar"),
                    animatedVisibilityScope = this@content,
                    boundsTransform = { initialBounds, targetBounds ->
                        val isTopSearchTransition = (initialBounds.top < 350f && targetBounds.top > 350f) ||
                                (initialBounds.top > 350f && targetBounds.top < 350f)
                        if (isTopSearchTransition) {
                            spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        } else {
                            snap()
                        }
                    }
                )
                .onGloballyPositioned { searchBounds = it.boundsInRoot() }

            Box(modifier = Modifier.fillMaxSize()) {
                if (editable && !searchActive && mapController != null) {
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!uiState.isSpoofingActive) {
                            FilledTonalButton(
                                onClick = {
                                    dragEdit = !dragEdit
                                    Toast.makeText(context, if (dragEdit) R.string.map_drag_hint else R.string.map_lock_hint, Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Text(stringResource(if (dragEdit) R.string.map_drag_edit else R.string.map_browse_lock))
                            }
                        }
                        Button(
                            onClick = { choose(mapController.cameraTargetLat, mapController.cameraTargetLng) },
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text(stringResource(if (uiState.isSpoofingActive) R.string.map_move_here else R.string.map_pick_here))
                        }
                        val undo = uiState.availableMapUndo
                        if (undo != null) {
                            FilledTonalButton(
                                onClick = {
                                    dragEdit = false
                                    if (viewModel.undoMapPoint(undo)) {
                                        val restored = viewModel.uiState.value
                                        val lat = restored.latitudeInput.toDoubleOrNull()
                                        val lng = restored.longitudeInput.toDoubleOrNull()
                                        if (lat != null && lng != null && validMapPoint(lat, lng)) mapController.animateCamera(lat, lng)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) { Text(stringResource(R.string.undo)) }
                        } else {
                            val lat = uiState.latitudeInput.toDoubleOrNull()
                            val lng = uiState.longitudeInput.toDoubleOrNull()
                            if (lat != null && lng != null && validMapPoint(lat, lng)) {
                                FilledTonalButton(
                                    onClick = { dragEdit = false; mapController.animateCamera(lat, lng) },
                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                ) { Text(stringResource(R.string.map_return_pick)) }
                            }
                        }
                    }
                }
                if (editable && !searchActive && !supportsMapSurface) {
                    uiState.availableMapUndo?.let { undo ->
                        FilledTonalButton(
                            onClick = { locationRequestId++; viewModel.undoMapPoint(undo) },
                            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)
                        ) { Text(stringResource(R.string.undo)) }
                    }
                }
                // 悬浮功能按钮（主动避让底部面板，在面板高度变化时平滑跟随）
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = fabBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    MapControlButton(
                        icon = Icons.Rounded.MyLocation,
                        onClick = {
                            if (!supportsMapSurface && viewModel.uiState.value.isSpoofingActive) {
                                Toast.makeText(context, R.string.mapless_location_stop_first, Toast.LENGTH_SHORT).show()
                            } else {
                                dragEdit = false
                                val beforeLocation = viewModel.uiState.value
                                val requestId = ++locationRequestId
                                var delivered = false
                                viewModel.fetchCurrentLocation(context) { lat, lng ->
                                    if (supportsMapSurface) {
                                        if (currentMap === mapController && validMapPoint(lat, lng)) {
                                            dragEdit = false
                                            mapController?.animateCamera(lat, lng, 16f)
                                        }
                                    } else if (!delivered && requestId == locationRequestId && tabIsActive && validMapPoint(lat, lng)) {
                                        val current = viewModel.uiState.value
                                        if (current.latitudeInput == beforeLocation.latitudeInput &&
                                            current.longitudeInput == beforeLocation.longitudeInput &&
                                            current.isSpoofingActive == beforeLocation.isSpoofingActive &&
                                            !current.isSpoofingActive && choose(lat, lng)) {
                                            delivered = true
                                            Toast.makeText(context, R.string.mapless_current_location_selected, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        }
                    )
                    if (supportsMapSurface) MapControlButton(
                        icon = Icons.Rounded.Layers,
                        onClick = {
                            dragEdit = false
                            onIntent(SpoofingIntent.SetMapTypeDialogVisible(true))
                        }
                    )
                    MapControlButton(
                        icon = Icons.Rounded.Star,
                        onClick = {
                            onIntent(SpoofingIntent.SetSavedLocationsVisible(true))
                        }
                    )
                    MapControlButton(
                        icon = Icons.Rounded.Storage,
                        onClick = {
                            showLocalDataDialog = true
                        }
                    )
                }

                LocationControlPanel(
                    modifier = Modifier.align(Alignment.BottomCenter),
                    uiState = uiState,
                    isDark = isDark,
                    panelState = panelState,
                    onPanelStateChange = { panelState = it },
                    viewModel = viewModel,
                    tabBarHeight = tabBarHeight,
                    savedCardHeightDp = savedCardHeightDp,
                    coordCardHeightDp = coordCardHeightDp,
                    onSavedCardHeightMeasured = { persistentSavedCardHeightPx = it },
                    onCoordCardHeightMeasured = { persistentCoordCardHeightPx = it },
                    onSaveClick = {
                        dragEdit = false
                        if (validMapPoint(uiState.latitudeInput.toDoubleOrNull(), uiState.longitudeInput.toDoubleOrNull())) {
                            onIntent(SpoofingIntent.SetSaveDialogVisible(true))
                        } else Toast.makeText(context, R.string.map_pick_invalid, Toast.LENGTH_SHORT).show()
                    },
                    onCustomClick = { onIntent(SpoofingIntent.SetCustomCoordDialogVisible(true)) },
                    onManualWgs84Click = { showManualWgs84Dialog = true },
                    onStartFixedSpoofing = {
                        dragEdit = false
                        if (uiState.canStartFixed) onIntent(SpoofingIntent.SetStartSpoofingDialogVisible(true))
                    },
                    onStopSpoofing = { viewModel.stopSpoofing() },
                    onSelectSavedLocation = { chooseSaved(it) },
                    onDeleteSavedLocation = { location ->
                        viewModel.removeSavedLocation(location)
                    },
                    onOpenManageSavedLocations = {
                        onIntent(SpoofingIntent.SetSavedLocationsVisible(true))
                    },
                    searchBar = { barModifier ->
                        if (!searchActive) {
                            HomeSearchBar(
                                query = spoofingUiState.searchQuery,
                                searchMode = uiState.searchMode,
                                onSearchModeChange = { searchGate.invalidate(); onIntent(SpoofingIntent.ClearSearchResults()); viewModel.setSearchMode(it) },
                                onQueryChange = { searchGate.invalidate(); onIntent(SpoofingIntent.UpdateSearchQuery(it)); onIntent(SpoofingIntent.HideSearchResults) },
                                onSearch = submitSearch,
                                onFocus = { onIntent(SpoofingIntent.SetSearchActive(true)) },
                                modifier = searchModifier.then(barModifier),
                                focusRequester = searchFocusRequester
                            )
                        } else {
                            // 保持占位高度与尺寸结构恒定，绝不在全屏搜索返回时发生二次重构与停顿
                            Spacer(modifier = barModifier.height(52.dp))
                        }
                    }
                )

                if (searchActive && spoofingUiState.showSearchResults) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(searchBounds, searchResultBounds) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val up = waitForUpOrCancellation()
                                    if (up != null &&
                                        (up.position - down.position).getDistance() < viewConfiguration.touchSlop &&
                                        !searchBounds.contains(up.position) &&
                                        !searchResultBounds.contains(up.position)
                                    ) {
                                        onIntent(SpoofingIntent.HideSearchResults)
                                    }
                                }
                            }
                    )
                }

                if (searchActive) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 8.dp)
                    ) {
                        HomeSearchBar(
                            query = spoofingUiState.searchQuery,
                            searchMode = uiState.searchMode,
                            onSearchModeChange = { searchGate.invalidate(); onIntent(SpoofingIntent.ClearSearchResults()); viewModel.setSearchMode(it) },
                            onQueryChange = { searchGate.invalidate(); onIntent(SpoofingIntent.UpdateSearchQuery(it)); onIntent(SpoofingIntent.HideSearchResults) },
                            onSearch = submitSearch,
                            onFocus = { onIntent(SpoofingIntent.SetSearchActive(true)) },
                            modifier = searchModifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            focusRequester = searchFocusRequester
                        )

                        AnimatedVisibility(
                            visible = spoofingUiState.showSearchResults && spoofingUiState.searchResults.isNotEmpty(),
                            enter = fadeIn(tween(160)) + expandVertically(tween(220)),
                            exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
                        ) {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                    .onGloballyPositioned { searchResultBounds = it.boundsInRoot() }
                            ) {
                                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                                    items(spoofingUiState.searchResults) { poi ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .noRippleClickable {
                                                    if (!choose(poi.lat, poi.lng)) return@noRippleClickable
                                                    mapController?.animateCamera(
                                                        poi.lat,
                                                        poi.lng,
                                                        17.5f
                                                    )
                                                    searchGate.invalidate()
                                                    onIntent(SpoofingIntent.HideSearchResults)
                                                    onIntent(SpoofingIntent.SetSearchActive(false))
                                                }
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(AccentBlue.copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Place,
                                                    null,
                                                    tint = AccentBlue,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    poi.title,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 14.sp,
                                                    color = MaterialTheme.colorScheme.onBackground
                                                )
                                                Text(
                                                    poi.snippet,
                                                    fontSize = 11.5.sp,
                                                    color = MaterialTheme.colorScheme.onBackground.copy(
                                                        alpha = 0.6f
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLocalDataDialog) {
        val loadRoute = routeLoadAction(viewModel, uiState) {
            onCollectionRouteSelected()
            showLocalDataDialog = false
        }
        val standalone by viewModel.standaloneLocations.collectAsState()
        val routes by viewModel.collectionRoutes.collectAsState()
        LocalEnvironmentDataDialog(
            dataList = standalone.orEmpty(),
            collectionRoutes = routes,
            onSelectRoute = { route -> loadRoute(RouteSource.Collected(route.route)) },
            isLoading = standalone == null,
            savedLocations = uiState.savedLocations,
            onSelectPoint = { item ->
                val lat = item.location.lat
                val lng = item.location.lng
                val label = when {
                    item.location.remark.isNotBlank() -> item.location.remark
                    item.location.placeName.isNotBlank() -> item.location.placeName
                    else -> "(${String.format(Locale.US, "%.5f", lat)}, ${
                        String.format(
                            Locale.US,
                            "%.5f",
                            lng
                        )
                    })"
                }
                if (choose(lat, lng, pin = item.location.id, label = label)) {
                    mapController?.animateCamera(lat, lng, 17.5f)
                    Toast.makeText(
                        context,
                        context.getString(R.string.pinned_collected_location_toast, label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onFavorite = { item ->
                viewModel.toggleCollectedLocationFavorite(item.location.id) { result ->
                    val message = when (result) {
                        is FavoriteToggleResult.Added -> context.getString(
                            R.string.favorited_toast,
                            result.name
                        )

                        is FavoriteToggleResult.Removed -> context.getString(
                            R.string.unfavorited_toast,
                            result.name
                        )

                        FavoriteToggleResult.Failed -> context.getString(R.string.favorite_failed)
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
            onImportClick = {
                importLauncher.launch(arrayOf("application/json", "*/*"))
            },
            onDismiss = { showLocalDataDialog = false }
        )
    }

    if (spoofingUiState.showSavedLocationsDialog) {
        SavedLocationsDialog(
            savedLocations = uiState.savedLocations,
            onDismiss = { onIntent(SpoofingIntent.SetSavedLocationsVisible(false)) },
            onSelect = { location ->
                chooseSaved(location)
                onIntent(SpoofingIntent.SetSavedLocationsVisible(false))
            },
            onDelete = viewModel::removeSavedLocation
        )
    }

    if (spoofingUiState.showSaveDialog) {
        val selected = remember { uiState.latitudeInput to uiState.longitudeInput }
        SaveNameDialog(
            title = stringResource(R.string.map_save_selected),
            isDark = isDark,
            onConfirm = { name ->
                if (!viewModel.saveCurrentLocation(name, selected)) {
                    Toast.makeText(context, R.string.map_save_changed, Toast.LENGTH_SHORT).show()
                }
                onIntent(SpoofingIntent.SetSaveDialogVisible(false))
            },
            onDismiss = { onIntent(SpoofingIntent.SetSaveDialogVisible(false)) }
        )
    }

    if (spoofingUiState.showStartSpoofingDialog && uiState.canStartFixed) {
        StartSpoofingDialog(
            uiState = uiState,
            isDark = isDark,
            onDismiss = { onIntent(SpoofingIntent.SetStartSpoofingDialogVisible(false)) },
            onConfirm = {
                viewModel.startSpoofing()
                onIntent(SpoofingIntent.SetStartSpoofingDialogVisible(false))
            },
            onToggleWifi = viewModel::toggleMockWifi,
            onToggleCell = viewModel::toggleMockCell,
            onToggleBluetooth = viewModel::toggleMockBluetooth,
            onToggleJitter = viewModel::toggleEnableJitter,
            onToggleRestartApps = viewModel::toggleRestartAppsOnSpoof,
            onAltitudeChange = viewModel::setAltitude,
            onAltitudeVariationChange = viewModel::setAltitudeVariation,
            onSatelliteCountChange = viewModel::setSatelliteCount
        )
    }

    if (showManualWgs84Dialog && isActive) {
        AlertDialog(
            onDismissRequest = { showManualWgs84Dialog = false },
            title = { Text(stringResource(R.string.manual_wgs84_entry)) },
            text = {
                ManualCoordinateForMainViewModel(
                    viewModel = viewModel,
                    enabled = isActive,
                    onSelected = { selection ->
                        dragEdit = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        mapController?.animateCamera(selection.gcjLatitude, selection.gcjLongitude, 17.5f)
                        showManualWgs84Dialog = false
                    },
                )
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showManualWgs84Dialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (spoofingUiState.showCustomCoordDialog) {
        CustomCoordinateDialog(
            initialLat = uiState.latitudeInput,
            initialLng = uiState.longitudeInput,
            isDark = isDark,
            onDismiss = { onIntent(SpoofingIntent.SetCustomCoordDialogVisible(false)) },
            onConfirm = { lat, lng ->
                val latitude = lat.toDoubleOrNull()
                val longitude = lng.toDoubleOrNull()
                if (choose(latitude, longitude) && latitude != null && longitude != null) {
                    mapController?.animateCamera(latitude, longitude, 17.5f)
                    onIntent(SpoofingIntent.SetCustomCoordDialogVisible(false))
                }
            }
        )
    }

    if (spoofingUiState.showMapTypeDialog) {
        com.vincenthzr.locationspoofer.ui.components.MapTypeDialog(
            currentMapType = uiState.mapType,
            onMapTypeSelected = viewModel::setMapType,
            currentMapEngine = uiState.mapEngine,
            onMapEngineSelected = viewModel::setMapEngine,
            onDismiss = { onIntent(SpoofingIntent.SetMapTypeDialogVisible(false)) }
        )
    }
}
