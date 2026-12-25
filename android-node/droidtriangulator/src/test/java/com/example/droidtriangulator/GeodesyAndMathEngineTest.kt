package com.example.droidtriangulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

class GeodesyAndMathEngineTest {

    @Test
    fun enuProjection_roundTripAccurate() {
        val originLat = 50.0647
        val originLon = 19.9450
        val (x, y) = GeodesyAndMathEngine.latLonToLocalMeters(50.0656, 19.9464, originLat, originLon)
        val (latBack, lonBack) = GeodesyAndMathEngine.localMetersToLatLon(x, y, originLat, originLon)
        assertEquals(50.0656, latBack, 1e-6)
        assertEquals(19.9464, lonBack, 1e-6)
    }

    @Test
    fun twoPhoneSurvey_computesDistanceAndElevationDelta() {
        val refP = 1013.25f
        val (lat2, lon2) = GeodesyAndMathEngine.localMetersToLatLon(30.0, 40.0, 50.0, 20.0)
        val nodes = listOf(
            NodeTelemetry("A", "Host", role = NodeRole.HOST, lat = 50.0, lon = 20.0, hasValidGps = true, hasBarometer = true, pressureHpa = refP),
            NodeTelemetry("B", "Node2", role = NodeRole.NODE, lat = lat2, lon = lon2, hasValidGps = true, hasBarometer = false, manualZOffsetM = 6.0, useManualZ = true)
        )
        val (_, stats) = GeodesyAndMathEngine.computeSurvey(nodes, refP)
        assertEquals(1, stats.edges.size)
        assertEquals(50.0, stats.edges[0].distance2dM, 0.25)
        assertEquals(6.0, stats.edges[0].deltaHeightM, 0.05)
        assertEquals(sqrt(50.0 * 50.0 + 36.0), stats.edges[0].distance3dM, 0.25)
    }

    @Test
    fun parcelSurvey_ordersOutOfOrderCornersAndComputesExactShoelaceArea() {
        val originLat = 50.0647
        val originLon = 19.9450
        fun gpsAt(x: Double, y: Double) = GeodesyAndMathEngine.localMetersToLatLon(x, y, originLat, originLon)

        // Intentionally supply corners in crossing "bowtie" order + 2 stairwell elevation nodes
        val (lat1, lon1) = gpsAt(0.0, 0.0)
        val (lat2, lon2) = gpsAt(100.0, 50.0)
        val (lat3, lon3) = gpsAt(100.0, 0.0)
        val (lat4, lon4) = gpsAt(0.0, 50.0)
        val (lat5, lon5) = gpsAt(50.0, 25.0)
        val (lat6, lon6) = gpsAt(52.0, 24.0)

        val nodes = listOf(
            NodeTelemetry("P1", "C1", role = NodeRole.HOST, placement = NodeSurveyPlacement.PERIMETER, lat = lat1, lon = lon1, hasValidGps = true),
            NodeTelemetry("P2", "C3", placement = NodeSurveyPlacement.PERIMETER, lat = lat2, lon = lon2, hasValidGps = true),
            NodeTelemetry("P3", "C2", placement = NodeSurveyPlacement.PERIMETER, lat = lat3, lon = lon3, hasValidGps = true),
            NodeTelemetry("P4", "C4", placement = NodeSurveyPlacement.PERIMETER, lat = lat4, lon = lon4, hasValidGps = true),
            NodeTelemetry("S1", "Stair+2F", placement = NodeSurveyPlacement.ELEVATION_3D, lat = lat5, lon = lon5, hasValidGps = true, manualZOffsetM = 6.5, useManualZ = true),
            NodeTelemetry("S2", "Base-1F", placement = NodeSurveyPlacement.ELEVATION_3D, lat = lat6, lon = lon6, hasValidGps = true, manualZOffsetM = -3.0, useManualZ = true)
        )

        val (_, stats) = GeodesyAndMathEngine.computeSurvey(nodes, 1013.25f)
        assertEquals(4, stats.perimeterNodeCount)
        assertEquals(2, stats.elevationNodeCount)
        assertEquals(5000.0, stats.areaSqM, 15.0)
        assertEquals(300.0, stats.perimeterM, 1.0)
        assertEquals(9.5, stats.elevationSpanM, 0.1)
    }

    @Test
    fun multilateration3D_resolvesElevatedRouterWithStairwellNodes() {
        val nodes = listOf(
            NodeTelemetry("N1", "N1", role = NodeRole.HOST, localX = 0.0, localY = 0.0, effectiveZ = 0.0),
            NodeTelemetry("N2", "N2", localX = 40.0, localY = 0.0, effectiveZ = 0.0),
            NodeTelemetry("N3", "N3", localX = 40.0, localY = 30.0, effectiveZ = 0.0),
            NodeTelemetry("N4", "N4", localX = 0.0, localY = 30.0, effectiveZ = 0.0),
            NodeTelemetry("N5", "Stair+", localX = 20.0, localY = 15.0, effectiveZ = 7.0),
            NodeTelemetry("N6", "Base-", localX = 22.0, localY = 14.0, effectiveZ = -3.5)
        )
        val nodeMap = nodes.associateBy { it.nodeId }
        val trueX = 24.0; val trueY = 18.0; val trueZ = 6.2
        val tx = -38; val pathN = 2.75

        val obs = nodes.map { n ->
            val d = sqrt((n.localX - trueX) * (n.localX - trueX) + (n.localY - trueY) * (n.localY - trueY) + (n.effectiveZ - trueZ) * (n.effectiveZ - trueZ))
            val rssi = (tx - 10.0 * pathN * log10(d)).toInt()
            RfScanObservation(
                targetKey = "WIFI:AA:BB:CC:DD:EE:FF",
                displayName = "Test_AP",
                macAddress = "AA:BB:CC:DD:EE:FF",
                vendor = "Ubiquiti",
                type = RfTargetType.WIFI_ROUTER,
                isWifi = true,
                rssiDbm = rssi,
                txPowerDbm = tx,
                frequencyMhz = 5180,
                channel = 36,
                bandLabel = "5 GHz",
                securityProtocol = "WPA3-SAE",
                rawCapabilities = "[WPA3-SAE]",
                supportsRtt = true,
                observerNodeId = n.nodeId,
                observerX = n.localX,
                observerY = n.localY,
                observerZ = n.effectiveZ,
                timestampMs = 1000L
            )
        }

        val target = GeodesyAndMathEngine.estimateTargetPosition3D(obs, nodeMap, 50.0, 20.0)
        assertNotNull(target)
        assertTrue(target!!.has3dVerticalSpread)
        assertTrue("X error too large: ${target.estimatedX}", abs(target.estimatedX - trueX) < 1.5)
        assertTrue("Y error too large: ${target.estimatedY}", abs(target.estimatedY - trueY) < 1.5)
        assertTrue("Z error too large: ${target.estimatedZ}", abs(target.estimatedZ - trueZ) < 1.5)
    }

    @Test
    fun opticalBearingIntersection_computes2RayFix() {
        val bearings = listOf(
            OpticalBearingMeasurement("A", "Node1", 0.0, 0.0, azimuthDeg = 45.0, elevationDeg = 0.0),
            OpticalBearingMeasurement("B", "Node2", 40.0, 0.0, azimuthDeg = 315.0, elevationDeg = 0.0)
        )
        val fix = GeodesyAndMathEngine.triangulateOpticalBearings(bearings, 50.0, 20.0)
        assertNotNull(fix)
        assertEquals(20.0, fix!!.x, 0.2)
        assertEquals(20.0, fix.y, 0.2)
        assertEquals(90.0, fix.rayAngleDeg, 0.5)
    }

    @Test
    fun opticalPositionPacket_roundTripsCleanly() {
        val encoded = OpticalMorseAndFlashEngine.formatPositionMorsePacket("Node 4!", 50.06512, 19.94624, -3.1)
        assertEquals("POS/NODE4/50.06512/19.94624/-3.1/END", encoded)

        val decoded = OpticalMorseAndFlashEngine.parsePositionMorsePacket("?? $encoded ")
        assertNotNull(decoded)
        assertEquals("NODE4", decoded!!.label)
        assertEquals(50.06512, decoded.lat, 1e-5)
        assertEquals(19.94624, decoded.lon, 1e-5)
        assertEquals(-3.1, decoded.zMeters, 0.05)
    }
}
