package com.vincenthzr.locationspoofer.ui.screen.tabs

import android.annotation.SuppressLint
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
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
import com.vincenthzr.locationspoofer.data.model.*
import com.vincenthzr.locationspoofer.ui.components.AppMapController
import com.vincenthzr.locationspoofer.ui.components.supportsMapSurface
import com.vincenthzr.locationspoofer.ui.components.RouteLayer
import com.vincenthzr.locationspoofer.ui.components.RoutePreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.vincenthzr.locationspoofer.ui.components.MapTypeDialog
import com.vincenthzr.locationspoofer.ui.screen.AppPoiItem
import com.vincenthzr.locationspoofer.ui.screen.HomeSearchBar
import com.vincenthzr.locationspoofer.ui.screen.performPoiSearch
import com.vincenthzr.locationspoofer.ui.screen.tabs.route.*
import com.vincenthzr.locationspoofer.ui.theme.AccentBlue
import com.vincenthzr.locationspoofer.ui.theme.AccentOrange
import com.vincenthzr.locationspoofer.ui.theme.noRippleClickable
import com.vincenthzr.locationspoofer.ui.components.MapCoverageHelper
import com.vincenthzr.locationspoofer.viewmodel.prepareRouteSimulationOptions
import com.vincenthzr.locationspoofer.viewmodel.MainViewModel
import com.vincenthzr.locationspoofer.viewmodel.setAltitude
import com.vincenthzr.locationspoofer.viewmodel.setAltitudeVariation
import com.vincenthzr.locationspoofer.viewmodel.addRoutePoint
import com.vincenthzr.locationspoofer.viewmodel.chooseRoadPlan
import com.vincenthzr.locationspoofer.viewmodel.deferRoadStart
import com.vincenthzr.locationspoofer.viewmodel.fetchCurrentLocation
import com.vincenthzr.locationspoofer.viewmodel.finishSelectingPoints
import com.vincenthzr.locationspoofer.viewmodel.isDomesticEnvironment
import com.vincenthzr.locationspoofer.viewmodel.performLocalSearch
import com.vincenthzr.locationspoofer.viewmodel.clearRoutePoints
import com.vincenthzr.locationspoofer.viewmodel.editRoutePoints
import com.vincenthzr.locationspoofer.viewmodel.reverseRouteDraft
import com.vincenthzr.locationspoofer.viewmodel.setCustomSpeedMs
import com.vincenthzr.locationspoofer.viewmodel.setEnableStepSimulation
import com.vincenthzr.locationspoofer.viewmodel.setIsAutoCadence
import com.vincenthzr.locationspoofer.viewmodel.setMapEngine
import com.vincenthzr.locationspoofer.viewmodel.setMapType
import com.vincenthzr.locationspoofer.viewmodel.setRouteRunMode
import com.vincenthzr.locationspoofer.viewmodel.setRouteSimMode
import com.vincenthzr.locationspoofer.viewmodel.setSatelliteCount
import com.vincenthzr.locationspoofer.viewmodel.setSearchMode
import com.vincenthzr.locationspoofer.viewmodel.setDraftWait
import com.vincenthzr.locationspoofer.viewmodel.setStepCadenceSpm
import com.vincenthzr.locationspoofer.viewmodel.setStopAtDestination
import com.vincenthzr.locationspoofer.viewmodel.setUseRealRoute
import com.vincenthzr.locationspoofer.viewmodel.startRoutePlanning
import com.vincenthzr.locationspoofer.viewmodel.stopRoutePlanning
import com.vincenthzr.locationspoofer.viewmodel.toggleEnableJitter
import com.vincenthzr.locationspoofer.viewmodel.toggleMockBluetooth
import com.vincenthzr.locationspoofer.viewmodel.toggleMockCell
import com.vincenthzr.locationspoofer.viewmodel.toggleMockWifi
import com.vincenthzr.locationspoofer.viewmodel.undoLastRoutePoint
import kotlinx.coroutines.launch

@OptIn(ExperimentalSharedTransitionApi::class)
@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun RouteTab(
    viewModel: MainViewModel,
    uiState: AppState,
    mapController: AppMapController?,
    isActive: Boolean = true,
    bottomBarHeight: Dp = 90.dp
) {
    val collectionRoutes by viewModel.collectionRoutes.collectAsState()
    val context = LocalContext.current
    var showMapTypeDialog by remember { mutableStateOf(false) }
    var showConfigDialog by remember { mutableStateOf(false) }
    val saveDraft by viewModel.routeSaveSession.state.collectAsState()
    var showSavedRoutesDialog by rememberSaveable { mutableStateOf(false) }
    val isDomestic = viewModel.isDomesticEnvironment()
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<AppPoiItem>>(emptyList()) }
    var showSearchResults by remember { mutableStateOf(false) }
    var isSearchActive by remember { mutableStateOf(false) }
    val searchGate = remember { SearchRequestGate() }
    val tabActive by rememberUpdatedState(isActive)
    LaunchedEffect(isActive) {
        if (!isActive) {
            searchGate.invalidate()
            isSearchActive = false
            showSearchResults = false
        }
    }
    DisposableEffect(Unit) { onDispose { searchGate.invalidate() } }
    var searchBounds by remember { mutableStateOf(Rect.Zero) }
    var searchResultBounds by remember { mutableStateOf(Rect.Zero) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }
    var bottomActionHeightPx by remember { mutableIntStateOf(0) }

    val stage = uiState.routePlanStage
    val isRunning = stage == RoutePlanStage.RUNNING
    val isManual = uiState.routeRunMode == RouteRunMode.MANUAL
    val routePoints = uiState.routePoints
    val summary = if (isActive) draftSummary(uiState) else null
    val waitDraft by viewModel.routeWaitDraft.collectAsState()
    val waitDraftCurrent = waitDraft?.points === routePoints
    LaunchedEffect(waitDraft, waitDraftCurrent, uiState.canEditWait, isActive) {
        val draft = waitDraft
        if (draft != null && (!isActive || !uiState.canEditWait || !waitDraftCurrent)) {
            viewModel.routeWaitDraft.compareAndSet(draft, null)
        }
    }
    var clearTarget by remember(stage) { mutableStateOf<List<RoutePoint>?>(null, referentialEqualityPolicy()) }

    val submitSearch: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
        val query = searchQuery
        val token = searchGate.start()
        showSearchResults = false
        fun accept(results: List<AppPoiItem>) {
            if (!searchGate.accepts(token) || !tabActive || !isSearchActive || searchQuery != query) return
            searchResults = results
            showSearchResults = results.isNotEmpty()
            if (results.isEmpty()) {
                Toast.makeText(context, context.getString(if (uiState.searchMode == SearchMode.LOCAL) R.string.no_matching_local_data else R.string.no_search_results), Toast.LENGTH_SHORT).show()
            }
        }
        if (uiState.searchMode == SearchMode.LOCAL) {
            coroutineScope.launch { accept(viewModel.performLocalSearch()) }
        } else if (query.isNotBlank()) {
            performPoiSearch(
                context = context,
                mapEngine = uiState.mapEngine,
                keyword = query,
                isDomestic = isDomestic,
                onResult = ::accept
            )
        }
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    BackHandler(enabled = isSearchActive || showSearchResults) {
        searchGate.invalidate()
        isSearchActive = false
        showSearchResults = false
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    val density = LocalDensity.current
    val bottomActionHeightDp = with(density) { bottomActionHeightPx.toDp() }

    LaunchedEffect(mapController, uiState.mapType, isActive) {
        if (!isActive) return@LaunchedEffect
        mapController?.setMapType(uiState.mapType)
    }

    val standalone by viewModel.standaloneLocations.collectAsState()
    val manageDataList = standalone.orEmpty()
    val coverageCoordinates = remember(manageDataList) {
        com.vincenthzr.locationspoofer.ui.components.coverageCoordinates(manageDataList)
    }
    val selectedRoute = remember(collectionRoutes, uiState.selectedCollectionRouteId) {
        collectionRoutes.firstOrNull { it.route.id == uiState.selectedCollectionRouteId }?.route
    }
    val layer = remember(mapController, isActive, coverageCoordinates, selectedRoute, uiState.mapType) {
        if (isActive && mapController != null) RouteLayer(mapController) else null
    }
    LaunchedEffect(layer) {
        if (layer == null || mapController == null) return@LaunchedEffect
        mapController.clear()
        selectedRoute?.let {
            com.vincenthzr.locationspoofer.ui.components.CollectionRouteMapHelper.draw(mapController, it)
        }
        val coverage = withContext(Dispatchers.Default) {
            MapCoverageHelper.select(manageDataList.map { it.location })
        }
        MapCoverageHelper.drawCoverage(mapController, coverage)
    }

    val endpointsOnly = uiState.useRealRoute && isRunning
    val startBadge = stringResource(R.string.route_start_badge)
    val endBadge = stringResource(R.string.route_end_badge)
    val pinBudget = RoutePreview.pinBudget(Runtime.getRuntime().maxMemory(), density.density)
    LaunchedEffect(layer, routePoints, endpointsOnly, startBadge, endBadge, pinBudget) {
        val target = layer ?: return@LaunchedEffect
        val pins = RoutePreview.indices(routePoints.size, endpointsOnly, pinBudget)
        val line = if (routePoints.size < 512) RoutePreview.line(routePoints, pins) else {
            withContext(Dispatchers.Default) { RoutePreview.line(routePoints, pins) }
        }
        target.render(routePoints, pins, line, startBadge, endBadge)
    }

    val lat = uiState.latitudeInput.toDoubleOrNull()
    val lng = uiState.longitudeInput.toDoubleOrNull()
    val currentLabel = stringResource(R.string.current_location)
    LaunchedEffect(layer, lat, lng, uiState.isSpoofingActive, currentLabel) {
        if (uiState.isSpoofingActive) layer?.position(lat, lng, currentLabel)
        else layer?.position(null, null, currentLabel)
    }
    LaunchedEffect(mapController, isActive, lat, lng, uiState.isSpoofingActive, isRunning) {
        if (isActive && !isRunning && routePoints.isEmpty() && uiState.isSpoofingActive && lat != null && lng != null) {
            mapController?.animateCamera(lat, lng)
        }
    }

    var focusRequest by remember { mutableIntStateOf(0) }
    var focused by remember { mutableIntStateOf(0) }
    LaunchedEffect(stage, routePoints, isActive, mapController, uiState.selectedCollectionRouteId, focusRequest) {
        if (!isActive || mapController == null) return@LaunchedEffect
        val requested = focusRequest != focused
        if (requested && routePoints.size == 1) {
            mapController.animateCamera(routePoints.first().lat, routePoints.first().lng, 17.5f)
        }
        if ((requested || isRunning || (stage == RoutePlanStage.READY && selectedRoute != null)) && routePoints.size >= 2) {
            val padLeft = with(density) { 36.dp.roundToPx() }
            val padTop = with(density) { 80.dp.roundToPx() }
            val padRight = with(density) { 36.dp.roundToPx() }
            val effectiveBottomDp =
                if (bottomActionHeightDp > 0.dp) bottomActionHeightDp + bottomBarHeight + 24.dp else bottomBarHeight + 160.dp
            val padBottom =
                with(density) { effectiveBottomDp.roundToPx() }
            mapController.fitBounds(
                points = withContext(Dispatchers.Default) { routePoints.map { it.lat to it.lng } },
                paddingLeft = padLeft,
                paddingTop = padTop,
                paddingRight = padRight,
                paddingBottom = padBottom
            )
        }
        focused = focusRequest
    }

    SharedTransitionLayout {
        AnimatedContent(
            targetState = isSearchActive,
            transitionSpec = {
                androidx.compose.animation.EnterTransition.None togetherWith
                        androidx.compose.animation.ExitTransition.None
            },
            label = "route_search_transition"
        ) content@{ searchActive ->
            val searchModifier = Modifier
                .sharedElement(
                    sharedContentState = rememberSharedContentState(key = "route_search_bar"),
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
                // 搜索激活且显示联想结果时：点击外部遮罩退出联想列表
                if (searchActive && showSearchResults) {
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
                                        searchGate.invalidate()
                                        showSearchResults = false
                                    }
                                }
                            }
                    )
                }

                // 中心瞄准十字准心（选点阶段显示，搜索激活时隐藏）
                if (supportsMapSurface && (stage == RoutePlanStage.SELECTING || stage == RoutePlanStage.IDLE) && !searchActive) {
                    Icon(
                        Icons.Rounded.AddLocationAlt,
                        contentDescription = null,
                        tint = AccentBlue,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(36.dp)
                            .padding(bottom = 16.dp)
                    )
                }

                if (isRunning && isManual) {
                    Icon(
                        Icons.Rounded.PersonPin,
                        contentDescription = null,
                        tint = AccentOrange,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(36.dp)
                            .padding(bottom = 16.dp)
                    )
                }

                // 顶部操作卡片：包含路径点统计与撤销操作（搜索激活时隐藏，避免与顶部搜索栏发生遮挡）
                if (routePoints.isNotEmpty() && (stage == RoutePlanStage.IDLE || stage == RoutePlanStage.SELECTING) && !searchActive) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 12.dp)
                            .animateContentSize(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (uiState.canReverseWaypoints) {
                                TextButton(
                                    onClick = { viewModel.reverseRouteDraft(routePoints) },
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text(stringResource(R.string.reverse_waypoints), maxLines = 1)
                                }
                            }

                            Text(
                                stringResource(
                                    if (routePoints.size > pinBudget) R.string.waypoints_sampled
                                    else R.string.selected_waypoints_count, routePoints.size
                                ),
                                modifier = Modifier.weight(1f, fill = false),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            VerticalDivider(
                                modifier = Modifier.height(18.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                            )

                            // 撤销上一个点
                            IconButton(
                                onClick = { viewModel.undoLastRoutePoint() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Remove,
                                    contentDescription = stringResource(R.string.remove_last_waypoint),
                                    tint = AccentOrange,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            // 清空草稿必须单独确认，区别于撤销最后一个点。
                            IconButton(
                                onClick = {
                                    if (routePoints.size == 1) viewModel.clearRoutePoints(routePoints)
                                    else clearTarget = routePoints
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteSweep,
                                    contentDescription = stringResource(R.string.clear_waypoints),
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 右侧悬浮地图控制按钮组
                val animatedBottomPadding by animateDpAsState(
                    targetValue = bottomBarHeight + bottomActionHeightDp + 16.dp,
                    animationSpec = tween(durationMillis = 200),
                    label = "fab_padding"
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = animatedBottomPadding)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (supportsMapSurface) RouteControlButton(
                            icon = Icons.Rounded.Layers,
                            onClick = { showMapTypeDialog = true }
                        )
                        if (!uiState.routeInProgress && uiState.roadPlan == null) RouteControlButton(
                            icon = Icons.Rounded.Bookmarks,
                            description = stringResource(R.string.route_library),
                            onClick = { showSavedRoutesDialog = true }
                        )
                        if (supportsMapSurface && routePoints.size >= 2) RouteControlButton(
                            icon = Icons.Rounded.ZoomOutMap,
                            description = stringResource(R.string.fit_route),
                            onClick = { focusRequest++ }
                        )
                        if (supportsMapSurface) RouteControlButton(
                            icon = Icons.Rounded.MyLocation,
                            onClick = {
                                viewModel.fetchCurrentLocation(context) { lat, lng ->
                                    mapController?.animateCamera(lat, lng, 16f)
                                }
                            }
                        )
                    }
                }

                // 底部多状态操作面板
                RouteBottomPanel(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomBarHeight + 6.dp, start = 14.dp, end = 14.dp)
                        .onGloballyPositioned { coordinates ->
                            bottomActionHeightPx = coordinates.size.height
                        },
                    stage = stage,
                    routePoints = routePoints,
                    uiState = uiState,
                    summary = if (searchActive) null else summary,
                    onEditWait = {
                        if (isActive && uiState.canEditWait) viewModel.routeWaitDraft.compareAndSet(null, RouteWaitDraft(routePoints))
                    },
                    onConfirmPoint = {
                        if (!supportsMapSurface) {
                            viewModel.setSearchMode(SearchMode.NETWORK)
                            isSearchActive = true
                        } else {
                            val tLat = mapController?.cameraTargetLat
                            val tLng = mapController?.cameraTargetLng
                            if (tLat != null && tLng != null && tLat in -90.0..90.0 && tLng in -180.0..180.0) {
                                viewModel.addRoutePoint(tLat, tLng)
                            } else {
                                Toast.makeText(context, R.string.map_pick_invalid, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onFinishSelecting = {
                        viewModel.finishSelectingPoints()
                    },
                    onEditPoints = {
                        uiState.roadPlan?.let { viewModel.chooseRoadPlan(it, RoadPlanChoice.CANCEL) }
                        viewModel.editRoutePoints()
                    },
                    onSaveRoute = { viewModel.routeSaveSession.open(routePoints) },
                    onStartPlanning = {
                        if (uiState.roadPlan?.pending == true) {
                            viewModel.chooseRoadPlan(uiState.roadPlan, RoadPlanChoice.CANCEL)
                        } else if (uiState.fixedAction == FixedAction.UNCONFIRMED) {
                            android.widget.Toast.makeText(context, R.string.fixed_start_unconfirmed, android.widget.Toast.LENGTH_LONG).show()
                        } else if (uiState.isSpoofingActive) {
                            // Preview the draft without changing the live position or starting a second session.
                            focusRequest++
                        } else if (uiState.canBeginRoute) {
                            viewModel.prepareRouteSimulationOptions { showConfigDialog = true }
                        }
                    },
                    onStopRoute = {
                        viewModel.stopRoutePlanning()
                    },
                    searchBar = if (stage == RoutePlanStage.IDLE || stage == RoutePlanStage.SELECTING) {
                        { barModifier ->
                            if (!searchActive) {
                                HomeSearchBar(
                                    query = searchQuery,
                                    searchMode = uiState.searchMode,
                                    onSearchModeChange = { searchGate.invalidate(); showSearchResults = false; viewModel.setSearchMode(it) },
                                    onQueryChange = { searchGate.invalidate(); showSearchResults = false; searchQuery = it },
                                    onSearch = submitSearch,
                                    onFocus = { isSearchActive = true },
                                    modifier = searchModifier.then(barModifier),
                                    focusRequester = searchFocusRequester
                                )
                            } else {
                                Spacer(modifier = barModifier.height(52.dp))
                            }
                        }
                    } else null
                )

                // 搜索激活时：顶部搜索栏与联想结果卡片
                if (searchActive) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 8.dp)
                    ) {
                        HomeSearchBar(
                            query = searchQuery,
                            searchMode = uiState.searchMode,
                            onSearchModeChange = { searchGate.invalidate(); showSearchResults = false; viewModel.setSearchMode(it) },
                            onQueryChange = { searchGate.invalidate(); showSearchResults = false; searchQuery = it },
                            onSearch = submitSearch,
                            onFocus = { isSearchActive = true },
                            modifier = searchModifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            focusRequester = searchFocusRequester
                        )

                        AnimatedVisibility(
                            visible = showSearchResults && searchResults.isNotEmpty(),
                            enter = fadeIn(tween(160)) + expandVertically(tween(220)),
                            exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
                        ) {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .onGloballyPositioned { searchResultBounds = it.boundsInRoot() }
                            ) {
                                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                                    items(searchResults) { poi ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .noRippleClickable {
                                                    if (supportsMapSurface) mapController?.animateCamera(poi.lat, poi.lng, 17f)
                                                    else if (uiState.routePlanStage == RoutePlanStage.SELECTING || uiState.routePlanStage == RoutePlanStage.IDLE) viewModel.addRoutePoint(poi.lat, poi.lng)
                                                    else Toast.makeText(context, R.string.mapless_route_select_first, Toast.LENGTH_SHORT).show()
                                                    searchGate.invalidate()
                                                    isSearchActive = false
                                                    showSearchResults = false
                                                    focusManager.clearFocus()
                                                    keyboardController?.hide()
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
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (poi.snippet.isNotBlank()) {
                                                    Text(
                                                        poi.snippet,
                                                        fontSize = 12.sp,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(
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
    }

    if (isActive && clearTarget === routePoints) {
        AlertDialog(
            onDismissRequest = { clearTarget = null },
            title = { Text(stringResource(R.string.clear_waypoints)) },
            text = { Text(stringResource(R.string.clear_waypoints_message, routePoints.size)) },
            dismissButton = {
                TextButton(onClick = { clearTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clearTarget = null
                    viewModel.clearRoutePoints(routePoints)
                }) {
                    Text(stringResource(R.string.clear_waypoints), color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    if (isActive && uiState.canEditWait && waitDraftCurrent) waitDraft?.let { draft ->
        WaitEditor(draft, onDismiss = { viewModel.routeWaitDraft.compareAndSet(draft, null) }) { index, seconds ->
            if (viewModel.routeWaitDraft.compareAndSet(draft, null)) {
                viewModel.setDraftWait(draft.points, index, seconds)
            }
        }
    }

    if (showConfigDialog) {
        RouteConfigDialog(
            uiState = uiState,
            summary = summary,
            onDismiss = {
                showConfigDialog = false
            },
            onStartRoute = {
                showConfigDialog = false
                viewModel.startRoutePlanning()
            },
            onRunModeChange = viewModel::setRouteRunMode,
            onSpeedChange = viewModel::setRouteSimMode,
            onCustomSpeedChange = viewModel::setCustomSpeedMs,
            onUseRealRouteChange = viewModel::setUseRealRoute,
            onStopAtDestinationChange = viewModel::setStopAtDestination,
            onEnableStepSimulationChange = viewModel::setEnableStepSimulation,
            onStepCadenceChange = viewModel::setStepCadenceSpm,
            onIsAutoCadenceChange = viewModel::setIsAutoCadence,
            onToggleWifi = viewModel::toggleMockWifi,
            onToggleCell = viewModel::toggleMockCell,
            onToggleBluetooth = viewModel::toggleMockBluetooth,
            onToggleJitter = viewModel::toggleEnableJitter,
            onAltitudeChange = viewModel::setAltitude,
            onAltitudeVariationChange = viewModel::setAltitudeVariation,
            onSatelliteCountChange = viewModel::setSatelliteCount
        )
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(viewModel, isActive, lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) viewModel.deferRoadStart()
        }
        if (isActive) lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (isActive) viewModel.deferRoadStart()
        }
    }
    if (isActive && uiState.canStartFixed) uiState.roadPlan?.takeUnless { it.pending }?.let { plan ->
        RoadPlanDialog(plan) { choice -> viewModel.chooseRoadPlan(plan, choice) }
    }

    if (showMapTypeDialog) {
        MapTypeDialog(
            currentMapType = uiState.mapType,
            onMapTypeSelected = { viewModel.setMapType(it) },
            currentMapEngine = uiState.mapEngine,
            onMapEngineSelected = { viewModel.setMapEngine(it) },
            onDismiss = { showMapTypeDialog = false }
        )
    }

    if (isActive && !showSavedRoutesDialog) saveDraft?.let { draft ->
        SaveRouteDialog(
            request = draft.request,
            routeName = draft.name,
            onNameChange = { viewModel.routeSaveSession.updateName(draft.request, it) },
            viewModel = viewModel,
            onDismiss = { viewModel.routeSaveSession.close(draft.request) },
            onCheckSavedRoutes = {
                val status = draft.request.state.value
                if (viewModel.routeSaveSession.state.value?.request === draft.request &&
                    (status == RouteSaveStatus.FAILED || status == RouteSaveStatus.UNCERTAIN)
                ) showSavedRoutesDialog = true
            }
        )
    }

    if (isActive && showSavedRoutesDialog) {
        SavedRoutesDialog(
            returningToDraft = saveDraft != null,
            uiState = uiState,
            viewModel = viewModel,
            onFocusRoute = {
                saveDraft?.let { viewModel.routeSaveSession.close(it.request) }
                focusRequest++
            },
            onDismiss = { showSavedRoutesDialog = false }
        )
    }
}
