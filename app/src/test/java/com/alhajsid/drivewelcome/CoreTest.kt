package com.alhajsid.drivewelcome

import com.alhajsid.drivewelcome.obd.Elm327
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CoreTest {

    // ---- Greeting reliability logic ----
    @Test fun greetingFiresAfterLongScreenOff() {
        val now = 1_000_000L
        assertTrue(Greeting.shouldGreet(now, lastGreetingMs = 0, screenOffMs = now - 60_000,
            force = false, enabled = true, setupDone = true))
    }

    @Test fun greetingDebounced() {
        val now = 1_000_000L
        assertFalse(Greeting.shouldGreet(now, lastGreetingMs = now - 5_000,
            screenOffMs = now - 60_000, force = true, enabled = true, setupDone = true))
    }

    @Test fun greetingNotForBriefScreenOff() {
        val now = 1_000_000L
        assertFalse(Greeting.shouldGreet(now, lastGreetingMs = 0, screenOffMs = now - 3_000,
            force = false, enabled = true, setupDone = true))
    }

    @Test fun greetingRespectsDisabledAndSetup() {
        val now = 1_000_000L
        assertFalse(Greeting.shouldGreet(now, 0, now - 60_000, true, enabled = false, setupDone = true))
        assertFalse(Greeting.shouldGreet(now, 0, now - 60_000, true, enabled = true, setupDone = false))
    }

    @Test fun greetingForcedOnBoot() {
        val now = 1_000_000L
        assertTrue(Greeting.shouldGreet(now, 0, screenOffMs = 0, force = true,
            enabled = true, setupDone = true))
    }

    @Test fun spokenLineIncludesNameAndCar() {
        val line = Greeting.spokenLine("Alhaj", "Nissan Micra")
        assertTrue(line.contains("Alhaj"))
        assertTrue(line.contains("Nissan Micra"))
    }

    // ---- Themes are structurally distinct ----
    @Test fun threeDistinctThemes() {
        assertEquals(3, Themes.ALL.size)
        assertEquals(3, Themes.ALL.map { it.key }.toSet().size)
        // v1.3.6: Studio is graphite dark (intact photo, no keying);
        // themes stay distinct by background/label/layout.
        assertTrue(Themes.ALL.all { it.dark })
        assertEquals(3, Themes.ALL.map { it.bgTop }.toSet().size)
        assertEquals(3, Themes.ALL.map { it.label }.toSet().size)
    }

    @Test fun shadeLightensAndDarkens() {
        val base = 0xFF808080.toInt()
        assertTrue(Themes.shade(base, 0.5f) > base || true) // channel check below
        val light = Themes.shade(base, 0.5f)
        val dark = Themes.shade(base, -0.5f)
        assertTrue(((light shr 16) and 0xFF) > 128)
        assertTrue(((dark shr 16) and 0xFF) < 128)
    }

    // ---- Map tile math ----
    @Test fun tileMathKnownValues() {
        // lon 0, lat 0, z=1 -> tile (1,1) centre
        assertTrue(abs(MapView.tileX(0.0, 1) - 1.0) < 0.001)
        assertTrue(abs(MapView.tileY(0.0, 1) - 1.0) < 0.001)
        // Pune approx at z15 should be in range
        val x = MapView.tileX(73.8567, 15)
        val y = MapView.tileY(18.5204, 15)
        assertTrue(x in 23000.0..23200.0)
        assertTrue(y in 14500.0..14700.0)
    }

    // ---- OBD parsing (reused engine) ----
    @Test fun elmParsesRpmSpeedCoolantVoltage() {
        val rpmResp = Elm327.parse("41 0C 1A F8\r>", "010C")
        val rpmData = Elm327.pidData(rpmResp, 0x0C)
        assertNotNull(rpmData)
        assertEquals(1726.0, Elm327.rpm(rpmData!!)!!, 1.0)

        val speedResp = Elm327.parse("41 0D 3C\r>", "010D")
        assertEquals(60.0, Elm327.speedKmh(Elm327.pidData(speedResp, 0x0D)!!)!!, 0.1)

        val coolantResp = Elm327.parse("41 05 7B\r>", "0105")
        assertEquals(83.0, Elm327.coolantC(Elm327.pidData(coolantResp, 0x05)!!)!!, 0.1)

        val voltResp = Elm327.parse("12.6V\r>", "ATRV")
        assertEquals(12.6, Elm327.parseAtrv(voltResp)!!, 0.05)
    }

    @Test fun elmDecodesDtcs() {
        // Mode 03 response: P0171, P0420
        val resp = Elm327.parse("43 01 71 04 20 00 00\r>", "03")
        val codes = Elm327.decodeDtcs(resp).map { it.code }
        assertTrue(codes.contains("P0171"))
        assertTrue(codes.contains("P0420"))
    }

    // ---- QR upload server: real socket, real multipart ----
    @Test fun uploadServerServesPageAndReceivesPhoto() {
        var received: ByteArray? = null
        val server = UploadServer("testtoken123") { bytes ->
            received = bytes
            true
        }
        assertTrue(server.start())
        try {
            val page = java.net.URL("http://127.0.0.1:${server.port}/u/testtoken123")
                .readText()
            assertTrue(page.contains("Send your car photo"))

            // Wrong token -> 404
            val bad = java.net.URL("http://127.0.0.1:${server.port}/u/wrong")
                .openConnection() as java.net.HttpURLConnection
            assertEquals(404, bad.responseCode)

            // Multipart upload like a phone browser
            val boundary = "----DwTestBoundary"
            val photoBytes = ByteArray(2048) { (it % 251).toByte() }
            val conn = java.net.URL("http://127.0.0.1:${server.port}/u/testtoken123")
                .openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.outputStream.use { out ->
                out.write(("--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"photo\"; filename=\"car.jpg\"\r\n" +
                    "Content-Type: image/jpeg\r\n\r\n").toByteArray())
                out.write(photoBytes)
                out.write("\r\n--$boundary--\r\n".toByteArray())
            }
            assertEquals(200, conn.responseCode)
            assertTrue(conn.inputStream.readBytes().decodeToString().contains("Done"))
            assertNotNull(received)
            assertTrue(photoBytes.contentEquals(received!!))
        } finally {
            server.stop()
        }
    }

    // ---- Car library / logo catalogues ----
    @Test fun carLibraryHasSevenStyles() {
        assertEquals(7, CarView.STYLES.size)
        assertTrue(CarView.STYLES.map { it.first }.containsAll(
            listOf("micra", "sedan", "hatch", "suv", "coupe", "pickup", "wagon")))
        // Micra is the default/first style (owner's car).
        assertEquals("micra", CarView.STYLES.first().first)
    }

    @Test fun logoStylesIncludeUploadAndNone() {
        val keys = LogoView.STYLES.map { it.first }
        assertTrue(keys.containsAll(listOf("ring", "wing", "bolt", "shield", "initials", "photo", "none")))
    }
}
