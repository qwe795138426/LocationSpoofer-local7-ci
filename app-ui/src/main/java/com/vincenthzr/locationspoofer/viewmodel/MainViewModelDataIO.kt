package com.vincenthzr.locationspoofer.viewmodel

import androidx.lifecycle.viewModelScope
import com.vincenthzr.locationspoofer.data.db.LocationRecord
import com.vincenthzr.locationspoofer.data.model.ImportExportCounts
import com.vincenthzr.locationspoofer.data.model.ImportExportSelection
import com.vincenthzr.locationspoofer.data.model.RoutePoint
import com.vincenthzr.locationspoofer.data.model.SavedLocation
import com.vincenthzr.locationspoofer.data.model.AppMapType
import com.vincenthzr.locationspoofer.data.model.MapEngine
import com.vincenthzr.locationspoofer.ui.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.vincenthzr.locationspoofer.data.db.readBackupPackage
import com.vincenthzr.locationspoofer.data.db.ImportResult
import kotlinx.serialization.encodeToString

// MainViewModel 的环境数据序列化、导出与导入相关扩展函数

internal fun MainViewModel.parseRoutePoints(json: String): List<RoutePoint> {
    return try {
        val arr = org.json.JSONArray(json)
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            RoutePoint(obj.getDouble("lat"), obj.getDouble("lng"))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

internal suspend fun MainViewModel.saveEnvironmentData(
    lat: Double,
    lng: Double,
    wifiJson: String,
    cellJson: String,
    bluetoothJson: String,
    mergeNearby: Boolean = false,
    collectionRouteId: Long? = null
): Long {
    val existingLocation = if (mergeNearby) null else environmentDao.findLocationByCoordinates(lat, lng)
    val locId = if (mergeNearby) {
        environmentDao.findOrCreateCollectionLocation(lat, lng, collectionRouteId)
    } else if (existingLocation != null) {
        // REPLACE 会删除父记录并级联清空已有设备关联，复用点位只更新时间。
        environmentDao.updateCollectionTimestamp(existingLocation.id, System.currentTimeMillis())
        existingLocation.id
    } else {
        environmentDao.insertLocation(
            com.vincenthzr.locationspoofer.data.db.LocationRecord(
                lat = lat,
                lng = lng
            )
        )
    }

    try {
        val wifiObj = org.json.JSONObject(wifiJson)
        val isConnected = wifiObj.optBoolean("isConnected", false)
        if (isConnected && wifiObj.has("connectedWifi")) {
            val conn = wifiObj.getJSONObject("connectedWifi")
            val connWifi = com.vincenthzr.locationspoofer.data.db.LocationConnectedWifi(
                locationId = locId,
                bssid = conn.optString("bssid"),
                ssid = conn.optString("ssid"),
                vendor = conn.optString("vendor"),
                macAddress = conn.optString("macAddress"),
                frequency = conn.optInt("frequency"),
                linkSpeed = conn.optInt("linkSpeed"),
                level = conn.optInt("level"),
                capabilities = conn.optString("capabilities"),
                networkId = conn.optInt("networkId"),
                wifiStandard = conn.optInt("wifiStandard")
            )
            environmentDao.insertConnectedWifi(connWifi)
        }

        val nearbyArr = wifiObj.optJSONArray("nearbyWifi")
        if (nearbyArr != null) {
            for (i in 0 until nearbyArr.length()) {
                val obj = nearbyArr.getJSONObject(i)
                val bssid = obj.optString("bssid")
                if (bssid.isEmpty()) continue
                environmentDao.insertWifiDevice(
                    com.vincenthzr.locationspoofer.data.db.WifiDevice(
                        bssid = bssid,
                        ssid = obj.optString("ssid", ""),
                        frequency = obj.optInt("frequency", 0),
                        capabilities = obj.optString("capabilities", ""),
                        vendor = obj.optString("vendor", "")
                    )
                )
                environmentDao.insertLocationWifi(
                    com.vincenthzr.locationspoofer.data.db.LocationWifi(
                        locationId = locId,
                        bssid = bssid,
                        level = obj.optInt("level", 0)
                    )
                )
            }
        }
    } catch (e: org.json.JSONException) {
        e.printStackTrace()
    }

    try {
        val cellArr = org.json.JSONArray(cellJson)
        for (i in 0 until cellArr.length()) {
            val obj = cellArr.getJSONObject(i)
            val type =
                normalizeCellType(obj.optString("type", obj.optString("radio", "UNKNOWN")))
            val area = cellArea(obj)
            val identity = cellIdentity(obj)
            val tac = when (type) {
                "LTE", "NR" -> area
                else -> positiveCellInt(obj, "tac", default = 0)
            }
            val lac = when (type) {
                "GSM", "WCDMA" -> area
                else -> positiveCellInt(obj, "lac", default = 0)
            }
            val ci = when (type) {
                "LTE" -> identity
                else -> positiveCellInt(obj, "ci", default = 0)
            }
            val cid = when (type) {
                "GSM", "WCDMA" -> identity
                else -> positiveCellInt(obj, "cid", default = 0)
            }
            val nci = if (type == "NR") {
                obj.optLong("nci", identity.toLong()).takeIf { it > 0L } ?: identity.toLong()
            } else {
                obj.optLong("nci", 0L)
            }
            val basestationId = if (type == "CDMA") {
                positiveCellInt(obj, "basestationId", "cellid", "cell", default = 0)
            } else {
                positiveCellInt(obj, "basestationId", default = 0)
            }
            if (area <= 0 && identity <= 0 && basestationId <= 0) continue
            val cellKey = "${type}_${positiveCellInt(obj, "mcc", default = 460)}_${
                positiveCellInt(
                    obj,
                    "mnc",
                    "net",
                    default = 0
                )
            }_${tac}_${ci}_${cid}_${basestationId}_${nci}"
            val device = com.vincenthzr.locationspoofer.data.db.CellDevice(
                cellKey = cellKey, type = type,
                mcc = positiveCellInt(obj, "mcc", default = 460),
                mnc = positiveCellInt(obj, "mnc", "net", default = 0),
                tac = tac, ci = ci,
                pci = positiveCellInt(
                    obj,
                    "pci",
                    default = if (identity > 0) (identity % 504).coerceIn(0, 503) else 0
                ),
                lac = lac, cid = cid,
                psc = positiveCellInt(obj, "psc", default = 0),
                nci = nci,
                networkId = positiveCellInt(obj, "networkId", default = 0),
                systemId = positiveCellInt(obj, "systemId", default = 0),
                basestationId = basestationId
            )
            environmentDao.insertCellDevice(device)
            environmentDao.insertLocationCell(
                com.vincenthzr.locationspoofer.data.db.LocationCell(
                    locId,
                    cellKey,
                    cellSignalDbm(obj, i),
                    obj.optBoolean("isRegistered", i == 0)
                )
            )
        }
    } catch (e: org.json.JSONException) {
    }

    try {
        val btArr = org.json.JSONArray(bluetoothJson)
        for (i in 0 until btArr.length()) {
            val obj = btArr.getJSONObject(i)
            val address = obj.optString("address")
            if (address.isEmpty()) continue
            environmentDao.insertBluetoothDevice(
                com.vincenthzr.locationspoofer.data.db.BluetoothDevice(
                    address,
                    obj.optString("name", ""),
                    obj.optString("scanRecordHex", "")
                )
            )
            environmentDao.insertLocationBluetooth(
                com.vincenthzr.locationspoofer.data.db.LocationBluetooth(
                    locId,
                    address,
                    obj.optInt("rssi", -60)
                )
            )
        }
    } catch (e: org.json.JSONException) {
    }
    return locId
}

internal fun MainViewModel.locationToJson(
    records: List<com.vincenthzr.locationspoofer.data.db.CompleteLocation>,
    targetLat: Double,
    targetLng: Double
): Triple<String, String, String> {
    if (records.isEmpty()) return Triple("{}", "[]", "[]")

    val weights = records.mapIndexed { i, it ->
        if (i == 0 && (it.location.id == pinnedLocationRecordId || it.location.selectedWifiBssid != null)) {
            1000.0
        } else {
            val rLat = Math.toRadians(it.location.lat - targetLat)
            val rLng = Math.toRadians(it.location.lng - targetLng)
            val rA = kotlin.math.sin(rLat / 2).let { v -> v * v } + kotlin.math.cos(
                Math.toRadians(targetLat)
            ) * kotlin.math.cos(Math.toRadians(it.location.lat)) * kotlin.math.sin(rLng / 2)
                .let { v -> v * v }
            val dist =
                2 * 6378137.0 * kotlin.math.atan2(kotlin.math.sqrt(rA), kotlin.math.sqrt(1 - rA))
            val safeDist = kotlin.math.max(dist, 1.0)
            1.0 / (safeDist * safeDist)
        }
    }

    val closestRecord = records.firstOrNull()
    val explicitWifiBssid = closestRecord?.location?.selectedWifiBssid
    val explicitWifi =
        if (explicitWifiBssid != null && explicitWifiBssid != "__NONE__") {
            closestRecord.wifis.find { it.device.bssid.equals(explicitWifiBssid, ignoreCase = true) }
        } else null

    val closestConnectedWifi = closestRecord?.connectedWifi
    val connectedObj = if (explicitWifiBssid == "__NONE__") {
        null
    } else if (explicitWifi != null) {
        org.json.JSONObject().apply {
            put("ssid", explicitWifi.device.ssid)
            put("bssid", explicitWifi.device.bssid)
            put("vendor", explicitWifi.device.vendor)
            put("macAddress", explicitWifi.device.bssid)
            put("frequency", explicitWifi.device.frequency)
            put(
                "channel",
                com.vincenthzr.locationspoofer.utils.MacVendorHelper.frequencyToChannel(
                    explicitWifi.device.frequency
                )
            )
            put("linkSpeed", 65)
            put("level", explicitWifi.locationWifi.level)
            put("capabilities", explicitWifi.device.capabilities)
            put("networkId", 1)
            put("wifiStandard", 6)
        }
    } else if (closestConnectedWifi != null && (explicitWifiBssid == null || explicitWifiBssid.equals(closestConnectedWifi.bssid, ignoreCase = true))) {
        val cw = closestConnectedWifi
        org.json.JSONObject().apply {
            put("ssid", cw.ssid)
            put("bssid", cw.bssid)
            put("vendor", cw.vendor)
            put("macAddress", cw.macAddress)
            put("frequency", cw.frequency)
            put(
                "channel",
                com.vincenthzr.locationspoofer.utils.MacVendorHelper.frequencyToChannel(cw.frequency)
            )
            put("linkSpeed", cw.linkSpeed)
            put("level", cw.level)
            put("capabilities", cw.capabilities)
            put("networkId", cw.networkId)
            put("wifiStandard", cw.wifiStandard)
        }
    } else {
        null
    }

    // 2. 插值附近的 Wi-Fi
    val wifiMap = mutableMapOf<String, com.vincenthzr.locationspoofer.data.db.LocationWithWifi>()
    val wifiLevels = mutableMapOf<String, Double>()
    val wifiWeights = mutableMapOf<String, Double>()

    records.forEachIndexed { i, rec ->
        rec.wifis.forEach { rw ->
            val bssid = rw.device.bssid
            if (!wifiMap.containsKey(bssid)) wifiMap[bssid] = rw
            wifiLevels[bssid] = (wifiLevels[bssid] ?: 0.0) + rw.locationWifi.level * weights[i]
            wifiWeights[bssid] = (wifiWeights[bssid] ?: 0.0) + weights[i]
        }
    }

    val nearbyArr = org.json.JSONArray()
    wifiMap.forEach { (bssid, rw) ->
        val w = wifiWeights[bssid]!!
        val interpolatedLevel = (wifiLevels[bssid]!! / w).toInt()
        val obj = org.json.JSONObject().apply {
            put("bssid", bssid)
            put("ssid", rw.device.ssid)
            put("vendor", rw.device.vendor)
            put("frequency", rw.device.frequency)
            put(
                "channel",
                com.vincenthzr.locationspoofer.utils.MacVendorHelper.frequencyToChannel(rw.device.frequency)
            )
            put("capabilities", rw.device.capabilities)
            put("level", interpolatedLevel)
        }
        nearbyArr.put(obj)
    }

    val hasConnected = connectedObj != null
    val wifiResultObj = org.json.JSONObject().apply {
        put("isConnected", hasConnected)
        put("connectedWifi", connectedObj ?: org.json.JSONObject.NULL)
        put("nearbyWifi", nearbyArr)
    }
    val wifiArr = wifiResultObj // 根据需要赋值以匹配其余的方法变量，或者直接返回 wifiResultObj.toString()


    val cellMap = mutableMapOf<String, com.vincenthzr.locationspoofer.data.db.LocationWithCell>()
    val cellDbms = mutableMapOf<String, Double>()
    val cellWeights = mutableMapOf<String, Double>()

    records.forEachIndexed { i, rec ->
        rec.cells.forEach { rc ->
            val cellKey = rc.device.cellKey
            if (!cellMap.containsKey(cellKey)) cellMap[cellKey] = rc
            cellDbms[cellKey] = (cellDbms[cellKey] ?: 0.0) + rc.locationCell.dbm * weights[i]
            cellWeights[cellKey] = (cellWeights[cellKey] ?: 0.0) + weights[i]
        }
    }

    val explicitCellKey = closestRecord?.location?.selectedCellKey
    val cellArr = org.json.JSONArray()
    val cellList = mutableListOf<org.json.JSONObject>()
    cellMap.forEach { (cellKey, rc) ->
        val w = cellWeights[cellKey]!!
        val interpolatedDbm = (cellDbms[cellKey]!! / w).toInt()
        val obj = org.json.JSONObject()
        obj.put("type", rc.device.type)
        obj.put("mcc", rc.device.mcc)
        obj.put("mnc", rc.device.mnc)
        obj.put("tac", rc.device.tac)
        obj.put("ci", rc.device.ci)
        obj.put("pci", rc.device.pci)
        obj.put("lac", rc.device.lac)
        obj.put("cid", rc.device.cid)
        obj.put("psc", rc.device.psc)
        obj.put("nci", rc.device.nci)
        obj.put("networkId", rc.device.networkId)
        obj.put("systemId", rc.device.systemId)
        obj.put("basestationId", rc.device.basestationId)
        obj.put("dbm", interpolatedDbm)
        val isReg =
            if (explicitCellKey != null) cellKey.equals(explicitCellKey, ignoreCase = true) else rc.locationCell.isRegistered
        obj.put("isRegistered", isReg)
        if (isReg) {
            cellList.add(0, obj)
        } else {
            cellList.add(obj)
        }
    }
    cellList.forEach { cellArr.put(it) }

    val btMap =
        mutableMapOf<String, com.vincenthzr.locationspoofer.data.db.LocationWithBluetooth>()
    val btRssis = mutableMapOf<String, Double>()
    val btWeights = mutableMapOf<String, Double>()

    records.forEachIndexed { i, rec ->
        rec.bluetooths.forEach { rb ->
            val address = rb.device.address
            if (!btMap.containsKey(address)) btMap[address] = rb
            btRssis[address] =
                (btRssis[address] ?: 0.0) + rb.locationBluetooth.rssi * weights[i]
            btWeights[address] = (btWeights[address] ?: 0.0) + weights[i]
        }
    }

    val explicitBtAddress = closestRecord?.location?.selectedBluetoothAddress
    val btArr = org.json.JSONArray()
    val btList = mutableListOf<org.json.JSONObject>()
    btMap.forEach { (address, rb) ->
        val w = btWeights[address]!!
        val interpolatedRssi = (btRssis[address]!! / w).toInt()
        val obj = org.json.JSONObject()
        obj.put("address", address)
        obj.put("name", rb.device.name)
        obj.put("scanRecordHex", rb.device.scanRecordHex)
        obj.put("rssi", interpolatedRssi)
        val isSelectedBt = explicitBtAddress != null && explicitBtAddress.equals(address, ignoreCase = true)
        if (isSelectedBt) {
            obj.put("isConnected", true)
            btList.add(0, obj)
        } else {
            btList.add(obj)
        }
    }
    btList.forEach { btArr.put(it) }

    return Triple(wifiArr.toString(), cellArr.toString(), btArr.toString())
}

/** 供导出对话框展示"当前设备上每个分类各有多少条" */

internal fun MainViewModel.collectExportCounts(onResult: (ImportExportCounts) -> Unit) {
    viewModelScope.launch(Dispatchers.IO) {
        val counts = try {
            ImportExportCounts(
                locations = environmentDao.getAllCompleteLocations().count { it.location.collectionRouteId == null } + environmentDao.getCollectionRoutes().size,
                savedLocations = settingsRepository.getSavedLocations().size,
                savedRoutes = locationRepository.getAllSavedRoutesList().size,
                appCoordinateSystems = settingsRepository.getAppCoordinateSystems().size,
                settings = 1,
                apiKeys = listOf(
                    settingsRepository.getAmapApiKey(),
                    settingsRepository.getBaiduApiKey(),
                    settingsRepository.getGoogleApiKey(),
                    settingsRepository.getWigleApiToken(),
                    settingsRepository.getOpencellidApiToken()
                ).count { it.isNotBlank() }
            )
        } catch (e: Exception) {
            e.printStackTrace()
            ImportExportCounts()
        }
        launch(Dispatchers.Main) { onResult(counts) }
    }
}

internal fun MainViewModel.exportEnvironmentData(
    uri: android.net.Uri,
    selection: ImportExportSelection = ImportExportSelection(),
    onResult: (Boolean) -> Unit = {}
) {
    viewModelScope.launch(Dispatchers.IO) {
        try {
            // 未勾选的分类直接留空/留 null，不写进文件
            val locations = if (selection.locations) environmentDao.getAllCompleteLocations().filter { it.location.collectionRouteId == null } else emptyList()
            val collectionRoutes = if (selection.locations) environmentDao.getCollectionRoutes() else emptyList()
            val savedLocations = if (selection.savedLocations) settingsRepository.getSavedLocations() else emptyList()
            val savedRoutes = if (selection.savedRoutes) locationRepository.getAllSavedRoutesList() else emptyList()
            val appCoordinateSystems =
                if (selection.appCoordinateSystems) settingsRepository.getAppCoordinateSystems() else emptyMap()
            val settings = if (selection.settings) {
                com.vincenthzr.locationspoofer.data.db.ExportedSettings(
                    mockWifi = settingsRepository.mockWifi,
                    mockCell = settingsRepository.mockCell,
                    mockBluetooth = settingsRepository.mockBluetooth,
                    enableJitter = settingsRepository.enableJitter,
                    altitude = settingsRepository.altitude,
                    altitudeVariationM = settingsRepository.altitudeVariationM,
                    satelliteCount = settingsRepository.satelliteCount,
                    mapType = settingsRepository.getMapType(),
                    mapEngine = settingsRepository.getMapEngine()
                )
            } else null
            val apiKeys = if (selection.apiKeys) {
                com.vincenthzr.locationspoofer.data.db.ExportedApiKeys(
                    amapApiKey = settingsRepository.getAmapApiKey(),
                    baiduApiKey = settingsRepository.getBaiduApiKey(),
                    googleApiKey = settingsRepository.getGoogleApiKey(),
                    wigleApiToken = settingsRepository.getWigleApiToken(),
                    opencellidApiToken = settingsRepository.getOpencellidApiToken()
                )
            } else null

            val dataPackage = com.vincenthzr.locationspoofer.data.db.LocationSpooferDataPackage(
                version = 4,
                exportTimestamp = System.currentTimeMillis(),
                appVersion = BuildConfig.VERSION_NAME,
                locations = locations,
                collectionRoutes = collectionRoutes,
                savedLocations = savedLocations,
                savedRoutes = savedRoutes,
                appCoordinateSystems = appCoordinateSystems,
                settings = settings,
                apiKeys = apiKeys
            )

            val json = kotlinx.serialization.json.Json {
                prettyPrint = true
                encodeDefaults = true
                ignoreUnknownKeys = true
            }
            val jsonStr = json.encodeToString(dataPackage)

            // 优先用 "wt"（write + truncate）而不是默认的 "w"：
            // SAF 的 "w" 对多数 DocumentsProvider 不会截断原文件，当新内容比旧内容短时，
            // 旧文件的尾巴会残留在后面，导出的 JSON 直接损坏。
            // 但少数 OEM 的 DocumentsProvider 不认 "t" 标志会直接抛异常，
            // 所以失败时降级回 "w"，保证导出至少能成功而不是彻底不可用。
            val written = try {
                context.contentResolver.openOutputStream(uri, "wt")
            } catch (e: Exception) {
                e.printStackTrace()
                context.contentResolver.openOutputStream(uri)
            }?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                writer.write(jsonStr)
                true
            } ?: false

            launch(Dispatchers.Main) { onResult(written) }
        } catch (e: Exception) {
            e.printStackTrace()
            launch(Dispatchers.Main) { onResult(false) }
        }
    }
}

/**
 * 兼容入口：解析并全量导入（API 密钥除外，避免静默覆盖掉用户自己的密钥）。
 * 需要按分类选择时走 parseImportPackage + applyImportPackage。
 */

internal fun MainViewModel.importEnvironmentData(uri: android.net.Uri, onComplete: (ImportResult) -> Unit) {
    parseImportPackage(uri) { pkg ->
        if (pkg == null) onComplete(ImportResult.FAILURE)
        else applyImportPackage(pkg, ImportExportSelection(), onComplete)
    }
}

/** 只解析不落库：先让用户看清文件里有什么，再决定导入哪些分类 */

internal fun MainViewModel.parseImportPackage(
    uri: android.net.Uri,
    onParsed: (com.vincenthzr.locationspoofer.data.db.LocationSpooferDataPackage?) -> Unit
) {
    viewModelScope.launch(Dispatchers.IO) {
        val parsed = try {
            readBackupPackage { context.contentResolver.openInputStream(uri) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 解析异常可能包含备份原文，其中有位置和 API 密钥。
            android.util.Log.w("BackupImport", "Backup read failed: ${e.javaClass.simpleName}")
            null
        }
        launch(Dispatchers.Main) { onParsed(parsed) }
    }
}

/** 按用户勾选的分类落库，各分类的合并语义与此前保持一致 */

internal fun MainViewModel.applyImportPackage(
    pkg: com.vincenthzr.locationspoofer.data.db.LocationSpooferDataPackage,
    selection: ImportExportSelection,
    onComplete: (ImportResult) -> Unit
) {
    viewModelScope.launch(Dispatchers.IO) {
        var persisted = false
        try {
            var skipped = pkg.skippedRecords > 0
            val savedSource = if (selection.savedLocations && pkg.savedLocations.isNotEmpty()) {
                settingsRepository.readableMerge { settingsRepository.prepareSavedLocationsMerge() }
                    .also { if (it == null) skipped = true }
            } else null
            val coordsSource = if (selection.appCoordinateSystems && pkg.appCoordinateSystems.isNotEmpty()) {
                settingsRepository.readableMerge { settingsRepository.prepareCoordinateSystemsMerge() }
                    .also { if (it == null) skipped = true }
            } else null

            val locations = if (selection.locations) pkg.locations else emptyList()
            val collectionRoutes = if (selection.locations) pkg.collectionRoutes else emptyList()
            val savedRoutes = if (selection.savedRoutes) pkg.savedRoutes else emptyList()
            if (locations.isNotEmpty() || collectionRoutes.isNotEmpty() || savedRoutes.isNotEmpty()) {
                environmentDao.importBackupRecords(locations, collectionRoutes, savedRoutes)
                persisted = true
            }
            ensureActive()
            val mergedSaved = savedSource?.let { source ->
                settingsRepository.readableMerge { source.current() }?.toMutableList()?.also { saved ->
                    fun key(name: String, lat: Double, lng: Double) = Triple(name, lat + 0.0, lng + 0.0)
                    val seen = saved.mapTo(HashSet()) { key(it.name, it.lat, it.lng) }
                    pkg.savedLocations.forEach { loc ->
                        ensureActive()
                        if (seen.add(key(loc.name, loc.lat, loc.lng))) saved.add(loc)
                    }
                }.also { if (it == null) skipped = true }
            }
            val mergedCoords = coordsSource?.let { source ->
                settingsRepository.readableMerge { source.current() }?.plus(pkg.appCoordinateSystems)
                    .also { if (it == null) skipped = true }
            }
            val settings = pkg.settings.takeIf { selection.settings }
            val keys = pkg.apiKeys.takeIf { selection.apiKeys }
            if (mergedSaved != null || mergedCoords != null || settings != null || keys != null) {
                if (!settingsRepository.commitBackupPreferences(mergedSaved, mergedCoords, settings, keys)) {
                    ensureActive()
                    launch(Dispatchers.Main) { onComplete(if (persisted) ImportResult.PARTIAL else ImportResult.FAILURE) }
                    return@launch
                }
                persisted = true
            }
            ensureActive()
            if (!persisted) {
                launch(Dispatchers.Main) { onComplete(ImportResult.FAILURE) }
                return@launch
            }

            _uiState.update {
                it.copy(
                    savedLocations = mergedSaved ?: it.savedLocations,
                    appCoordinateSystems = mergedCoords ?: it.appCoordinateSystems,
                    mockWifi = settingsRepository.mockWifi,
                    mockCell = settingsRepository.mockCell,
                    mockBluetooth = settingsRepository.mockBluetooth,
                    enableJitter = settingsRepository.enableJitter,
                    altitudeInput = settingsRepository.altitude.ifBlank { it.altitudeInput },
                    altitudeVariationM = settingsRepository.altitudeVariationM,
                    satelliteCountInput = settingsRepository.satelliteCount.ifBlank { it.satelliteCountInput },
                    amapApiKey = settingsRepository.getAmapApiKey(),
                    baiduApiKey = settingsRepository.getBaiduApiKey(),
                    googleApiKey = settingsRepository.getGoogleApiKey(),
                    mapType = try {
                        AppMapType.valueOf(settingsRepository.getMapType())
                    } catch (_: IllegalArgumentException) {
                        it.mapType
                    },
                    mapEngine = try {
                        MapEngine.valueOf(settingsRepository.getMapEngine())
                    } catch (_: IllegalArgumentException) {
                        it.mapEngine
                    }
                )
            }

            launch(Dispatchers.Main) {
                onComplete(if (skipped) ImportResult.PARTIAL else ImportResult.SUCCESS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("BackupImport", "Merge failed: ${e.javaClass.simpleName}")
            launch(Dispatchers.Main) { onComplete(if (persisted) ImportResult.PARTIAL else ImportResult.FAILURE) }
        }
    }
}
