package com.example.droidtriangulator

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class NodeRole(val label: String) {
    HOST("HOST"),
    NODE("NODE")
}

enum class NodeSurveyPlacement(val label: String) {
    PERIMETER("Perimeter"),
    ELEVATION_3D("3D / Stairwell")
}

enum class TransportMode(val label: String) {
    AUTO("Auto Cascade"),
    ROUTER_WIFI("Router Wi-Fi"),
    HOST_HOTSPOT("Host Hotspot"),
    BLUETOOTH_ONLY("Bluetooth Only")
}

enum class MapDisplayMode(val label: String) {
    OSM_MAPLIBRE("OpenStreetMap"),
    TACTICAL_GRID("Offline Grid")
}

enum class RfTargetType(val label: String) {
    WIFI_ROUTER("Wi-Fi AP"),
    PHONE_DEVICE("Phone"),
    CAR_SYSTEM("Car System"),
    WEARABLE("Wear OS / Watch"),
    IOT_BEACON("IoT / Beacon"),
    UNKNOWN("RF Device")
}

enum class RfFilterCategory(val label: String) {
    ALL("All"),
    WIFI("Wi-Fi"),
    BLE("Bluetooth"),
    CARS("Cars"),
    PHONES("Phones"),
    WEARABLES("Wearables"),
    LOCKED_3D("3D Located")
}

data class NodeTelemetry(
    val nodeId: String,
    val displayName: String,
    val slotIndex: Int = 1,
    val role: NodeRole = NodeRole.NODE,
    val placement: NodeSurveyPlacement = NodeSurveyPlacement.PERIMETER,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val hasValidGps: Boolean = false,
    val gpsAccuracyM: Float = 999f,
    val altGpsM: Double = 0.0,
    val pressureHpa: Float = 0f,
    val hasBarometer: Boolean = false,
    val relativeAltM: Double = 0.0,
    val manualZOffsetM: Double = 0.0,
    val useManualZ: Boolean = false,
    val azimuthDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val batteryPct: Int = 100,
    val transportLabel: String = "Local",
    val lastSeenMs: Long = System.currentTimeMillis(),
    val isLocal: Boolean = false,
    val isOnline: Boolean = true,
    val isGpsAveraging: Boolean = false,
    val localX: Double = 0.0,
    val localY: Double = 0.0,
    val effectiveZ: Double = 0.0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("nodeId", nodeId)
        put("displayName", displayName)
        put("slotIndex", slotIndex)
        put("role", role.name)
        put("placement", placement.name)
        put("lat", lat)
        put("lon", lon)
        put("hasValidGps", hasValidGps)
        put("gpsAccuracyM", gpsAccuracyM.toDouble())
        put("altGpsM", altGpsM)
        put("pressureHpa", pressureHpa.toDouble())
        put("hasBarometer", hasBarometer)
        put("relativeAltM", relativeAltM)
        put("manualZOffsetM", manualZOffsetM)
        put("useManualZ", useManualZ)
        put("azimuthDeg", azimuthDeg.toDouble())
        put("pitchDeg", pitchDeg.toDouble())
        put("batteryPct", batteryPct)
        put("transportLabel", transportLabel)
        put("lastSeenMs", lastSeenMs)
        put("isGpsAveraging", isGpsAveraging)
        put("localX", localX)
        put("localY", localY)
        put("effectiveZ", effectiveZ)
    }

    companion object {
        fun fromJson(obj: JSONObject, isLocal: Boolean = false): NodeTelemetry = NodeTelemetry(
            nodeId = obj.optString("nodeId"),
            displayName = obj.optString("displayName", "Node"),
            slotIndex = obj.optInt("slotIndex", 1),
            role = runCatching { NodeRole.valueOf(obj.optString("role", "NODE")) }.getOrDefault(NodeRole.NODE),
            placement = runCatching { NodeSurveyPlacement.valueOf(obj.optString("placement", "PERIMETER")) }.getOrDefault(NodeSurveyPlacement.PERIMETER),
            lat = obj.optDouble("lat", 0.0),
            lon = obj.optDouble("lon", 0.0),
            hasValidGps = obj.optBoolean("hasValidGps", false),
            gpsAccuracyM = obj.optDouble("gpsAccuracyM", 999.0).toFloat(),
            altGpsM = obj.optDouble("altGpsM", 0.0),
            pressureHpa = obj.optDouble("pressureHpa", 0.0).toFloat(),
            hasBarometer = obj.optBoolean("hasBarometer", false),
            relativeAltM = obj.optDouble("relativeAltM", 0.0),
            manualZOffsetM = obj.optDouble("manualZOffsetM", 0.0),
            useManualZ = obj.optBoolean("useManualZ", false),
            azimuthDeg = obj.optDouble("azimuthDeg", 0.0).toFloat(),
            pitchDeg = obj.optDouble("pitchDeg", 0.0).toFloat(),
            batteryPct = obj.optInt("batteryPct", 100),
            transportLabel = obj.optString("transportLabel", "Mesh"),
            lastSeenMs = obj.optLong("lastSeenMs", System.currentTimeMillis()),
            isLocal = isLocal,
            isOnline = true,
            isGpsAveraging = obj.optBoolean("isGpsAveraging", false),
            localX = obj.optDouble("localX", 0.0),
            localY = obj.optDouble("localY", 0.0),
            effectiveZ = obj.optDouble("effectiveZ", 0.0)
        )
    }
}

data class EdgeMeasurement(
    val fromNodeId: String,
    val fromLabel: String,
    val toNodeId: String,
    val toLabel: String,
    val distance2dM: Double,
    val distance3dM: Double,
    val deltaHeightM: Double,
    val bearingDeg: Double
)

data class SurveyStats(
    val activeNodeCount: Int = 0,
    val perimeterNodeCount: Int = 0,
    val elevationNodeCount: Int = 0,
    val originLat: Double = 50.0647,
    val originLon: Double = 19.9450,
    val hasOrigin: Boolean = false,
    val orderedPerimeterIds: List<String> = emptyList(),
    val edges: List<EdgeMeasurement> = emptyList(),
    val allPairLinks: List<EdgeMeasurement> = emptyList(),
    val perimeterM: Double = 0.0,
    val areaSqM: Double = 0.0,
    val areaAres: Double = 0.0,
    val areaHectares: Double = 0.0,
    val minZ: Double = 0.0,
    val maxZ: Double = 0.0,
    val elevationSpanM: Double = 0.0
)

data class RfScanObservation(
    val targetKey: String,
    val displayName: String,
    val macAddress: String,
    val vendor: String,
    val type: RfTargetType,
    val isWifi: Boolean,
    val rssiDbm: Int,
    val txPowerDbm: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val bandLabel: String,
    val securityProtocol: String,
    val rawCapabilities: String,
    val supportsRtt: Boolean,
    val observerNodeId: String,
    val observerX: Double,
    val observerY: Double,
    val observerZ: Double,
    val timestampMs: Long,
    val wifiStandard: String = "",
    val channelWidth: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("targetKey", targetKey)
        put("displayName", displayName)
        put("macAddress", macAddress)
        put("vendor", vendor)
        put("type", type.name)
        put("isWifi", isWifi)
        put("rssiDbm", rssiDbm)
        put("txPowerDbm", txPowerDbm)
        put("frequencyMhz", frequencyMhz)
        put("channel", channel)
        put("bandLabel", bandLabel)
        put("securityProtocol", securityProtocol)
        put("rawCapabilities", rawCapabilities)
        put("supportsRtt", supportsRtt)
        put("observerNodeId", observerNodeId)
        put("observerX", observerX)
        put("observerY", observerY)
        put("observerZ", observerZ)
        put("timestampMs", timestampMs)
        put("wifiStandard", wifiStandard)
        put("channelWidth", channelWidth)
    }

    companion object {
        fun fromJson(obj: JSONObject): RfScanObservation = RfScanObservation(
            targetKey = obj.optString("targetKey"),
            displayName = obj.optString("displayName", "Unknown"),
            macAddress = obj.optString("macAddress"),
            vendor = obj.optString("vendor", "Unknown"),
            type = runCatching { RfTargetType.valueOf(obj.optString("type", "UNKNOWN")) }.getOrDefault(RfTargetType.UNKNOWN),
            isWifi = obj.optBoolean("isWifi", false),
            rssiDbm = obj.optInt("rssiDbm", -90),
            txPowerDbm = obj.optInt("txPowerDbm", if (obj.optBoolean("isWifi", false)) -40 else -59),
            frequencyMhz = obj.optInt("frequencyMhz", 0),
            channel = obj.optInt("channel", 0),
            bandLabel = obj.optString("bandLabel", ""),
            securityProtocol = obj.optString("securityProtocol", ""),
            rawCapabilities = obj.optString("rawCapabilities", ""),
            supportsRtt = obj.optBoolean("supportsRtt", false),
            observerNodeId = obj.optString("observerNodeId"),
            observerX = obj.optDouble("observerX", 0.0),
            observerY = obj.optDouble("observerY", 0.0),
            observerZ = obj.optDouble("observerZ", 0.0),
            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
            wifiStandard = obj.optString("wifiStandard", ""),
            channelWidth = obj.optString("channelWidth", "")
        )
    }
}

data class TriangulatedTarget3D(
    val targetKey: String,
    val displayName: String,
    val macAddress: String,
    val vendor: String,
    val type: RfTargetType,
    val isWifi: Boolean,
    val securityProtocol: String,
    val bandChannelLabel: String,
    val supportsRtt: Boolean,
    val bestRssiDbm: Int,
    val estimatedX: Double,
    val estimatedY: Double,
    val estimatedZ: Double,
    val estimatedLat: Double,
    val estimatedLon: Double,
    val distanceFromOriginM: Double,
    val observerCount: Int,
    val has3dVerticalSpread: Boolean,
    val confidencePct: Int,
    val rssiByNode: Map<String, Int>,
    val lastSeenMs: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("targetKey", targetKey)
        put("displayName", displayName)
        put("macAddress", macAddress)
        put("vendor", vendor)
        put("type", type.name)
        put("isWifi", isWifi)
        put("securityProtocol", securityProtocol)
        put("bandChannelLabel", bandChannelLabel)
        put("supportsRtt", supportsRtt)
        put("bestRssiDbm", bestRssiDbm)
        put("estimatedX", estimatedX)
        put("estimatedY", estimatedY)
        put("estimatedZ", estimatedZ)
        put("estimatedLat", estimatedLat)
        put("estimatedLon", estimatedLon)
        put("distanceFromOriginM", distanceFromOriginM)
        put("observerCount", observerCount)
        put("has3dVerticalSpread", has3dVerticalSpread)
        put("confidencePct", confidencePct)
        put("lastSeenMs", lastSeenMs)
        val rssiObj = JSONObject()
        rssiByNode.forEach { (k, v) -> rssiObj.put(k, v) }
        put("rssiByNode", rssiObj)
    }

    companion object {
        fun fromJson(obj: JSONObject): TriangulatedTarget3D {
            val rssiMap = mutableMapOf<String, Int>()
            val rssiObj = obj.optJSONObject("rssiByNode")
            if (rssiObj != null) {
                val keys = rssiObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    rssiMap[k] = rssiObj.optInt(k, -90)
                }
            }
            return TriangulatedTarget3D(
                targetKey = obj.optString("targetKey"),
                displayName = obj.optString("displayName", "Unknown"),
                macAddress = obj.optString("macAddress"),
                vendor = obj.optString("vendor", "Unknown"),
                type = runCatching { RfTargetType.valueOf(obj.optString("type", "UNKNOWN")) }.getOrDefault(RfTargetType.UNKNOWN),
                isWifi = obj.optBoolean("isWifi", false),
                securityProtocol = obj.optString("securityProtocol", ""),
                bandChannelLabel = obj.optString("bandChannelLabel", ""),
                supportsRtt = obj.optBoolean("supportsRtt", false),
                bestRssiDbm = obj.optInt("bestRssiDbm", -90),
                estimatedX = obj.optDouble("estimatedX", 0.0),
                estimatedY = obj.optDouble("estimatedY", 0.0),
                estimatedZ = obj.optDouble("estimatedZ", 0.0),
                estimatedLat = obj.optDouble("estimatedLat", 0.0),
                estimatedLon = obj.optDouble("estimatedLon", 0.0),
                distanceFromOriginM = obj.optDouble("distanceFromOriginM", 0.0),
                observerCount = obj.optInt("observerCount", 1),
                has3dVerticalSpread = obj.optBoolean("has3dVerticalSpread", false),
                confidencePct = obj.optInt("confidencePct", 0),
                rssiByNode = rssiMap,
                lastSeenMs = obj.optLong("lastSeenMs", System.currentTimeMillis())
            )
        }
    }
}

data class OpticalBearingMeasurement(
    val observerNodeId: String,
    val observerLabel: String,
    val observerX: Double,
    val observerY: Double,
    val azimuthDeg: Double,
    val elevationDeg: Double,
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("observerNodeId", observerNodeId)
        put("observerLabel", observerLabel)
        put("observerX", observerX)
        put("observerY", observerY)
        put("azimuthDeg", azimuthDeg)
        put("elevationDeg", elevationDeg)
        put("timestampMs", timestampMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): OpticalBearingMeasurement = OpticalBearingMeasurement(
            observerNodeId = obj.optString("observerNodeId"),
            observerLabel = obj.optString("observerLabel", "Node"),
            observerX = obj.optDouble("observerX", 0.0),
            observerY = obj.optDouble("observerY", 0.0),
            azimuthDeg = obj.optDouble("azimuthDeg", 0.0),
            elevationDeg = obj.optDouble("elevationDeg", 0.0),
            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
        )
    }
}

data class OpticalTriangulationFix(
    val x: Double,
    val y: Double,
    val lat: Double,
    val lon: Double,
    val distanceFromOriginM: Double,
    val rayAngleDeg: Double
)

data class SavedSurveyRecord(
    val id: String,
    val title: String,
    val savedAtMs: Long,
    val nodeCount: Int,
    val perimeterM: Double,
    val areaSqM: Double,
    val elevationSpanM: Double,
    val rfTargetCount: Int,
    val geoJsonPreview: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("savedAtMs", savedAtMs)
        put("nodeCount", nodeCount)
        put("perimeterM", perimeterM)
        put("areaSqM", areaSqM)
        put("elevationSpanM", elevationSpanM)
        put("rfTargetCount", rfTargetCount)
        put("geoJsonPreview", geoJsonPreview)
    }

    companion object {
        fun fromJson(obj: JSONObject): SavedSurveyRecord = SavedSurveyRecord(
            id = obj.optString("id"),
            title = obj.optString("title", "Survey"),
            savedAtMs = obj.optLong("savedAtMs", 0L),
            nodeCount = obj.optInt("nodeCount", 0),
            perimeterM = obj.optDouble("perimeterM", 0.0),
            areaSqM = obj.optDouble("areaSqM", 0.0),
            elevationSpanM = obj.optDouble("elevationSpanM", 0.0),
            rfTargetCount = obj.optInt("rfTargetCount", 0),
            geoJsonPreview = obj.optString("geoJsonPreview", "")
        )

        fun listToJsonArray(items: List<SavedSurveyRecord>): String {
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJsonArray(raw: String): List<SavedSurveyRecord> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                List(arr.length()) { i -> fromJson(arr.getJSONObject(i)) }
            }.getOrDefault(emptyList())
        }
    }
}

data class TriangulatorUiState(
    val localNodeId: String = "",
    val localDisplayName: String = "Node-1",
    val role: NodeRole = NodeRole.HOST,
    val placement: NodeSurveyPlacement = NodeSurveyPlacement.PERIMETER,
    val networkSecret: String = "TRI-MESH-2026",
    val transportMode: TransportMode = TransportMode.AUTO,
    val mapDisplayMode: MapDisplayMode = MapDisplayMode.OSM_MAPLIBRE,
    val rfFilter: RfFilterCategory = RfFilterCategory.ALL,
    val nodes: List<NodeTelemetry> = emptyList(),
    val surveyStats: SurveyStats = SurveyStats(),
    val rfTargets3D: List<TriangulatedTarget3D> = emptyList(),
    val opticalBearings: List<OpticalBearingMeasurement> = emptyList(),
    val opticalFix: OpticalTriangulationFix? = null,
    val savedSurveys: List<SavedSurveyRecord> = emptyList(),
    val referencePressureHpa: Float = 1013.25f,
    val isCalibratedZeroAlt: Boolean = false,
    val localWifiIp: String = "",
    val hotspotSsid: String = "",
    val hotspotPass: String = "",
    val activeTransportLabel: String = "Standby",
    val statusBanner: String = "Initializing DroidTriangulator...",
    val isRfScanning: Boolean = true,
    val isGpsAveraging: Boolean = false,
    val isSimulationDemoActive: Boolean = false,
    // Optical Morse TX / RX state
    val isTorchTransmitting: Boolean = false,
    val isBeaconModeActive: Boolean = false,
    val txProgressLabel: String = "",
    val rxLuminanceNorm: Float = 0f,
    val rxThresholdNorm: Float = 0.72f,
    val rxHotspotDetected: Boolean = false,
    val rxHotspotXNorm: Float = 0.5f,
    val rxHotspotYNorm: Float = 0.5f,
    val rxOpticalBearingDeg: Float = 0f,
    val rxDecodedMorse: String = "",
    val rxPulsePatternDebug: String = "",
    val autoOpticalFallbackEnabled: Boolean = false,
    val opticalNodesReceivedCount: Int = 0,
    val relayedNodeCount: Int = 0,
    val orangePiEnabled: Boolean = true,
    val orangePiUrl: String = "http://192.168.1.50:5055/api/ingest",
    val orangePiStatusLabel: String = "Oczekiwanie na skan..."
)

fun formatMeters(m: Double): String = when {
    m >= 1000.0 -> String.format(Locale.US, "%.2f km", m / 1000.0)
    else -> String.format(Locale.US, "%.2f m", m)
}

fun formatArea(areaSqM: Double): String = when {
    areaSqM >= 10_000.0 -> String.format(Locale.US, "%.3f ha (%.0f m²)", areaSqM / 10_000.0, areaSqM)
    areaSqM >= 100.0 -> String.format(Locale.US, "%.1f m² (%.2f a)", areaSqM, areaSqM / 100.0)
    else -> String.format(Locale.US, "%.2f m²", areaSqM)
}
