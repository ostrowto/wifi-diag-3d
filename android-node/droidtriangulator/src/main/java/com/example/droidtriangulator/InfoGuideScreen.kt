package com.example.droidtriangulator

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

private data class InfoStepSpec(
    val stepNum: Int,
    val shortTitle: String,
    val title: String,
    val howItWorks: String,
    val capabilities: List<String>,
    val menuSnippetTitle: String,
    val menuSnippetItems: List<Pair<String, String>>
)

private val INFO_STEPS = listOf(
    InfoStepSpec(
        stepNum = 1,
        shortTitle = "Link 1-6",
        title = "1. Zero-SIM Linking (1 Host + up to 5 Nodes)",
        howItWorks = "Install the same app on 2-6 phones. Set one phone as HOST and others as NODE. Phones automatically discover each other over Router Wi-Fi, Host Hotspot, BLE GATT, or Bluetooth RFCOMM without any SIM card or Internet.",
        capabilities = listOf(
            "Works without SIM card or mobile data",
            "BLE automatically shares Hotspot credentials",
            "Bluetooth Classic RFCOMM fallback when Wi-Fi is out of range"
        ),
        menuSnippetTitle = "Menu Fragment: Simple -> 1. Link Phones",
        menuSnippetItems = listOf(
            "HOST (Main Phone)" to "Coordinates survey & 3D math",
            "NODE (Field 2-6)" to "Sends GPS, barometer & RF scans",
            "Mesh Key" to "TRI-MESH-2026 keeps your group private"
        )
    ),
    InfoStepSpec(
        stepNum = 2,
        shortTitle = "Parcel OSM",
        title = "2. Distances, Height Diff & Parcel Area",
        howItWorks = "With 2 phones, the app measures straight-line 2D/3D distance and barometric height difference (Δh). With 3-6 phones on parcel corners, it orders the boundary and calculates area on free OpenStreetMap or Offline Grid.",
        capabilities = listOf(
            "Free OpenStreetMap vector map (no API key)",
            "Offline Tactical Grid works with zero Internet",
            "Zero Height calibration + GPS 6s averaging + GeoJSON save"
        ),
        menuSnippetTitle = "Menu Fragment: Simple -> 2. Measure Field & Area",
        menuSnippetItems = listOf(
            "OpenStreetMap / Offline Grid" to "Switch map mode anytime",
            "Zero Height" to "Sync barometer 0.0m reference together",
            "Save Parcel" to "Exports coordinates, area & GeoJSON"
        )
    ),
    InfoStepSpec(
        stepNum = 3,
        shortTitle = "2 Routers",
        title = "3. Multi-Router Bridge & Stairwell 3D Nodes",
        howItWorks = "On a wide area with 2 separate Wi-Fi routers (e.g. Router A + Router B), middle phones relay peer telemetry over Bluetooth or LAN to unite all corners. Assigning 1-2 phones to Stairwell 3D Height (+2F / Basement) adds full Z-axis depth.",
        capabilities = listOf(
            "Bridges isolated Wi-Fi router islands via BT / Relay",
            "Supports barometer OR manual ±3m floor steps",
            "4 perimeter corners + 2 stairwell floors = full 3D mesh"
        ),
        menuSnippetTitle = "Menu Fragment: Detailed -> Map -> Elevation (Z)",
        menuSnippetItems = listOf(
            "Perimeter Corner" to "Draws outer parcel boundary",
            "Stairwell 3D Height" to "Adds +Z / -Z elevation anchor",
            "-3m / Auto Baro / +3m" to "Floor offset for phones without barometer"
        )
    ),
    InfoStepSpec(
        stepNum = 4,
        shortTitle = "3D Radar",
        title = "4. Passive Wi-Fi & Bluetooth 3D Device Radar",
        howItWorks = "Every phone (1 to 6) passively scans surrounding external Wi-Fi routers, phones, car infotainment systems, Wear OS watches, and IoT beacons. Combined RSSI across ground + stairwell phones estimates 3D (X, Y, Z) position.",
        capabilities = listOf(
            "Shows SSID/Name, MAC, Vendor (OUI) & RSSI",
            "Detects Security (WPA3-SAE, WPA2, OPEN, WPS, PMF)",
            "Interactive 3D Radar canvas (drag to orbit, ISO/TOP/SIDE)"
        ),
        menuSnippetTitle = "Menu Fragment: Simple -> 3. Device Radar (1-6)",
        menuSnippetItems = listOf(
            "Scan All Now" to "Triggers Wi-Fi + BLE + Classic BT sweep",
            "Filters" to "All • Wi-Fi • Bluetooth • Cars • Phones • Watches",
            "Show 3D Radar" to "Displays height stems (+6.2m / -2.8m)"
        )
    ),
    InfoStepSpec(
        stepNum = 5,
        shortTitle = "Morse LED",
        title = "5. Off-Grid Flashlight Morse & Camera Lock",
        howItWorks = "When Wi-Fi, Bluetooth, and GPS fail, the rear flashlight transmits text or compact GPS+ID packets (POS/N4/lat/lon/z/END) in Morse. Companion cameras lock onto the flash, compute compass bearing, decode text, and auto-plot missing nodes on the map.",
        capabilities = listOf(
            "Send custom messages or 1-tap GPS+ID packet",
            "Auto Optical Fallback arms torch if Host link drops",
            "2-Ray Camera Bearing intersection (OPTICAL 2-RAY FIX)"
        ),
        menuSnippetTitle = "Menu Fragment: 4. Flashlight Morse",
        menuSnippetItems = listOf(
            "Send GPS + ID" to "Blinks coordinates onto partner's map",
            "Auto Optical Fallback" to "Auto-pulses Morse if Wi-Fi/BT drops",
            "Lock Bearing Ray" to "Intersects 2 camera rays without GPS"
        )
    )
)

@Composable
fun InfoGuideOverlay(
    onClose: () -> Unit,
    onLaunchLiveDemo: () -> Unit
) {
    var stepIdx by remember { mutableIntStateOf(0) }
    val step = INFO_STEPS[stepIdx]

    val infiniteTransition = rememberInfiniteTransition(label = "info_sim")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Surface(
        color = Color(0xFF060B16),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar
            Surface(color = Color(0xFF0B1222), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column {
                        Text(
                            text = "Info — Interactive Simulation & Guide",
                            color = Color(0xFF22D3EE),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "How DroidTriangulator works • Step ${step.stepNum} of ${INFO_STEPS.size}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close Info", tint = Color.White)
                    }
                }
            }

            // Step selector pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                INFO_STEPS.forEachIndexed { idx, s ->
                    val active = idx == stepIdx
                    Surface(
                        color = if (active) Color(0xFF164E63) else Color(0xFF0F172A),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(
                                width = if (active) 1.2.dp else 0.5.dp,
                                color = if (active) Color(0xFF22D3EE) else Color(0xFF1E293B),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { stepIdx = idx }
                    ) {
                        Text(
                            text = "${s.stepNum}. ${s.shortTitle}",
                            color = if (active) Color(0xFF22D3EE) else Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Scrollable Body: Animated Visual Graphic + Explanation + Menu Fragment Mockup
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
            ) {
                // Live Animated Graphic Simulation
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(195.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF091022))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                ) {
                    InfoStepAnimatedGraphic(stepNum = step.stepNum, phase = animPhase)
                }

                // Title & Plain Explanation
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(step.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(step.howItWorks, color = Color(0xFFCBD5E1), fontSize = 12.sp, lineHeight = 17.sp)
                        Spacer(Modifier.height(2.dp))
                        step.capabilities.forEach { cap ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(cap, color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                // Visual Mini-Menu Fragment Preview
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1325)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(step.menuSnippetTitle, color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        step.menuSnippetItems.forEach { (btnLabel, desc) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    color = Color(0xFF164E63),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = btnLabel,
                                        color = Color(0xFF22D3EE),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Text(desc, color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
            }

            // Bottom Navigation & Live 6-Phone Simulation Launch
            Surface(color = Color(0xFF0B1222), modifier = Modifier.fillMaxWidth()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { stepIdx = (stepIdx - 1 + INFO_STEPS.size) % INFO_STEPS.size },
                            contentPadding = PaddingValues(vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Previous", fontSize = 12.sp)
                        }

                        Button(
                            onClick = { stepIdx = (stepIdx + 1) % INFO_STEPS.size },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164E63), contentColor = Color(0xFF22D3EE)),
                            contentPadding = PaddingValues(vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Next Step", fontSize = 12.sp)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }

                    Button(
                        onClick = onLaunchLiveDemo,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF065F46), contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run Live 6-Phone Simulation on Map", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoStepAnimatedGraphic(stepNum: Int, phase: Float) {
    val whitePaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 26f
            isAntiAlias = true
            setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
        }
    }
    val subPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = 22f
            isAntiAlias = true
        }
    }
    val accentPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#34D399")
            textSize = 24f
            isAntiAlias = true
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // Subtle grid background
        val gridCol = Color(0xFF152038)
        for (gx in 1..6) drawLine(gridCol, Offset(w * gx / 7f, 0f), Offset(w * gx / 7f, h), 1f)
        for (gy in 1..3) drawLine(gridCol, Offset(0f, h * gy / 4f), Offset(w, h * gy / 4f), 1f)

        when (stepNum) {
            1 -> {
                // Step 1: Star Mesh 1 HOST + 5 NODES
                val host = Offset(w * 0.5f, h * 0.52f)
                val radiusX = w * 0.34f
                val radiusY = h * 0.34f
                for (i in 0 until 5) {
                    val ang = Math.toRadians((i * 72 - 90).toDouble())
                    val pt = Offset(host.x + (radiusX * cos(ang)).toFloat(), host.y + (radiusY * sin(ang)).toFloat())
                    drawLine(Color(0xFF1E3A5F), host, pt, 3f)
                    val pulsePt = Offset(
                        pt.x + (host.x - pt.x) * phase,
                        pt.y + (host.y - pt.y) * phase
                    )
                    drawCircle(Color(0xFF22D3EE), radius = 6f, center = pulsePt)
                    drawCircle(Color(0xFF10B981), radius = 14f, center = pt)
                    drawCircle(Color.White, radius = 14f, center = pt, style = Stroke(2f))
                    drawContext.canvas.nativeCanvas.drawText("N${i + 2}", pt.x - 14f, pt.y + 8f, whitePaint)
                }
                drawCircle(Color(0x3322D3EE), radius = 26f + phase * 10f, center = host)
                drawCircle(Color(0xFF22D3EE), radius = 18f, center = host)
                drawCircle(Color.White, radius = 18f, center = host, style = Stroke(2.5f))
                drawContext.canvas.nativeCanvas.drawText("HOST", host.x - 30f, host.y + 38f, whitePaint)
                drawContext.canvas.nativeCanvas.drawText("Wi-Fi / Hotspot / BLE GATT / BT RFCOMM", 20f, 30f, subPaint)
            }

            2 -> {
                // Step 2: Morphing 2-phone line vs 4-corner polygon area
                val p1 = Offset(w * 0.18f, h * 0.72f)
                val p2 = Offset(w * 0.78f, h * 0.75f)
                val p3 = Offset(w * 0.84f, h * 0.25f)
                val p4 = Offset(w * 0.24f, h * 0.22f)
                val showPoly = phase > 0.35f

                if (showPoly) {
                    val poly = Path().apply {
                        moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
                    }
                    drawPath(poly, Color(0x3310B981))
                    drawPath(poly, Color(0xFF34D399), style = Stroke(4f))
                    drawContext.canvas.nativeCanvas.drawText("AREA: 1,301 m² (13.0 a)", w * 0.33f, h * 0.50f, accentPaint)
                } else {
                    drawLine(Color(0xFF34D399), p1, p2, 5f)
                    drawContext.canvas.nativeCanvas.drawText("42.0 m  (Δh +0.2 m)", w * 0.35f, h * 0.65f, accentPaint)
                }

                val corners = if (showPoly) listOf(p1, p2, p3, p4) else listOf(p1, p2)
                corners.forEachIndexed { i, pt ->
                    drawCircle(if (i == 0) Color(0xFF22D3EE) else Color(0xFF10B981), 13f, pt)
                    drawCircle(Color.White, 13f, pt, style = Stroke(2f))
                    drawContext.canvas.nativeCanvas.drawText("P${i + 1}", pt.x - 14f, pt.y - 18f, whitePaint)
                }
            }

            3 -> {
                // Step 3: Two Separate Routers bridged + Stairwell 3D
                val r1 = Offset(w * 0.22f, h * 0.25f)
                val r2 = Offset(w * 0.78f, h * 0.25f)
                val n1 = Offset(w * 0.14f, h * 0.72f)
                val n2 = Offset(w * 0.36f, h * 0.68f)
                val n3 = Offset(w * 0.64f, h * 0.68f)
                val n4 = Offset(w * 0.86f, h * 0.72f)
                val stair = Offset(w * 0.50f, h * 0.22f)

                drawCircle(Color(0x2238BDF8), radius = 85f, center = r1, style = Stroke(2f))
                drawCircle(Color(0x22F59E0B), radius = 85f, center = r2, style = Stroke(2f))
                drawLine(Color(0xFF38BDF8), r1, n1, 2.5f)
                drawLine(Color(0xFF38BDF8), r1, n2, 2.5f)
                drawLine(Color(0xFFF59E0B), r2, n3, 2.5f)
                drawLine(Color(0xFFF59E0B), r2, n4, 2.5f)

                // BT / Optical Bridge between N2 and N3!
                drawLine(Color(0xFF22D3EE), n2, n3, 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                val bridgeDot = Offset(n2.x + (n3.x - n2.x) * phase, n2.y + (n3.y - n2.y) * phase)
                drawCircle(Color(0xFF22D3EE), 6f, bridgeDot)

                // Stairwell +6.4m stem
                drawLine(Color(0xFFF59E0B), Offset(w * 0.50f, h * 0.75f), stair, 3f)
                drawCircle(Color(0xFFF59E0B), 12f, stair)

                listOf(n1 to "N1", n2 to "Bridge", n3 to "Relay", n4 to "N4").forEach { (pt, lbl) ->
                    drawCircle(Color(0xFF10B981), 11f, pt)
                    drawContext.canvas.nativeCanvas.drawText(lbl, pt.x - 24f, pt.y + 28f, subPaint)
                }
                drawContext.canvas.nativeCanvas.drawText("Router A", r1.x - 40f, r1.y - 12f, whitePaint)
                drawContext.canvas.nativeCanvas.drawText("Router B", r2.x - 40f, r2.y - 12f, whitePaint)
                drawContext.canvas.nativeCanvas.drawText("Stair +6.4m", stair.x - 45f, stair.y - 16f, accentPaint)
            }

            4 -> {
                // Step 4: 3D Radar sweep + elevated targets
                val cx = w * 0.5f
                val cy = h * 0.68f
                drawOval(Color(0xFF1E293B), Offset(cx - w * 0.34f, cy - 35f), androidx.compose.ui.geometry.Size(w * 0.68f, 70f), style = Stroke(2f))
                val sweepAng = Math.toRadians((phase * 360.0))
                drawLine(Color(0x8822D3EE), Offset(cx, cy), Offset(cx + (w * 0.34f * cos(sweepAng)).toFloat(), cy + (35f * sin(sweepAng)).toFloat()), 3f)

                val targets = listOf(
                    Triple(Offset(w * 0.30f, h * 0.28f), Offset(w * 0.30f, cy), Color(0xFF38BDF8) to "Router +6.2m"),
                    Triple(Offset(w * 0.72f, h * 0.76f), Offset(w * 0.72f, cy + 12f), Color(0xFFF97316) to "Car -2.8m"),
                    Triple(Offset(w * 0.55f, h * 0.42f), Offset(w * 0.55f, cy - 8f), Color(0xFF10B981) to "Watch +1.1m")
                )
                targets.forEach { (top, ground, meta) ->
                    drawLine(meta.first, ground, top, 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                    drawCircle(meta.first, 9f, top)
                    drawContext.canvas.nativeCanvas.drawText(meta.second, top.x + 12f, top.y + 6f, whitePaint)
                }
            }

            5 -> {
                // Step 5: Flashlight Morse TX -> Camera RX Green Target Lock
                val txPhone = Offset(w * 0.16f, h * 0.55f)
                val rxPhone = Offset(w * 0.80f, h * 0.55f)
                val torchOn = ((phase * 6).toInt() % 2) == 0

                if (torchOn) {
                    val beam = Path().apply {
                        moveTo(txPhone.x + 14f, txPhone.y)
                        lineTo(rxPhone.x - 16f, rxPhone.y - 45f)
                        lineTo(rxPhone.x - 16f, rxPhone.y + 45f)
                        close()
                    }
                    drawPath(beam, Color(0x33FDE047))
                    drawCircle(Color(0xFFFACC15), 20f, Offset(txPhone.x + 14f, txPhone.y))
                }
                drawCircle(Color(0xFF22D3EE), 15f, txPhone)
                drawCircle(Color(0xFF10B981), 15f, rxPhone)
                drawCircle(Color(0xFF34D399), 26f, rxPhone, style = Stroke(3f))

                drawContext.canvas.nativeCanvas.drawText("Torch TX", txPhone.x - 32f, txPhone.y + 38f, whitePaint)
                drawContext.canvas.nativeCanvas.drawText("Camera RX", rxPhone.x - 40f, rxPhone.y + 38f, whitePaint)
                drawContext.canvas.nativeCanvas.drawText("POS/N4/50.065/19.946/END", w * 0.25f, h * 0.22f, accentPaint)
                drawContext.canvas.nativeCanvas.drawText("Bearing 142° -> Auto Map Plot", w * 0.25f, h * 0.88f, subPaint)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 860)
@Composable
fun InfoGuidePreview() {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF22D3EE),
            background = Color(0xFF060B16),
            surface = Color(0xFF0F172A)
        )
    ) {
        InfoGuideOverlay(onClose = {}, onLaunchLiveDemo = {})
    }
}
