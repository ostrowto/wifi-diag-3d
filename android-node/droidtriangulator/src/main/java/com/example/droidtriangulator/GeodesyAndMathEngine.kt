package com.example.droidtriangulator

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure geodetic, barometric, polygon area, optical ray intersection,
 * and 3D Weighted Least Squares (Gauss-Newton) multilateration math.
 */
object GeodesyAndMathEngine {

    private const val EARTH_RADIUS_M = 6_378_137.0

    /**
     * Converts GPS (lat, lon) into local East-North meters (x, y) relative to origin (lat0, lon0).
     */
    fun latLonToLocalMeters(lat: Double, lon: Double, originLat: Double, originLon: Double): Pair<Double, Double> {
        val dLat = Math.toRadians(lat - originLat)
        val dLon = Math.toRadians(lon - originLon)
        val meanLatRad = Math.toRadians((lat + originLat) * 0.5)
        val northY = dLat * EARTH_RADIUS_M
        val eastX = dLon * EARTH_RADIUS_M * cos(meanLatRad)
        return eastX to northY
    }

    /**
     * Inverse projection from local East-North meters (x, y) back to (lat, lon).
     */
    fun localMetersToLatLon(eastX: Double, northY: Double, originLat: Double, originLon: Double): Pair<Double, Double> {
        val dLat = Math.toDegrees(northY / EARTH_RADIUS_M)
        val lat = originLat + dLat
        val cosLat = cos(Math.toRadians((lat + originLat) * 0.5)).coerceAtLeast(0.01)
        val dLon = Math.toDegrees(eastX / (EARTH_RADIUS_M * cosLat))
        return lat to (originLon + dLon)
    }

    /**
     * Hypsometric formula for relative altitude difference (meters) from barometric pressure p (hPa)
     * relative to calibrated reference pressure p0 (hPa).
     * Positive result = higher elevation than reference; negative = depression / lower floor.
     */
    fun pressureDeltaToHeightMeters(pressureHpa: Float, referencePressureHpa: Float): Double {
        if (pressureHpa <= 100f || referencePressureHpa <= 100f) return 0.0
        val h = 44330.0 * (1.0 - (pressureHpa / referencePressureHpa).toDouble().pow(1.0 / 5.255))
        return h
    }

    /**
     * Estimates effective Z coordinate of a node relative to Host/Origin ground plane.
     */
    fun computeEffectiveZ(node: NodeTelemetry, referencePressureHpa: Float): Double {
        if (node.useManualZ) return node.manualZOffsetM
        if (node.hasBarometer && node.pressureHpa > 100f && referencePressureHpa > 100f) {
            return pressureDeltaToHeightMeters(node.pressureHpa, referencePressureHpa) + node.manualZOffsetM
        }
        return node.relativeAltM + node.manualZOffsetM
    }

    /**
     * Updates localX, localY, effectiveZ on all nodes relative to Host (or first valid GPS node),
     * then calculates 2-node distances, full mesh pair links, ordered perimeter polygon, and enclosed area.
     */
    fun computeSurvey(
        rawNodes: List<NodeTelemetry>,
        referencePressureHpa: Float
    ): Pair<List<NodeTelemetry>, SurveyStats> {
        if (rawNodes.isEmpty()) return emptyList<NodeTelemetry>() to SurveyStats()

        val validGpsNodes = rawNodes.filter { it.hasValidGps }
        val hostNode = rawNodes.firstOrNull { it.role == NodeRole.HOST } ?: rawNodes.first()
        val hasOrigin = validGpsNodes.isNotEmpty()
        val originLat = if (hostNode.hasValidGps) hostNode.lat else (validGpsNodes.firstOrNull()?.lat ?: 50.0647)
        val originLon = if (hostNode.hasValidGps) hostNode.lon else (validGpsNodes.firstOrNull()?.lon ?: 19.9450)

        val projected = rawNodes.map { node ->
            val z = computeEffectiveZ(node, referencePressureHpa)
            val (lx, ly) = if (hasOrigin && node.hasValidGps) {
                latLonToLocalMeters(node.lat, node.lon, originLat, originLon)
            } else {
                node.localX to node.localY
            }
            node.copy(localX = lx, localY = ly, effectiveZ = z)
        }

        // Separate perimeter boundary nodes from 3D stairwell elevation relay nodes
        val perimeterCandidates = projected.filter { it.placement == NodeSurveyPlacement.PERIMETER }
        val elevationNodes = projected.filter { it.placement == NodeSurveyPlacement.ELEVATION_3D }

        // Sort perimeter nodes counter-clockwise around centroid so lines never self-intersect into a bowtie
        val orderedPerimeter = orderPolygonCounterClockwise(perimeterCandidates)

        val perimeterEdges = mutableListOf<EdgeMeasurement>()
        var perimeterM = 0.0
        if (orderedPerimeter.size == 2) {
            val a = orderedPerimeter[0]
            val b = orderedPerimeter[1]
            val edge = buildEdge(a, b)
            perimeterEdges.add(edge)
            perimeterM = edge.distance2dM
        } else if (orderedPerimeter.size >= 3) {
            for (i in orderedPerimeter.indices) {
                val a = orderedPerimeter[i]
                val b = orderedPerimeter[(i + 1) % orderedPerimeter.size]
                val edge = buildEdge(a, b)
                perimeterEdges.add(edge)
                perimeterM += edge.distance2dM
            }
        }

        // All pairwise links (useful when 2 phones measure straight line OR elevation nodes connect to host)
        val allPairs = mutableListOf<EdgeMeasurement>()
        for (i in projected.indices) {
            for (j in i + 1 until projected.size) {
                allPairs.add(buildEdge(projected[i], projected[j]))
            }
        }

        val areaSqM = if (orderedPerimeter.size >= 3) {
            shoelaceAreaMeters(orderedPerimeter)
        } else 0.0

        val minZ = projected.minOfOrNull { it.effectiveZ } ?: 0.0
        val maxZ = projected.maxOfOrNull { it.effectiveZ } ?: 0.0

        val stats = SurveyStats(
            activeNodeCount = projected.size,
            perimeterNodeCount = orderedPerimeter.size,
            elevationNodeCount = elevationNodes.size,
            originLat = originLat,
            originLon = originLon,
            hasOrigin = hasOrigin,
            orderedPerimeterIds = orderedPerimeter.map { it.nodeId },
            edges = perimeterEdges,
            allPairLinks = allPairs,
            perimeterM = perimeterM,
            areaSqM = areaSqM,
            areaAres = areaSqM / 100.0,
            areaHectares = areaSqM / 10_000.0,
            minZ = minZ,
            maxZ = maxZ,
            elevationSpanM = maxZ - minZ
        )

        return projected to stats
    }

    fun buildEdge(a: NodeTelemetry, b: NodeTelemetry): EdgeMeasurement {
        val dx = b.localX - a.localX
        val dy = b.localY - a.localY
        val dz = b.effectiveZ - a.effectiveZ
        val d2 = hypot(dx, dy)
        val d3 = sqrt(dx * dx + dy * dy + dz * dz)
        val bearing = (Math.toDegrees(atan2(dx, dy)) + 360.0) % 360.0
        return EdgeMeasurement(
            fromNodeId = a.nodeId,
            fromLabel = a.displayName,
            toNodeId = b.nodeId,
            toLabel = b.displayName,
            distance2dM = d2,
            distance3dM = d3,
            deltaHeightM = dz,
            bearingDeg = bearing
        )
    }

    fun orderPolygonCounterClockwise(nodes: List<NodeTelemetry>): List<NodeTelemetry> {
        if (nodes.size <= 2) return nodes
        val cx = nodes.map { it.localX }.average()
        val cy = nodes.map { it.localY }.average()
        return nodes.sortedBy { atan2(it.localY - cy, it.localX - cx) }
    }

    fun shoelaceAreaMeters(ordered: List<NodeTelemetry>): Double {
        if (ordered.size < 3) return 0.0
        var sum = 0.0
        for (i in ordered.indices) {
            val cur = ordered[i]
            val next = ordered[(i + 1) % ordered.size]
            sum += (cur.localX * next.localY) - (next.localX * cur.localY)
        }
        return abs(sum) * 0.5
    }

    /**
     * Converts RSSI (dBm) to estimated RF distance (meters) via Log-Distance Path Loss Model.
     */
    fun rssiToDistanceMeters(rssiDbm: Int, txPowerAt1m: Int, pathLossN: Double): Double {
        val clampedRssi = rssiDbm.coerceIn(-105, -20)
        val exp = (txPowerAt1m - clampedRssi) / (10.0 * pathLossN)
        return 10.0.pow(exp).coerceIn(0.4, 150.0)
    }

    /**
     * 3D Multilateration (Gauss-Newton nonlinear least squares with Levenberg-Marquardt damping).
     * When nodes have vertical spread (e.g., 4 perimeter nodes + 2 stairwell height/depression nodes),
     * resolves full (X, Y, Z) position of external Wi-Fi routers, phones, cars, and Wear OS devices.
     */
    fun estimateTargetPosition3D(
        observations: List<RfScanObservation>,
        nodeMap: Map<String, NodeTelemetry>,
        originLat: Double,
        originLon: Double
    ): TriangulatedTarget3D? {
        if (observations.isEmpty()) return null
        val latestByObserver = observations
            .groupBy { it.observerNodeId }
            .mapValues { (_, list) ->
                // Median RSSI across recent samples reduces multipath jitter
                val sorted = list.map { it.rssiDbm }.sorted()
                val medianRssi = sorted[sorted.size / 2]
                list.maxByOrNull { it.timestampMs }!!.copy(rssiDbm = medianRssi)
            }

        val obsList = latestByObserver.values.toList()
        val primary = obsList.maxByOrNull { it.rssiDbm } ?: return null
        val pathLossN = if (primary.isWifi) 2.75 else 2.45
        val refTx = if (primary.isWifi) -38 else primary.txPowerDbm.coerceIn(-75, -45)

        val anchorObs = obsList.map { ob ->
            val liveNode = nodeMap[ob.observerNodeId]
            val ax = liveNode?.localX ?: ob.observerX
            val ay = liveNode?.localY ?: ob.observerY
            val az = liveNode?.effectiveZ ?: ob.observerZ
            val d = rssiToDistanceMeters(ob.rssiDbm, refTx, pathLossN)
            val weight = 1.0 / (d * d + 2.0) // Stronger signals get much higher weight
            AnchorRange(ax, ay, az, d, weight, ob.rssiDbm)
        }

        val minZObs = anchorObs.minOf { it.z }
        val maxZObs = anchorObs.maxOf { it.z }
        val hasVerticalSpread = (maxZObs - minZObs) >= 1.2 && anchorObs.size >= 3

        var estX: Double
        var estY: Double
        var estZ: Double

        if (anchorObs.size == 1) {
            val a = anchorObs.first()
            // Single-phone estimate: place on ring around observer using hash angle so radar stays tidy
            val angle = ((primary.macAddress.hashCode() and 0xFFFF) / 65535.0) * 2.0 * PI
            estX = a.x + a.rangeM * cos(angle)
            estY = a.y + a.rangeM * sin(angle)
            estZ = a.z
        } else {
            // Initial guess: weighted centroid of observers
            val wSum = anchorObs.sumOf { it.weight }.coerceAtLeast(1e-6)
            estX = anchorObs.sumOf { it.x * it.weight } / wSum
            estY = anchorObs.sumOf { it.y * it.weight } / wSum
            estZ = anchorObs.sumOf { it.z * it.weight } / wSum

            // Nudge initial guess slightly away from centroid symmetry if exact collinear
            if (anchorObs.size == 2) {
                val a = anchorObs[0]
                val b = anchorObs[1]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val norm = hypot(dx, dy).coerceAtLeast(0.1)
                estX += (-dy / norm) * 0.5
                estY += (dx / norm) * 0.5
            }

            // 18 iterations of scale-invariant damped Gauss-Newton
            val lambda = (wSum * 0.01).coerceAtLeast(1e-6)
            for (iter in 0 until 18) {
                var h00 = lambda; var h01 = 0.0; var h02 = 0.0
                var h11 = lambda; var h12 = 0.0
                var h22 = lambda
                var g0 = 0.0; var g1 = 0.0; var g2 = 0.0

                for (a in anchorObs) {
                    val rx = estX - a.x
                    val ry = estY - a.y
                    val rz = if (hasVerticalSpread) (estZ - a.z) else 0.0
                    val dist = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.2)
                    val err = dist - a.rangeM
                    val jx = rx / dist
                    val jy = ry / dist
                    val jz = if (hasVerticalSpread) (rz / dist) else 0.0
                    val w = a.weight

                    h00 += w * jx * jx
                    h01 += w * jx * jy
                    h02 += w * jx * jz
                    h11 += w * jy * jy
                    h12 += w * jy * jz
                    h22 += w * jz * jz

                    g0 += w * jx * err
                    g1 += w * jy * err
                    g2 += w * jz * err
                }

                // Solve 3x3 symmetric system H * delta = -g
                val delta = solveSymmetric3x3(h00, h01, h02, h11, h12, h22, -g0, -g1, -g2) ?: break
                estX += delta[0].coerceIn(-25.0, 25.0)
                estY += delta[1].coerceIn(-25.0, 25.0)
                if (hasVerticalSpread) {
                    estZ += delta[2].coerceIn(-12.0, 12.0)
                }
                if (abs(delta[0]) + abs(delta[1]) + abs(delta[2]) < 1e-3) break
            }

            if (!hasVerticalSpread) {
                estZ = anchorObs.maxByOrNull { it.rssiDbm }?.z ?: estZ
            } else {
                // Keep Z physically plausible within [-30m, +40m] around building spread
                estZ = estZ.coerceIn(minZObs - 15.0, maxZObs + 15.0)
            }
        }

        val (estLat, estLon) = localMetersToLatLon(estX, estY, originLat, originLon)
        val distOrigin = sqrt(estX * estX + estY * estY + estZ * estZ)
        val confidence = when {
            anchorObs.size >= 5 && hasVerticalSpread -> 92
            anchorObs.size >= 4 && hasVerticalSpread -> 84
            anchorObs.size >= 3 -> 70
            anchorObs.size == 2 -> 42
            else -> 18
        }

        val bandChannel = buildString {
            if (primary.bandLabel.isNotBlank()) append(primary.bandLabel)
            if (primary.channel > 0) {
                if (isNotEmpty()) append(" ")
                append("Ch ${primary.channel}")
            }
            if (isEmpty() && !primary.isWifi) append("BLE 2.4GHz")
        }

        val rssiMap = anchorObs.indices.associate { idx ->
            val key = obsList[idx].observerNodeId
            key to obsList[idx].rssiDbm
        }

        return TriangulatedTarget3D(
            targetKey = primary.targetKey,
            displayName = primary.displayName,
            macAddress = primary.macAddress,
            vendor = primary.vendor,
            type = primary.type,
            isWifi = primary.isWifi,
            securityProtocol = primary.securityProtocol,
            bandChannelLabel = bandChannel,
            supportsRtt = obsList.any { it.supportsRtt },
            bestRssiDbm = anchorObs.maxOf { it.rssiDbm },
            estimatedX = estX,
            estimatedY = estY,
            estimatedZ = estZ,
            estimatedLat = estLat,
            estimatedLon = estLon,
            distanceFromOriginM = distOrigin,
            observerCount = anchorObs.size,
            has3dVerticalSpread = hasVerticalSpread,
            confidencePct = confidence,
            rssiByNode = rssiMap,
            lastSeenMs = obsList.maxOf { it.timestampMs }
        )
    }

    /**
     * Intersects 2 camera optical azimuth rays (from 2 known node positions) to compute a 2D fix
     * even when GPS, Wi-Fi, and Bluetooth are unavailable.
     */
    fun triangulateOpticalBearings(
        bearings: List<OpticalBearingMeasurement>,
        originLat: Double,
        originLon: Double
    ): OpticalTriangulationFix? {
        if (bearings.size < 2) return null
        val a = bearings[bearings.size - 2]
        val b = bearings[bearings.size - 1]

        val radA = Math.toRadians(a.azimuthDeg)
        val radB = Math.toRadians(b.azimuthDeg)
        // Azimuth 0 = North (+Y), 90 = East (+X)
        val dx1 = sin(radA); val dy1 = cos(radA)
        val dx2 = sin(radB); val dy2 = cos(radB)

        val det = dx1 * (-dy2) - dy1 * (-dx2)
        if (abs(det) < 0.04) return null // Nearly parallel rays

        val rhsX = b.observerX - a.observerX
        val rhsY = b.observerY - a.observerY
        val t1 = (rhsX * (-dy2) - rhsY * (-dx2)) / det
        val t2 = (dx1 * rhsY - dy1 * rhsX) / det

        if (t1 < 0.3 || t2 < 0.3 || t1 > 5000.0 || t2 > 5000.0) return null

        val fx = a.observerX + t1 * dx1
        val fy = a.observerY + t1 * dy1
        val (lat, lon) = localMetersToLatLon(fx, fy, originLat, originLon)
        val angleDiff = abs(((a.azimuthDeg - b.azimuthDeg + 540.0) % 360.0) - 180.0)

        return OpticalTriangulationFix(
            x = fx,
            y = fy,
            lat = lat,
            lon = lon,
            distanceFromOriginM = hypot(fx, fy),
            rayAngleDeg = angleDiff
        )
    }

    private fun solveSymmetric3x3(
        a00: Double, a01: Double, a02: Double,
        a11: Double, a12: Double,
        a22: Double,
        b0: Double, b1: Double, b2: Double
    ): DoubleArray? {
        val m = arrayOf(
            doubleArrayOf(a00, a01, a02, b0),
            doubleArrayOf(a01, a11, a12, b1),
            doubleArrayOf(a02, a12, a22, b2)
        )
        for (col in 0 until 3) {
            var pivot = col
            for (r in col + 1 until 3) {
                if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
            }
            val tmp = m[col]; m[col] = m[pivot]; m[pivot] = tmp
            if (abs(m[col][col]) < 1e-9) return null
            val inv = 1.0 / m[col][col]
            for (c in col until 4) m[col][c] *= inv
            for (r in 0 until 3) {
                if (r == col) continue
                val f = m[r][col]
                for (c in col until 4) m[r][c] -= f * m[col][c]
            }
        }
        return doubleArrayOf(m[0][3], m[1][3], m[2][3])
    }

    private data class AnchorRange(
        val x: Double,
        val y: Double,
        val z: Double,
        val rangeM: Double,
        val weight: Double,
        val rssiDbm: Int
    )
}
