package com.example.droidtriangulator

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.atan

/**
 * Optical Visible-Light Communication (Flashlight Morse) & Camera Bright-Spot Bearing Lock.
 * Works completely off-grid (no Wi-Fi, no Bluetooth, no GPS, no SIM).
 * - TX: Modulates rear LED torch via CameraManager.setTorchMode in International Morse Code
 *       or periodic Beacon ID pulses so companion cameras can lock onto the bearing.
 * - RX: Analyzes CameraX YUV_420_888 luminance plane for bright LED hotspots, computes optical
 *       azimuth bearing (Camera Horizontal FOV * X offset + phone compass azimuth), and decodes Morse.
 */
class OpticalMorseAndFlashEngine(private val context: Context) {

    companion object {
        private val MORSE_ENCODE = mapOf(
            'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".",
            'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
            'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---",
            'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-",
            'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--",
            'Z' to "--..",
            '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-",
            '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.",
            '.' to ".-.-.-", ',' to "--..--", '-' to "-....-", '/' to "-..-."
        )

        private val MORSE_DECODE: Map<String, Char> = MORSE_ENCODE.entries.associate { it.value to it.key }

        private val POS_REGEX = Regex("""POS/([A-Z0-9-]{1,10})/(-?\d+\.\d+)/(-?\d+\.\d+)/(-?\d+\.\d+)/END""")

        data class DecodedOpticalPosition(
            val label: String,
            val lat: Double,
            val lon: Double,
            val zMeters: Double
        )

        fun formatPositionMorsePacket(nodeLabel: String, lat: Double, lon: Double, zMeters: Double): String {
            val clean = nodeLabel.uppercase(Locale.US)
                .replace(Regex("[^A-Z0-9-]"), "")
                .take(8)
                .ifBlank { "NODE" }
            return String.format(Locale.US, "POS/%s/%.5f/%.5f/%.1f/END", clean, lat, lon, zMeters)
        }

        fun parsePositionMorsePacket(decodedText: String): DecodedOpticalPosition? {
            val clean = decodedText.uppercase(Locale.US).replace(" ", "")
            val match = POS_REGEX.findAll(clean).lastOrNull() ?: return null
            val label = match.groupValues[1]
            val lat = match.groupValues[2].toDoubleOrNull() ?: return null
            val lon = match.groupValues[3].toDoubleOrNull() ?: return null
            val z = match.groupValues[4].toDoubleOrNull() ?: 0.0
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return DecodedOpticalPosition(label = label, lat = lat, lon = lon, zMeters = z)
        }
    }

    private val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var txJob: Job? = null

    private var backCameraId: String? = null
    var horizontalFovDeg: Float = 62f
        private set

    // RX state machine
    private var rxStateOn = false
    private var lastEdgeTimeMs = System.currentTimeMillis()
    private val currentSymbols = StringBuilder()
    private val decodedTextBuffer = StringBuilder()
    private var baselineLuminance = 0.25f

    init {
        findBackCameraInfo()
    }

    private fun findBackCameraInfo() {
        val mgr = camMgr ?: return
        runCatching {
            for (id in mgr.cameraIdList) {
                val chars = mgr.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    if (backCameraId == null || hasFlash) {
                        backCameraId = id
                        val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                        val sensorSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                        if (focalLengths != null && focalLengths.isNotEmpty() && sensorSize != null && focalLengths[0] > 0f) {
                            val fovRad = 2.0 * atan((sensorSize.width / (2.0 * focalLengths[0])).toDouble())
                            horizontalFovDeg = Math.toDegrees(fovRad).toFloat().coerceIn(30f, 110f)
                        }
                    }
                }
            }
        }
    }

    fun startMorseTransmission(
        message: String,
        ditMs: Long = 160L,
        repeatBeacon: Boolean = false,
        onStatus: (isTransmitting: Boolean, label: String) -> Unit
    ) {
        stopTransmission(onStatus)
        val clean = message.trim().uppercase(Locale.US)
        if (clean.isEmpty()) return
        val camId = backCameraId ?: run {
            onStatus(false, "No back flashlight camera found")
            return
        }

        txJob = scope.launch {
            onStatus(true, if (repeatBeacon) "Beacon TX: $clean" else "Sending Morse: $clean")
            try {
                do {
                    val words = clean.split(Regex("\\s+"))
                    for ((wIdx, word) in words.withIndex()) {
                        if (!isActive) break
                        for ((cIdx, ch) in word.withIndex()) {
                            if (!isActive) break
                            val code = MORSE_ENCODE[ch] ?: continue
                            for ((sIdx, sym) in code.withIndex()) {
                                if (!isActive) break
                                setTorchSafe(camId, true)
                                delay(if (sym == '.') ditMs else ditMs * 3L)
                                setTorchSafe(camId, false)
                                if (sIdx < code.lastIndex) delay(ditMs) // intra-char gap
                            }
                            if (cIdx < word.lastIndex) delay(ditMs * 3L) // inter-char gap
                        }
                        if (wIdx < words.lastIndex) delay(ditMs * 7L) // word gap
                    }
                    if (repeatBeacon && isActive) {
                        delay(1100L)
                    }
                } while (repeatBeacon && isActive)
            } finally {
                setTorchSafe(camId, false)
                onStatus(false, if (repeatBeacon) "Beacon stopped" else "Morse TX complete: $clean")
            }
        }
    }

    fun stopTransmission(onStatus: ((Boolean, String) -> Unit)? = null) {
        txJob?.cancel()
        txJob = null
        backCameraId?.let { setTorchSafe(it, false) }
        onStatus?.invoke(false, "TX Idle")
    }

    private fun setTorchSafe(camId: String, on: Boolean) {
        runCatching { camMgr?.setTorchMode(camId, on) }
    }

    fun clearRxBuffer() {
        currentSymbols.clear()
        decodedTextBuffer.clear()
        rxStateOn = false
        lastEdgeTimeMs = System.currentTimeMillis()
    }

    data class FrameAnalysisResult(
        val peakLuminanceNorm: Float,
        val hotspotDetected: Boolean,
        val hotspotXNorm: Float,
        val hotspotYNorm: Float,
        val opticalBearingDeg: Float,
        val decodedText: String,
        val currentSymbolBuffer: String
    )

    /**
     * Analyzes a single CameraX YUV_420_888 frame to find the brightest compact flash hotspot,
     * compute optical azimuth bearing, and feed the live Morse decoder state machine.
     */
    fun analyzeCameraFrame(
        image: ImageProxy,
        compassAzimuthDeg: Float,
        thresholdNorm: Float,
        ditMs: Long = 160L
    ): FrameAnalysisResult {
        val yPlane = image.planes[0]
        val buf = yPlane.buffer
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride
        val w = image.width
        val h = image.height

        var maxLum = 0
        var sumBrightX = 0L
        var sumBrightY = 0L
        var brightCount = 0L
        var totalSampleSum = 0L
        var totalSamples = 0L

        val stepX = (w / 80).coerceAtLeast(2)
        val stepY = (h / 60).coerceAtLeast(2)

        val highCutoff = (thresholdNorm * 255f).toInt().coerceIn(120, 250)

        var y = 0
        while (y < h) {
            val rowOffset = y * rowStride
            var x = 0
            while (x < w) {
                val idx = rowOffset + x * pixelStride
                if (idx in 0 until buf.limit()) {
                    val lum = buf.get(idx).toInt() and 0xFF
                    totalSampleSum += lum
                    totalSamples++
                    if (lum > maxLum) maxLum = lum
                    if (lum >= highCutoff) {
                        sumBrightX += x
                        sumBrightY += y
                        brightCount++
                    }
                }
                x += stepX
            }
            y += stepY
        }

        val avgLumNorm = if (totalSamples > 0) (totalSampleSum / (totalSamples * 255f)) else 0f
        baselineLuminance = baselineLuminance * 0.92f + avgLumNorm * 0.08f
        val peakNorm = (maxLum / 255f).coerceIn(0f, 1f)

        // Require bright spot to be localized (not full bright daytime sky)
        val brightFraction = if (totalSamples > 0) brightCount.toFloat() / totalSamples.toFloat() else 1f
        val hotspotDetected = peakNorm >= thresholdNorm && brightCount >= 1 && brightFraction < 0.35f

        val cxNorm = if (brightCount > 0) (sumBrightX.toFloat() / brightCount) / w.coerceAtLeast(1) else 0.5f
        val cyNorm = if (brightCount > 0) (sumBrightY.toFloat() / brightCount) / h.coerceAtLeast(1) else 0.5f

        val offsetBearing = (cxNorm - 0.5f) * horizontalFovDeg
        val opticalBearing = ((compassAzimuthDeg + offsetBearing) + 360f) % 360f

        updateMorseDecoder(hotspotDetected, ditMs)

        return FrameAnalysisResult(
            peakLuminanceNorm = peakNorm,
            hotspotDetected = hotspotDetected,
            hotspotXNorm = cxNorm.coerceIn(0f, 1f),
            hotspotYNorm = cyNorm.coerceIn(0f, 1f),
            opticalBearingDeg = opticalBearing,
            decodedText = decodedTextBuffer.toString(),
            currentSymbolBuffer = currentSymbols.toString()
        )
    }

    private fun updateMorseDecoder(signalOn: Boolean, ditMs: Long) {
        val now = System.currentTimeMillis()
        val elapsed = now - lastEdgeTimeMs

        if (signalOn != rxStateOn) {
            if (rxStateOn && !signalOn) {
                // Falling edge: classify ON pulse as dit or dah
                if (elapsed >= (ditMs * 0.45).toLong()) {
                    val sym = if (elapsed < (ditMs * 2.05).toLong()) '.' else '-'
                    currentSymbols.append(sym)
                }
            }
            rxStateOn = signalOn
            lastEdgeTimeMs = now
        } else if (!rxStateOn && currentSymbols.isNotEmpty()) {
            // Check character gap (~2.3x dit) or word gap (~5.5x dit)
            if (elapsed >= (ditMs * 2.3).toLong()) {
                val ch = MORSE_DECODE[currentSymbols.toString()] ?: '?'
                decodedTextBuffer.append(ch)
                currentSymbols.clear()
                if (decodedTextBuffer.length > 160) {
                    decodedTextBuffer.delete(0, decodedTextBuffer.length - 160)
                }
            }
        } else if (!rxStateOn && elapsed >= (ditMs * 6.0).toLong() &&
            decodedTextBuffer.isNotEmpty() && decodedTextBuffer.last() != ' '
        ) {
            decodedTextBuffer.append(' ')
        }
    }
}
