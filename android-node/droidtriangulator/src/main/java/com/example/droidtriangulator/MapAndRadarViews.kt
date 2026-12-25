package com.example.droidtriangulator

import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val SRC_PARCEL = "tri-parcel-src"
private const val SRC_LINKS = "tri-links-src"
private const val SRC_NODES = "tri-nodes-src"
private const val SRC_RF = "tri-rf-src"
private const val SRC_OPTICAL = "tri-opt-src"

private const val OPEN_FREE_MAP_STYLE = "https://tiles.openfreemap.org/styles/liberty"

fun targetTypeColor(type: RfTargetType): Color = when (type) {
    RfTargetType.WIFI_ROUTER -> Color(0xFF38BDF8)   // Sky Blue
    RfTargetType.PHONE_DEVICE -> Color(0xFFA855F7)  // Purple
    RfTargetType.CAR_SYSTEM -> Color(0xFFF97316)    // Orange
    RfTargetType.WEARABLE -> Color(0xFF10B981)      // Emerald
    RfTargetType.IOT_BEACON -> Color(0xFFEAB308)    // Amber
    RfTargetType.UNKNOWN -> Color(0xFF94A3B8)       // Slate
}

fun targetTypeHex(type: RfTargetType): String = when (type) {
    RfTargetType.WIFI_ROUTER -> "#38BDF8"
    RfTargetType.PHONE_DEVICE -> "#A855F7"
    RfTargetType.CAR_SYSTEM -> "#F97316"
    RfTargetType.WEARABLE -> "#10B981"
    RfTargetType.IOT_BEACON -> "#EAB308"
    RfTargetType.UNKNOWN -> "#94A3B8"
}

@Composable
fun OsmMapLibreView(
    state: TriangulatorUiState,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    onSwitchToOfflineGrid: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember { MapLibre.getInstance(context.applicationContext) }

    var mapLibreRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleLoaded by remember { mutableStateOf(false) }
    var tileLoadError by remember { mutableStateOf(false) }
    var didInitialCameraFit by remember { mutableStateOf(false) }

    val mapView = remember {
        MapView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            onCreate(null)
            addOnDidFailLoadingMapListener {
                tileLoadError = true
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    fun fitCameraToNodes(map: MapLibreMap, nodes: List<NodeTelemetry>, originLat: Double, originLon: Double) {
        val pts = nodes.map { n ->
            val (lat, lon) = GeodesyAndMathEngine.localMetersToLatLon(n.localX, n.localY, originLat, originLon)
            LatLng(lat, lon)
        }
        if (pts.size >= 2) {
            val builder = LatLngBounds.Builder()
            pts.forEach { builder.include(it) }
            runCatching {
                val bounds = builder.build()
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
            }
        } else {
            val target = pts.firstOrNull() ?: LatLng(originLat, originLon)
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 17.5))
        }
    }

    // Update GeoJSON layers whenever telemetry or RF targets update
    LaunchedEffect(state, filteredTargets, selectedTargetKey, styleLoaded) {
        val map = mapLibreRef ?: return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        if (!styleLoaded || !style.isFullyLoaded) return@LaunchedEffect

        val parcelJson = buildParcelGeoJson(state)
        val linksJson = buildLinksGeoJson(state)
        val nodesJson = buildNodesGeoJson(state)
        val rfJson = buildRfTargetsGeoJson(filteredTargets, selectedTargetKey)
        val optJson = buildOpticalGeoJson(state)

        style.getSourceAs<GeoJsonSource>(SRC_PARCEL)?.setGeoJson(parcelJson)
        style.getSourceAs<GeoJsonSource>(SRC_LINKS)?.setGeoJson(linksJson)
        style.getSourceAs<GeoJsonSource>(SRC_NODES)?.setGeoJson(nodesJson)
        style.getSourceAs<GeoJsonSource>(SRC_RF)?.setGeoJson(rfJson)
        style.getSourceAs<GeoJsonSource>(SRC_OPTICAL)?.setGeoJson(optJson)

        if (!didInitialCameraFit && state.nodes.isNotEmpty()) {
            didInitialCameraFit = true
            fitCameraToNodes(map, state.nodes, state.surveyStats.originLat, state.surveyStats.originLon)
        }
    }

    Box(modifier = modifier.clip(RoundedCornerShape(14.dp))) {
        AndroidView(
            factory = {
                mapView.getMapAsync { map ->
                    mapLibreRef = map
                    map.uiSettings.isCompassEnabled = true
                    map.uiSettings.isRotateGesturesEnabled = true
                    map.uiSettings.isAttributionEnabled = true
                    map.setStyle(Style.Builder().fromUri(OPEN_FREE_MAP_STYLE)) { style ->
                        ensureTriangulationLayers(style)
                        styleLoaded = true
                        tileLoadError = false
                        fitCameraToNodes(map, state.nodes, state.surveyStats.originLat, state.surveyStats.originLon)
                    }
                }
                mapView
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top-right Center Camera button
        SmallFloatingActionButton(
            onClick = {
                mapLibreRef?.let { map ->
                    fitCameraToNodes(map, state.nodes, state.surveyStats.originLat, state.surveyStats.originLon)
                }
            },
            containerColor = Color(0xDD0F172A),
            contentColor = Color(0xFF38BDF8),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Center map on survey")
        }

        // Offline map warning badge (if tiles fail to download)
        if (tileLoadError) {
            Surface(
                onClick = onSwitchToOfflineGrid,
                color = Color(0xE67C2D12),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = "Offline OSM tiles unavailable — Tap for Tactical Grid",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Bottom-left Live Survey Overlay Card
        Surface(
            color = Color(0xCC0F172A),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                Text(
                    text = "OSM Free Vector • ${state.nodes.size}/6 Phones",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp
                )
                val summary = when {
                    state.surveyStats.perimeterNodeCount >= 3 ->
                        "Area: ${formatArea(state.surveyStats.areaSqM)} | Perim: ${formatMeters(state.surveyStats.perimeterM)}"
                    state.surveyStats.edges.size == 1 -> {
                        val e = state.surveyStats.edges.first()
                        "Line: ${formatMeters(e.distance2dM)} | Δh: ${String.format(Locale.US, "%+.2f m", e.deltaHeightM)}"
                    }
                    else -> "Waiting for 2+ linked phones..."
                }
                Text(
                    text = summary,
                    color = Color(0xFF22D3EE),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun ensureTriangulationLayers(style: Style) {
    val emptyFc = """{"type":"FeatureCollection","features":[]}"""
    if (style.getSource(SRC_PARCEL) == null) style.addSource(GeoJsonSource(SRC_PARCEL, emptyFc))
    if (style.getSource(SRC_LINKS) == null) style.addSource(GeoJsonSource(SRC_LINKS, emptyFc))
    if (style.getSource(SRC_OPTICAL) == null) style.addSource(GeoJsonSource(SRC_OPTICAL, emptyFc))
    if (style.getSource(SRC_RF) == null) style.addSource(GeoJsonSource(SRC_RF, emptyFc))
    if (style.getSource(SRC_NODES) == null) style.addSource(GeoJsonSource(SRC_NODES, emptyFc))

    if (style.getLayer("tri-parcel-fill") == null) {
        style.addLayer(
            FillLayer("tri-parcel-fill", SRC_PARCEL).withProperties(
                fillColor("#10B981"),
                fillOpacity(0.22f)
            )
        )
    }
    if (style.getLayer("tri-parcel-line") == null) {
        style.addLayer(
            LineLayer("tri-parcel-line", SRC_PARCEL).withProperties(
                lineColor("#34D399"),
                lineWidth(3.2f),
                lineCap(Property.LINE_CAP_ROUND)
            )
        )
    }
    if (style.getLayer("tri-links-line") == null) {
        style.addLayer(
            LineLayer("tri-links-line", SRC_LINKS).withProperties(
                lineColor("#F59E0B"),
                lineWidth(2.0f),
                lineDasharray(arrayOf(2.5f, 2f))
            )
        )
    }
    if (style.getLayer("tri-links-label") == null) {
        style.addLayer(
            SymbolLayer("tri-links-label", SRC_LINKS).withProperties(
                textField(get("label")),
                textSize(11f),
                textColor("#F8FAFC"),
                textHaloColor("#0F172A"),
                textHaloWidth(1.8f),
                textAllowOverlap(true)
            )
        )
    }
    if (style.getLayer("tri-optical-line") == null) {
        style.addLayer(
            LineLayer("tri-optical-line", SRC_OPTICAL).withProperties(
                lineColor("#F43F5E"),
                lineWidth(2.5f),
                lineDasharray(arrayOf(3f, 1.5f))
            )
        )
    }
    if (style.getLayer("tri-rf-circle") == null) {
        style.addLayer(
            CircleLayer("tri-rf-circle", SRC_RF).withProperties(
                circleColor(get("color")),
                circleRadius(get("radius")),
                circleStrokeColor("#0F172A"),
                circleStrokeWidth(1.5f)
            )
        )
    }
    if (style.getLayer("tri-rf-label") == null) {
        style.addLayer(
            SymbolLayer("tri-rf-label", SRC_RF).withProperties(
                textField(get("label")),
                textSize(10f),
                textColor("#E2E8F0"),
                textHaloColor("#020617"),
                textHaloWidth(1.5f),
                textOffset(arrayOf(0f, 1.35f))
            )
        )
    }
    if (style.getLayer("tri-nodes-circle") == null) {
        style.addLayer(
            CircleLayer("tri-nodes-circle", SRC_NODES).withProperties(
                circleColor(get("color")),
                circleRadius(8.5f),
                circleStrokeColor("#FFFFFF"),
                circleStrokeWidth(2.2f)
            )
        )
    }
    if (style.getLayer("tri-nodes-label") == null) {
        style.addLayer(
            SymbolLayer("tri-nodes-label", SRC_NODES).withProperties(
                textField(get("label")),
                textSize(11.5f),
                textColor("#FFFFFF"),
                textHaloColor("#0F172A"),
                textHaloWidth(2.0f),
                textOffset(arrayOf(0f, -1.4f)),
                textAllowOverlap(true)
            )
        )
    }
}

private fun buildParcelGeoJson(state: TriangulatorUiState): String {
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
                put("properties", JSONObject())
                put("geometry", JSONObject().apply {
                    put("type", "Polygon")
                    put("coordinates", JSONArray().put(ring))
                })
            }
        )
    }
    return JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", features)
    }.toString()
}

private fun buildLinksGeoJson(state: TriangulatorUiState): String {
    val features = JSONArray()
    val byId = state.nodes.associateBy { it.nodeId }
    val edgesToDraw = if (state.surveyStats.edges.isNotEmpty()) {
        state.surveyStats.edges + state.surveyStats.allPairLinks.filter { pair ->
            val a = byId[pair.fromNodeId]
            val b = byId[pair.toNodeId]
            a?.placement == NodeSurveyPlacement.ELEVATION_3D || b?.placement == NodeSurveyPlacement.ELEVATION_3D
        }
    } else {
        state.surveyStats.allPairLinks
    }

    edgesToDraw.distinctBy { setOf(it.fromNodeId, it.toNodeId) }.forEach { edge ->
        val a = byId[edge.fromNodeId] ?: return@forEach
        val b = byId[edge.toNodeId] ?: return@forEach
        val (lat1, lon1) = GeodesyAndMathEngine.localMetersToLatLon(a.localX, a.localY, state.surveyStats.originLat, state.surveyStats.originLon)
        val (lat2, lon2) = GeodesyAndMathEngine.localMetersToLatLon(b.localX, b.localY, state.surveyStats.originLat, state.surveyStats.originLon)
        val lbl = String.format(Locale.US, "%.1fm (Δh %+.1fm)", edge.distance2dM, edge.deltaHeightM)
        features.put(
            JSONObject().apply {
                put("type", "Feature")
                put("properties", JSONObject().put("label", lbl))
                put("geometry", JSONObject().apply {
                    put("type", "LineString")
                    put("coordinates", JSONArray().put(JSONArray().put(lon1).put(lat1)).put(JSONArray().put(lon2).put(lat2)))
                })
            }
        )
    }
    return JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", features)
    }.toString()
}

private fun buildNodesGeoJson(state: TriangulatorUiState): String {
    val features = JSONArray()
    state.nodes.forEach { n ->
        val (lat, lon) = GeodesyAndMathEngine.localMetersToLatLon(
            n.localX, n.localY, state.surveyStats.originLat, state.surveyStats.originLon
        )
        val color = when {
            n.role == NodeRole.HOST -> "#22D3EE"
            n.placement == NodeSurveyPlacement.ELEVATION_3D -> "#F59E0B"
            else -> "#10B981"
        }
        val zTag = String.format(Locale.US, "%+.1fm", n.effectiveZ)
        features.put(
            JSONObject().apply {
                put("type", "Feature")
                put("properties", JSONObject().apply {
                    put("color", color)
                    put("label", "${n.displayName} ($zTag)")
                })
                put("geometry", JSONObject().apply {
                    put("type", "Point")
                    put("coordinates", JSONArray().put(lon).put(lat))
                })
            }
        )
    }
    return JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", features)
    }.toString()
}

private fun buildRfTargetsGeoJson(targets: List<TriangulatedTarget3D>, selectedKey: String?): String {
    val features = JSONArray()
    targets.take(60).forEach { t ->
        val isSel = t.targetKey == selectedKey
        features.put(
            JSONObject().apply {
                put("type", "Feature")
                put("properties", JSONObject().apply {
                    put("color", if (isSel) "#FFFFFF" else targetTypeHex(t.type))
                    put("radius", if (isSel) 9.0 else if (t.observerCount >= 3) 6.5 else 4.5)
                    put("label", "${t.displayName.take(14)} ${t.bestRssiDbm}dBm")
                })
                put("geometry", JSONObject().apply {
                    put("type", "Point")
                    put("coordinates", JSONArray().put(t.estimatedLon).put(t.estimatedLat))
                })
            }
        )
    }
    return JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", features)
    }.toString()
}

private fun buildOpticalGeoJson(state: TriangulatorUiState): String {
    val features = JSONArray()
    state.opticalBearings.forEach { b ->
        val rad = Math.toRadians(b.azimuthDeg)
        val endX = b.observerX + 140.0 * sin(rad)
        val endY = b.observerY + 140.0 * cos(rad)
        val (lat1, lon1) = GeodesyAndMathEngine.localMetersToLatLon(b.observerX, b.observerY, state.surveyStats.originLat, state.surveyStats.originLon)
        val (lat2, lon2) = GeodesyAndMathEngine.localMetersToLatLon(endX, endY, state.surveyStats.originLat, state.surveyStats.originLon)
        features.put(
            JSONObject().apply {
                put("type", "Feature")
                put("properties", JSONObject())
                put("geometry", JSONObject().apply {
                    put("type", "LineString")
                    put("coordinates", JSONArray().put(JSONArray().put(lon1).put(lat1)).put(JSONArray().put(lon2).put(lat2)))
                })
            }
        )
    }
    return JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", features)
    }.toString()
}

/**
 * Offline Tactical Grid Canvas fallback (works with zero internet / zero cached tiles).
 */
@Composable
fun OfflineTacticalGridView(
    state: TriangulatorUiState,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    onSelectTarget: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    val projectedRfHits = remember { mutableListOf<Pair<String, Offset>>() }

    val labelPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 27f
            isAntiAlias = true
            setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
        }
    }
    val smallPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#CBD5E1")
            textSize = 22f
            isAntiAlias = true
            setShadowLayer(3f, 0f, 0f, android.graphics.Color.BLACK)
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF090F1E))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        panOffset += dragAmount
                    }
                }
                .pointerInput(filteredTargets) {
                    detectTapGestures { tap ->
                        val hit = projectedRfHits.minByOrNull { hypot(it.second.x - tap.x, it.second.y - tap.y) }
                        if (hit != null && hypot(hit.second.x - tap.x, hit.second.y - tap.y) < 42f) {
                            onSelectTarget(hit.first)
                        } else {
                            onSelectTarget(null)
                        }
                    }
                }
        ) {
            projectedRfHits.clear()
            val allX = state.nodes.map { it.localX } + filteredTargets.take(25).map { it.estimatedX }
            val allY = state.nodes.map { it.localY } + filteredTargets.take(25).map { it.estimatedY }
            val minX = min(allX.minOrNull() ?: -20.0, -10.0)
            val maxX = max(allX.maxOrNull() ?: 20.0, 10.0)
            val minY = min(allY.minOrNull() ?: -20.0, -10.0)
            val maxY = max(allY.maxOrNull() ?: 20.0, 10.0)

            val span = max(maxX - minX, maxY - minY).coerceAtLeast(24.0)
            val cxWorld = (minX + maxX) * 0.5
            val cyWorld = (minY + maxY) * 0.5
            val pxPerMeter = ((min(size.width, size.height) * 0.72f) / span.toFloat()) * zoomScale

            fun toScreen(wx: Double, wy: Double): Offset {
                val sx = size.width * 0.5f + panOffset.x + ((wx - cxWorld).toFloat() * pxPerMeter)
                val sy = size.height * 0.5f + panOffset.y - ((wy - cyWorld).toFloat() * pxPerMeter)
                return Offset(sx, sy)
            }

            // Metric Grid (every 10m)
            val stepM = if (span > 160) 25 else 10
            val gridColor = Color(0xFF1E293B)
            val startGX = (((minX - 60) / stepM).toInt()) * stepM
            val endGX = (((maxX + 60) / stepM).toInt()) * stepM
            val startGY = (((minY - 60) / stepM).toInt()) * stepM
            val endGY = (((maxY + 60) / stepM).toInt()) * stepM

            for (gx in startGX..endGX step stepM) {
                val p1 = toScreen(gx.toDouble(), startGY.toDouble())
                val p2 = toScreen(gx.toDouble(), endGY.toDouble())
                drawLine(gridColor, p1, p2, strokeWidth = if (gx == 0) 2.2f else 1f)
            }
            for (gy in startGY..endGY step stepM) {
                val p1 = toScreen(startGX.toDouble(), gy.toDouble())
                val p2 = toScreen(endGX.toDouble(), gy.toDouble())
                drawLine(gridColor, p1, p2, strokeWidth = if (gy == 0) 2.2f else 1f)
            }

            // Parcel polygon fill
            val byId = state.nodes.associateBy { it.nodeId }
            val ordered = state.surveyStats.orderedPerimeterIds.mapNotNull { byId[it] }
            if (ordered.size >= 3) {
                val poly = Path()
                ordered.forEachIndexed { idx, n ->
                    val pt = toScreen(n.localX, n.localY)
                    if (idx == 0) poly.moveTo(pt.x, pt.y) else poly.lineTo(pt.x, pt.y)
                }
                poly.close()
                drawPath(poly, color = Color(0x3310B981))
                drawPath(poly, color = Color(0xFF34D399), style = Stroke(width = 4f))
            }

            // Edges & Stairwell elevation links
            val links = (state.surveyStats.edges + state.surveyStats.allPairLinks.filter { link ->
                byId[link.fromNodeId]?.placement == NodeSurveyPlacement.ELEVATION_3D ||
                    byId[link.toNodeId]?.placement == NodeSurveyPlacement.ELEVATION_3D
            }).distinctBy { setOf(it.fromNodeId, it.toNodeId) }

            links.forEach { edge ->
                val a = byId[edge.fromNodeId] ?: return@forEach
                val b = byId[edge.toNodeId] ?: return@forEach
                val p1 = toScreen(a.localX, a.localY)
                val p2 = toScreen(b.localX, b.localY)
                val isElevLink = a.placement == NodeSurveyPlacement.ELEVATION_3D || b.placement == NodeSurveyPlacement.ELEVATION_3D
                drawLine(
                    color = if (isElevLink) Color(0xFFF59E0B) else Color(0xFF34D399),
                    start = p1,
                    end = p2,
                    strokeWidth = if (isElevLink) 2.5f else 4f,
                    pathEffect = if (isElevLink) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null
                )
                val mid = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
                val edgeTxt = String.format(Locale.US, "%.1fm Δh%+.1fm", edge.distance2dM, edge.deltaHeightM)
                drawContext.canvas.nativeCanvas.drawText(edgeTxt, mid.x - 45f, mid.y - 8f, smallPaint)
            }

            // Optical bearing rays + fix
            state.opticalBearings.forEach { b ->
                val rad = Math.toRadians(b.azimuthDeg)
                val p1 = toScreen(b.observerX, b.observerY)
                val p2 = toScreen(b.observerX + 120.0 * sin(rad), b.observerY + 120.0 * cos(rad))
                drawLine(
                    color = Color(0xFFF43F5E),
                    start = p1,
                    end = p2,
                    strokeWidth = 3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f))
                )
            }
            state.opticalFix?.let { fix ->
                val fp = toScreen(fix.x, fix.y)
                drawCircle(Color(0xFFF43F5E), radius = 12f, center = fp, style = Stroke(width = 3.5f))
                drawContext.canvas.nativeCanvas.drawText("OPTICAL FIX", fp.x + 14f, fp.y, labelPaint)
            }

            // RF Targets
            filteredTargets.take(50).forEach { t ->
                val pt = toScreen(t.estimatedX, t.estimatedY)
                projectedRfHits.add(t.targetKey to pt)
                val isSel = t.targetKey == selectedTargetKey
                val col = targetTypeColor(t.type)
                drawCircle(col.copy(alpha = 0.25f), radius = if (isSel) 20f else 12f, center = pt)
                drawCircle(if (isSel) Color.White else col, radius = if (isSel) 9f else 6.5f, center = pt)
                if (isSel || t.observerCount >= 3) {
                    val txt = "${t.displayName.take(14)} (${String.format(Locale.US, "%+.1fm", t.estimatedZ)})"
                    drawContext.canvas.nativeCanvas.drawText(txt, pt.x + 10f, pt.y + 6f, smallPaint)
                }
            }

            // Mesh Phone Nodes
            state.nodes.forEach { n ->
                val pt = toScreen(n.localX, n.localY)
                val col = when {
                    n.role == NodeRole.HOST -> Color(0xFF22D3EE)
                    n.placement == NodeSurveyPlacement.ELEVATION_3D -> Color(0xFFF59E0B)
                    else -> Color(0xFF10B981)
                }
                drawCircle(col.copy(alpha = 0.28f), radius = 22f, center = pt)
                drawCircle(col, radius = 11f, center = pt)
                drawCircle(Color.White, radius = 11f, center = pt, style = Stroke(width = 2.5f))
                val label = "${n.displayName} [${String.format(Locale.US, "%+.1fm", n.effectiveZ)}]"
                drawContext.canvas.nativeCanvas.drawText(label, pt.x + 14f, pt.y - 10f, labelPaint)
            }
        }

        // Zoom Controls
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        ) {
            FilledTonalIconButton(onClick = { zoomScale = (zoomScale * 1.35f).coerceAtMost(6f) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Add, contentDescription = "Zoom in")
            }
            FilledTonalIconButton(onClick = { zoomScale = (zoomScale / 1.35f).coerceAtLeast(0.3f) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Remove, contentDescription = "Zoom out")
            }
            FilledTonalIconButton(
                onClick = { zoomScale = 1f; panOffset = Offset.Zero },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Reset grid view")
            }
        }

        Surface(
            color = Color(0xCC0F172A),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                text = "Offline Tactical Grid (Drag to pan • ${state.nodes.size}/6 Phones • ${filteredTargets.size} RF)",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * Interactive 3D Spatial Radar Canvas (drag to orbit Yaw/Pitch).
 * Plots perimeter plane (Z=0), stairwell elevation/depression nodes (+Z/-Z),
 * and 3D multilaterated external RF devices with vertical height stems.
 */
@Composable
fun SpatialRadar3DCanvas(
    state: TriangulatorUiState,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    onSelectTarget: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var yawDeg by remember { mutableFloatStateOf(38f) }
    var pitchDeg by remember { mutableFloatStateOf(26f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val hitPositions = remember { mutableListOf<Pair<String, Offset>>() }

    val textPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 24f
            isAntiAlias = true
            setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
        }
    }
    val subPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = 20f
            isAntiAlias = true
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF060B18))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        yawDeg = (yawDeg + drag.x * 0.45f) % 360f
                        pitchDeg = (pitchDeg + drag.y * 0.35f).coerceIn(-15f, 85f)
                    }
                }
                .pointerInput(filteredTargets) {
                    detectTapGestures { tap ->
                        val nearest = hitPositions.minByOrNull { hypot(it.second.x - tap.x, it.second.y - tap.y) }
                        if (nearest != null && hypot(nearest.second.x - tap.x, nearest.second.y - tap.y) < 42f) {
                            onSelectTarget(nearest.first)
                        }
                    }
                }
        ) {
            hitPositions.clear()
            val allX = state.nodes.map { it.localX } + filteredTargets.take(30).map { it.estimatedX }
            val allY = state.nodes.map { it.localY } + filteredTargets.take(30).map { it.estimatedY }
            val cx = ((allX.minOrNull() ?: -15.0) + (allX.maxOrNull() ?: 15.0)) * 0.5
            val cy = ((allY.minOrNull() ?: -15.0) + (allY.maxOrNull() ?: 15.0)) * 0.5
            val span = max((allX.maxOrNull() ?: 20.0) - (allX.minOrNull() ?: -20.0), (allY.maxOrNull() ?: 20.0) - (allY.minOrNull() ?: -20.0)).coerceAtLeast(30.0)

            val yaw = Math.toRadians(yawDeg.toDouble())
            val pitch = Math.toRadians(pitchDeg.toDouble())
            val cosY = cos(yaw); val sinY = sin(yaw)
            val cosP = cos(pitch); val sinP = sin(pitch)
            val baseScale = ((min(size.width, size.height) * 0.65f) / span.toFloat()) * zoom

            fun project3D(wx: Double, wy: Double, wz: Double): Offset {
                val dx = wx - cx
                val dy = wy - cy
                // Rotate around Z (yaw)
                val rx = dx * cosY - dy * sinY
                val ry = dx * sinY + dy * cosY
                // Tilt around X (pitch) and exaggerate Z slightly (1.45x) so stairwell floors stand out
                val rz = wz * 1.45
                val py = ry * sinP - rz * cosP
                val pzDepth = ry * cosP + rz * sinP
                val persp = 1.0 / (1.0 + (pzDepth / (span * 3.2)).coerceIn(-0.45, 2.0))
                return Offset(
                    x = size.width * 0.5f + (rx * baseScale * persp).toFloat(),
                    y = size.height * 0.55f + (py * baseScale * persp).toFloat()
                )
            }

            // Draw Z=0 ground plane grid
            val halfGrid = (span * 0.65).coerceIn(20.0, 80.0)
            val step = if (halfGrid > 45) 15.0 else 10.0
            var g = -halfGrid
            while (g <= halfGrid + 0.1) {
                drawLine(Color(0xFF1E293B), project3D(cx + g, cy - halfGrid, 0.0), project3D(cx + g, cy + halfGrid, 0.0), 1f)
                drawLine(Color(0xFF1E293B), project3D(cx - halfGrid, cy + g, 0.0), project3D(cx + halfGrid, cy + g, 0.0), 1f)
                g += step
            }

            // Z-axis height mast at center
            val zBottom = project3D(cx, cy, -6.0)
            val zTop = project3D(cx, cy, 12.0)
            drawLine(Color(0xFF475569), zBottom, zTop, 2f)
            drawContext.canvas.nativeCanvas.drawText("+12m", zTop.x + 6f, zTop.y, subPaint)
            drawContext.canvas.nativeCanvas.drawText("-6m", zBottom.x + 6f, zBottom.y, subPaint)

            // Draw Ground Perimeter Polygon (at node true Z)
            val byId = state.nodes.associateBy { it.nodeId }
            val ordered = state.surveyStats.orderedPerimeterIds.mapNotNull { byId[it] }
            if (ordered.size >= 3) {
                val p = Path()
                ordered.forEachIndexed { idx, n ->
                    val pt = project3D(n.localX, n.localY, n.effectiveZ)
                    if (idx == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
                }
                p.close()
                drawPath(p, color = Color(0x2810B981))
                drawPath(p, color = Color(0xFF34D399), style = Stroke(width = 3.2f))
            }

            // Draw 3D RF Targets with vertical drop-lines to Z=0 plane
            filteredTargets.take(40).forEach { t ->
                val groundPt = project3D(t.estimatedX, t.estimatedY, 0.0)
                val targetPt = project3D(t.estimatedX, t.estimatedY, t.estimatedZ)
                hitPositions.add(t.targetKey to targetPt)

                val col = targetTypeColor(t.type)
                val isSel = t.targetKey == selectedTargetKey
                drawLine(
                    color = col.copy(alpha = 0.65f),
                    start = groundPt,
                    end = targetPt,
                    strokeWidth = if (isSel) 3.5f else 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                )
                drawCircle(col.copy(alpha = 0.45f), radius = 4f, center = groundPt)
                drawCircle(col.copy(alpha = 0.28f), radius = if (isSel) 18f else 11f, center = targetPt)
                drawCircle(if (isSel) Color.White else col, radius = if (isSel) 8.5f else 6f, center = targetPt)

                if (isSel || t.has3dVerticalSpread || t.observerCount >= 3) {
                    val lbl = "${t.displayName.take(12)} ${String.format(Locale.US, "%+.1fm", t.estimatedZ)}"
                    drawContext.canvas.nativeCanvas.drawText(lbl, targetPt.x + 10f, targetPt.y + 5f, subPaint)
                }
            }

            // Draw Mesh Phone Nodes with vertical height stem
            state.nodes.forEach { n ->
                val basePt = project3D(n.localX, n.localY, 0.0)
                val topPt = project3D(n.localX, n.localY, n.effectiveZ)
                val col = when {
                    n.role == NodeRole.HOST -> Color(0xFF22D3EE)
                    n.placement == NodeSurveyPlacement.ELEVATION_3D -> Color(0xFFF59E0B)
                    else -> Color(0xFF10B981)
                }
                drawLine(col, basePt, topPt, strokeWidth = 3f)
                drawCircle(col.copy(alpha = 0.35f), radius = 5f, center = basePt)
                drawCircle(col, radius = 10f, center = topPt)
                drawCircle(Color.White, radius = 10f, center = topPt, style = Stroke(width = 2.2f))
                val label = "${n.displayName} (${String.format(Locale.US, "%+.1fm", n.effectiveZ)})"
                drawContext.canvas.nativeCanvas.drawText(label, topPt.x + 12f, topPt.y - 6f, textPaint)
            }
        }

        // Quick 3D Camera Presets & Zoom
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        ) {
            Surface(
                onClick = { yawDeg = 38f; pitchDeg = 26f; zoom = 1f },
                color = Color(0xCC1E293B),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("ISO 3D", color = Color(0xFF38BDF8), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
            }
            Surface(
                onClick = { yawDeg = 0f; pitchDeg = 82f },
                color = Color(0xCC1E293B),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("TOP", color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
            }
            Surface(
                onClick = { pitchDeg = 6f },
                color = Color(0xCC1E293B),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("SIDE Z", color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
            }
        }

        Surface(
            color = Color(0xCC0F172A),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                text = "3D RF Radar — Drag to Orbit • Tap target • Yaw ${yawDeg.toInt()}° Pitch ${pitchDeg.toInt()}°",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * CameraX Preview + Optical Bright-Spot Reticle for Off-Grid Morse & Bearing Lock.
 */
@Composable
fun OpticalCameraView(
    rxLuminanceNorm: Float,
    hotspotDetected: Boolean,
    hotspotXNorm: Float,
    hotspotYNorm: Float,
    opticalBearingDeg: Float,
    onFrameAnalyzed: (ImageProxy) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var providerRef: ProcessCameraProvider? = null
        future.addListener({
            runCatching {
                val provider = future.get()
                providerRef = provider
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imgAnalysis ->
                        imgAnalysis.setAnalyzer(executor) { proxy ->
                            try {
                                onFrameAnalyzed(proxy)
                            } finally {
                                proxy.close()
                            }
                        }
                    }
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { providerRef?.unbindAll() }
            executor.shutdown()
        }
    }

    Box(modifier = modifier.clip(RoundedCornerShape(14.dp))) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            // Center optical reticle
            drawLine(Color(0x99FFFFFF), Offset(cx - 28f, cy), Offset(cx + 28f, cy), 2f)
            drawLine(Color(0x99FFFFFF), Offset(cx, cy - 28f), Offset(cx, cy + 28f), 2f)

            if (hotspotDetected) {
                val hx = hotspotXNorm * size.width
                val hy = hotspotYNorm * size.height
                drawCircle(Color(0xFF10B981), radius = 26f, center = Offset(hx, hy), style = Stroke(width = 4f))
                drawCircle(Color(0xFF22D3EE), radius = 6f, center = Offset(hx, hy))
            }
        }

        Surface(
            color = Color(0xCC0F172A),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        ) {
            Text(
                text = String.format(
                    Locale.US,
                    "BEARING: %.1f°  |  LUM: %d%%  |  %s",
                    opticalBearingDeg,
                    (rxLuminanceNorm * 100).toInt(),
                    if (hotspotDetected) "LOCKED" else "SCANNING"
                ),
                color = if (hotspotDetected) Color(0xFF34D399) else Color(0xFFE2E8F0),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}
