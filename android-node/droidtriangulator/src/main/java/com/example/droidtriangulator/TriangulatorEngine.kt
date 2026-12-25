package com.example.droidtriangulator

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Central coordinator for DroidTriangulator:
 * - Zero-SIM Mesh Sync (Router Wi-Fi -> LocalOnlyHotspot/Wi-Fi Direct -> BLE GATT -> BT RFCOMM)
 * - 2-6 Phone Geodetic Survey & Barometric / Stairwell 3D Elevation
 * - Passive Multi-Node Wi-Fi / BLE / Classic BT 3D Spatial Multilateration
 * - Off-grid Flashlight Morse TX & Camera Optical Bearing RX
 */
object TriangulatorEngine {

    private const val PREFS_NAME = "droid_triangulator_prefs"
    private const val KEY_NODE_ID = "node_id"
    private const val KEY_DISPLAY_NAME = "display_name"
    private const val KEY_ROLE = "role"
    private const val KEY_PLACEMENT = "placement"
    private const val KEY_SECRET = "network_secret"
    private const val KEY_REF_PRESSURE = "ref_pressure_hpa"
    private const val KEY_CALIBRATED_ALT = "calibrated_alt"
    private const val KEY_MANUAL_Z = "manual_z_offset"
    private const val KEY_USE_MANUAL_Z = "use_manual_z"
    private const val KEY_SAVED_SURVEYS = "saved_surveys_json"
    private const val KEY_OPI_ENABLED = "orange_pi_enabled"
    private const val KEY_OPI_URL = "orange_pi_url"
    private const val DEFAULT_OPI_URL = "http://192.168.1.50:5055/api/ingest"

    private const val PEER_TIMEOUT_MS = 22_000L
    private const val OPTICAL_TIMEOUT_MS = 120_000L
    private const val RF_TIMEOUT_MS = 45_000L
    private const val MAX_MESH_NODES = 6

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var transportManager: MeshTransportManager
    private lateinit var scanner: SensorAndRfScanner
    private lateinit var opticalEngine: OpticalMorseAndFlashEngine

    @Volatile private var initialized = false
    private var mainLoopJob: Job? = null

    private val _uiState = MutableStateFlow(TriangulatorUiState())
    val uiState: StateFlow<TriangulatorUiState> = _uiState.asStateFlow()

    private val peerNodes = ConcurrentHashMap<String, NodeTelemetry>()
    private val relayedPeerNodes = ConcurrentHashMap<String, NodeTelemetry>()
    private val opticalRelayNodes = ConcurrentHashMap<String, NodeTelemetry>()
    private val allRfObservations = ConcurrentHashMap<String, ConcurrentHashMap<String, RfScanObservation>>()
    private val opticalBearingsList = mutableListOf<OpticalBearingMeasurement>()
    private val hostSyncedTargets = ConcurrentHashMap<String, TriangulatedTarget3D>()
    private var hostSyncedStats: SurveyStats? = null
    private var hostSyncedNodes: List<NodeTelemetry> = emptyList()
    private var lastHostSyncRxMs = 0L

    @Volatile private var localNodeId: String = ""
    @Volatile private var localDisplayName: String = "Node-1"
    @Volatile private var role: NodeRole = NodeRole.HOST
    @Volatile private var placement: NodeSurveyPlacement = NodeSurveyPlacement.PERIMETER
    @Volatile private var networkSecret: String = "TRI-MESH-2026"
    @Volatile private var transportMode: TransportMode = TransportMode.AUTO
    @Volatile private var mapDisplayMode: MapDisplayMode = MapDisplayMode.OSM_MAPLIBRE
    @Volatile private var rfFilter: RfFilterCategory = RfFilterCategory.ALL
    @Volatile private var referencePressureHpa: Float = 1013.25f
    @Volatile private var isCalibratedZeroAlt: Boolean = false
    @Volatile private var autoOpticalFallbackEnabled: Boolean = false
    @Volatile private var lastAutoFallbackTxMs: Long = 0L
    @Volatile private var lastOpticalPacketKey: String = ""
    @Volatile private var manualZOffsetM: Double = 0.0
    @Volatile private var useManualZ: Boolean = false
    @Volatile private var isSimulationDemoActive: Boolean = false
    @Volatile private var knownHostIp: String = ""
    @Volatile private var lastWifiScanTriggerMs: Long = 0L
    @Volatile private var orangePiEnabled: Boolean = true
    @Volatile private var orangePiUrl: String = DEFAULT_OPI_URL
    @Volatile private var orangePiStatusLabel: String = "Oczekiwanie na wysłanie..."
    @Volatile private var lastOrangePiPostMs: Long = 0L

    private var savedSurveysList: List<SavedSurveyRecord> = emptyList()

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            transportManager = MeshTransportManager(appContext)
            scanner = SensorAndRfScanner(appContext)
            opticalEngine = OpticalMorseAndFlashEngine(appContext)

            loadPersistedConfig()
            initialized = true
        }

        onPermissionsGranted()
        startMainLoop()
    }

    private fun loadPersistedConfig() {
        localNodeId = prefs.getString(KEY_NODE_ID, null) ?: run {
            val id = "TRI-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}"
            prefs.edit().putString(KEY_NODE_ID, id).apply()
            id
        }
        val defaultModel = Build.MODEL?.take(12)?.trim()?.ifBlank { "Phone" } ?: "Phone"
        localDisplayName = prefs.getString(KEY_DISPLAY_NAME, defaultModel) ?: defaultModel
        role = runCatching { NodeRole.valueOf(prefs.getString(KEY_ROLE, NodeRole.HOST.name)!!) }.getOrDefault(NodeRole.HOST)
        placement = runCatching { NodeSurveyPlacement.valueOf(prefs.getString(KEY_PLACEMENT, NodeSurveyPlacement.PERIMETER.name)!!) }.getOrDefault(NodeSurveyPlacement.PERIMETER)
        networkSecret = prefs.getString(KEY_SECRET, "TRI-MESH-2026") ?: "TRI-MESH-2026"
        referencePressureHpa = prefs.getFloat(KEY_REF_PRESSURE, 1013.25f)
        isCalibratedZeroAlt = prefs.getBoolean(KEY_CALIBRATED_ALT, false)
        manualZOffsetM = prefs.getFloat(KEY_MANUAL_Z, 0f).toDouble()
        useManualZ = prefs.getBoolean(KEY_USE_MANUAL_Z, false)
        savedSurveysList = SavedSurveyRecord.listFromJsonArray(prefs.getString(KEY_SAVED_SURVEYS, "") ?: "")
        orangePiEnabled = prefs.getBoolean(KEY_OPI_ENABLED, true)
        orangePiUrl = prefs.getString(KEY_OPI_URL, DEFAULT_OPI_URL)?.ifBlank { DEFAULT_OPI_URL } ?: DEFAULT_OPI_URL

        _uiState.update {
            it.copy(
                localNodeId = localNodeId,
                localDisplayName = localDisplayName,
                role = role,
                placement = placement,
                networkSecret = networkSecret,
                referencePressureHpa = referencePressureHpa,
                isCalibratedZeroAlt = isCalibratedZeroAlt,
                savedSurveys = savedSurveysList,
                orangePiEnabled = orangePiEnabled,
                orangePiUrl = orangePiUrl,
                orangePiStatusLabel = orangePiStatusLabel
            )
        }
    }

    fun onPermissionsGranted() {
        if (!initialized) return
        scanner.startHardwareSensors()
        scanner.startPassiveRfRadar()
        restartMeshAndTransports()
    }

    private fun restartMeshAndTransports() {
        if (!initialized) return
        transportManager.startWifiTracking { _, ip ->
            _uiState.update { it.copy(localWifiIp = ip) }
        }

        if (role == NodeRole.HOST &&
            (transportMode == TransportMode.HOST_HOTSPOT ||
                (transportMode == TransportMode.AUTO && !transportManager.isConnectedToWifi()))
        ) {
            transportManager.startHostHotspot(
                onStarted = { ssid, pass ->
                    _uiState.update {
                        it.copy(
                            hotspotSsid = ssid,
                            hotspotPass = pass,
                            localWifiIp = transportManager.getLocalWifiIpAddress(),
                            statusBanner = "Host Hotspot active ($ssid)"
                        )
                    }
                    startMeshServerInstance()
                },
                onFailed = { err ->
                    _uiState.update { it.copy(statusBanner = "Hotspot fallback ($err) — BLE/BT Mesh ready") }
                    startMeshServerInstance()
                }
            )
        } else {
            if (role != NodeRole.HOST) transportManager.stopHotspot()
            startMeshServerInstance()
        }
    }

    private fun startMeshServerInstance() {
        transportManager.startMeshServers(
            networkSecret = networkSecret,
            localNodeId = localNodeId,
            role = role,
            onPacket = { json, remoteIp, remoteBt ->
                handleIncomingMeshPacket(json, remoteIp, remoteBt)
            },
            onAutoJoinedHostWifi = { ssid, hostIp ->
                if (hostIp.isNotBlank()) knownHostIp = hostIp
                _uiState.update {
                    it.copy(
                        statusBanner = "Auto-joined Host Wi-Fi ($ssid)",
                        localWifiIp = transportManager.getLocalWifiIpAddress()
                    )
                }
            }
        )
    }

    private fun handleIncomingMeshPacket(json: JSONObject, remoteIp: String, remoteBt: String): JSONObject? {
        val type = json.optString("type")
        val now = System.currentTimeMillis()
        val transportTag = when {
            remoteIp.isNotBlank() -> "Wi-Fi"
            remoteBt.isNotBlank() -> "BT RFCOMM"
            else -> "Mesh"
        }

        if (type == "HELLO") {
            val senderRole = runCatching { NodeRole.valueOf(json.optString("role", "NODE")) }.getOrDefault(NodeRole.NODE)
            if (senderRole == NodeRole.HOST && remoteIp.isNotBlank()) {
                knownHostIp = remoteIp
            }
            return null
        }

        if (type == "TELEMETRY_SYNC" && role == NodeRole.HOST) {
            val nodeObj = json.optJSONObject("node") ?: return null
            val peer = NodeTelemetry.fromJson(nodeObj, isLocal = false).copy(
                lastSeenMs = now,
                transportLabel = transportTag
            )
            if (peer.nodeId.isNotBlank() && peer.nodeId != localNodeId) {
                if (peerNodes.size < MAX_MESH_NODES - 1 || peerNodes.containsKey(peer.nodeId)) {
                    peerNodes[peer.nodeId] = peer
                }
            }

            // Accept multi-router / BT / Optical relayed nodes forwarded by this peer
            val relayedArr = json.optJSONArray("relayedNodes")
            if (relayedArr != null) {
                for (i in 0 until relayedArr.length()) {
                    val rNode = NodeTelemetry.fromJson(relayedArr.getJSONObject(i), isLocal = false).copy(
                        lastSeenMs = now
                    )
                    if (rNode.nodeId.isNotBlank() && rNode.nodeId != localNodeId && !peerNodes.containsKey(rNode.nodeId)) {
                        if (peerNodes.size < MAX_MESH_NODES - 1) {
                            peerNodes[rNode.nodeId] = rNode.copy(
                                transportLabel = if (rNode.transportLabel.contains("Relay", true) || rNode.transportLabel.contains("Optical", true)) {
                                    rNode.transportLabel
                                } else {
                                    "Relay ($transportTag)"
                                }
                            )
                        }
                    }
                }
            }

            val rfArr = json.optJSONArray("rf")
            if (rfArr != null) {
                for (i in 0 until rfArr.length()) {
                    val ob = RfScanObservation.fromJson(rfArr.getJSONObject(i)).copy(timestampMs = now)
                    val map = allRfObservations.getOrPut(ob.targetKey) { ConcurrentHashMap() }
                    map[ob.observerNodeId] = ob
                }
            }

            val optArr = json.optJSONArray("opticalBearings")
            if (optArr != null) {
                synchronized(opticalBearingsList) {
                    for (i in 0 until optArr.length()) {
                        val b = OpticalBearingMeasurement.fromJson(optArr.getJSONObject(i))
                        val idx = opticalBearingsList.indexOfFirst { it.observerNodeId == b.observerNodeId }
                        if (idx >= 0) {
                            if (b.timestampMs > opticalBearingsList[idx].timestampMs) {
                                opticalBearingsList[idx] = b
                            }
                        } else {
                            opticalBearingsList.add(b)
                        }
                    }
                }
            }

            return buildHostMeshStateResponse()
        }

        // Multi-Router Bridge: if a NODE receives TELEMETRY_SYNC / PEER_RELAY from an isolated peer on its subnet or BT,
        // store it locally so this node forwards it to HOST on next sync!
        if ((type == "TELEMETRY_SYNC" || type == "PEER_RELAY") && role == NodeRole.NODE) {
            val nodeObj = json.optJSONObject("node")
            if (nodeObj != null) {
                val peer = NodeTelemetry.fromJson(nodeObj, isLocal = false)
                if (peer.nodeId.isNotBlank() && peer.nodeId != localNodeId && peer.role != NodeRole.HOST) {
                    relayedPeerNodes[peer.nodeId] = peer.copy(
                        lastSeenMs = now,
                        transportLabel = if (remoteBt.isNotBlank()) "BT Relay" else "Router Relay"
                    )
                }
            }
            val rfArr = json.optJSONArray("rf")
            if (rfArr != null) {
                for (i in 0 until rfArr.length()) {
                    val ob = RfScanObservation.fromJson(rfArr.getJSONObject(i)).copy(timestampMs = now)
                    val map = allRfObservations.getOrPut(ob.targetKey) { ConcurrentHashMap() }
                    map[ob.observerNodeId] = ob
                }
            }
            return JSONObject().put("type", "RELAY_ACK")
        }

        if (type == "MESH_STATE" && role == NodeRole.NODE) {
            if (remoteIp.isNotBlank()) knownHostIp = remoteIp
            applyHostMeshStateResponse(json)
            return JSONObject().put("type", "ACK")
        }

        return null
    }

    private fun buildHostMeshStateResponse(): JSONObject {
        val state = _uiState.value
        val nodesArr = JSONArray()
        state.nodes.forEach { nodesArr.put(it.toJson()) }

        val targetsArr = JSONArray()
        state.rfTargets3D.take(80).forEach { targetsArr.put(it.toJson()) }

        val optArr = JSONArray()
        synchronized(opticalBearingsList) {
            opticalBearingsList.forEach { optArr.put(it.toJson()) }
        }

        return JSONObject().apply {
            put("type", "MESH_STATE")
            put("nodeId", localNodeId)
            put("refPressureHpa", referencePressureHpa.toDouble())
            put("calibratedAlt", isCalibratedZeroAlt)
            put("nodes", nodesArr)
            put("targets", targetsArr)
            put("opticalBearings", optArr)
        }
    }

    private fun applyHostMeshStateResponse(json: JSONObject) {
        val now = System.currentTimeMillis()
        lastHostSyncRxMs = now

        val refP = json.optDouble("refPressureHpa", referencePressureHpa.toDouble()).toFloat()
        val cal = json.optBoolean("calibratedAlt", isCalibratedZeroAlt)
        if (cal && refP > 100f) {
            referencePressureHpa = refP
            isCalibratedZeroAlt = true
        }

        val nodesArr = json.optJSONArray("nodes")
        if (nodesArr != null) {
            val synced = mutableListOf<NodeTelemetry>()
            for (i in 0 until nodesArr.length()) {
                val n = NodeTelemetry.fromJson(nodesArr.getJSONObject(i))
                val isSelf = n.nodeId == localNodeId
                synced.add(n.copy(isLocal = isSelf, lastSeenMs = now))
                if (!isSelf) {
                    peerNodes[n.nodeId] = n.copy(isLocal = false, lastSeenMs = now)
                }
            }
            hostSyncedNodes = synced
        }

        val targetsArr = json.optJSONArray("targets")
        if (targetsArr != null) {
            hostSyncedTargets.clear()
            for (i in 0 until targetsArr.length()) {
                val t = TriangulatedTarget3D.fromJson(targetsArr.getJSONObject(i))
                hostSyncedTargets[t.targetKey] = t
            }
        }

        val optArr = json.optJSONArray("opticalBearings")
        if (optArr != null) {
            synchronized(opticalBearingsList) {
                opticalBearingsList.clear()
                for (i in 0 until optArr.length()) {
                    opticalBearingsList.add(OpticalBearingMeasurement.fromJson(optArr.getJSONObject(i)))
                }
            }
        }
    }

    private fun startMainLoop() {
        mainLoopJob?.cancel()
        mainLoopJob = scope.launch {
            while (isActive) {
                runCatching { tickUpdateAndSync() }
                delay(1800L)
            }
        }
    }

    private fun tickUpdateAndSync() {
        val now = System.currentTimeMillis()

        // Refresh Wi-Fi scan periodically (respecting OS throttle while keeping BLE live)
        if (now - lastWifiScanTriggerMs >= 12_000L) {
            lastWifiScanTriggerMs = now
            scanner.triggerWifiAndBtRefresh()
        } else {
            scanner.harvestWifiScanResults()
        }

        // Prune stale peers, relayed router peers, and optical Morse nodes
        peerNodes.entries.removeIf { now - it.value.lastSeenMs > PEER_TIMEOUT_MS }
        relayedPeerNodes.entries.removeIf { now - it.value.lastSeenMs > PEER_TIMEOUT_MS }
        opticalRelayNodes.entries.removeIf { now - it.value.lastSeenMs > OPTICAL_TIMEOUT_MS }

        val localIp = transportManager.getLocalWifiIpAddress()
        val transportBadge = when {
            transportManager.isHotspotActive -> "Host Hotspot"
            localIp.isNotBlank() -> "Wi-Fi ($localIp)"
            transportManager.discoveredBtAddresses.isNotEmpty() -> "BT Mesh"
            else -> "Standalone"
        }

        val currentLocalRef = _uiState.value.nodes.firstOrNull { it.isLocal }
        scanner.localNodeId = localNodeId
        scanner.localObserverX = currentLocalRef?.localX ?: 0.0
        scanner.localObserverY = currentLocalRef?.localY ?: 0.0
        scanner.localObserverZ = currentLocalRef?.effectiveZ ?: 0.0

        val localNode = NodeTelemetry(
            nodeId = localNodeId,
            displayName = localDisplayName,
            slotIndex = 1,
            role = role,
            placement = placement,
            lat = scanner.currentLat,
            lon = scanner.currentLon,
            hasValidGps = scanner.hasValidGps,
            gpsAccuracyM = scanner.currentAccuracyM,
            altGpsM = scanner.currentGpsAltM,
            pressureHpa = scanner.currentPressureHpa,
            hasBarometer = scanner.hasBarometer,
            relativeAltM = if (scanner.hasBarometer && isCalibratedZeroAlt) {
                GeodesyAndMathEngine.pressureDeltaToHeightMeters(scanner.currentPressureHpa, referencePressureHpa)
            } else 0.0,
            manualZOffsetM = manualZOffsetM,
            useManualZ = useManualZ,
            azimuthDeg = scanner.currentAzimuthDeg,
            pitchDeg = scanner.currentPitchDeg,
            batteryPct = scanner.getBatteryPct(),
            transportLabel = transportBadge,
            lastSeenMs = now,
            isLocal = true,
            isOnline = true,
            isGpsAveraging = scanner.isAveragingGps
        )

        // Merge local RF observations
        val localRfList = scanner.getPrunedRecentObservations(RF_TIMEOUT_MS)
        localRfList.forEach { ob ->
            val map = allRfObservations.getOrPut(ob.targetKey) { ConcurrentHashMap() }
            map[localNodeId] = ob
        }

        // Prune stale RF observations
        allRfObservations.entries.removeIf { (_, byObs) ->
            byObs.entries.removeIf { now - it.value.timestampMs > RF_TIMEOUT_MS }
            byObs.isEmpty()
        }

        // Assemble active nodes (either live mesh + optical/router relays, or 6-node indoor demo scenario)
        val combinedNodes = if (isSimulationDemoActive) {
            buildDemo6Nodes(localNode, now)
        } else {
            val basePeers = if (role == NodeRole.NODE && now - lastHostSyncRxMs < 9_000L && hostSyncedNodes.isNotEmpty()) {
                hostSyncedNodes.filter { it.nodeId != localNodeId }
            } else {
                peerNodes.values.toList()
            }
            val mergedById = linkedMapOf<String, NodeTelemetry>()
            mergedById[localNode.nodeId] = localNode
            basePeers.forEach { mergedById[it.nodeId] = it }
            relayedPeerNodes.values.forEach { if (!mergedById.containsKey(it.nodeId)) mergedById[it.nodeId] = it }
            opticalRelayNodes.values.forEach { if (!mergedById.containsKey(it.nodeId)) mergedById[it.nodeId] = it }

            mergedById.values
                .sortedWith(compareBy({ it.role != NodeRole.HOST }, { it.displayName }))
                .take(MAX_MESH_NODES)
                .mapIndexed { idx, n -> n.copy(slotIndex = idx + 1) }
        }

        val (projectedNodes, stats) = GeodesyAndMathEngine.computeSurvey(combinedNodes, referencePressureHpa)
        val nodeMap = projectedNodes.associateBy { it.nodeId }

        // If simulation active, inject simulated RF observations across all 6 virtual nodes
        val rfTargets: List<TriangulatedTarget3D> = if (isSimulationDemoActive) {
            buildDemoRfTargets3D(projectedNodes, stats.originLat, stats.originLon, now)
        } else if (role == NodeRole.NODE && now - lastHostSyncRxMs < 9_000L && hostSyncedTargets.isNotEmpty()) {
            hostSyncedTargets.values.sortedByDescending { it.bestRssiDbm }
        } else {
            allRfObservations.values.mapNotNull { obsByNode ->
                GeodesyAndMathEngine.estimateTargetPosition3D(
                    observations = obsByNode.values.toList(),
                    nodeMap = nodeMap,
                    originLat = stats.originLat,
                    originLon = stats.originLon
                )
            }.sortedWith(compareByDescending<TriangulatedTarget3D> { it.observerCount }.thenByDescending { it.bestRssiDbm })
        }

        val opticalFix = synchronized(opticalBearingsList) {
            GeodesyAndMathEngine.triangulateOpticalBearings(opticalBearingsList.toList(), stats.originLat, stats.originLon)
        }

        // Network Sync Step + Multi-Router Bridge + Automatic Optical Fallback
        if (!isSimulationDemoActive) {
            if (transportMode != TransportMode.BLUETOOTH_ONLY) {
                transportManager.broadcastUdpPresence(networkSecret, localNodeId, role)
            }
            if (role == NodeRole.NODE) {
                val hostReached = syncNodeToHost(localNode, localRfList)
                if (!hostReached && transportMode != TransportMode.BLUETOOTH_ONLY) {
                    // Announce to any peer node on our local router subnet so it can bridge/relay to HOST
                    broadcastLocalRouterRelay(localNode, localRfList)
                }
                if (!hostReached && autoOpticalFallbackEnabled &&
                    now - lastHostSyncRxMs > 15_000L &&
                    now - lastAutoFallbackTxMs > 18_000L &&
                    !_uiState.value.isTorchTransmitting
                ) {
                    lastAutoFallbackTxMs = now
                    sendPositionViaMorse(repeatBeacon = false)
                }
            }
        }

        // Passive HTTP JSON uplink to Orange Pi diagnostic dashboard (:5055)
        if (!isSimulationDemoActive && orangePiEnabled && now - lastOrangePiPostMs >= 3200L) {
            lastOrangePiPostMs = now
            postToOrangePi(localNode, localRfList, localIp)
        }

        val banner = when {
            isSimulationDemoActive -> "DEMO 6-Node Scenario Active (4 Perimeter + 2 Stairwell 3D)"
            role == NodeRole.HOST && projectedNodes.size > 1 -> "HOST Mesh Active — ${projectedNodes.size}/6 Phones Linked"
            role == NodeRole.HOST -> "HOST Listening — Waiting for Nodes (${transportBadge})"
            now - lastHostSyncRxMs < 9_000L -> "Linked to HOST (${projectedNodes.size}/6 Phones)"
            relayedPeerNodes.isNotEmpty() || opticalRelayNodes.isNotEmpty() -> "Relay / Optical Mode — ${projectedNodes.size}/6 Active"
            else -> "NODE Searching for HOST via ${transportMode.label}..."
        }

        val currentOptBearings = synchronized(opticalBearingsList) { opticalBearingsList.toList() }

        _uiState.update {
            it.copy(
                localNodeId = localNodeId,
                localDisplayName = localDisplayName,
                role = role,
                placement = placement,
                networkSecret = networkSecret,
                transportMode = transportMode,
                mapDisplayMode = mapDisplayMode,
                rfFilter = rfFilter,
                nodes = projectedNodes,
                surveyStats = stats,
                rfTargets3D = rfTargets,
                opticalBearings = currentOptBearings,
                opticalFix = opticalFix,
                referencePressureHpa = referencePressureHpa,
                isCalibratedZeroAlt = isCalibratedZeroAlt,
                localWifiIp = localIp,
                hotspotSsid = transportManager.hotspotSsid,
                hotspotPass = transportManager.hotspotPass,
                activeTransportLabel = transportBadge,
                statusBanner = banner,
                isGpsAveraging = scanner.isAveragingGps,
                isSimulationDemoActive = isSimulationDemoActive,
                autoOpticalFallbackEnabled = autoOpticalFallbackEnabled,
                opticalNodesReceivedCount = opticalRelayNodes.size,
                relayedNodeCount = relayedPeerNodes.size,
                orangePiEnabled = orangePiEnabled,
                orangePiUrl = orangePiUrl,
                orangePiStatusLabel = orangePiStatusLabel
            )
        }
    }

    private fun postToOrangePi(
        localNode: NodeTelemetry,
        localRfList: List<RfScanObservation>,
        localIp: String
    ) {
        val targetUrl = orangePiUrl.trim()
        if (!targetUrl.startsWith("http://") && !targetUrl.startsWith("https://")) {
            orangePiStatusLabel = "Błędny URL"
            return
        }
        runCatching {
            val payload = JSONObject().apply {
                put("node", localNode.toJson().apply {
                    put("model", Build.MODEL ?: localDisplayName)
                    put("ip", localIp)
                    put("supportsWifiRtt", scanner.supportsWifiRtt)
                })
                val arr = JSONArray()
                localRfList.forEach { arr.put(it.toJson()) }
                put("observations", arr)
            }.toString()

            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2800
                readTimeout = 2800
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            val code = conn.responseCode
            conn.disconnect()
            val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val wifiCnt = localRfList.count { it.isWifi }
            val bleCnt = localRfList.size - wifiCnt
            orangePiStatusLabel = if (code in 200..299) {
                "OK ($t): $wifiCnt Wi-Fi, $bleCnt BLE"
            } else {
                "HTTP $code ($t)"
            }
        }.onFailure { err ->
            val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            orangePiStatusLabel = "Brak połączenia ($t): ${err.javaClass.simpleName}"
        }
    }

    private fun syncNodeToHost(localNode: NodeTelemetry, localRfList: List<RfScanObservation>): Boolean {
        val payload = JSONObject().apply {
            put("type", "TELEMETRY_SYNC")
            put("nodeId", localNodeId)
            put("node", localNode.toJson())

            val relayedArr = JSONArray()
            (relayedPeerNodes.values + opticalRelayNodes.values).take(5).forEach { r ->
                relayedArr.put(r.toJson())
            }
            if (relayedArr.length() > 0) put("relayedNodes", relayedArr)

            val rfArr = JSONArray()
            val mergedRf = (localRfList + allRfObservations.values.flatMap { it.values.filter { ob -> ob.observerNodeId != localNodeId } })
                .sortedByDescending { it.timestampMs }
                .take(35)
            mergedRf.forEach { rfArr.put(it.toJson()) }
            put("rf", rfArr)

            val optArr = JSONArray()
            synchronized(opticalBearingsList) {
                opticalBearingsList.forEach { optArr.put(it.toJson()) }
            }
            put("opticalBearings", optArr)
        }

        var tcpSuccess = false
        if (transportMode != TransportMode.BLUETOOTH_ONLY) {
            val candidates = mutableListOf<String>()
            if (knownHostIp.isNotBlank()) candidates.add(knownHostIp)
            transportManager.discoveredPeerIps.values.map { it.first }.forEach { if (it !in candidates) candidates.add(it) }
            val myIp = transportManager.getLocalWifiIpAddress()
            val parts = myIp.split(".")
            if (parts.size == 4) {
                val gw = "${parts[0]}.${parts[1]}.${parts[2]}.1"
                if (gw !in candidates) candidates.add(gw)
            }
            for (ip in candidates) {
                val reply = transportManager.sendTcpPacket(ip, networkSecret, payload)
                if (reply != null && reply.optString("type") == "MESH_STATE") {
                    knownHostIp = ip
                    applyHostMeshStateResponse(reply)
                    tcpSuccess = true
                    break
                }
            }
        }

        var btSuccess = false
        if (!tcpSuccess && (transportMode == TransportMode.AUTO || transportMode == TransportMode.BLUETOOTH_ONLY)) {
            transportManager.sendRfcommToBonded(networkSecret, payload) { reply ->
                if (reply.optString("type") == "MESH_STATE") {
                    applyHostMeshStateResponse(reply)
                    btSuccess = true
                }
            }
        }
        return tcpSuccess || btSuccess
    }

    private fun broadcastLocalRouterRelay(localNode: NodeTelemetry, localRfList: List<RfScanObservation>) {
        val peerIps = transportManager.discoveredPeerIps.values.map { it.first }.distinct()
        if (peerIps.isEmpty()) return
        val relayPayload = JSONObject().apply {
            put("type", "PEER_RELAY")
            put("nodeId", localNodeId)
            put("node", localNode.toJson())
            val rfArr = JSONArray()
            localRfList.sortedByDescending { it.rssiDbm }.take(20).forEach { rfArr.put(it.toJson()) }
            put("rf", rfArr)
        }
        peerIps.forEach { ip ->
            transportManager.sendTcpPacket(ip, networkSecret, relayPayload)
        }
    }

    // --- User Actions ---

    fun setRole(newRole: NodeRole) {
        if (role == newRole) return
        role = newRole
        prefs.edit().putString(KEY_ROLE, newRole.name).apply()
        peerNodes.clear()
        hostSyncedNodes = emptyList()
        hostSyncedTargets.clear()
        _uiState.update { it.copy(role = newRole) }
        restartMeshAndTransports()
    }

    fun setPlacement(newPlacement: NodeSurveyPlacement) {
        placement = newPlacement
        prefs.edit().putString(KEY_PLACEMENT, newPlacement.name).apply()
        _uiState.update { it.copy(placement = newPlacement) }
    }

    fun setDisplayName(name: String) {
        val clean = name.trim().take(20).ifBlank { "Node" }
        localDisplayName = clean
        prefs.edit().putString(KEY_DISPLAY_NAME, clean).apply()
        _uiState.update { it.copy(localDisplayName = clean) }
    }

    fun setNetworkSecret(secret: String) {
        val clean = secret.trim().take(24).ifBlank { "TRI-MESH-2026" }
        networkSecret = clean
        prefs.edit().putString(KEY_SECRET, clean).apply()
        _uiState.update { it.copy(networkSecret = clean) }
        restartMeshAndTransports()
    }

    fun setOrangePiConfig(enabled: Boolean, url: String) {
        val cleanUrl = url.trim().ifBlank { DEFAULT_OPI_URL }
        orangePiEnabled = enabled
        orangePiUrl = cleanUrl
        lastOrangePiPostMs = 0L
        orangePiStatusLabel = if (enabled) "Zapisano — wysyłanie..." else "Wyłączony"
        prefs.edit()
            .putBoolean(KEY_OPI_ENABLED, enabled)
            .putString(KEY_OPI_URL, cleanUrl)
            .apply()
        _uiState.update {
            it.copy(
                orangePiEnabled = enabled,
                orangePiUrl = cleanUrl,
                orangePiStatusLabel = orangePiStatusLabel
            )
        }
    }

    fun setTransportMode(mode: TransportMode) {
        transportMode = mode
        _uiState.update { it.copy(transportMode = mode) }
        restartMeshAndTransports()
    }

    fun setMapDisplayMode(mode: MapDisplayMode) {
        mapDisplayMode = mode
        _uiState.update { it.copy(mapDisplayMode = mode) }
    }

    fun setRfFilter(filter: RfFilterCategory) {
        rfFilter = filter
        _uiState.update { it.copy(rfFilter = filter) }
    }

    fun setManualZOffset(offsetM: Double, enabled: Boolean) {
        manualZOffsetM = offsetM.coerceIn(-60.0, 120.0)
        useManualZ = enabled
        prefs.edit()
            .putFloat(KEY_MANUAL_Z, manualZOffsetM.toFloat())
            .putBoolean(KEY_USE_MANUAL_Z, enabled)
            .apply()
    }

    fun calibrateZeroAltitudeTogether() {
        val p = if (scanner.hasBarometer && scanner.currentPressureHpa > 100f) {
            scanner.currentPressureHpa
        } else {
            1013.25f
        }
        referencePressureHpa = p
        isCalibratedZeroAlt = true
        manualZOffsetM = 0.0
        useManualZ = false
        prefs.edit()
            .putFloat(KEY_REF_PRESSURE, p)
            .putBoolean(KEY_CALIBRATED_ALT, true)
            .putFloat(KEY_MANUAL_Z, 0f)
            .putBoolean(KEY_USE_MANUAL_Z, false)
            .apply()
        _uiState.update {
            it.copy(
                referencePressureHpa = p,
                isCalibratedZeroAlt = true,
                statusBanner = String.format(Locale.US, "Zero Height calibrated at %.2f hPa", p)
            )
        }
    }

    fun startGpsAveraging() {
        scanner.startGpsAveraging(6000L)
        _uiState.update { it.copy(isGpsAveraging = true, statusBanner = "Averaging GPS samples for 6s...") }
    }

    fun triggerManualRfScan() {
        scanner.triggerWifiAndBtRefresh()
        _uiState.update { it.copy(statusBanner = "Triggered Wi-Fi & Bluetooth RF sweep") }
    }

    fun toggleDemo6NodeScenario() {
        isSimulationDemoActive = !isSimulationDemoActive
        scope.launch { tickUpdateAndSync() }
    }

    fun saveCurrentSurvey(customTitle: String = "") {
        val state = _uiState.value
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val title = customTitle.trim().ifBlank {
            if (state.surveyStats.perimeterNodeCount >= 3) {
                "Parcel ${sdf.format(Date())}"
            } else {
                "Survey ${sdf.format(Date())}"
            }
        }
        val geoJson = buildSurveyGeoJson(state)
        val record = SavedSurveyRecord(
            id = UUID.randomUUID().toString().take(8),
            title = title,
            savedAtMs = System.currentTimeMillis(),
            nodeCount = state.nodes.size,
            perimeterM = state.surveyStats.perimeterM,
            areaSqM = state.surveyStats.areaSqM,
            elevationSpanM = state.surveyStats.elevationSpanM,
            rfTargetCount = state.rfTargets3D.size,
            geoJsonPreview = geoJson
        )
        savedSurveysList = (listOf(record) + savedSurveysList).take(30)
        prefs.edit().putString(KEY_SAVED_SURVEYS, SavedSurveyRecord.listToJsonArray(savedSurveysList)).apply()
        _uiState.update { it.copy(savedSurveys = savedSurveysList, statusBanner = "Saved survey: $title") }
    }

    fun deleteSavedSurvey(id: String) {
        savedSurveysList = savedSurveysList.filterNot { it.id == id }
        prefs.edit().putString(KEY_SAVED_SURVEYS, SavedSurveyRecord.listToJsonArray(savedSurveysList)).apply()
        _uiState.update { it.copy(savedSurveys = savedSurveysList) }
    }

    // --- Optical Morse TX & Camera Bearing RX ---

    fun startMorseTx(message: String, repeatBeacon: Boolean) {
        opticalEngine.startMorseTransmission(message, ditMs = 160L, repeatBeacon = repeatBeacon) { active, label ->
            _uiState.update {
                it.copy(
                    isTorchTransmitting = active,
                    isBeaconModeActive = active && repeatBeacon,
                    txProgressLabel = label
                )
            }
        }
    }

    fun stopMorseTx() {
        opticalEngine.stopTransmission { active, label ->
            _uiState.update {
                it.copy(
                    isTorchTransmitting = active,
                    isBeaconModeActive = false,
                    txProgressLabel = label
                )
            }
        }
    }

    fun sendPositionViaMorse(repeatBeacon: Boolean = false) {
        val local = _uiState.value.nodes.firstOrNull { it.isLocal }
        val lat = if (scanner.hasValidGps) scanner.currentLat else (local?.lat ?: 50.0647)
        val lon = if (scanner.hasValidGps) scanner.currentLon else (local?.lon ?: 19.9450)
        val z = local?.effectiveZ ?: 0.0
        val packet = OpticalMorseAndFlashEngine.formatPositionMorsePacket(localDisplayName, lat, lon, z)
        startMorseTx(packet, repeatBeacon = repeatBeacon)
    }

    fun setAutoOpticalFallback(enabled: Boolean) {
        autoOpticalFallbackEnabled = enabled
        _uiState.update {
            it.copy(
                autoOpticalFallbackEnabled = enabled,
                statusBanner = if (enabled) "Auto Optical Morse Fallback armed (triggers if Host link lost)" else "Auto Optical Morse Fallback off"
            )
        }
    }

    fun updateOpticalRxFrame(image: ImageProxy) {
        if (!initialized) return
        val threshold = _uiState.value.rxThresholdNorm
        val res = opticalEngine.analyzeCameraFrame(
            image = image,
            compassAzimuthDeg = scanner.currentAzimuthDeg,
            thresholdNorm = threshold
        )
        val decodedPos = OpticalMorseAndFlashEngine.parsePositionMorsePacket(res.decodedText)
        if (decodedPos != null) {
            val pktKey = "${decodedPos.label}:${decodedPos.lat}:${decodedPos.lon}:${decodedPos.zMeters}"
            if (pktKey != lastOpticalPacketKey) {
                lastOpticalPacketKey = pktKey
                val optNodeId = "OPT-${decodedPos.label}"
                opticalRelayNodes[optNodeId] = NodeTelemetry(
                    nodeId = optNodeId,
                    displayName = "${decodedPos.label} (Opt)",
                    role = NodeRole.NODE,
                    placement = NodeSurveyPlacement.PERIMETER,
                    lat = decodedPos.lat,
                    lon = decodedPos.lon,
                    hasValidGps = true,
                    gpsAccuracyM = 3.0f,
                    manualZOffsetM = decodedPos.zMeters,
                    useManualZ = true,
                    transportLabel = "Optical Morse",
                    lastSeenMs = System.currentTimeMillis(),
                    isLocal = false,
                    isOnline = true
                )
            }
        }
        _uiState.update {
            it.copy(
                rxLuminanceNorm = res.peakLuminanceNorm,
                rxHotspotDetected = res.hotspotDetected,
                rxHotspotXNorm = res.hotspotXNorm,
                rxHotspotYNorm = res.hotspotYNorm,
                rxOpticalBearingDeg = res.opticalBearingDeg,
                rxDecodedMorse = res.decodedText,
                rxPulsePatternDebug = res.currentSymbolBuffer,
                opticalNodesReceivedCount = opticalRelayNodes.size
            )
        }
    }

    fun setRxThreshold(value: Float) {
        _uiState.update { it.copy(rxThresholdNorm = value.coerceIn(0.45f, 0.96f)) }
    }

    fun clearOpticalRx() {
        opticalEngine.clearRxBuffer()
        lastOpticalPacketKey = ""
        _uiState.update { it.copy(rxDecodedMorse = "", rxPulsePatternDebug = "") }
    }

    fun recordOpticalBearingLock() {
        val state = _uiState.value
        val localNode = state.nodes.firstOrNull { it.isLocal }
        val bearingDeg = if (state.rxHotspotDetected) state.rxOpticalBearingDeg.toDouble() else scanner.currentAzimuthDeg.toDouble()
        val measurement = OpticalBearingMeasurement(
            observerNodeId = localNodeId,
            observerLabel = localDisplayName,
            observerX = localNode?.localX ?: 0.0,
            observerY = localNode?.localY ?: 0.0,
            azimuthDeg = bearingDeg,
            elevationDeg = scanner.currentPitchDeg.toDouble()
        )
        synchronized(opticalBearingsList) {
            opticalBearingsList.removeAll { it.observerNodeId == localNodeId }
            opticalBearingsList.add(measurement)
        }
        val fix = synchronized(opticalBearingsList) {
            GeodesyAndMathEngine.triangulateOpticalBearings(
                opticalBearingsList.toList(),
                state.surveyStats.originLat,
                state.surveyStats.originLon
            )
        }
        _uiState.update {
            it.copy(
                opticalBearings = synchronized(opticalBearingsList) { opticalBearingsList.toList() },
                opticalFix = fix,
                statusBanner = String.format(Locale.US, "Locked optical bearing %.1f°", bearingDeg)
            )
        }
    }

    fun addDemoPartnerOpticalBearing() {
        val state = _uiState.value
        val partner = state.nodes.firstOrNull { !it.isLocal } ?: NodeTelemetry(
            nodeId = "OPT-PARTNER",
            displayName = "Partner-2",
            localX = 42.0,
            localY = 4.0
        )
        val targetX = 24.0
        val targetY = 38.0
        val az = (Math.toDegrees(kotlin.math.atan2(targetX - partner.localX, targetY - partner.localY)) + 360.0) % 360.0
        val measurement = OpticalBearingMeasurement(
            observerNodeId = partner.nodeId,
            observerLabel = partner.displayName,
            observerX = partner.localX,
            observerY = partner.localY,
            azimuthDeg = az,
            elevationDeg = 2.0
        )
        synchronized(opticalBearingsList) {
            opticalBearingsList.removeAll { it.observerNodeId == partner.nodeId }
            opticalBearingsList.add(measurement)
        }
        val fix = synchronized(opticalBearingsList) {
            GeodesyAndMathEngine.triangulateOpticalBearings(
                opticalBearingsList.toList(),
                state.surveyStats.originLat,
                state.surveyStats.originLon
            )
        }
        _uiState.update {
            it.copy(
                opticalBearings = synchronized(opticalBearingsList) { opticalBearingsList.toList() },
                opticalFix = fix
            )
        }
    }

    fun clearOpticalBearings() {
        synchronized(opticalBearingsList) { opticalBearingsList.clear() }
        _uiState.update { it.copy(opticalBearings = emptyList(), opticalFix = null) }
    }

    // --- GeoJSON Export ---

    private fun buildSurveyGeoJson(state: TriangulatorUiState): String {
        val features = JSONArray()
        val byId = state.nodes.associateBy { it.nodeId }
        val ordered = state.surveyStats.orderedPerimeterIds.mapNotNull { byId[it] }

        if (ordered.size >= 3) {
            val ring = JSONArray()
            ordered.forEach { n ->
                val (lat, lon) = GeodesyAndMathEngine.localMetersToLatLon(
                    n.localX, n.localY, state.surveyStats.originLat, state.surveyStats.originLon
                )
                ring.put(JSONArray().put(lon).put(lat))
            }
            val first = ordered.first()
            val (fLat, fLon) = GeodesyAndMathEngine.localMetersToLatLon(
                first.localX, first.localY, state.surveyStats.originLat, state.surveyStats.originLon
            )
            ring.put(JSONArray().put(fLon).put(fLat))
            features.put(
                JSONObject().apply {
                    put("type", "Feature")
                    put("properties", JSONObject().apply {
                        put("kind", "parcel_polygon")
                        put("area_sqm", state.surveyStats.areaSqM)
                        put("perimeter_m", state.surveyStats.perimeterM)
                    })
                    put("geometry", JSONObject().apply {
                        put("type", "Polygon")
                        put("coordinates", JSONArray().put(ring))
                    })
                }
            )
        }

        state.nodes.forEach { n ->
            val (lat, lon) = GeodesyAndMathEngine.localMetersToLatLon(
                n.localX, n.localY, state.surveyStats.originLat, state.surveyStats.originLon
            )
            features.put(
                JSONObject().apply {
                    put("type", "Feature")
                    put("properties", JSONObject().apply {
                        put("kind", "mesh_node")
                        put("name", n.displayName)
                        put("role", n.role.name)
                        put("placement", n.placement.name)
                        put("z_m", n.effectiveZ)
                    })
                    put("geometry", JSONObject().apply {
                        put("type", "Point")
                        put("coordinates", JSONArray().put(lon).put(lat).put(n.effectiveZ))
                    })
                }
            )
        }

        state.rfTargets3D.take(30).forEach { t ->
            features.put(
                JSONObject().apply {
                    put("type", "Feature")
                    put("properties", JSONObject().apply {
                        put("kind", "rf_target")
                        put("name", t.displayName)
                        put("mac", t.macAddress)
                        put("type", t.type.label)
                        put("security", t.securityProtocol)
                        put("rssi", t.bestRssiDbm)
                        put("z_m", t.estimatedZ)
                    })
                    put("geometry", JSONObject().apply {
                        put("type", "Point")
                        put("coordinates", JSONArray().put(t.estimatedLon).put(t.estimatedLat).put(t.estimatedZ))
                    })
                }
            )
        }

        return JSONObject().apply {
            put("type", "FeatureCollection")
            put("features", features)
        }.toString(2)
    }

    // --- 6-Node Indoor / Demo Scenario (4 Perimeter Corners + 2 Stairwell 3D Height/Depression Nodes) ---

    private fun buildDemo6Nodes(localNode: NodeTelemetry, now: Long): List<NodeTelemetry> {
        val baseLat = if (localNode.hasValidGps) localNode.lat else 50.0647
        val baseLon = if (localNode.hasValidGps) localNode.lon else 19.9450

        fun mkNode(
            id: String,
            name: String,
            slot: Int,
            r: NodeRole,
            pl: NodeSurveyPlacement,
            dx: Double,
            dy: Double,
            dz: Double,
            transport: String
        ): NodeTelemetry {
            val (lat, lon) = GeodesyAndMathEngine.localMetersToLatLon(dx, dy, baseLat, baseLon)
            return NodeTelemetry(
                nodeId = id,
                displayName = name,
                slotIndex = slot,
                role = r,
                placement = pl,
                lat = lat,
                lon = lon,
                hasValidGps = true,
                gpsAccuracyM = 1.8f,
                hasBarometer = true,
                pressureHpa = referencePressureHpa - (dz.toFloat() * 0.12f),
                relativeAltM = dz,
                manualZOffsetM = dz,
                useManualZ = true,
                azimuthDeg = ((slot * 55) % 360).toFloat(),
                batteryPct = 95 - slot * 6,
                transportLabel = transport,
                lastSeenMs = now,
                isLocal = id == localNode.nodeId,
                isOnline = true
            )
        }

        return listOf(
            mkNode(localNode.nodeId, "${localNode.displayName} (Host)", 1, NodeRole.HOST, NodeSurveyPlacement.PERIMETER, 0.0, 0.0, 0.0, "Host Hotspot"),
            mkNode("DEMO-N2", "Node-2 (East)", 2, NodeRole.NODE, NodeSurveyPlacement.PERIMETER, 42.0, 3.0, 0.2, "Wi-Fi 5G"),
            mkNode("DEMO-N3", "Node-3 (NE)", 3, NodeRole.NODE, NodeSurveyPlacement.PERIMETER, 45.0, 34.0, 0.6, "Wi-Fi"),
            mkNode("DEMO-N4", "Node-4 (North)", 4, NodeRole.NODE, NodeSurveyPlacement.PERIMETER, 4.0, 31.0, -0.3, "Wi-Fi"),
            mkNode("DEMO-N5", "Stairwell +2F", 5, NodeRole.NODE, NodeSurveyPlacement.ELEVATION_3D, 18.0, 14.0, 6.4, "BLE/Wi-Fi"),
            mkNode("DEMO-N6", "Basement -1F", 6, NodeRole.NODE, NodeSurveyPlacement.ELEVATION_3D, 22.0, 18.0, -3.1, "BT RFCOMM")
        )
    }

    private fun buildDemoRfTargets3D(
        nodes: List<NodeTelemetry>,
        originLat: Double,
        originLon: Double,
        now: Long
    ): List<TriangulatedTarget3D> {
        data class Spec(
            val key: String,
            val name: String,
            val mac: String,
            val vendor: String,
            val type: RfTargetType,
            val isWifi: Boolean,
            val sec: String,
            val band: String,
            val ch: Int,
            val tx: Int,
            val x: Double,
            val y: Double,
            val z: Double,
            val rtt: Boolean
        )

        val specs = listOf(
            Spec("WIFI:FC:EC:DA:41:20:11", "Office_Ubiquiti_5G", "FC:EC:DA:41:20:11", "Ubiquiti", RfTargetType.WIFI_ROUTER, true, "WPA3-SAE / PMF", "5 GHz", 44, -36, 19.5, 16.0, 6.2, true),
            Spec("WIFI:50:C7:BF:88:12:04", "TP-Link_Klatka_24G", "50:C7:BF:88:12:04", "TP-Link", RfTargetType.WIFI_ROUTER, true, "WPA2 / WPS", "2.4 GHz", 6, -38, 24.0, 19.0, 3.1, false),
            Spec("BLE:00:0C:78:9A:33:10", "SKODA_INFOTAINMENT", "00:0C:78:9A:33:10", "Harman / VW", RfTargetType.CAR_SYSTEM, false, "BR/EDR SSP", "BT Classic", 0, -54, 34.0, 8.0, -2.8, false),
            Spec("BLE:24:F5:AA:7C:19:4E", "Galaxy S24 Ultra", "24:F5:AA:7C:19:4E", "Samsung", RfTargetType.PHONE_DEVICE, false, "BLE / GATT", "BLE 2.4GHz", 37, -58, 14.0, 22.0, 0.3, false),
            Spec("BLE:A8:7C:01:55:B2:90", "Galaxy Watch6", "A8:7C:01:55:B2:90", "Samsung", RfTargetType.WEARABLE, false, "BLE / GATT", "BLE 2.4GHz", 38, -62, 15.0, 21.0, 1.1, false),
            Spec("WIFI:3C:22:FB:19:44:A2", "iPhone_15_Hotspot", "3C:22:FB:19:44:A2", "Apple", RfTargetType.PHONE_DEVICE, true, "WPA3-SAE", "5 GHz", 149, -40, 29.0, 26.0, 0.4, false),
            Spec("BLE:24:0A:C4:11:09:FE", "SmartMeter_Piwnica", "24:0A:C4:11:09:FE", "Espressif IoT", RfTargetType.IOT_BEACON, false, "BLE Beacon", "BLE 2.4GHz", 39, -59, 21.0, 17.5, -3.2, false)
        )

        val nodeMap = nodes.associateBy { it.nodeId }
        return specs.mapNotNull { s ->
            val obs = nodes.map { n ->
                val dx = n.localX - s.x
                val dy = n.localY - s.y
                val dz = n.effectiveZ - s.z
                val d = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.6)
                val pathN = if (s.isWifi) 2.75 else 2.45
                val rssi = (s.tx - 10.0 * pathN * kotlin.math.log10(d)).toInt().coerceIn(-98, -28)
                RfScanObservation(
                    targetKey = s.key,
                    displayName = s.name,
                    macAddress = s.mac,
                    vendor = s.vendor,
                    type = s.type,
                    isWifi = s.isWifi,
                    rssiDbm = rssi,
                    txPowerDbm = s.tx,
                    frequencyMhz = if (s.ch > 14) 5220 else 2437,
                    channel = s.ch,
                    bandLabel = s.band,
                    securityProtocol = s.sec,
                    rawCapabilities = s.sec,
                    supportsRtt = s.rtt,
                    observerNodeId = n.nodeId,
                    observerX = n.localX,
                    observerY = n.localY,
                    observerZ = n.effectiveZ,
                    timestampMs = now
                )
            }
            GeodesyAndMathEngine.estimateTargetPosition3D(obs, nodeMap, originLat, originLon)
        }.sortedByDescending { it.bestRssiDbm }
    }
}
