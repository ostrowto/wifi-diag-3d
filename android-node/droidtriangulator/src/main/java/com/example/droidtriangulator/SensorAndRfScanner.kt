package com.example.droidtriangulator

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.ScanResult as WifiScanResult
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Hardware Sensor Suite + Passive Wi-Fi & Bluetooth RF Radar Scanner.
 * Captures:
 * - GNSS Coordinates (with optional multi-sample averaging for field/parcel precision)
 * - Barometer (Sensor.TYPE_PRESSURE) for relative elevation & stairwell depression
 * - Compass Azimuth & Pitch (Sensor.TYPE_ROTATION_VECTOR) for camera optical bearing
 * - Passive Wi-Fi ScanResults (SSID, BSSID, RSSI, Freq/Channel, Security Protocols, RTT)
 * - Passive BLE + Classic BT devices (Phones, Car Infotainment, Wear OS, Watches, Beacons)
 */
class SensorAndRfScanner(private val context: Context) {

    companion object {
        private const val TAG = "TriSensorRf"
        private const val INTERNAL_MESH_UUID_PREFIX = "0000fd8a"

        private val OUI_VENDORS = mapOf(
            "00:1A:79" to "Ubiquiti",
            "74:83:C2" to "Ubiquiti",
            "FC:EC:DA" to "Ubiquiti",
            "F0:9F:C2" to "Ubiquiti",
            "E4:8D:8C" to "MikroTik",
            "D4:CA:6D" to "MikroTik",
            "4C:5E:0C" to "MikroTik",
            "50:C7:BF" to "TP-Link",
            "B0:95:75" to "TP-Link",
            "C0:25:E9" to "TP-Link",
            "98:DA:C4" to "TP-Link",
            "E8:94:F6" to "TP-Link",
            "04:D4:C4" to "ASUS",
            "AC:9E:17" to "ASUS",
            "2C:FD:A1" to "ASUS",
            "A0:40:A0" to "Netgear",
            "C4:04:15" to "Netgear",
            "00:1B:63" to "Apple",
            "F0:18:98" to "Apple",
            "D8:BB:2C" to "Apple",
            "3C:22:FB" to "Apple",
            "28:6A:BA" to "Apple",
            "BC:54:36" to "Apple",
            "24:F5:AA" to "Samsung",
            "CC:07:AB" to "Samsung",
            "D0:22:BE" to "Samsung",
            "50:B7:C3" to "Samsung",
            "A8:7C:01" to "Samsung",
            "64:B0:A6" to "Xiaomi",
            "78:11:DC" to "Xiaomi",
            "F8:A4:5F" to "Xiaomi",
            "00:E0:4C" to "Realtek",
            "3C:5A:B4" to "Google",
            "F4:F5:D8" to "Google",
            "24:0A:C4" to "Espressif IoT",
            "30:AE:A4" to "Espressif IoT",
            "84:CC:A8" to "Espressif IoT",
            "00:0A:95" to "Apple",
            "00:26:B4" to "Ford Motor",
            "00:0C:78" to "Harman Car",
            "9C:DF:03" to "Harman / VW",
            "A4:C1:38" to "Telink IoT",
            "00:11:67" to "Garmin",
            "10:4E:89" to "Garmin"
        )
    }

    private val sensorMgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val locMgr = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val btAdapter: BluetoothAdapter? get() = btMgr?.adapter

    @Volatile var currentLat: Double = 0.0
    @Volatile var currentLon: Double = 0.0
    @Volatile var hasValidGps: Boolean = false
    @Volatile var currentAccuracyM: Float = 999f
    @Volatile var currentGpsAltM: Double = 0.0
    @Volatile var currentPressureHpa: Float = 0f
    @Volatile var hasBarometer: Boolean = false
    @Volatile var currentAzimuthDeg: Float = 0f
    @Volatile var currentPitchDeg: Float = 0f
    @Volatile var isAveragingGps: Boolean = false
    val supportsWifiRtt: Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_RTT)

    private val averagingSamples = mutableListOf<Location>()
    private var averagingDeadlineMs = 0L

    private var bleRadarScanner: BluetoothLeScanner? = null
    private var bleRadarCallback: ScanCallback? = null
    private var wifiReceiverRegistered = false
    private var btClassicReceiverRegistered = false
    private var sensorsStarted = false

    // Recent external RF observations keyed by targetKey -> recent observations list
    val localRfObservations = ConcurrentHashMap<String, RfScanObservation>()

    private val sensorListener = object : SensorEventListener {
        private val rotMatrix = FloatArray(9)
        private val orientation = FloatArray(3)

        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_PRESSURE -> {
                    val raw = event.values[0]
                    if (raw in 300f..1200f) {
                        hasBarometer = true
                        currentPressureHpa = if (currentPressureHpa <= 0f) raw else (currentPressureHpa * 0.8f + raw * 0.2f)
                    }
                }
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                    SensorManager.getOrientation(rotMatrix, orientation)
                    val azDeg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
                    val pitchDeg = Math.toDegrees(orientation[1].toDouble()).toFloat()
                    currentAzimuthDeg = azDeg
                    currentPitchDeg = pitchDeg
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            handleNewLocation(loc)
        }

        @Deprecated("Deprecated in API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            harvestWifiScanResults()
        }
    }

    private val btClassicReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == BluetoothDevice.ACTION_FOUND) {
                val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (-85).toShort()).toInt()
                if (dev != null) {
                    recordClassicBtDevice(dev, rssi)
                }
            }
        }
    }

    @Volatile var localNodeId: String = "local"
    @Volatile var localObserverX: Double = 0.0
    @Volatile var localObserverY: Double = 0.0
    @Volatile var localObserverZ: Double = 0.0

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    fun hasBleScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            hasLocationPermission()
        }
    }

    @SuppressLint("MissingPermission")
    fun startHardwareSensors() {
        if (sensorsStarted) return
        sensorsStarted = true

        val baro = sensorMgr?.getDefaultSensor(Sensor.TYPE_PRESSURE)
        hasBarometer = baro != null
        baro?.let { sensorMgr?.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }

        val rot = sensorMgr?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        rot?.let { sensorMgr?.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }

        val lm = locMgr
        if (hasLocationPermission() && lm != null) {
            runCatching {
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { handleNewLocation(it) }
                if (!hasValidGps) {
                    lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { handleNewLocation(it) }
                }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1200L, 0.5f, locationListener, Looper.getMainLooper())
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3500L, 2f, locationListener, Looper.getMainLooper())
                }
            }
        }
    }

    fun startGpsAveraging(durationMs: Long = 6000L) {
        synchronized(averagingSamples) {
            averagingSamples.clear()
            averagingDeadlineMs = System.currentTimeMillis() + durationMs
            isAveragingGps = true
        }
    }

    private fun handleNewLocation(loc: Location) {
        val now = System.currentTimeMillis()
        if (isAveragingGps) {
            synchronized(averagingSamples) {
                if (loc.accuracy <= 35f) averagingSamples.add(loc)
                if (now >= averagingDeadlineMs && averagingSamples.isNotEmpty()) {
                    var wSum = 0.0
                    var latSum = 0.0
                    var lonSum = 0.0
                    var altSum = 0.0
                    averagingSamples.forEach { sample ->
                        val w = 1.0 / (sample.accuracy.coerceAtLeast(1f) * sample.accuracy.coerceAtLeast(1f))
                        wSum += w
                        latSum += sample.latitude * w
                        lonSum += sample.longitude * w
                        altSum += sample.altitude * w
                    }
                    currentLat = latSum / wSum
                    currentLon = lonSum / wSum
                    currentGpsAltM = altSum / wSum
                    currentAccuracyM = (averagingSamples.minOf { it.accuracy } * 0.75f).coerceAtLeast(1.0f)
                    hasValidGps = true
                    isAveragingGps = false
                    return
                }
            }
        }

        val preferNew = !hasValidGps ||
            loc.provider == LocationManager.GPS_PROVIDER ||
            loc.accuracy <= currentAccuracyM
        if (preferNew) {
            currentLat = loc.latitude
            currentLon = loc.longitude
            currentAccuracyM = loc.accuracy
            currentGpsAltM = loc.altitude
            hasValidGps = true
        }
    }

    fun startPassiveRfRadar() {
        registerWifiReceiverAndScan()
        startPassiveBleRadar()
    }

    @SuppressLint("MissingPermission")
    fun triggerWifiAndBtRefresh() {
        if (hasLocationPermission() || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED)
        ) {
            @Suppress("DEPRECATION")
            runCatching { wifiMgr?.startScan() }
            harvestWifiScanResults()
        }

        val bt = btAdapter
        if (bt != null && bt.isEnabled && hasBleScanPermission()) {
            if (!btClassicReceiverRegistered) {
                runCatching {
                    context.registerReceiver(btClassicReceiver, IntentFilter(BluetoothDevice.ACTION_FOUND))
                    btClassicReceiverRegistered = true
                }
            }
            if (!bt.isDiscovering) {
                runCatching { bt.startDiscovery() }
            }
        }
    }

    private fun registerWifiReceiverAndScan() {
        if (!wifiReceiverRegistered) {
            runCatching {
                context.registerReceiver(wifiScanReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
                wifiReceiverRegistered = true
            }
        }
        triggerWifiAndBtRefresh()
    }

    @SuppressLint("MissingPermission")
    fun harvestWifiScanResults() {
        val mgr = wifiMgr ?: return
        val hasPerm = hasLocationPermission() ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED)
        if (!hasPerm) return

        val results: List<WifiScanResult> = runCatching { mgr.scanResults }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        for (sr in results) {
            val bssid = sr.BSSID?.uppercase(Locale.US) ?: continue
            @Suppress("DEPRECATION")
            val ssid = sr.SSID?.takeIf { it.isNotBlank() } ?: "<Hidden SSID>"
            val caps = sr.capabilities ?: ""
            val sec = parseWifiSecurity(caps)
            val freq = sr.frequency
            val ch = freqToChannel(freq)
            val band = when {
                freq >= 5925 -> "6 GHz"
                freq >= 4900 -> "5 GHz"
                else -> "2.4 GHz"
            }
            val vendor = lookupOuiVendor(bssid)
            val rtt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) sr.is80211mcResponder else false
            val targetType = inferWifiTargetType(ssid, vendor)
            val wifiStd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && sr.wifiStandard == WifiScanResult.WIFI_STANDARD_11BE -> "802.11be (Wi-Fi 7)"
                    sr.wifiStandard == WifiScanResult.WIFI_STANDARD_11AX -> "802.11ax (Wi-Fi 6)"
                    sr.wifiStandard == WifiScanResult.WIFI_STANDARD_11AC -> "802.11ac (Wi-Fi 5)"
                    sr.wifiStandard == WifiScanResult.WIFI_STANDARD_11N -> "802.11n (Wi-Fi 4)"
                    sr.wifiStandard == WifiScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
                    else -> ""
                }
            } else ""
            val chWidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && sr.channelWidth == WifiScanResult.CHANNEL_WIDTH_320MHZ -> "320 MHz"
                    sr.channelWidth == WifiScanResult.CHANNEL_WIDTH_20MHZ -> "20 MHz"
                    sr.channelWidth == WifiScanResult.CHANNEL_WIDTH_40MHZ -> "40 MHz"
                    sr.channelWidth == WifiScanResult.CHANNEL_WIDTH_80MHZ -> "80 MHz"
                    sr.channelWidth == WifiScanResult.CHANNEL_WIDTH_160MHZ -> "160 MHz"
                    sr.channelWidth == WifiScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> "80+80 MHz"
                    else -> ""
                }
            } else ""

            localRfObservations["WIFI:$bssid"] = RfScanObservation(
                targetKey = "WIFI:$bssid",
                displayName = ssid,
                macAddress = bssid,
                vendor = vendor,
                type = targetType,
                isWifi = true,
                rssiDbm = sr.level,
                txPowerDbm = -38,
                frequencyMhz = freq,
                channel = ch,
                bandLabel = band,
                securityProtocol = sec,
                rawCapabilities = caps,
                supportsRtt = rtt,
                observerNodeId = localNodeId,
                observerX = localObserverX,
                observerY = localObserverY,
                observerZ = localObserverZ,
                timestampMs = now,
                wifiStandard = wifiStd,
                channelWidth = chWidth
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun startPassiveBleRadar() {
        val bt = btAdapter ?: return
        if (!bt.isEnabled || !hasBleScanPermission()) return
        stopPassiveBleRadar()

        try {
            bleRadarScanner = bt.bluetoothLeScanner ?: return
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .build()

            val cb = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    processBleScanResult(result)
                }

                override fun onBatchScanResults(results: MutableList<ScanResult>) {
                    results.forEach { processBleScanResult(it) }
                }
            }
            bleRadarCallback = cb
            bleRadarScanner?.startScan(null, settings, cb)
        } catch (e: Exception) {
            Log.w(TAG, "BLE radar start failed: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun processBleScanResult(result: ScanResult) {
        val rec = result.scanRecord ?: return
        // Skip our own DroidTriangulator mesh beacons so our phones don't appear as external targets
        val uuids = rec.serviceUuids?.map { it.uuid.toString().lowercase(Locale.US) }.orEmpty()
        if (uuids.any { it.startsWith(INTERNAL_MESH_UUID_PREFIX) }) return

        val addr = result.device?.address?.uppercase(Locale.US) ?: return
        val advName = rec.deviceName ?: runCatching { result.device?.name }.getOrNull() ?: ""
        val txPow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && result.txPower != ScanResult.TX_POWER_NOT_PRESENT) {
            result.txPower
        } else {
            rec.txPowerLevel.takeIf { it in -95..-20 } ?: -59
        }

        val mfData = rec.manufacturerSpecificData
        val mfIds = mutableListOf<Int>()
        for (i in 0 until mfData.size()) mfIds.add(mfData.keyAt(i))

        val btClass = runCatching { result.device?.bluetoothClass?.majorDeviceClass }.getOrNull()
        val (type, vendorHint) = classifyBleDevice(advName, addr, uuids, mfIds, btClass)
        val display = advName.ifBlank { "$vendorHint BLE" }
        val proto = buildString {
            append("BLE")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && result.isConnectable) append(" / GATT")
            if (mfIds.isNotEmpty()) append(" [MF:0x${mfIds.first().toString(16).uppercase(Locale.US)}]")
        }

        localRfObservations["BLE:$addr"] = RfScanObservation(
            targetKey = "BLE:$addr",
            displayName = display,
            macAddress = addr,
            vendor = vendorHint,
            type = type,
            isWifi = false,
            rssiDbm = result.rssi,
            txPowerDbm = txPow,
            frequencyMhz = 2402,
            channel = 37,
            bandLabel = "BLE 2.4GHz",
            securityProtocol = proto,
            rawCapabilities = uuids.joinToString(","),
            supportsRtt = false,
            observerNodeId = localNodeId,
            observerX = localObserverX,
            observerY = localObserverY,
            observerZ = localObserverZ,
            timestampMs = System.currentTimeMillis()
        )
    }

    @SuppressLint("MissingPermission")
    private fun recordClassicBtDevice(device: BluetoothDevice, rssi: Int) {
        val addr = device.address?.uppercase(Locale.US) ?: return
        val name = runCatching { device.name }.getOrNull() ?: ""
        val majorClass = runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()
        val devClass = runCatching { device.bluetoothClass?.deviceClass }.getOrNull()

        val type = when {
            devClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> RfTargetType.CAR_SYSTEM
            majorClass == BluetoothClass.Device.Major.WEARABLE -> RfTargetType.WEARABLE
            majorClass == BluetoothClass.Device.Major.PHONE -> RfTargetType.PHONE_DEVICE
            name.contains("car", true) || name.contains("vw", true) || name.contains("audi", true) ||
                name.contains("bmw", true) || name.contains("tesla", true) || name.contains("skoda", true) ||
                name.contains("toyota", true) || name.contains("ford", true) || name.contains("mb ", true) -> RfTargetType.CAR_SYSTEM
            name.contains("watch", true) || name.contains("wear", true) || name.contains("galaxy watch", true) ||
                name.contains("garmin", true) || name.contains("pixel watch", true) -> RfTargetType.WEARABLE
            else -> RfTargetType.UNKNOWN
        }
        val vendor = lookupOuiVendor(addr)
        val key = "BLE:$addr"
        val existing = localRfObservations[key]
        localRfObservations[key] = RfScanObservation(
            targetKey = key,
            displayName = name.ifBlank { existing?.displayName ?: "$vendor BT" },
            macAddress = addr,
            vendor = if (vendor != "Unknown") vendor else (existing?.vendor ?: "Classic BT"),
            type = if (type != RfTargetType.UNKNOWN) type else (existing?.type ?: RfTargetType.UNKNOWN),
            isWifi = false,
            rssiDbm = rssi,
            txPowerDbm = -55,
            frequencyMhz = 2440,
            channel = 0,
            bandLabel = "BT Classic",
            securityProtocol = "BR/EDR SSP",
            rawCapabilities = "Class=$devClass",
            supportsRtt = false,
            observerNodeId = localNodeId,
            observerX = localObserverX,
            observerY = localObserverY,
            observerZ = localObserverZ,
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun parseWifiSecurity(caps: String): String {
        val parts = mutableListOf<String>()
        if (caps.contains("SAE", true)) parts.add("WPA3-SAE")
        if (caps.contains("WPA2", true) || caps.contains("RSN", true)) parts.add("WPA2")
        else if (caps.contains("WPA-", true)) parts.add("WPA")
        if (caps.contains("OWE", true)) parts.add("OWE")
        if (caps.contains("WEP", true)) parts.add("WEP")
        if (parts.isEmpty()) parts.add("OPEN")
        if (caps.contains("WPS", true)) parts.add("WPS")
        if (caps.contains("MFP", true) || caps.contains("PMF", true)) parts.add("PMF")
        return parts.joinToString(" / ")
    }

    private fun inferWifiTargetType(ssid: String, vendor: String): RfTargetType {
        val s = ssid.lowercase(Locale.US)
        return when {
            s.contains("iphone") || s.contains("galaxy") || s.contains("androidap") || s.contains("pixel") || s.contains("hotspot") -> RfTargetType.PHONE_DEVICE
            s.contains("car") || s.contains("audi") || s.contains("bmw") || s.contains("vw") || s.contains("skoda") || s.contains("mercedes") || s.contains("tesla") -> RfTargetType.CAR_SYSTEM
            vendor == "Apple" || vendor == "Samsung" || vendor == "Xiaomi" -> RfTargetType.PHONE_DEVICE
            else -> RfTargetType.WIFI_ROUTER
        }
    }

    private fun classifyBleDevice(
        name: String,
        addr: String,
        uuids: List<String>,
        mfIds: List<Int>,
        majorClass: Int?
    ): Pair<RfTargetType, String> {
        val n = name.lowercase(Locale.US)
        val oui = lookupOuiVendor(addr)

        val vendor = when {
            0x004C in mfIds -> "Apple"
            0x0075 in mfIds -> "Samsung"
            0x00E0 in mfIds -> "Google"
            0x0006 in mfIds -> "Microsoft"
            0x0059 in mfIds -> "Nordic Semi"
            0x0157 in mfIds -> "Xiaomi / Huami"
            0x0087 in mfIds -> "Garmin"
            oui != "Unknown" -> oui
            else -> "BLE Device"
        }

        val type = when {
            majorClass == BluetoothClass.Device.Major.WEARABLE ||
                n.contains("watch") || n.contains("wear") || n.contains("band") || n.contains("garmin") -> RfTargetType.WEARABLE
            n.contains("car") || n.contains("audi") || n.contains("vw") || n.contains("bmw") || n.contains("skoda") ||
                n.contains("ford") || n.contains("toyota") || n.contains("mybuick") || n.contains("tesla") || n.contains("sync") -> RfTargetType.CAR_SYSTEM
            majorClass == BluetoothClass.Device.Major.PHONE ||
                0x004C in mfIds || 0x0075 in mfIds || 0x00E0 in mfIds ||
                n.contains("iphone") || n.contains("galaxy") || n.contains("pixel") -> RfTargetType.PHONE_DEVICE
            uuids.any { it.contains("180d") || it.contains("180f") } -> RfTargetType.WEARABLE
            else -> RfTargetType.IOT_BEACON
        }
        return type to vendor
    }

    private fun lookupOuiVendor(mac: String): String {
        val clean = mac.uppercase(Locale.US).take(8)
        return OUI_VENDORS[clean] ?: "Unknown"
    }

    private fun freqToChannel(freqMhz: Int): Int = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz in 5170..5885 -> (freqMhz - 5000) / 5
        freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
        else -> 0
    }

    fun getBatteryPct(): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return 100
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    }

    fun getPrunedRecentObservations(maxAgeMs: Long = 35_000L): List<RfScanObservation> {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        val list = mutableListOf<RfScanObservation>()
        val iter = localRfObservations.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.value.timestampMs < cutoff) {
                iter.remove()
            } else {
                list.add(e.value)
            }
        }
        return list
    }

    @SuppressLint("MissingPermission")
    private fun stopPassiveBleRadar() {
        runCatching { bleRadarCallback?.let { bleRadarScanner?.stopScan(it) } }
        bleRadarCallback = null
    }

    fun stopAll() {
        sensorsStarted = false
        runCatching { sensorMgr?.unregisterListener(sensorListener) }
        runCatching { locMgr?.removeUpdates(locationListener) }
        if (wifiReceiverRegistered) {
            runCatching { context.unregisterReceiver(wifiScanReceiver) }
            wifiReceiverRegistered = false
        }
        if (btClassicReceiverRegistered) {
            runCatching { context.unregisterReceiver(btClassicReceiver) }
            btClassicReceiverRegistered = false
        }
        stopPassiveBleRadar()
    }
}
