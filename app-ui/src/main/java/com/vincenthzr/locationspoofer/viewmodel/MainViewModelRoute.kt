package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.motion.MotionController
import java.util.Locale
import androidx.lifecycle.viewModelScope
import com.vincenthzr.locationspoofer.ui.R
import com.vincenthzr.locationspoofer.data.model.AppState
import com.vincenthzr.locationspoofer.data.model.RouteSave
import com.vincenthzr.locationspoofer.data.model.MapUndo
import com.vincenthzr.locationspoofer.data.model.canPickMapPoint
import com.vincenthzr.locationspoofer.data.model.pickMapPoint
import com.vincenthzr.locationspoofer.data.model.undoMapPick
import com.vincenthzr.locationspoofer.data.model.validMapPoint
import com.vincenthzr.locationspoofer.data.model.canBeginRoute
import com.vincenthzr.locationspoofer.data.model.deferRoadStart
import com.vincenthzr.locationspoofer.data.model.confirmRoute
import com.vincenthzr.locationspoofer.data.model.routeStartFailed
import com.vincenthzr.locationspoofer.data.repository.StartNotConfirmed
import com.vincenthzr.locationspoofer.data.model.RoadPlan
import com.vincenthzr.locationspoofer.data.model.RoadPlanChoice
import com.vincenthzr.locationspoofer.data.model.RoadPlanFailure
import com.vincenthzr.locationspoofer.data.model.acceptsRoadPlan
import com.vincenthzr.locationspoofer.data.model.clearWaypoints
import com.vincenthzr.locationspoofer.data.model.editWaypoints
import com.vincenthzr.locationspoofer.data.model.editWait
import com.vincenthzr.locationspoofer.data.model.resolveRoadPlan
import com.vincenthzr.locationspoofer.data.model.RoutePoint
import com.vincenthzr.locationspoofer.data.model.RoutePlanStage
import com.vincenthzr.locationspoofer.data.model.RouteRunMode
import com.vincenthzr.locationspoofer.data.model.SavedLocation
import com.vincenthzr.locationspoofer.data.model.SimMode
import com.vincenthzr.locationspoofer.data.state.SpoofingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// MainViewModel 的路线规划、收藏位置/路线与自动巡航相关扩展函数

internal fun MainViewModel.enterRoutePlanning() {
    _uiState.update {
        it.copy(
            routePlanStage = RoutePlanStage.SELECTING,
            selectedCollectionRouteId = null,
            routePoints = emptyList()
        )
    }
}

/** 地图中心确认添加路点 */

internal fun MainViewModel.addRoutePoint(lat: Double, lng: Double) {
    if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return
    _uiState.update { if (it.routeInProgress || it.roadPlan != null) it else it.copy(routePoints = it.routePoints + RoutePoint(lat, lng)) }
}

/** 撤销最后一个路点 */

internal fun MainViewModel.undoLastRoutePoint() {
    _uiState.update { state ->
        if (state.routePoints.isEmpty()) state
        else state.copy(routePoints = state.routePoints.dropLast(1))
    }
}

/** 结束选点 → READY */

internal fun MainViewModel.finishSelectingPoints() {
    if (_uiState.value.routePoints.size < 2) return
    _uiState.update { it.copy(routePlanStage = RoutePlanStage.READY) }
}

internal fun MainViewModel.editRoutePoints() {
    _uiState.update { it.editWaypoints() }
}

internal fun MainViewModel.setDraftWait(draft: List<RoutePoint>, index: Int, seconds: Double) {
    _uiState.update { it.editWait(draft, index, seconds) }
}

internal fun MainViewModel.clearRoutePoints(confirmed: List<RoutePoint>) {
    _uiState.update { it.clearWaypoints(confirmed) }
}

/** 设置路线运行模式 */

internal fun MainViewModel.setRouteRunMode(mode: RouteRunMode) {
    _uiState.update { it.copy(routeRunMode = mode) }
}

internal fun MainViewModel.saveRoute(name: String, request: RouteSave) {
    viewModelScope.launch {
        request.submit(name) { title, points ->
            withContext(Dispatchers.IO) { locationRepository.insertSavedRoute(title, points) }
        }
    }
}

internal fun MainViewModel.deleteSavedRoute(
    route: com.vincenthzr.locationspoofer.data.model.SavedRoute,
    onFailure: () -> Unit
) {
    val id = route.id ?: return onFailure()
    viewModelScope.launch {
        val deleted = try {
            locationRepository.deleteSavedRouteById(id) == 1
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (!deleted) onFailure()
    }
}

/** 设置循环模式速度 */

internal fun MainViewModel.setRouteSimMode(mode: SimMode) {
    _uiState.update { it.copy(routeSimMode = mode) }
}

/** 设置自定义速度 (m/s) */

internal fun MainViewModel.setCustomSpeedMs(speed: Double) {
    _uiState.update { it.copy(customSpeedMs = speed.coerceIn(0.1, 100.0)) }
}

/** 获取实际生效的速度 (m/s) */

private fun MainViewModel.getEffectiveSpeedMs(): Double {
    val state = _uiState.value
    return if (state.routeSimMode == SimMode.CUSTOM) state.customSpeedMs
    else state.routeSimMode.speedMs
}

/** 摇杆推满时的速度；自定义速度未填或为 0 时回退到步行速度，避免摇杆推不动 */
internal fun MainViewModel.joystickMaxSpeedMs(): Float =
    getEffectiveSpeedMs().takeIf { it > 0.0 }?.toFloat() ?: SimMode.WALKING.speedMs.toFloat()

/** 首页地图确认选点 */

internal fun MainViewModel.confirmMapPoint(
    lat: Double, lng: Double, pin: Long? = null, label: String? = null, saved: SavedLocation? = null
): Boolean {
    val before = _uiState.value
    val picked = before.pickMapPoint(lat, lng, pin, label)
    if (picked === before) {
        if (!before.canPickMapPoint || !validMapPoint(lat, lng)) return false
        if (saved != null && !before.isSpoofingActive) {
            mockCapabilitiesJob?.cancel()
            loadSavedLocation(saved)
        }
        return true
    }
    if (!_uiState.compareAndSet(before, picked)) return false
    pinnedLocationRecordId = pin
    mockCapabilitiesJob?.cancel()
    if (!picked.isSpoofingActive) {
        if (saved == null) evaluateMockCapabilities() else loadSavedLocation(saved)
        return true
    }
    val previous = locationSyncJob
    previous?.cancel()
    settingsRepository.lastSpoofedLat = lat.toString()
    settingsRepository.lastSpoofedLng = lng.toString()
    locationSyncJob = viewModelScope.launch {
        previous?.join()
        fun stillSelected(): Boolean {
            val current = _uiState.value
            return current.mapConfirmedPoint === picked.mapConfirmedPoint && current.canPickMapPoint &&
                current.isSpoofingActive && current.latitudeInput == picked.latitudeInput &&
                current.longitudeInput == picked.longitudeInput
        }
        try {
            if (!stillSelected()) return@launch
            if (picked.mockWifi && !hasLocalWifiWithin50m(lat, lng)) fetchWifiFromWigleSync(lat, lng)
            ensureActive()
            if (!stillSelected()) return@launch
            if (picked.mockCell && !hasLocalCellsWithin50m(lat, lng)) fetchCellFromOpenCellIdSync(lat, lng)
            ensureActive()
            if (!stillSelected()) return@launch
            evaluateMockCapabilitiesSuspend(lat, lng)
            ensureActive()
            if (!stillSelected()) return@launch
            val updatedState = _uiState.value
            locationRepository.updateConfig(
                lat = lat,
                lng = lng,
                simMode = "STILL",
                simBearing = 0f,
                startTime = SpoofingState.startTimestamp,
                routePoints = emptyList(),
                isRouteMode = false,
                appCoordinateSystems = updatedState.appCoordinateSystems,
                wifiJson = updatedState.collectedWifiJson,
                cellJson = updatedState.collectedCellJson,
                bluetoothJson = updatedState.collectedBluetoothJson,
                mockWifi = updatedState.mockWifi && updatedState.canMockWifi,
                mockCell = updatedState.mockCell,
                mockBluetooth = updatedState.mockBluetooth && updatedState.canMockBluetooth,
                enableJitter = updatedState.enableJitter
            )
            ensureActive()
            if (stillSelected()) motionController.onStaticStarted(lat, lng)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (stillSelected()) android.widget.Toast.makeText(context, R.string.config_write_failed, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    return true
}

internal fun MainViewModel.undoMapPoint(token: MapUndo): Boolean {
    val before = _uiState.value
    val restored = before.undoMapPick(token)
    if (restored === before || !_uiState.compareAndSet(before, restored)) return false
    pinnedLocationRecordId = restored.pinnedCollectedLocationId
    evaluateMockCapabilities()
    return true
}

internal fun MainViewModel.setUseRealRoute(use: Boolean) {
    _uiState.update { it.copy(useRealRoute = use) }
}

internal fun MainViewModel.setStopAtDestination(stop: Boolean) {
    _uiState.update { it.copy(stopAtDestination = stop) }
}

internal fun MainViewModel.setEnableStepSimulation(enable: Boolean) {
    _uiState.update { it.copy(enableStepSimulation = enable) }
}

internal fun MainViewModel.setStepCadenceSpm(spm: Int) {
    _uiState.update { it.copy(stepCadenceSpm = spm) }
}

internal fun MainViewModel.setIsAutoCadence(auto: Boolean) {
    _uiState.update { it.copy(isAutoCadence = auto) }
}

/**
 * 开始路线模拟。
 * - 手动模式：路线以暂停状态开始并自动打开悬浮摇杆，摇杆自由移动，点"开始"后沿路线前进。
 * - 循环模式：启动 spoofing，自动沿路线点按速度移动，到终点后反向循环。
 */

internal fun MainViewModel.startRoutePlanning() {
    val state = _uiState.value
    if (state.isContinuousScanning || state.isStoppingCollection) {
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.disable_continuous_scan_route_first),
            android.widget.Toast.LENGTH_SHORT
        ).show()
        return
    }
    if (!state.canBeginRoute) return
    // 手动模式完全靠悬浮摇杆操作，没有悬浮窗权限就不启动，免得路线停在起点无法控制
    if (state.routeRunMode == RouteRunMode.MANUAL && !ensureOverlayPermission()) return

    if (state.useRealRoute) {
        fetchRealRouteAndStart(state)
    } else {
        startSimulationWithPoints(state.routePoints, state)
    }
}

internal fun MainViewModel.deferRoadStart() {
    _uiState.update { it.deferRoadStart() }
}

internal fun MainViewModel.chooseRoadPlan(plan: RoadPlan, choice: RoadPlanChoice): Boolean {
    val state = _uiState.getAndUpdate { it.resolveRoadPlan(plan, choice) }
    if (state.roadPlan !== plan || state.resolveRoadPlan(plan, choice) === state) return false
    roadPlanJob?.cancel()
    roadPlanJob = null
    if (!state.acceptsRoadPlan(plan)) return false
    when (choice) {
        RoadPlanChoice.RETRY, RoadPlanChoice.STRAIGHT -> startRoutePlanning()
        RoadPlanChoice.START -> {
            val current = _uiState.value
            if (!current.canBeginRoute || (current.routeRunMode == RouteRunMode.MANUAL && !ensureOverlayPermission())) return false
            startSimulationWithPoints(plan.result ?: return false, current)
        }
        else -> Unit
    }
    return true
}

private fun MainViewModel.fetchRealRouteAndStart(state: AppState) {
    val plan = RoadPlan(state.routePoints)
    _uiState.update { it.copy(roadPlan = plan, roadStartDeferred = false) }
    roadPlanJob = viewModelScope.launch {
        val points = try {
            withContext(Dispatchers.IO) { fetchRoadPoints(plan.points) }
        } catch (e: CancellationException) {
            _uiState.update { if (it.roadPlan === plan) it.copy(roadPlan = null) else it }
            throw e
        } catch (e: Exception) {
            // 不展示 SDK 返回的原始请求、坐标或凭据。
            val failure = if (e is com.amap.api.services.core.AMapException &&
                e.errorCode in setOf(10003, 10012, 10013, 1800, 18000)
            ) RoadPlanFailure.QUOTA else RoadPlanFailure.REQUEST
            finishRoadPlan(plan, null, failure)
            return@launch
        }
        finishRoadPlan(plan, points, RoadPlanFailure.INCOMPLETE)
    }
}

private fun MainViewModel.finishRoadPlan(plan: RoadPlan, points: List<RoutePoint>?, failure: RoadPlanFailure) {
    val state = _uiState.getAndUpdate { current ->
        when {
            current.roadPlan !== plan -> current
            !current.acceptsRoadPlan(plan) || current.isContinuousScanning || current.isStoppingCollection ->
                current.copy(roadPlan = null)
            points == null -> current.copy(roadPlan = RoadPlan(plan.points, failure))
            current.roadStartDeferred -> current.copy(roadPlan = RoadPlan(plan.points, result = points))
            else -> current.copy(roadPlan = null)
        }
    }
    if (points != null && !state.roadStartDeferred && state.acceptsRoadPlan(plan) && !state.isContinuousScanning && !state.isStoppingCollection) {
        startSimulationWithPoints(points, state)
    }
}

private suspend fun MainViewModel.fetchRoadPoints(points: List<RoutePoint>): List<RoutePoint>? {
    com.amap.api.services.core.ServiceSettings.updatePrivacyShow(context, true, true)
    com.amap.api.services.core.ServiceSettings.updatePrivacyAgree(context, true)

    val routeSearch = com.amap.api.services.route.RouteSearch(context)
    val allRealPoints = mutableListOf<RoutePoint>()

    for (i in 0 until points.size - 1) {
        currentCoroutineContext().ensureActive()
        // 从起点到终点，中间点作为途经点
        val start = com.amap.api.services.core.LatLonPoint(points[i].lat, points[i].lng)
        val end = com.amap.api.services.core.LatLonPoint(points[i + 1].lat, points[i + 1].lng)
        val fromAndTo = com.amap.api.services.route.RouteSearch.FromAndTo(start, end)

        // 创建驾车路线查询 (0: 速度优先，不考虑路况)
        val query = com.amap.api.services.route.RouteSearch.DriveRouteQuery(
            fromAndTo,
            com.amap.api.services.route.RouteSearch.DrivingDefault,
            null,
            null,
            ""
        )

        val result = routeSearch.calculateDriveRoute(query)
        currentCoroutineContext().ensureActive()
        val path = result?.paths?.firstOrNull() ?: return null
        val segmentPoints = mutableListOf<RoutePoint>()
        val stepEndIndices = mutableListOf<Int>()
        for (step in path.steps) {
            for (polyline in step.polyline) {
                segmentPoints.add(
                    RoutePoint(
                        polyline.latitude,
                        polyline.longitude,
                        0.0
                    )
                )
            }
            if (segmentPoints.isNotEmpty()) {
                stepEndIndices.add(segmentPoints.size - 1)
            }
        }
        if (segmentPoints.size < 2) return null
        val trafficLights = path.totalTrafficlights
        if (trafficLights > 0 && stepEndIndices.isNotEmpty()) {
            stepEndIndices.shuffled().take(trafficLights).forEach { idx ->
                segmentPoints[idx] = segmentPoints[idx].copy(waitSec = 15.0)
            }
        }
        allRealPoints.addAll(segmentPoints)
    }
    return allRealPoints.takeIf { it.size >= 2 }
}

private fun MainViewModel.startSimulationWithPoints(pointsToRun: List<RoutePoint>, state: AppState) {
    if (!_uiState.value.canBeginRoute || _uiState.value.routePoints !== state.routePoints) return
    val startPoint = pointsToRun.first()
    val isLoop = state.routeRunMode == RouteRunMode.LOOP
    _uiState.update { it.copy(routePlanStage = RoutePlanStage.STARTING, mapUndo = null) }
    routeStartJob = viewModelScope.launch {
        var needsStop = false
        try {
            val completed = kotlinx.coroutines.withTimeoutOrNull(30_000L) {
                // Do not replace the user's draft with road geometry before both confirmations.
                val (wifi, cell, bluetooth) = withContext(Dispatchers.Default) {
                    val records = environmentRecordsAt(startPoint.lat, startPoint.lng)
                    locationToJson(records, startPoint.lat, startPoint.lng)
                }
                val now = System.currentTimeMillis()
                val speed = getEffectiveSpeedMs()
                ensureActive()
                needsStop = true
                locationRepository.startSpoofing(
                    context, startPoint.lat, startPoint.lng,
                    if (isLoop) state.routeSimMode.name else "STILL", 0f, now,
                    pointsToRun, isLoop, state.appCoordinateSystems,
                    wifi, cell, bluetooth, state.mockWifi, state.mockCell, state.mockBluetooth, state.enableJitter,
                    speedMs = speed,
                    stopAtDestination = state.stopAtDestination,
                    enableStepSimulation = state.enableStepSimulation,
                    stepCadenceSpm = state.stepCadenceSpm,
                    isAutoCadence = state.isAutoCadence
                )
                ensureActive()
                val preset = MotionController.SpeedPreset(state.routeSimMode.name, joystickMaxSpeedMs().toDouble())
                motionController.onRouteStarted(pointsToRun, preset, state.stopAtDestination, now, startPaused = !isLoop)
                if (!isLoop) locationRepository.setFloatingJoystickVisible(context, true)
                _uiState.update {
                    it.confirmRoute(pointsToRun).copy(stopSyncPending = false, collectedWifiJson = wifi, collectedCellJson = cell, collectedBluetoothJson = bluetooth)
                }
                true
            }
            if (completed == null) {
                val message = if (needsStop) R.string.fixed_start_unconfirmed else R.string.start_timed_out
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is StartNotConfirmed && e.cleanupConfirmed) {
                needsStop = false
                _uiState.update { it.copy(stopSyncPending = locationRepository.isStopSyncPending) }
            }
            android.widget.Toast.makeText(context, e.startMessage(needsStop), android.widget.Toast.LENGTH_LONG).show()
        } finally {
            _uiState.update { it.routeStartFailed(needsStop) }
        }
    }
}

/** 停止路线模拟，重置所有状态 */

internal fun MainViewModel.cancelRoutePlanning() {
    _uiState.update {
        it.copy(
            routePlanStage = RoutePlanStage.IDLE,
            routePoints = emptyList(),
            routeRunMode = RouteRunMode.LOOP
        )
    }
}

internal fun MainViewModel.stopRoutePlanning() {
    if (_uiState.value.routeInProgress) stopSpoofing()
}

// 保存位置
internal fun MainViewModel.saveCurrentLocation(name: String, selected: Pair<String, String>): Boolean {
    val state = _uiState.value
    if (state.latitudeInput != selected.first || state.longitudeInput != selected.second) return false
    val lng = state.longitudeInput.toDoubleOrNull() ?: return false
    val lat = state.latitudeInput.toDoubleOrNull() ?: return false
    if (!validMapPoint(lat, lng)) return false
    settingsRepository.addSavedLocation(
        SavedLocation(
            name,
            lat,
            lng,
            state.collectedWifiJson,
            state.collectedCellJson,
            // 此前漏了这一段，导致从定位页保存的收藏点丢失蓝牙指纹
            state.collectedBluetoothJson
        )
    )
    _uiState.update { it.copy(savedLocations = settingsRepository.getSavedLocations(), mapUndo = null) }
    return true
}

/** 与卡片标题（LocalDataItem.primaryTitle）保持一致的取名优先级：地名优先，其次备注——
 *  否则收藏成功的 Toast 报的名字会和用户在列表上看到的标题对不上。 */

private fun MainViewModel.resolveFavoriteName(record: com.vincenthzr.locationspoofer.data.db.CompleteLocation): String {
    val lat = record.location.lat
    val lng = record.location.lng
    return when {
        record.location.placeName.isNotBlank() -> record.location.placeName
        record.location.remark.isNotBlank() -> record.location.remark
        else -> String.format(Locale.US, "(%.5f, %.5f)", lat, lng)
    }
}

/** 串行化收藏切换：避免短时间内两次点击的"判断是否已收藏"互相在对方写入落盘前读取，
 *  导致本该互相抵消的两次操作都走进同一个分支。 */

/**
 * 收藏/取消收藏一条采集记录。"本地采集数据源"弹窗和"管理采集数据"页共用同一个入口，
 * 避免两处各自维护一份几乎相同的逻辑而互相漂移。
 */
internal fun MainViewModel.toggleCollectedLocationFavorite(
    locationId: Long,
    onResult: (FavoriteToggleResult) -> Unit
) {
    viewModelScope.launch {
        favoriteToggleMutex.withLock {
            val record = withContext(Dispatchers.IO) {
                environmentDao.getCompleteLocationById(locationId)
            }
            if (record == null) {
                onResult(FavoriteToggleResult.Failed)
                return@withLock
            }

            val lat = record.location.lat
            val lng = record.location.lng
            // 优先按来源 id 关联：这样即便之后编辑了这条采集点的坐标，依然认得出
            // "这是同一条"，不会静默失联。只有老版本写入、没有 sourceLocationId 的
            // 收藏才退回按坐标匹配。删除时会精确匹配 sourceLocationId 或
            // name+lat+lng（见 SettingsManager.isSameSavedLocation），不会波及
            // 同坐标下其他名字/其他来源的收藏。
            val existing = settingsRepository.getSavedLocations().firstOrNull {
                it.sourceLocationId == locationId ||
                    (it.sourceLocationId == null && it.lat == lat && it.lng == lng)
            }

            if (existing != null) {
                settingsRepository.removeSavedLocation(existing)
                _uiState.update { it.copy(savedLocations = settingsRepository.getSavedLocations()) }
                onResult(FavoriteToggleResult.Removed(existing.name))
            } else {
                val name = resolveFavoriteName(record)
                val (wifiJson, cellJson, btJson) = locationToJson(listOf(record), lat, lng)
                settingsRepository.addSavedLocation(
                    SavedLocation(name, lat, lng, wifiJson, cellJson, btJson, sourceLocationId = locationId)
                )
                _uiState.update { it.copy(savedLocations = settingsRepository.getSavedLocations()) }
                onResult(FavoriteToggleResult.Added(name))
            }
        }
    }
}

/**
 * 编辑采集点坐标后，同步更新它对应的收藏记录坐标（按 sourceLocationId 关联），
 * 避免收藏因为坐标变了而找不到关联、变成孤儿数据。老版本收藏（没有 sourceLocationId）
 * 本来就是按坐标关联的独立快照，不受这次编辑影响，这里也不会去动它们。
 */

internal fun MainViewModel.syncFavoriteCoordinateIfExists(locationId: Long, newLat: Double, newLng: Double) {
    val existing = settingsRepository.getSavedLocations()
        .firstOrNull { it.sourceLocationId == locationId } ?: return
    if (existing.lat == newLat && existing.lng == newLng) return
    settingsRepository.removeSavedLocation(existing)
    settingsRepository.addSavedLocation(existing.copy(lat = newLat, lng = newLng))
    _uiState.update { it.copy(savedLocations = settingsRepository.getSavedLocations()) }
}

internal fun MainViewModel.parseWifiCount(wifiJson: String?): Int {
    if (wifiJson.isNullOrBlank()) return 0
    return try {
        val obj = org.json.JSONObject(wifiJson)
        val nearbyCount = obj.optJSONArray("nearbyWifi")?.length() ?: 0
        val connectedCount = if (obj.optBoolean("isConnected", false) && !obj.isNull("connectedWifi")) 1 else 0
        nearbyCount + connectedCount
    } catch (e: Exception) {
        try {
            org.json.JSONArray(wifiJson).length()
        } catch (e2: Exception) {
            0
        }
    }
}

internal fun MainViewModel.loadSavedLocation(loc: SavedLocation) {
    val wifiCount = parseWifiCount(loc.wifiJson)
    _uiState.update {
        it.copy(
            latitudeInput = loc.lat.toString(),
            longitudeInput = loc.lng.toString(),
            collectedBluetoothJson = loc.bluetoothJson,
            collectedWifiJson = loc.wifiJson,
            collectedCellJson = loc.cellJson,
            wifiApCount = wifiCount,
            wifiLoadStatus = if (wifiCount > 0) com.vincenthzr.locationspoofer.data.model.WifiLoadStatus.DONE else com.vincenthzr.locationspoofer.data.model.WifiLoadStatus.IDLE
        )
    }
}

internal fun MainViewModel.removeSavedLocation(location: SavedLocation) {
    settingsRepository.removeSavedLocation(location)
    _uiState.update { it.copy(savedLocations = settingsRepository.getSavedLocations()) }
}

internal fun MainViewModel.addSavedRoute(name: String) {
    val points = _uiState.value.routePoints
    if (points.size >= 2) {
        settingsRepository.addSavedRoute(
            com.vincenthzr.locationspoofer.data.model.SavedRoute(
                name,
                points
            )
        )
        _uiState.update { it.copy(savedRoutes = settingsRepository.getSavedRoutes()) }
    }
}

internal fun MainViewModel.removeSavedRoute(route: com.vincenthzr.locationspoofer.data.model.SavedRoute) {
    settingsRepository.removeSavedRoute(route)
    _uiState.update { it.copy(savedRoutes = settingsRepository.getSavedRoutes()) }
}

// 搜索


// 内部工具

/**
 * 路线播放、摇杆（包括悬浮窗摇杆）移动时由进程级 MotionController 推进位置，
 * 这里把位置同步到界面，并按移动距离刷新周边环境数据；悬浮窗切换的速度档位也同步回界面。
 */
internal fun MainViewModel.observeMotionController() {
    viewModelScope.launch {
        motionController.state.collect { st ->
            if (!st.active) return@collect
            if (st.mode == MotionController.Mode.ROUTE || st.mode == MotionController.Mode.MANUAL) {
                updatePosition(st.lat, st.lng, st.bearing)
            }
            val simMode = SimMode.entries.firstOrNull { it.name == st.preset.name }
            if (simMode != null && simMode != _uiState.value.routeSimMode) {
                _uiState.update { it.copy(routeSimMode = simMode) }
            }
        }
    }
}

/** 更新当前模拟位置到 UI 和 SpoofingState */
private fun MainViewModel.updatePosition(lat: Double, lng: Double, bearing: Float) {
    _uiState.update {
        it.copy(
            latitudeInput = String.format("%.6f", lat),
            longitudeInput = String.format("%.6f", lng),
            simBearing = bearing,
            showCoordinateError = false
        )
    }
    SpoofingState.latitude = lat
    SpoofingState.longitude = lng
    SpoofingState.simBearing = bearing

    // 检查是否需要查询数据库（例如：自上次查询以来移动了超过 20 米）
    val dLat = Math.toRadians(lat - lastDbQueryLat)
    val dLng = Math.toRadians(lng - lastDbQueryLng)
    val a = kotlin.math.sin(dLat / 2).let { it * it } + kotlin.math.cos(
        Math.toRadians(lastDbQueryLat)
    ) * kotlin.math.cos(Math.toRadians(lat)) * kotlin.math.sin(dLng / 2).let { it * it }
    val distance =
        2 * 6378137.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))

    val coveredRouteId = com.vincenthzr.locationspoofer.data.model.CollectionRouteMatcher.routeAt(
        collectionRoutes.value,
        com.vincenthzr.locationspoofer.utils.CoordinateUtils.LatLng(lat, lng),
        _uiState.value.preferredEnvironmentRouteId
    )?.route?.id
    // 跨越路线边界立即切换环境；沿途仍按 20 米刷新附近样本。
    if (distance > 20.0 || coveredRouteId != lastEnvironmentRouteId) {
        lastEnvironmentRouteId = coveredRouteId
        lastDbQueryLat = lat
        lastDbQueryLng = lng

        environmentUpdateJob?.cancel()
        environmentUpdateJob = viewModelScope.launch {
            val records = environmentRecordsAt(lat, lng)
            val jsons = locationToJson(records, lat, lng)
            locationRepository.updateEnvironment(jsons.first, jsons.second, jsons.third)
        }
    }
}

private fun MainViewModel.haversineMeters(a: RoutePoint, b: RoutePoint): Double {
    val R = 6378137.0
    val lat1 = Math.toRadians(a.lat);
    val lat2 = Math.toRadians(b.lat)
    val dLat = Math.toRadians(b.lat - a.lat);
    val dLng = Math.toRadians(b.lng - a.lng)
    val h = kotlin.math.sin(dLat / 2).let { it * it } +
            kotlin.math.cos(lat1) * kotlin.math.cos(lat2) * kotlin.math.sin(dLng / 2)
        .let { it * it }
    return 2 * R * kotlin.math.atan2(kotlin.math.sqrt(h), kotlin.math.sqrt(1 - h))
}

private fun MainViewModel.bearingBetween(from: RoutePoint, to: RoutePoint): Double {
    val lat1 = Math.toRadians(from.lat)
    val lat2 = Math.toRadians(to.lat)
    val dLng = Math.toRadians(to.lng - from.lng)
    val x = kotlin.math.sin(dLng) * kotlin.math.cos(lat2)
    val y = kotlin.math.cos(lat1) * kotlin.math.sin(lat2) -
            kotlin.math.sin(lat1) * kotlin.math.cos(lat2) * kotlin.math.cos(dLng)
    return (Math.toDegrees(kotlin.math.atan2(x, y)) + 360) % 360
}
