package com.example.droidtriangulator

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TacticalColors = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF042F2E),
    secondary = Color(0xFF10B981),
    tertiary = Color(0xFFF59E0B),
    background = Color(0xFF060B16),
    surface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFF1E293B),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8)
)

enum class SimpleMenuPage {
    HOME,
    LINK_PHONES,
    MEASURE_FIELD,
    DEVICE_RADAR,
    OPTICAL_MORSE
}

class MainActivity : ComponentActivity() {
    companion object {
        private const val IDLE_DIM_DELAY_MS = 15_000L
        private const val STEALTH_BRIGHTNESS = 0.01f
    }

    private val idleHandler = Handler(Looper.getMainLooper())
    private var isStealthDimmed by mutableStateOf(false)
    private var swallowWakeGesture = false

    private val enterStealthDimRunnable = Runnable {
        isStealthDimmed = true
        setWindowBrightness(STEALTH_BRIGHTNESS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        TriangulatorService.start(applicationContext)

        setContent {
            MaterialTheme(colorScheme = TacticalColors) {
                val state by TriangulatorEngine.uiState.collectAsState()
                val context = LocalContext.current

                val requiredPerms = remember {
                    buildList {
                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                        add(Manifest.permission.CAMERA)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            add(Manifest.permission.BLUETOOTH_SCAN)
                            add(Manifest.permission.BLUETOOTH_CONNECT)
                            add(Manifest.permission.BLUETOOTH_ADVERTISE)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.NEARBY_WIFI_DEVICES)
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                var permsMissing by remember {
                    mutableStateOf(
                        requiredPerms.any {
                            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                        }
                    )
                }
                var cameraGranted by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    )
                }

                val permLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    permsMissing = requiredPerms.any {
                        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                    }
                    cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (results.values.any { it }) {
                        TriangulatorEngine.onPermissionsGranted()
                    }
                }

                LaunchedEffect(Unit) {
                    if (permsMissing) {
                        permLauncher.launch(requiredPerms.toTypedArray())
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    TriangulatorRootScreen(
                        state = state,
                        permsMissing = permsMissing,
                        cameraGranted = cameraGranted,
                        isPreviewMode = false,
                        initialDetailedMenu = false,
                        onRequestPermissions = { permLauncher.launch(requiredPerms.toTypedArray()) }
                    )

                    if (isStealthDimmed) {
                        StealthBlackoutOverlay(state = state)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        wakeScreenBrightnessAndResetTimer()
    }

    override fun onPause() {
        idleHandler.removeCallbacks(enterStealthDimRunnable)
        isStealthDimmed = false
        swallowWakeGesture = false
        setWindowBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        super.onPause()
    }

    override fun onDestroy() {
        idleHandler.removeCallbacks(enterStealthDimRunnable)
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (isStealthDimmed && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            wakeScreenBrightnessAndResetTimer()
            swallowWakeGesture = true
            return true
        }
        if (swallowWakeGesture) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                swallowWakeGesture = false
            }
            return true
        }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN ||
            ev.actionMasked == MotionEvent.ACTION_UP ||
            ev.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            scheduleStealthDim()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun wakeScreenBrightnessAndResetTimer() {
        isStealthDimmed = false
        setWindowBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        scheduleStealthDim()
    }

    private fun scheduleStealthDim() {
        idleHandler.removeCallbacks(enterStealthDimRunnable)
        idleHandler.postDelayed(enterStealthDimRunnable, IDLE_DIM_DELAY_MS)
    }

    private fun setWindowBrightness(value: Float) {
        val lp = window.attributes
        if (lp.screenBrightness != value) {
            lp.screenBrightness = value
            window.attributes = lp
        }
    }
}

@Composable
private fun StealthBlackoutOverlay(state: TriangulatorUiState) {
    // Gentle minute-based drift prevents AMOLED burn-in while staying virtually dark
    val minuteSlot = remember(state.orangePiStatusLabel, state.localWifiIp) {
        ((System.currentTimeMillis() / 60_000L) % 5L).toInt()
    }
    val offsetY = (minuteSlot - 2) * 18

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(top = (offsetY + 60).coerceAtLeast(0).dp, bottom = (60 - offsetY).coerceAtLeast(0).dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${state.localDisplayName} • tryb nocny (0.01)",
                color = Color(0xFF1F3B4D),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "Orange Pi: ${state.orangePiStatusLabel}",
                color = Color(0xFF172E3D),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Dotknij ekranu, aby rozjaśnić",
                color = Color(0xFF132530),
                fontSize = 10.sp
            )
        }
    }
}

@Composable
fun TriangulatorRootScreen(
    state: TriangulatorUiState,
    permsMissing: Boolean,
    cameraGranted: Boolean,
    isPreviewMode: Boolean,
    initialDetailedMenu: Boolean = false,
    onRequestPermissions: () -> Unit
) {
    var isDetailedMenu by remember { mutableStateOf(initialDetailedMenu) }
    var simplePage by remember { mutableStateOf(SimpleMenuPage.HOME) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedTargetKey by remember { mutableStateOf<String?>(null) }
    var showInfoGuide by remember { mutableStateOf(false) }

    BackHandler(enabled = showInfoGuide) {
        showInfoGuide = false
    }
    BackHandler(enabled = !showInfoGuide && !isDetailedMenu && simplePage != SimpleMenuPage.HOME) {
        simplePage = SimpleMenuPage.HOME
    }

    val filteredTargets = remember(state.rfTargets3D, state.rfFilter) {
        state.rfTargets3D.filter { t ->
            when (state.rfFilter) {
                RfFilterCategory.ALL -> true
                RfFilterCategory.WIFI -> t.isWifi
                RfFilterCategory.BLE -> !t.isWifi
                RfFilterCategory.CARS -> t.type == RfTargetType.CAR_SYSTEM
                RfFilterCategory.PHONES -> t.type == RfTargetType.PHONE_DEVICE
                RfFilterCategory.WEARABLES -> t.type == RfTargetType.WEARABLE
                RfFilterCategory.LOCKED_3D -> t.observerCount >= 3 || t.has3dVerticalSpread
            }
        }
    }

    if (showInfoGuide) {
        Scaffold(containerColor = TacticalColors.background) { pad ->
            Box(modifier = Modifier.fillMaxSize().padding(pad)) {
                InfoGuideOverlay(
                    onClose = { showInfoGuide = false },
                    onLaunchLiveDemo = {
                        if (!state.isSimulationDemoActive) {
                            TriangulatorEngine.toggleDemo6NodeScenario()
                        }
                        showInfoGuide = false
                        if (!isDetailedMenu) simplePage = SimpleMenuPage.MEASURE_FIELD else selectedTab = 0
                    }
                )
            }
        }
        return
    }

    Scaffold(
        containerColor = TacticalColors.background,
        bottomBar = {
            if (isDetailedMenu) {
                NavigationBar(containerColor = Color(0xFF0B1222)) {
                    val tabs = listOf(
                        Triple(0, "Map", Icons.Default.Map),
                        Triple(1, "3D Radar", Icons.Default.Radar),
                        Triple(2, "Optical", Icons.Default.FlashlightOn),
                        Triple(3, "Mesh", Icons.Default.Hub)
                    )
                    tabs.forEach { (idx, title, icon) ->
                        NavigationBarItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = { Icon(icon, contentDescription = title) },
                            label = { Text(title, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF22D3EE),
                                selectedTextColor = Color(0xFF22D3EE),
                                indicatorColor = Color(0xFF164E63),
                                unselectedIconColor = Color(0xFF94A3B8),
                                unselectedTextColor = Color(0xFF94A3B8)
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TacticalHeaderBar(
                state = state,
                permsMissing = permsMissing,
                isDetailedMenu = isDetailedMenu,
                onToggleMenuMode = { isDetailedMenu = !isDetailedMenu },
                onOpenInfo = { showInfoGuide = true },
                onRequestPermissions = onRequestPermissions
            )

            if (!isDetailedMenu) {
                SimpleMenuShell(
                    state = state,
                    simplePage = simplePage,
                    filteredTargets = filteredTargets,
                    selectedTargetKey = selectedTargetKey,
                    cameraGranted = cameraGranted,
                    isPreviewMode = isPreviewMode,
                    onSelectPage = { simplePage = it },
                    onSelectTarget = { selectedTargetKey = it },
                    onOpenDetailedMenu = { targetTab ->
                        selectedTab = targetTab
                        isDetailedMenu = true
                    },
                    onOpenInfo = { showInfoGuide = true },
                    onRequestPermissions = onRequestPermissions
                )
            } else {
                when (selectedTab) {
                    0 -> MapAndSurveyTab(
                        state = state,
                        filteredTargets = filteredTargets,
                        selectedTargetKey = selectedTargetKey,
                        isPreviewMode = isPreviewMode,
                        onSelectTarget = { selectedTargetKey = it }
                    )
                    1 -> Radar3DTab(
                        state = state,
                        filteredTargets = filteredTargets,
                        selectedTargetKey = selectedTargetKey,
                        onSelectTarget = { selectedTargetKey = it }
                    )
                    2 -> OpticalMorseTab(
                        state = state,
                        cameraGranted = cameraGranted,
                        isPreviewMode = isPreviewMode,
                        onRequestPermissions = onRequestPermissions
                    )
                    3 -> MeshAndHistoryTab(state = state)
                }
            }
        }
    }
}

@Composable
private fun TacticalHeaderBar(
    state: TriangulatorUiState,
    permsMissing: Boolean,
    isDetailedMenu: Boolean,
    onToggleMenuMode: () -> Unit,
    onOpenInfo: () -> Unit,
    onRequestPermissions: () -> Unit
) {
    Surface(
        color = Color(0xFF0B1222),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (state.nodes.size >= 2) Color(0xFF10B981) else Color(0xFF22D3EE))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "DroidTriangulator",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.width(6.dp))
                    BadgeChip(
                        text = "${state.nodes.size}/6",
                        bg = Color(0xFF064E3B),
                        fg = Color(0xFF34D399)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onOpenInfo,
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = "Info",
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "Info",
                                color = Color(0xFFFDE68A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        onClick = onToggleMenuMode,
                        color = if (isDetailedMenu) Color(0xFF164E63) else Color(0xFF1E293B),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                Icons.Default.Tune,
                                contentDescription = null,
                                tint = Color(0xFF22D3EE),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isDetailedMenu) "Simple Menu" else "Detailed Menu",
                                color = Color(0xFF22D3EE),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(3.dp))
            Text(
                text = state.statusBanner,
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (permsMissing) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    onClick = onRequestPermissions,
                    color = Color(0xFF7C2D12),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tap to allow Location, Bluetooth, Wi-Fi & Camera permissions",
                        color = Color(0xFFFED7AA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

// =====================================================================
// SIMPLIFIED MENU (Main Easy Hub + 4 Clean Task Pages + Detailed Button)
// =====================================================================

@Composable
private fun SimpleMenuShell(
    state: TriangulatorUiState,
    simplePage: SimpleMenuPage,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    cameraGranted: Boolean,
    isPreviewMode: Boolean,
    onSelectPage: (SimpleMenuPage) -> Unit,
    onSelectTarget: (String?) -> Unit,
    onOpenDetailedMenu: (Int) -> Unit,
    onOpenInfo: () -> Unit,
    onRequestPermissions: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (simplePage != SimpleMenuPage.HOME) {
            Surface(color = Color(0xFF0F172A), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Surface(
                        onClick = { onSelectPage(SimpleMenuPage.HOME) },
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Back to Menu", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    val pageTitle = when (simplePage) {
                        SimpleMenuPage.LINK_PHONES -> "Link Phones (1-6)"
                        SimpleMenuPage.MEASURE_FIELD -> "Measure Field & Area"
                        SimpleMenuPage.DEVICE_RADAR -> "Device Radar (1-6)"
                        SimpleMenuPage.OPTICAL_MORSE -> "Flashlight Morse"
                        SimpleMenuPage.HOME -> ""
                    }
                    Text(pageTitle, color = Color(0xFF22D3EE), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        when (simplePage) {
            SimpleMenuPage.HOME -> SimpleHomeLauncher(
                state = state,
                onSelectPage = onSelectPage,
                onOpenDetailedMenu = onOpenDetailedMenu,
                onOpenInfo = onOpenInfo
            )
            SimpleMenuPage.LINK_PHONES -> SimpleLinkPhonesView(state = state)
            SimpleMenuPage.MEASURE_FIELD -> SimpleMeasureFieldView(
                state = state,
                filteredTargets = filteredTargets,
                selectedTargetKey = selectedTargetKey,
                isPreviewMode = isPreviewMode,
                onSelectTarget = onSelectTarget
            )
            SimpleMenuPage.DEVICE_RADAR -> SimpleDeviceRadarView(
                state = state,
                filteredTargets = filteredTargets,
                selectedTargetKey = selectedTargetKey,
                onSelectTarget = onSelectTarget
            )
            SimpleMenuPage.OPTICAL_MORSE -> OpticalMorseTab(
                state = state,
                cameraGranted = cameraGranted,
                isPreviewMode = isPreviewMode,
                onRequestPermissions = onRequestPermissions
            )
        }
    }
}

@Composable
private fun SimpleHomeLauncher(
    state: TriangulatorUiState,
    onSelectPage: (SimpleMenuPage) -> Unit,
    onOpenDetailedMenu: (Int) -> Unit,
    onOpenInfo: () -> Unit
) {
    val fieldBadge = when {
        state.surveyStats.perimeterNodeCount >= 3 -> formatArea(state.surveyStats.areaSqM)
        state.surveyStats.edges.isNotEmpty() -> formatMeters(state.surveyStats.edges.first().distance2dM)
        else -> "${state.nodes.size}/6 Ready"
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                color = Color(0xFF0F172A),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column {
                        Text("Quick Mode • ${state.role.label}", color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            "${state.nodes.size} of 6 phones linked • ${state.activeTransportLabel}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                    FilterChip(
                        selected = state.isSimulationDemoActive,
                        onClick = { TriangulatorEngine.toggleDemo6NodeScenario() },
                        label = { Text(if (state.isSimulationDemoActive) "Demo ON" else "6-Phone Demo", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF78350F),
                            selectedLabelColor = Color(0xFFFDE68A)
                        )
                    )
                }
            }
        }

        item {
            SimpleBigMenuCard(
                title = "1. Link Phones (1-6)",
                subtitle = "Set HOST or NODE. Auto-connect over Wi-Fi or Bluetooth without SIM.",
                badgeText = "${state.role.label} • ${state.nodes.size}/6",
                accent = Color(0xFF22D3EE),
                icon = Icons.Default.Hub,
                onClick = { onSelectPage(SimpleMenuPage.LINK_PHONES) }
            )
        }

        item {
            SimpleBigMenuCard(
                title = "2. Measure Field & Area",
                subtitle = "Straight line, height diff (Δh), and 3-6 phone parcel area on free OSM map.",
                badgeText = fieldBadge,
                accent = Color(0xFF10B981),
                icon = Icons.Default.Map,
                onClick = { onSelectPage(SimpleMenuPage.MEASURE_FIELD) }
            )
        }

        item {
            SimpleBigMenuCard(
                title = "3. Device Radar (1-6 Phones)",
                subtitle = "Scan all nearby Wi-Fi routers, phones, cars, and watches around your group.",
                badgeText = "${state.rfTargets3D.size} Found",
                accent = Color(0xFF38BDF8),
                icon = Icons.Default.Radar,
                onClick = { onSelectPage(SimpleMenuPage.DEVICE_RADAR) }
            )
        }

        item {
            SimpleBigMenuCard(
                title = "4. Flashlight Morse",
                subtitle = "Send off-grid torch Morse messages and lock bearings with the camera.",
                badgeText = if (state.isTorchTransmitting) "TX ACTIVE" else "Off-Grid",
                accent = Color(0xFFF59E0B),
                icon = Icons.Default.FlashlightOn,
                onClick = { onSelectPage(SimpleMenuPage.OPTICAL_MORSE) }
            )
        }

        item {
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenInfo,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color(0xFFFDE68A)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier.weight(0.38f)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Info", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                Button(
                    onClick = { onOpenDetailedMenu(0) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color(0xFF22D3EE)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier.weight(0.62f)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Detailed Menu", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SimpleBigMenuCard(
    title: String,
    subtitle: String,
    badgeText: String,
    accent: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(3.dp))
                Text(subtitle, color = Color(0xFF94A3B8), fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(6.dp))
                BadgeChip(text = badgeText, bg = accent.copy(alpha = 0.18f), fg = accent)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFF64748B))
        }
    }
}

@Composable
private fun SimpleLinkPhonesView(state: TriangulatorUiState) {
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Step 1: Choose This Phone's Role", color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { TriangulatorEngine.setRole(NodeRole.HOST) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.role == NodeRole.HOST) Color(0xFF0E7490) else Color(0xFF1E293B),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 4.dp)) {
                                Text("HOST", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Main Phone (1x)", fontSize = 10.sp, color = Color(0xFFCBD5E1))
                            }
                        }

                        Button(
                            onClick = { TriangulatorEngine.setRole(NodeRole.NODE) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.role == NodeRole.NODE) Color(0xFF065F46) else Color(0xFF1E293B),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 4.dp)) {
                                Text("NODE", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Field Phone (2-6)", fontSize = 10.sp, color = Color(0xFFCBD5E1))
                            }
                        }
                    }

                    Text(
                        text = "Connection: ${state.activeTransportLabel} • Mesh Key: ${state.networkSecret}",
                        color = Color(0xFF34D399),
                        fontSize = 12.sp
                    )
                    if (state.hotspotSsid.isNotBlank()) {
                        Text(
                            text = "Hotspot: ${state.hotspotSsid}  |  Pass: ${state.hotspotPass}",
                            color = Color(0xFFF59E0B),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Step 2: Linked Phones (${state.nodes.size}/6)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                FilterChip(
                    selected = state.isSimulationDemoActive,
                    onClick = { TriangulatorEngine.toggleDemo6NodeScenario() },
                    label = { Text(if (state.isSimulationDemoActive) "6-Phone Demo: ON" else "Test 6-Phone Demo", fontSize = 11.sp) }
                )
            }
        }

        items(state.nodes, key = { it.nodeId }) { node ->
            Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Column {
                        Text(
                            "#${node.slotIndex} ${node.displayName} ${if (node.isLocal) "(This Phone)" else ""}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text("${node.role.label} • ${node.placement.label} • ${node.transportLabel}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                    Text(
                        String.format(Locale.US, "Z %+.1fm", node.effectiveZ),
                        color = Color(0xFFF59E0B),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SimpleMeasureFieldView(
    state: TriangulatorUiState,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    isPreviewMode: Boolean,
    onSelectTarget: (String?) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = state.mapDisplayMode == MapDisplayMode.OSM_MAPLIBRE,
                    onClick = { TriangulatorEngine.setMapDisplayMode(MapDisplayMode.OSM_MAPLIBRE) },
                    label = { Text("OpenStreetMap", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.mapDisplayMode == MapDisplayMode.TACTICAL_GRID,
                    onClick = { TriangulatorEngine.setMapDisplayMode(MapDisplayMode.TACTICAL_GRID) },
                    label = { Text("Offline Grid", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.isSimulationDemoActive,
                    onClick = { TriangulatorEngine.toggleDemo6NodeScenario() },
                    label = { Text("6-Phone Demo", fontSize = 12.sp) }
                )
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(310.dp)
            ) {
                if (!isPreviewMode && state.mapDisplayMode == MapDisplayMode.OSM_MAPLIBRE) {
                    OsmMapLibreView(
                        state = state,
                        filteredTargets = filteredTargets,
                        selectedTargetKey = selectedTargetKey,
                        onSwitchToOfflineGrid = { TriangulatorEngine.setMapDisplayMode(MapDisplayMode.TACTICAL_GRID) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    OfflineTacticalGridView(
                        state = state,
                        filteredTargets = filteredTargets,
                        selectedTargetKey = selectedTargetKey,
                        onSelectTarget = onSelectTarget,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = if (state.surveyStats.perimeterNodeCount >= 3) "Parcel Area" else "Distance",
                    value = if (state.surveyStats.perimeterNodeCount >= 3) {
                        formatArea(state.surveyStats.areaSqM)
                    } else if (state.surveyStats.edges.isNotEmpty()) {
                        formatMeters(state.surveyStats.edges.first().distance2dM)
                    } else "—",
                    accent = Color(0xFF10B981),
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Perimeter",
                    value = if (state.surveyStats.perimeterM > 0.0) formatMeters(state.surveyStats.perimeterM) else "—",
                    accent = Color(0xFF38BDF8),
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Height ΔZ",
                    value = String.format(Locale.US, "%.2f m", state.surveyStats.elevationSpanM),
                    accent = Color(0xFFF59E0B),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { TriangulatorEngine.calibrateZeroAltitudeTogether() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color(0xFF22D3EE)),
                    modifier = Modifier.weight(1f)
                ) { Text("Zero Height", fontSize = 12.sp) }

                Button(
                    onClick = { TriangulatorEngine.saveCurrentSurvey() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF065F46), contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Parcel", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SimpleDeviceRadarView(
    state: TriangulatorUiState,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    onSelectTarget: (String?) -> Unit
) {
    var show3dView by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nearby RF Radar (${state.nodes.size}/6 Phones Active)", color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "Detects external Wi-Fi routers, phones, car systems, and Wear OS watches around all connected phones.",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { TriangulatorEngine.triggerManualRfScan() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164E63), contentColor = Color(0xFF22D3EE)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan All Now", fontSize = 12.sp)
                        }
                        FilterChip(
                            selected = show3dView,
                            onClick = { show3dView = !show3dView },
                            label = { Text(if (show3dView) "3D Radar: ON" else "Show 3D Radar", fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        if (show3dView) {
            item {
                SpatialRadar3DCanvas(
                    state = state,
                    filteredTargets = filteredTargets,
                    selectedTargetKey = selectedTargetKey,
                    onSelectTarget = onSelectTarget,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                )
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                RfFilterCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = state.rfFilter == cat,
                        onClick = { TriangulatorEngine.setRfFilter(cat) },
                        label = { Text(cat.label, fontSize = 11.sp) }
                    )
                }
            }
        }

        if (filteredTargets.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                    Text(
                        text = "No nearby devices matched yet. Tap 'Scan All Now' or enable '6-Phone Demo' on Home to preview 3D multi-phone radar.",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(filteredTargets, key = { it.targetKey }) { target ->
                val isSel = target.targetKey == selectedTargetKey
                RfTargetDetailCard(
                    target = target,
                    isSelected = isSel,
                    onClick = { onSelectTarget(if (isSel) null else target.targetKey) }
                )
            }
        }
    }
}

// =====================================================================
// DETAILED MENU TABS (Full Pro Controls)
// =====================================================================

@Composable
private fun MapAndSurveyTab(
    state: TriangulatorUiState,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    isPreviewMode: Boolean,
    onSelectTarget: (String?) -> Unit
) {
    val localNode = state.nodes.firstOrNull { it.isLocal }
    var saveTitle by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = state.mapDisplayMode == MapDisplayMode.OSM_MAPLIBRE,
                    onClick = { TriangulatorEngine.setMapDisplayMode(MapDisplayMode.OSM_MAPLIBRE) },
                    label = { Text("OpenStreetMap", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.mapDisplayMode == MapDisplayMode.TACTICAL_GRID,
                    onClick = { TriangulatorEngine.setMapDisplayMode(MapDisplayMode.TACTICAL_GRID) },
                    label = { Text("Offline Grid", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = state.isSimulationDemoActive,
                    onClick = { TriangulatorEngine.toggleDemo6NodeScenario() },
                    label = { Text(if (state.isSimulationDemoActive) "Demo 6-Node: ON" else "6-Node Demo", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF78350F),
                        selectedLabelColor = Color(0xFFFDE68A)
                    )
                )
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
            ) {
                if (!isPreviewMode && state.mapDisplayMode == MapDisplayMode.OSM_MAPLIBRE) {
                    OsmMapLibreView(
                        state = state,
                        filteredTargets = filteredTargets,
                        selectedTargetKey = selectedTargetKey,
                        onSwitchToOfflineGrid = { TriangulatorEngine.setMapDisplayMode(MapDisplayMode.TACTICAL_GRID) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    OfflineTacticalGridView(
                        state = state,
                        filteredTargets = filteredTargets,
                        selectedTargetKey = selectedTargetKey,
                        onSelectTarget = onSelectTarget,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Primary Geodetic Stats Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Field Survey & Parcel Geometry", color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricTile(
                            label = if (state.surveyStats.perimeterNodeCount >= 3) "Parcel Area" else "2-Phone Dist",
                            value = if (state.surveyStats.perimeterNodeCount >= 3) {
                                formatArea(state.surveyStats.areaSqM)
                            } else if (state.surveyStats.edges.isNotEmpty()) {
                                formatMeters(state.surveyStats.edges.first().distance2dM)
                            } else "—",
                            accent = Color(0xFF10B981),
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = if (state.surveyStats.perimeterNodeCount >= 3) "Perimeter" else "3D Distance",
                            value = if (state.surveyStats.perimeterNodeCount >= 3) {
                                formatMeters(state.surveyStats.perimeterM)
                            } else if (state.surveyStats.edges.isNotEmpty()) {
                                formatMeters(state.surveyStats.edges.first().distance3dM)
                            } else "—",
                            accent = Color(0xFF38BDF8),
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "Height Span ΔZ",
                            value = String.format(Locale.US, "%.2f m", state.surveyStats.elevationSpanM),
                            accent = Color(0xFFF59E0B),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { TriangulatorEngine.calibrateZeroAltitudeTogether() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color(0xFF22D3EE)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Zero Height", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { TriangulatorEngine.startGpsAveraging() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color(0xFF34D399)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (state.isGpsAveraging) "Averaging..." else "GPS Avg 6s", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { TriangulatorEngine.saveCurrentSurvey(saveTitle) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF065F46), contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Local Phone Placement (Perimeter vs Stairwell 3D Elevation / Depression)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This Phone Survey Role & Elevation (Z)", color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = state.placement == NodeSurveyPlacement.PERIMETER,
                            onClick = { TriangulatorEngine.setPlacement(NodeSurveyPlacement.PERIMETER) },
                            label = { Text("Perimeter Corner", fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = state.placement == NodeSurveyPlacement.ELEVATION_3D,
                            onClick = { TriangulatorEngine.setPlacement(NodeSurveyPlacement.ELEVATION_3D) },
                            label = { Text("Stairwell 3D Height", fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val zNow = localNode?.effectiveZ ?: 0.0
                    val baroText = if (localNode?.hasBarometer == true) {
                        String.format(Locale.US, "Baro %.2f hPa (Ref %.2f)", localNode.pressureHpa, state.referencePressureHpa)
                    } else {
                        "No barometer — use manual Z floor offset"
                    }
                    Text(
                        text = String.format(Locale.US, "Current Z: %+.2f m  •  %s", zNow, baroText),
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        val curManual = localNode?.manualZOffsetM ?: 0.0
                        OutlinedButton(
                            onClick = { TriangulatorEngine.setManualZOffset(curManual - 3.0, true) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("-3m (-1F)", fontSize = 11.sp) }
                        OutlinedButton(
                            onClick = { TriangulatorEngine.setManualZOffset(0.0, false) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Auto Baro", fontSize = 11.sp) }
                        OutlinedButton(
                            onClick = { TriangulatorEngine.setManualZOffset(curManual + 3.0, true) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("+3m (+1F)", fontSize = 11.sp) }
                    }
                }
            }
        }

        // Pairwise / Perimeter Distances
        if (state.surveyStats.allPairLinks.isNotEmpty()) {
            item {
                Text(
                    text = "Straight-Line & Elevation Links (${state.surveyStats.allPairLinks.size})",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(state.surveyStats.allPairLinks) { edge ->
                Surface(
                    color = Color(0xFF0F172A),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${edge.fromLabel}  ↔  ${edge.toLabel}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                String.format(Locale.US, "Bearing %.0f°  •  3D: %s", edge.bearingDeg, formatMeters(edge.distance3dM)),
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatMeters(edge.distance2dM), color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                String.format(Locale.US, "Δh %+.2f m", edge.deltaHeightM),
                                color = if (kotlin.math.abs(edge.deltaHeightM) >= 1.0) Color(0xFFF59E0B) else Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Radar3DTab(
    state: TriangulatorUiState,
    filteredTargets: List<TriangulatedTarget3D>,
    selectedTargetKey: String?,
    onSelectTarget: (String?) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            SpatialRadar3DCanvas(
                state = state,
                filteredTargets = filteredTargets,
                selectedTargetKey = selectedTargetKey,
                onSelectTarget = onSelectTarget,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
            )
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                Button(
                    onClick = { TriangulatorEngine.triggerManualRfScan() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164E63), contentColor = Color(0xFF22D3EE)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Scan RF", fontSize = 11.sp)
                }

                RfFilterCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = state.rfFilter == cat,
                        onClick = { TriangulatorEngine.setRfFilter(cat) },
                        label = { Text(cat.label, fontSize = 11.sp) }
                    )
                }
            }
        }

        if (filteredTargets.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                    Text(
                        text = "No external Wi-Fi or Bluetooth targets matched this filter yet. Tap Scan RF or enable 6-Node Demo on Map tab to inspect stairwell 3D radar.",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(filteredTargets, key = { it.targetKey }) { target ->
                val isSel = target.targetKey == selectedTargetKey
                RfTargetDetailCard(
                    target = target,
                    isSelected = isSel,
                    onClick = { onSelectTarget(if (isSel) null else target.targetKey) }
                )
            }
        }
    }
}

@Composable
private fun RfTargetDetailCard(
    target: TriangulatedTarget3D,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val accent = targetTypeColor(target.type)
    val icon = when (target.type) {
        RfTargetType.WIFI_ROUTER -> Icons.Default.Router
        RfTargetType.PHONE_DEVICE -> Icons.Default.PhoneAndroid
        RfTargetType.CAR_SYSTEM -> Icons.Default.DirectionsCar
        RfTargetType.WEARABLE -> Icons.Default.Watch
        RfTargetType.IOT_BEACON -> Icons.Default.Sensors
        RfTargetType.UNKNOWN -> if (target.isWifi) Icons.Default.Wifi else Icons.Default.Bluetooth
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = if (isSelected) Color(0xFF172554) else Color(0xFF0F172A)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) accent else Color(0xFF1E293B),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(target.displayName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${target.macAddress} • ${target.vendor}", color = Color(0xFF94A3B8), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${target.bestRssiDbm} dBm", color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(
                        String.format(Locale.US, "ΔZ %+.1fm • %d/%d", target.estimatedZ, target.observerCount, 6),
                        color = if (target.has3dVerticalSpread) Color(0xFFF59E0B) else Color(0xFF94A3B8),
                        fontSize = 10.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                BadgeChip(text = target.type.label, bg = accent.copy(alpha = 0.16f), fg = accent)
                if (target.securityProtocol.isNotBlank()) {
                    BadgeChip(
                        text = target.securityProtocol,
                        bg = if (target.securityProtocol.contains("OPEN") || target.securityProtocol.contains("WEP")) Color(0xFF7F1D1D) else Color(0xFF1E293B),
                        fg = if (target.securityProtocol.contains("OPEN") || target.securityProtocol.contains("WEP")) Color(0xFFFCA5A5) else Color(0xFFCBD5E1)
                    )
                }
                if (target.bandChannelLabel.isNotBlank()) {
                    BadgeChip(text = target.bandChannelLabel, bg = Color(0xFF1E293B), fg = Color(0xFF94A3B8))
                }
                if (target.supportsRtt) {
                    BadgeChip(text = "802.11mc RTT", bg = Color(0xFF064E3B), fg = Color(0xFF34D399))
                }
                BadgeChip(
                    text = String.format(Locale.US, "~%.1fm (%d%%)", target.distanceFromOriginM, target.confidencePct),
                    bg = Color(0xFF1E293B),
                    fg = Color(0xFF22D3EE)
                )
            }
        }
    }
}

@Composable
private fun OpticalMorseTab(
    state: TriangulatorUiState,
    cameraGranted: Boolean,
    isPreviewMode: Boolean,
    onRequestPermissions: () -> Unit
) {
    var txMessage by remember { mutableStateOf("SOS TRI") }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Off-Grid Flashlight Morse TX (No Wi-Fi / BT / SIM / GPS)",
                        color = Color(0xFFF59E0B),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = txMessage,
                        onValueChange = { txMessage = it },
                        label = { Text("Morse Text / Node ID") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF22D3EE),
                            unfocusedBorderColor = Color(0xFF334155),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { TriangulatorEngine.startMorseTx(txMessage, repeatBeacon = false) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164E63), contentColor = Color(0xFF22D3EE)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Send Text", fontSize = 11.sp) }

                        Button(
                            onClick = { TriangulatorEngine.sendPositionViaMorse(repeatBeacon = false) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF065F46), contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Send GPS+ID", fontSize = 11.sp) }

                        Button(
                            onClick = { TriangulatorEngine.startMorseTx(txMessage, repeatBeacon = true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF78350F), contentColor = Color(0xFFFDE68A)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Beacon", fontSize = 11.sp) }

                        if (state.isTorchTransmitting) {
                            Button(
                                onClick = { TriangulatorEngine.stopMorseTx() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7F1D1D), contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop", modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto Optical Fallback", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Auto-pulse GPS+ID via torch if Wi-Fi & BT Host link drops", color = Color(0xFF94A3B8), fontSize = 10.sp)
                        }
                        Switch(
                            checked = state.autoOpticalFallbackEnabled,
                            onCheckedChange = { TriangulatorEngine.setAutoOpticalFallback(it) }
                        )
                    }

                    if (state.opticalNodesReceivedCount > 0) {
                        Text(
                            text = "Optical Relay Active: ${state.opticalNodesReceivedCount} node(s) plotted on map from Morse",
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (state.txProgressLabel.isNotBlank()) {
                        Text(state.txProgressLabel, color = Color(0xFF34D399), fontSize = 11.sp)
                    }
                }
            }
        }

        // Camera RX + Bearing Triangulation
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Camera Flash Lock & Morse Decoder RX",
                        color = Color(0xFF22D3EE),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )

                    if (cameraGranted && !isPreviewMode) {
                        OpticalCameraView(
                            rxLuminanceNorm = state.rxLuminanceNorm,
                            hotspotDetected = state.rxHotspotDetected,
                            hotspotXNorm = state.rxHotspotXNorm,
                            hotspotYNorm = state.rxHotspotYNorm,
                            opticalBearingDeg = state.rxOpticalBearingDeg,
                            onFrameAnalyzed = { proxy -> TriangulatorEngine.updateOpticalRxFrame(proxy) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                        )
                    } else {
                        Surface(
                            onClick = onRequestPermissions,
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, tint = Color(0xFF22D3EE), modifier = Modifier.size(32.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (isPreviewMode) "Live CameraX Optical RX View" else "Tap to Grant Camera Permission for Optical Lock",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    Text(
                        text = "Bright Spot Threshold: ${(state.rxThresholdNorm * 100).toInt()}%  (Current Peak: ${(state.rxLuminanceNorm * 100).toInt()}%)",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                    LinearProgressIndicator(
                        progress = { state.rxLuminanceNorm },
                        color = if (state.rxHotspotDetected) Color(0xFF10B981) else Color(0xFF22D3EE),
                        trackColor = Color(0xFF1E293B),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Slider(
                        value = state.rxThresholdNorm,
                        onValueChange = { TriangulatorEngine.setRxThreshold(it) },
                        valueRange = 0.45f..0.96f
                    )

                    Surface(
                        color = Color(0xFF060B16),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Decoded Optical Morse:", color = Color(0xFF94A3B8), fontSize = 10.sp)
                            Text(
                                text = state.rxDecodedMorse.ifBlank { "(aim camera at blinking companion torch...)" },
                                color = Color(0xFF34D399),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (state.rxPulsePatternDebug.isNotBlank()) {
                                Text("Buffer: ${state.rxPulsePatternDebug}", color = Color(0xFFF59E0B), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { TriangulatorEngine.recordOpticalBearingLock() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF065F46), contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) { Text("Lock Bearing Ray", fontSize = 11.sp) }

                        OutlinedButton(
                            onClick = { TriangulatorEngine.addDemoPartnerOpticalBearing() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) { Text("+2nd Ray Demo", fontSize = 11.sp) }

                        OutlinedButton(
                            onClick = {
                                TriangulatorEngine.clearOpticalRx()
                                TriangulatorEngine.clearOpticalBearings()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) { Text("Clear", fontSize = 11.sp) }
                    }

                    state.opticalFix?.let { fix ->
                        Surface(
                            color = Color(0xFF4C0519),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "OPTICAL 2-RAY FIX: X=%.1fm, Y=%.1fm (Dist %.1fm, Crossing %.1f°)",
                                    fix.x, fix.y, fix.distanceFromOriginM, fix.rayAngleDeg
                                ),
                                color = Color(0xFFFECDD3),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeshAndHistoryTab(state: TriangulatorUiState) {
    var nameInput by remember(state.localDisplayName) { mutableStateOf(state.localDisplayName) }
    var secretInput by remember(state.networkSecret) { mutableStateOf(state.networkSecret) }
    var expandedSurveyId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zero-SIM Mesh Role & Transport", color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold, fontSize = 13.sp)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = state.role == NodeRole.HOST,
                            onClick = { TriangulatorEngine.setRole(NodeRole.HOST) },
                            label = { Text("HOST (Coordinator)", fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = state.role == NodeRole.NODE,
                            onClick = { TriangulatorEngine.setRole(NodeRole.NODE) },
                            label = { Text("NODE (Field 2-6)", fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("Phone Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = secretInput,
                            onValueChange = { secretInput = it },
                            label = { Text("Mesh Key") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            TriangulatorEngine.setDisplayName(nameInput)
                            TriangulatorEngine.setNetworkSecret(secretInput)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164E63), contentColor = Color(0xFF22D3EE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Apply Name & Mesh Secret", fontSize = 12.sp)
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        TransportMode.entries.forEach { m ->
                            FilterChip(
                                selected = state.transportMode == m,
                                onClick = { TriangulatorEngine.setTransportMode(m) },
                                label = { Text(m.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    Surface(color = Color(0xFF060B16), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Transport: ${state.activeTransportLabel}", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("Local Wi-Fi IP: ${state.localWifiIp.ifBlank { "No Wi-Fi (BT Mesh ready)" }}", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                            if (state.hotspotSsid.isNotBlank()) {
                                Text("Hotspot: ${state.hotspotSsid}  |  Pass: ${state.hotspotPass}", color = Color(0xFFF59E0B), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            var opiUrlInput by remember(state.orangePiUrl) { mutableStateOf(state.orangePiUrl) }
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Orange Pi Live (Panel 3D :5055)", color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Pasywny uplink Wi-Fi (2.4/5/6 GHz) + BLE + sensory", color = Color(0xFF94A3B8), fontSize = 10.sp)
                        }
                        Switch(
                            checked = state.orangePiEnabled,
                            onCheckedChange = { enabled ->
                                TriangulatorEngine.setOrangePiConfig(enabled, opiUrlInput)
                            }
                        )
                    }
                    OutlinedTextField(
                        value = opiUrlInput,
                        onValueChange = { opiUrlInput = it },
                        label = { Text("Adres URL (/api/ingest)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.orangePiStatusLabel,
                            color = if (state.orangePiStatusLabel.startsWith("OK")) Color(0xFF34D399) else Color(0xFFF59E0B),
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { TriangulatorEngine.setOrangePiConfig(state.orangePiEnabled, opiUrlInput) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF065F46), contentColor = Color(0xFF6EE7B7))
                        ) {
                            Text("Zapisz", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Text("Connected Phones (${state.nodes.size}/6)", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        items(state.nodes, key = { it.nodeId }) { node ->
            Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(11.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "#${node.slotIndex} ${node.displayName} ${if (node.isLocal) "(You)" else ""}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "${node.role.label} • ${node.placement.label} • ${node.transportLabel}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                        Text(
                            text = if (node.hasValidGps) {
                                String.format(Locale.US, "GPS %.5f, %.5f (±%.1fm)", node.lat, node.lon, node.gpsAccuracyM)
                            } else "No GPS lock (using local/baro)",
                            color = Color(0xFF64748B),
                            fontSize = 10.sp
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            String.format(Locale.US, "Z: %+.2fm", node.effectiveZ),
                            color = Color(0xFFF59E0B),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text("Az ${node.azimuthDeg.toInt()}° • ${node.batteryPct}%", color = Color(0xFF94A3B8), fontSize = 10.sp)
                    }
                }
            }
        }

        item {
            Text("Saved Parcel & RF Surveys (${state.savedSurveys.size})", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        if (state.savedSurveys.isEmpty()) {
            item {
                Text("No saved surveys yet. Tap 'Save' on the Map tab to store coordinates + GeoJSON.", color = Color(0xFF64748B), fontSize = 12.sp)
            }
        } else {
            items(state.savedSurveys, key = { it.id }) { rec ->
                val sdf = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
                val expanded = expandedSurveyId == rec.id
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedSurveyId = if (expanded) null else rec.id }
                ) {
                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rec.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(
                                    "${sdf.format(Date(rec.savedAtMs))} • ${rec.nodeCount} phones • ${rec.rfTargetCount} RF",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                            }
                            IconButton(onClick = { TriangulatorEngine.deleteSavedSurvey(rec.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete survey", tint = Color(0xFFF87171))
                            }
                        }
                        Text(
                            "Area: ${formatArea(rec.areaSqM)} | Perim: ${formatMeters(rec.perimeterM)} | ΔZ: ${String.format(Locale.US, "%.1fm", rec.elevationSpanM)}",
                            color = Color(0xFF34D399),
                            fontSize = 11.sp
                        )
                        if (expanded && rec.geoJsonPreview.isNotBlank()) {
                            Surface(color = Color(0xFF060B16), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = rec.geoJsonPreview.take(900),
                                    color = Color(0xFF94A3B8),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        color = Color(0xFF060B16),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)) {
            Text(label, color = Color(0xFF94A3B8), fontSize = 10.sp)
            Spacer(Modifier.height(2.dp))
            Text(value, color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BadgeChip(text: String, bg: Color, fg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

private fun buildSamplePreviewState(): TriangulatorUiState {
    val sampleNodes = listOf(
        NodeTelemetry("N1", "Host-S20", 1, NodeRole.HOST, NodeSurveyPlacement.PERIMETER, localX = 0.0, localY = 0.0, manualZOffsetM = 0.0, useManualZ = true, hasBarometer = true, pressureHpa = 1013.2f),
        NodeTelemetry("N2", "Node-2", 2, NodeRole.NODE, NodeSurveyPlacement.PERIMETER, localX = 42.0, localY = 2.0, manualZOffsetM = 0.2, useManualZ = true),
        NodeTelemetry("N3", "Node-3", 3, NodeRole.NODE, NodeSurveyPlacement.PERIMETER, localX = 44.0, localY = 34.0, manualZOffsetM = 0.5, useManualZ = true),
        NodeTelemetry("N4", "Node-4", 4, NodeRole.NODE, NodeSurveyPlacement.PERIMETER, localX = 3.0, localY = 31.0, manualZOffsetM = -0.3, useManualZ = true),
        NodeTelemetry("N5", "Stair +2F", 5, NodeRole.NODE, NodeSurveyPlacement.ELEVATION_3D, localX = 20.0, localY = 16.0, manualZOffsetM = 6.4, useManualZ = true),
        NodeTelemetry("N6", "Base -1F", 6, NodeRole.NODE, NodeSurveyPlacement.ELEVATION_3D, localX = 22.0, localY = 18.0, manualZOffsetM = -3.1, useManualZ = true)
    )
    val (projected, stats) = GeodesyAndMathEngine.computeSurvey(sampleNodes, 1013.25f)
    return TriangulatorUiState(
        localNodeId = "N1",
        localDisplayName = "Host-S20",
        role = NodeRole.HOST,
        mapDisplayMode = MapDisplayMode.TACTICAL_GRID,
        nodes = projected,
        surveyStats = stats,
        activeTransportLabel = "Host Hotspot",
        statusBanner = "HOST Mesh Active — 6/6 Phones Linked",
        isSimulationDemoActive = true
    )
}

@Preview(showBackground = true, widthDp = 412, heightDp = 860)
@Composable
fun TriangulatorSimpleHomePreview() {
    MaterialTheme(colorScheme = TacticalColors) {
        TriangulatorRootScreen(
            state = buildSamplePreviewState(),
            permsMissing = false,
            cameraGranted = true,
            isPreviewMode = true,
            initialDetailedMenu = false,
            onRequestPermissions = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 860)
@Composable
fun TriangulatorMapPreview() {
    MaterialTheme(colorScheme = TacticalColors) {
        TriangulatorRootScreen(
            state = buildSamplePreviewState(),
            permsMissing = false,
            cameraGranted = true,
            isPreviewMode = true,
            initialDetailedMenu = true,
            onRequestPermissions = {}
        )
    }
}
