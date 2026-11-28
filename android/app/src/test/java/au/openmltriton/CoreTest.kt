package au.openmltriton

import au.openmltriton.core.*
import org.junit.Assert.*
import org.junit.Test

class ObdTest {
    private class Canned(val text: String) : ObdLink {
        override val name = "canned"
        override fun request(payload: ByteArray) = parseElmReply(text)
    }

    @Test fun parsesRepliesFromRealAdapters() {
        assertEquals(1726.0, Obd.read(Canned("SEARCHING...\r41 0C 1A F8\r"), Pid.RPM), 0.001)
        assertArrayEquals(byteArrayOf(0x44), parseElmReply("44").single())
        assertThrows(NoData::class.java) { parseElmReply("NO DATA") }
        assertThrows(ObdException::class.java) { parseElmReply("UNABLE TO CONNECT") }
        Obd.clearCodes(Canned("44"))
    }

    @Test fun readsCodesFromKLineAndCan() {
        assertEquals(listOf("P0171", "P0301", "P0115", "P0420"), Obd.readCodes(Canned("43 01 71 03 01 01 15\r43 04 20 00 00 00 00")))
        assertEquals(listOf("P0301", "P0171", "P0301", "P0420").distinct(), Obd.readCodes(Canned("008\r0:430303010171\r1:04200000000000")))
        assertEquals("U0123", Obd.decodeDtc(0xC123))
    }

    @Test fun readsVinSplitOverLines() {
        val t = Canned("49 02 02 42 43 44 45\r49 02 01 00 00 00 41\r49 02 03 46 47 48 49")
        assertEquals("ABCDEFGHI", Obd.info(t, 2))
    }

    @Test fun elmStartsAndFailsCleanly() {
        class Fake(val good: Boolean) : SerialIo {
            var out = ByteArray(0)
            override fun write(data: ByteArray) {
                val c = String(data).trim()
                out = (if (!good) "garbage" else when (c) {
                    "ATZ" -> "ELM327 v1.4b\r\r>"; "010C" -> "41 0C 0F A0\r\r>"; "ATRV" -> "14.2V\r>"; else -> "OK\r\r>"
                }).toByteArray()
            }
            override fun read(timeoutMs: Int) = out.also { out = ByteArray(0) }
            override fun close() {}
        }
        val elm = Elm327(Fake(true), 200)
        assertTrue(elm.start())
        assertEquals(1000.0, Obd.read(elm, Pid.RPM), 0.001)
        assertEquals(14.2, elm.voltage()!!, 0.001)
        assertFalse(Elm327(Fake(false), 100).start())
    }

    @Test fun demoVehicleBehavesLikeACar() {
        var now = 0L
        val car = DemoDrive { now }
        now = 30_000
        val supported = Obd.supported(car)
        assertTrue(Pid.RPM.code in supported && Pid.MAF.code !in supported)
        assertTrue(Obd.read(car, Pid.RPM) > 800)
        assertEquals(listOf("P0171", "P0301"), Obd.readCodes(car))
        Obd.clearCodes(car)
        assertTrue(Obd.readCodes(car).isEmpty())
        assertEquals("DEMO-CALID", Obd.info(car, 4))
    }

    @Test fun offlineCodeList() {
        assertEquals("No. 1 injector system", Dtc.lookup("p0201").text)
        assertEquals("Not in offline list", Dtc.lookup("P1999").source)
        assertTrue(Dtc.search("injector").any { it.code == "P0201" })
        assertTrue(Guide.checks("P0171").any { "vacuum" in it })
        assertEquals(1, Guide.checks("U0100").size)
        assertTrue(Guide.aboutEngine("P0171", "P0171"))
        assertTrue(Guide.aboutEngine("Spark plugs", "spark plug"))
        assertFalse(Guide.aboutEngine("Brakes", "brake pad"))
        assertFalse(Guide.aboutEngine("C1200", "C1200"))
    }
}

class TripTest {
    private val running = mapOf(Pid.RPM to 2000.0, Pid.SPEED to 60.0, Pid.MAP to 50.0, Pid.IAT to 30.0, Pid.COOLANT to 85.0)

    /** Drive north at 60 km/h, one sample a second. */
    private fun fix(second: Int, speed: Double = 60.0, metresPerSecond: Double = 60 / 3.6) =
        Fix(-35.0 + second * metresPerSecond / 111_195.0, 149.0, speed, 5.0, second * 1000L)

    @Test fun recordsAndEndsATrip() {
        val r = TripRecorder()
        assertTrue(r.add(Sample(0, 0, fix(0), running)).started)
        for (s in 1..600) assertNull(r.add(Sample(s * 1000L, s * 1000L, fix(s), running)).ended)
        var ended: TripStats? = null
        val parked = fix(600, 0.0)
        for (s in 601..700) {
            val u = r.add(Sample(s * 1000L, s * 1000L, parked.copy(timeMs = s * 1000L), mapOf(Pid.RPM to 0.0)))
            if (u.ended != null) { ended = u.ended; break }
        }
        val t = ended!!
        assertEquals(10.0, t.km, 0.05)
        assertEquals(600_000.0, t.durationMs.toDouble(), 2000.0) // the 60 s wait is not counted
        assertTrue(t.fuelL!! > 0.5 && t.fuelL!! < 1.5)
        assertTrue(t.litresPer100!! in 5.0..16.0)
        assertTrue(t.worthKeeping())
        assertFalse(r.active)
    }

    @Test fun idlingAtLightsKeepsTripOpenAndParkedGpsDoesNotDrift() {
        val r = TripRecorder()
        r.add(Sample(0, 0, fix(0, 0.0, 0.0), mapOf(Pid.RPM to 800.0)))
        for (s in 1..900) {
            val jitter = if (s % 2 == 0) 0.00005 else -0.00005
            assertNull(r.add(Sample(s * 1000L, s * 1000L, Fix(-35.0 + jitter, 149.0, 0.4, 8.0, s * 1000L), mapOf(Pid.RPM to 800.0))).ended)
        }
        assertEquals(0.0, r.stats!!.distanceM, 0.001)
        assertEquals(900_000L, r.stats!!.idleMs)
    }

    @Test fun worksFromGpsAloneAndFromCarAlone() {
        val gps = TripRecorder()
        var started = false
        for (s in 0..120) started = gps.add(Sample(s * 1000L, 0, fix(s))).started || started
        assertTrue(started)
        assertNull(gps.stats!!.fuelL)
        // A GPS that claims speed without ever moving must not leave a junk trip behind.
        assertFalse(TripStats(0, 200_000, durationMs = 200_000, maxSpeedKmh = 72.0).worthKeeping())
        assertTrue(TripStats(0, 200_000, durationMs = 200_000, engineDataMs = 190_000).worthKeeping())
        assertEquals(1.9, gps.stats!!.km, 0.1)

        val car = TripRecorder()
        for (s in 0..120) car.add(Sample(s * 1000L, 0, null, running))
        assertEquals(2.0, car.stats!!.km, 0.05)
    }

    @Test fun ignoresGpsJumpsAndBadAccuracy() {
        val r = TripRecorder()
        r.add(Sample(0, 0, fix(0), running))
        r.add(Sample(1000, 0, Fix(-34.0, 149.0, 60.0, 5.0, 1000), running)) // 111 km in a second
        r.add(Sample(2000, 0, Fix(-34.0, 149.5, 60.0, 500.0, 2000), running.minus(Pid.SPEED)))
        assertEquals(0.0, r.stats!!.distanceM, 0.001)
    }

    @Test fun closesTripAfterTheUnitSleeps() {
        val r = TripRecorder()
        r.add(Sample(0, 0, fix(0), running)); r.add(Sample(1000, 0, fix(1), running))
        assertNotNull(r.add(Sample(3_600_000, 0, fix(2), running)).ended)
    }

    @Test fun fuelEstimateAndCalibration() {
        assertEquals(0.0, Fuel.litresPerHour(mapOf(Pid.RPM to 0.0))!!, 0.0)
        assertNull(Fuel.litresPerHour(mapOf(Pid.RPM to 900.0)))
        assertEquals(1.64, Fuel.litresPerHour(mapOf(Pid.MAF to 5.0, Pid.RPM to 900.0))!!, 0.05)
        val fills = listOf(Fuel.Fill(100, 1000.0, 50.0, true), Fuel.Fill(150, 1200.0, 20.0, false), Fuel.Fill(200, 1500.0, 40.0, true))
        assertEquals(1.2, Fuel.calibration(fills) { _, _ -> 50.0 to 490.0 }!!, 0.001)
        assertNull(Fuel.calibration(fills) { _, _ -> 10.0 to 100.0 }) // app missed most of the driving
        assertNull(Fuel.calibration(fills.take(1)) { _, _ -> 50.0 to 500.0 })
    }

    @Test fun serviceDueAndSchedule() {
        val day = 86_400_000L
        val oil = Maintenance.Item("Oil", 10000, 6, 100_000.0, 0)
        assertEquals(Maintenance.State.OK, Maintenance.due(oil, 102_000.0, 10 * day).state)
        assertEquals(Maintenance.State.SOON, Maintenance.due(oil, 109_500.0, 10 * day).state)
        assertEquals(Maintenance.State.DUE, Maintenance.due(oil, 111_000.0, 10 * day).state)
        assertEquals(Maintenance.State.DUE, Maintenance.due(oil, 101_000.0, 200 * day).state)
        assertEquals(Maintenance.State.UNKNOWN, Maintenance.due(oil.copy(lastKm = null, lastMs = null), 1.0, 0).state)
        val plugs = Maintenance.Item("Plugs", 40000, null, null, null)
        val plan = Maintenance.schedule(listOf(oil, plugs), 112_000.0, 3)
        assertEquals(112_000, plan[0].km) // overdue oil shows as due now
        assertEquals(listOf("Oil"), plan[0].items.map { it.name })
        assertEquals(120_000, plan[1].km) // plugs fall on the usual multiple
        assertEquals(listOf("Plugs"), plan[1].items.map { it.name })
        assertTrue(DefaultService.items.all { it.checks.isNotBlank() && it.checks.contains('\n') })
    }
}
