package com.example.droidtriangulator

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Reuses DroidCall's proven Zero-SIM transport cascade:
 * Router Wi-Fi -> LocalOnlyHotspot / Wi-Fi Direct -> BLE GATT Auto-Credentials -> Bluetooth Classic RFCOMM.
 * Strictly binds to Wi-Fi interfaces and ignores cellular networks.
 */
class MeshTransportManager(private val context: Context) {

    companion object {
        private const val TAG = "TriMeshTransport"
        const val TCP_PORT = 47311
        const val UDP_DISCOVERY_PORT = 47312
        private const val BLE_SVC_UUID_STR = "0000FD8A-0000-1000-8000-00805F9B34FB"
        private const val BLE_CHAR_CREDS_STR = "0000FD8B-0000-1000-8000-00805F9B34FB"
        private const val BLE_MANUFACTURER_ID = 0x05A1
    }

    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val btAdapter: BluetoothAdapter? get() = btMgr?.adapter
    private val executor = Executors.newCachedThreadPool()

    private var wifiReservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var wifiNetCallback: ConnectivityManager.NetworkCallback? = null
    private var specifierCallback: ConnectivityManager.NetworkCallback? = null
    private var p2pManager: WifiP2pManager? = null
    private var p2pChannel: WifiP2pManager.Channel? = null
    private var p2pGroupCreated = false

    private var advertiser: BluetoothLeAdvertiser? = null
    private var gattServer: BluetoothGattServer? = null
    private var advCallback: AdvertiseCallback? = null
    private var meshBleScanner: BluetoothLeScanner? = null
    private var meshBleScanCallback: ScanCallback? = null

    private var tcpServerSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var rfcommServerSocket: BluetoothServerSocket? = null
    private val activeRfcommSockets = ConcurrentHashMap<String, BluetoothSocket>()
    val discoveredPeerIps = ConcurrentHashMap<String, Pair<String, Long>>() // nodeId -> (ip, ts)
    val discoveredBtAddresses = ConcurrentHashMap<String, Long>()

    @Volatile var boundWifiNetwork: Network? = null
        private set
    @Volatile var hotspotSsid: String = ""
        private set
    @Volatile var hotspotPass: String = ""
        private set
    @Volatile var isHotspotActive: Boolean = false
        private set
    @Volatile private var running = false
    @Volatile private var lastAutoJoinAttemptMs = 0L

    fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun startWifiTracking(onChanged: (Network?, String) -> Unit) {
        val manager = cm ?: return
        stopWifiTracking()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                boundWifiNetwork = network
                runCatching { manager.bindProcessToNetwork(network) }
                onChanged(network, getLocalWifiIpAddress())
            }

            override fun onLost(network: Network) {
                if (boundWifiNetwork == network) {
                    boundWifiNetwork = null
                    runCatching { manager.bindProcessToNetwork(null) }
                    onChanged(null, getLocalWifiIpAddress())
                }
            }
        }
        wifiNetCallback = cb
        runCatching { manager.registerNetworkCallback(request, cb) }
    }

    fun stopWifiTracking() {
        wifiNetCallback?.let { runCatching { cm?.unregisterNetworkCallback(it) } }
        wifiNetCallback = null
        runCatching { cm?.bindProcessToNetwork(null) }
    }

    fun isConnectedToWifi(): Boolean {
        val manager = cm ?: return false
        return manager.allNetworks.any { net ->
            val caps = manager.getNetworkCapabilities(net)
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
    }

    fun getLocalWifiIpAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            val candidates = mutableListOf<Pair<String, String>>()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp") || name.startsWith("wwan")) {
                    continue
                }
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        candidates.add(name to ip)
                    }
                }
            }
            candidates.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("ap") || it.first.startsWith("p2p") }?.second
                ?: candidates.firstOrNull()?.second
                ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun computeAuthTag(secret: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("DROIDTRI:$secret".toByteArray(StandardCharsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }

    fun computeRfcommUuid(secret: String): UUID {
        return UUID.nameUUIDFromBytes("DroidTriangulator:$secret".toByteArray(StandardCharsets.UTF_8))
    }

    @SuppressLint("MissingPermission")
    fun startHostHotspot(onStarted: (ssid: String, pass: String) -> Unit, onFailed: (String) -> Unit) {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: run { onFailed("Wi-Fi unavailable"); return }

        val hasNearby = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasNearby && !hasFine) {
            onFailed("Need Location / Nearby Wi-Fi permission")
            return
        }

        wifiReservation?.let { res ->
            extractCredentials(res)?.let { (s, p) ->
                hotspotSsid = s; hotspotPass = p; isHotspotActive = true
                onStarted(s, p); return
            }
        }

        try {
            wifiMgr.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                    wifiReservation = reservation
                    val (s, p) = extractCredentials(reservation) ?: ("TriMesh_AP" to "")
                    hotspotSsid = s; hotspotPass = p; isHotspotActive = true
                    onStarted(s, p)
                }

                override fun onStopped() {
                    wifiReservation = null; isHotspotActive = false; hotspotSsid = ""; hotspotPass = ""
                }

                override fun onFailed(reason: Int) {
                    isHotspotActive = false
                    startWifiDirectFallback(
                        onCreated = { onStarted("TriDirect-Group", "BLE-Auto") },
                        onError = { err -> onFailed("Hotspot err $reason ($err)") }
                    )
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            onFailed(e.message ?: "Hotspot exception")
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCredentials(res: WifiManager.LocalOnlyHotspotReservation?): Pair<String, String>? {
        if (res == null) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val softAp = res.softApConfiguration
            val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                softAp.wifiSsid?.toString()?.removeSurrounding("\"")
            } else {
                softAp.ssid
            }
            (ssid?.takeIf { it.isNotBlank() } ?: "TriMesh_AP") to (softAp.passphrase ?: "")
        } else {
            val cfg = res.wifiConfiguration
            (cfg?.SSID?.removeSurrounding("\"") ?: "TriMesh_AP") to (cfg?.preSharedKey?.removeSurrounding("\"") ?: "")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startWifiDirectFallback(onCreated: () -> Unit, onError: (String) -> Unit) {
        try {
            val mgr = p2pManager ?: (context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager).also { p2pManager = it }
            if (mgr == null) { onError("No P2P"); return }
            val ch = p2pChannel ?: mgr.initialize(context, Looper.getMainLooper(), null).also { p2pChannel = it }
            if (ch == null) { onError("P2P null"); return }
            mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { p2pGroupCreated = true; onCreated() }
                override fun onFailure(reason: Int) { p2pGroupCreated = false; onError("P2P $reason") }
            })
        } catch (e: Exception) {
            onError(e.message ?: "P2P exc")
        }
    }

    fun joinHotspotWithCredentials(ssid: String, pass: String, onResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ssid.isBlank()) {
            onResult(false); return
        }
        val manager = cm ?: run { onResult(false); return }
        try {
            val spec = WifiNetworkSpecifier.Builder().setSsid(ssid).apply {
                if (pass.isNotBlank()) setWpa2Passphrase(pass)
            }.build()
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(spec)
                .build()
            specifierCallback?.let { runCatching { manager.unregisterNetworkCallback(it) } }
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    boundWifiNetwork = network
                    runCatching { manager.bindProcessToNetwork(network) }
                    onResult(true)
                }

                override fun onUnavailable() {
                    onResult(false)
                }
            }
            specifierCallback = cb
            manager.requestNetwork(req, cb)
        } catch (_: Exception) {
            onResult(false)
        }
    }

    fun stopHotspot() {
        runCatching { wifiReservation?.close() }
        wifiReservation = null
        isHotspotActive = false
        hotspotSsid = ""
        hotspotPass = ""
        if (p2pGroupCreated) {
            p2pChannel?.let { ch -> runCatching { p2pManager?.removeGroup(ch, null) } }
            p2pGroupCreated = false
        }
        specifierCallback?.let { runCatching { cm?.unregisterNetworkCallback(it) } }
        specifierCallback = null
    }

    fun startMeshServers(
        networkSecret: String,
        localNodeId: String,
        role: NodeRole,
        onPacket: (json: JSONObject, remoteIp: String, remoteBtAddr: String) -> JSONObject?,
        onAutoJoinedHostWifi: (ssid: String, hostIp: String) -> Unit
    ) {
        stopMeshServers()
        running = true
        val authTag = computeAuthTag(networkSecret)

        // 1. TCP Mesh Server
        executor.execute {
            try {
                val ss = ServerSocket(TCP_PORT)
                tcpServerSocket = ss
                while (running && !ss.isClosed) {
                    val sock = ss.accept()
                    executor.execute {
                        try {
                            sock.soTimeout = 4500
                            val dis = DataInputStream(sock.inputStream)
                            val dos = DataOutputStream(sock.outputStream)
                            val len = dis.readInt()
                            if (len in 1..2_000_000) {
                                val buf = ByteArray(len)
                                dis.readFully(buf)
                                val json = JSONObject(String(buf, StandardCharsets.UTF_8))
                                if (json.optString("auth") == authTag) {
                                    val senderId = json.optString("nodeId")
                                    val rip = sock.inetAddress?.hostAddress ?: ""
                                    if (senderId.isNotBlank() && rip.isNotBlank()) {
                                        discoveredPeerIps[senderId] = rip to System.currentTimeMillis()
                                    }
                                    val reply = onPacket(json, rip, "")
                                    if (reply != null) {
                                        reply.put("auth", authTag)
                                        val rBytes = reply.toString().toByteArray(StandardCharsets.UTF_8)
                                        dos.writeInt(rBytes.size)
                                        dos.write(rBytes)
                                        dos.flush()
                                    }
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            runCatching { sock.close() }
                        }
                    }
                }
            } catch (e: Exception) {
                if (running) Log.w(TAG, "TCP server error: ${e.message}")
            }
        }

        // 2. UDP LAN Broadcast Discovery Listener
        executor.execute {
            try {
                val ds = DatagramSocket(UDP_DISCOVERY_PORT).apply { broadcast = true }
                udpSocket = ds
                val buf = ByteArray(4096)
                while (running && !ds.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                    val json = runCatching { JSONObject(text) }.getOrNull() ?: continue
                    if (json.optString("auth") != authTag) continue
                    val senderId = json.optString("nodeId")
                    if (senderId.isNotBlank() && senderId != localNodeId) {
                        val rip = pkt.address?.hostAddress ?: ""
                        if (rip.isNotBlank()) {
                            discoveredPeerIps[senderId] = rip to System.currentTimeMillis()
                        }
                        onPacket(json, rip, "")
                    }
                }
            } catch (e: Exception) {
                if (running) Log.w(TAG, "UDP discovery stopped: ${e.message}")
            }
        }

        // 3. Bluetooth Classic RFCOMM Server
        startRfcommServer(networkSecret, authTag, onPacket)

        // 4. BLE Mesh Beacon + GATT Hotspot Auto-Pairing
        if (role == NodeRole.HOST) {
            startHostBleMeshBeacon(authTag)
        } else {
            startClientBleHostWatcher(networkSecret, authTag, onAutoJoinedHostWifi)
        }
    }

    fun broadcastUdpPresence(networkSecret: String, localNodeId: String, role: NodeRole) {
        val localIp = getLocalWifiIpAddress()
        if (localIp.isBlank()) return
        executor.execute {
            runCatching {
                val msg = JSONObject().apply {
                    put("type", "HELLO")
                    put("auth", computeAuthTag(networkSecret))
                    put("nodeId", localNodeId)
                    put("role", role.name)
                    put("ip", localIp)
                }.toString().toByteArray(StandardCharsets.UTF_8)

                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    boundWifiNetwork?.let { runCatching { it.bindSocket(sock) } }
                    val targets = mutableSetOf("255.255.255.255")
                    val parts = localIp.split(".")
                    if (parts.size == 4) {
                        targets.add("${parts[0]}.${parts[1]}.${parts[2]}.255")
                        targets.add("${parts[0]}.${parts[1]}.${parts[2]}.1") // Typical LocalOnlyHotspot Host IP
                    }
                    targets.forEach { targetIp ->
                        runCatching {
                            val pkt = DatagramPacket(msg, msg.size, InetAddress.getByName(targetIp), UDP_DISCOVERY_PORT)
                            sock.send(pkt)
                        }
                    }
                }
            }
        }
    }

    fun sendTcpPacket(ip: String, networkSecret: String, payload: JSONObject): JSONObject? {
        if (ip.isBlank()) return null
        return try {
            payload.put("auth", computeAuthTag(networkSecret))
            val bytes = payload.toString().toByteArray(StandardCharsets.UTF_8)
            Socket().use { sock ->
                boundWifiNetwork?.let { runCatching { it.bindSocket(sock) } }
                sock.connect(InetSocketAddress(ip, TCP_PORT), 2200)
                sock.soTimeout = 3000
                val dos = DataOutputStream(sock.outputStream)
                dos.writeInt(bytes.size)
                dos.write(bytes)
                dos.flush()

                val dis = DataInputStream(sock.inputStream)
                val rLen = runCatching { dis.readInt() }.getOrDefault(0)
                if (rLen in 1..2_000_000) {
                    val rBuf = ByteArray(rLen)
                    dis.readFully(rBuf)
                    JSONObject(String(rBuf, StandardCharsets.UTF_8))
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRfcommServer(
        secret: String,
        authTag: String,
        onPacket: (json: JSONObject, remoteIp: String, remoteBtAddr: String) -> JSONObject?
    ) {
        val bt = btAdapter ?: return
        if (!bt.isEnabled || !hasBlePermissions()) return
        executor.execute {
            try {
                rfcommServerSocket = bt.listenUsingRfcommWithServiceRecord("DroidTriangulatorMesh", computeRfcommUuid(secret))
                while (running) {
                    val client = rfcommServerSocket?.accept() ?: break
                    val addr = client.remoteDevice?.address ?: continue
                    activeRfcommSockets[addr] = client
                    discoveredBtAddresses[addr] = System.currentTimeMillis()
                    executor.execute {
                        try {
                            val dis = DataInputStream(client.inputStream)
                            val dos = DataOutputStream(client.outputStream)
                            while (running && client.isConnected) {
                                val len = dis.readInt()
                                if (len <= 0 || len > 2_000_000) break
                                val buf = ByteArray(len)
                                dis.readFully(buf)
                                val json = JSONObject(String(buf, StandardCharsets.UTF_8))
                                if (json.optString("auth") != authTag) continue
                                val reply = onPacket(json, "", addr)
                                if (reply != null) {
                                    reply.put("auth", authTag)
                                    val rBytes = reply.toString().toByteArray(StandardCharsets.UTF_8)
                                    synchronized(dos) {
                                        dos.writeInt(rBytes.size)
                                        dos.write(rBytes)
                                        dos.flush()
                                    }
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            activeRfcommSockets.remove(addr)
                            runCatching { client.close() }
                        }
                    }
                }
            } catch (e: Exception) {
                if (running) Log.w(TAG, "RFCOMM server closed: ${e.message}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendRfcommToBonded(secret: String, payload: JSONObject, onReply: (JSONObject) -> Unit) {
        val bt = btAdapter ?: return
        if (!bt.isEnabled || !hasBlePermissions()) return
        payload.put("auth", computeAuthTag(secret))
        val bytes = payload.toString().toByteArray(StandardCharsets.UTF_8)
        val targets = (bt.bondedDevices.mapNotNull { it.address } + discoveredBtAddresses.keys).distinct()

        targets.forEach { addr ->
            executor.execute {
                try {
                    val existing = activeRfcommSockets[addr]
                    val sock = if (existing != null && existing.isConnected) existing else {
                        val dev = bt.getRemoteDevice(addr)
                        val s = dev.createRfcommSocketToServiceRecord(computeRfcommUuid(secret))
                        runCatching { bt.cancelDiscovery() }
                        s.connect()
                        activeRfcommSockets[addr] = s
                        s
                    }
                    val dos = DataOutputStream(sock.outputStream)
                    synchronized(dos) {
                        dos.writeInt(bytes.size)
                        dos.write(bytes)
                        dos.flush()
                    }
                    val dis = DataInputStream(sock.inputStream)
                    val rLen = dis.readInt()
                    if (rLen in 1..2_000_000) {
                        val rBuf = ByteArray(rLen)
                        dis.readFully(rBuf)
                        onReply(JSONObject(String(rBuf, StandardCharsets.UTF_8)))
                    }
                } catch (_: Exception) {
                    activeRfcommSockets.remove(addr)?.let { runCatching { it.close() } }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startHostBleMeshBeacon(authTag: String) {
        val bt = btAdapter ?: return
        if (!bt.isEnabled || !hasBlePermissions()) return
        stopBleMesh()

        try {
            val svcUuid = UUID.fromString(BLE_SVC_UUID_STR)
            val charCredsUuid = UUID.fromString(BLE_CHAR_CREDS_STR)

            gattServer = btMgr?.openGattServer(context, object : BluetoothGattServerCallback() {
                override fun onCharacteristicReadRequest(
                    device: BluetoothDevice?,
                    requestId: Int,
                    offset: Int,
                    characteristic: BluetoothGattCharacteristic?
                ) {
                    if (device == null) return
                    if (characteristic?.uuid == charCredsUuid) {
                        val payload = JSONObject().apply {
                            put("auth", authTag)
                            put("ssid", hotspotSsid)
                            put("pass", hotspotPass)
                            put("ip", getLocalWifiIpAddress())
                        }.toString().toByteArray(StandardCharsets.UTF_8)
                        val slice = if (offset < payload.size) payload.copyOfRange(offset, payload.size) else ByteArray(0)
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
                    } else {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                    }
                }
            })?.apply {
                val svc = BluetoothGattService(svcUuid, BluetoothGattService.SERVICE_TYPE_PRIMARY)
                svc.addCharacteristic(
                    BluetoothGattCharacteristic(
                        charCredsUuid,
                        BluetoothGattCharacteristic.PROPERTY_READ,
                        BluetoothGattCharacteristic.PERMISSION_READ
                    )
                )
                addService(svc)
            }

            advertiser = bt.bluetoothLeAdvertiser ?: return
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
                .setConnectable(true)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .build()
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(ParcelUuid(svcUuid))
                .addManufacturerData(BLE_MANUFACTURER_ID, authTag.toByteArray(StandardCharsets.UTF_8))
                .build()
            val cb = object : AdvertiseCallback() {}
            advCallback = cb
            advertiser?.startAdvertising(settings, data, cb)
        } catch (e: Exception) {
            Log.w(TAG, "BLE mesh host error: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startClientBleHostWatcher(
        secret: String,
        authTag: String,
        onJoined: (ssid: String, hostIp: String) -> Unit
    ) {
        val bt = btAdapter ?: return
        if (!bt.isEnabled || !hasBlePermissions()) return
        stopBleMesh()

        try {
            meshBleScanner = bt.bluetoothLeScanner ?: return
            val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(UUID.fromString(BLE_SVC_UUID_STR))).build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
            val cb = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val mData = result.scanRecord?.getManufacturerSpecificData(BLE_MANUFACTURER_ID) ?: return
                    if (String(mData, StandardCharsets.UTF_8) != authTag) return
                    val dev = result.device ?: return
                    dev.address?.let { discoveredBtAddresses[it] = System.currentTimeMillis() }

                    val now = System.currentTimeMillis()
                    if (!isConnectedToWifi() && now - lastAutoJoinAttemptMs > 18_000L) {
                        lastAutoJoinAttemptMs = now
                        fetchHotspotCredsOverGatt(dev, authTag) { ssid, pass, hostIp ->
                            if (ssid.isNotBlank()) {
                                joinHotspotWithCredentials(ssid, pass) { ok ->
                                    if (ok) onJoined(ssid, hostIp)
                                }
                            }
                        }
                    }
                }
            }
            meshBleScanCallback = cb
            meshBleScanner?.startScan(listOf(filter), settings, cb)
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    private fun fetchHotspotCredsOverGatt(
        device: BluetoothDevice,
        expectedAuth: String,
        onCreds: (ssid: String, pass: String, hostIp: String) -> Unit
    ) {
        if (!hasBlePermissions()) return
        try {
            device.connectGatt(context, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) gatt.discoverServices()
                    else if (newState == BluetoothProfile.STATE_DISCONNECTED) gatt.close()
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    val ch = gatt.getService(UUID.fromString(BLE_SVC_UUID_STR))
                        ?.getCharacteristic(UUID.fromString(BLE_CHAR_CREDS_STR))
                    if (ch != null) gatt.readCharacteristic(ch) else gatt.close()
                }

                @Deprecated("Deprecated in API 33")
                override fun onCharacteristicRead(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
                    handleBytes(gatt, ch.value, status)
                }

                override fun onCharacteristicRead(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                    handleBytes(gatt, value, status)
                }

                private fun handleBytes(gatt: BluetoothGatt, bytes: ByteArray?, status: Int) {
                    if (status == BluetoothGatt.GATT_SUCCESS && bytes != null) {
                        runCatching {
                            val json = JSONObject(String(bytes, StandardCharsets.UTF_8))
                            if (json.optString("auth") == expectedAuth) {
                                onCreds(json.optString("ssid"), json.optString("pass"), json.optString("ip"))
                            }
                        }
                    }
                    gatt.close()
                }
            })
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    private fun stopBleMesh() {
        runCatching { advCallback?.let { advertiser?.stopAdvertising(it) } }
        advCallback = null
        runCatching { gattServer?.close() }
        gattServer = null
        runCatching { meshBleScanCallback?.let { meshBleScanner?.stopScan(it) } }
        meshBleScanCallback = null
    }

    fun stopMeshServers() {
        running = false
        runCatching { tcpServerSocket?.close() }; tcpServerSocket = null
        runCatching { udpSocket?.close() }; udpSocket = null
        runCatching { rfcommServerSocket?.close() }; rfcommServerSocket = null
        activeRfcommSockets.values.forEach { runCatching { it.close() } }
        activeRfcommSockets.clear()
        stopBleMesh()
    }
}
