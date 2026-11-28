package au.openmltriton.core

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * Demo mode: a pretend Triton driving a loop (around Canberra's Parliament triangle area).
 * Lets every screen, trip recording and the map be tried without a car or GPS.
 */
class DemoDrive(private val clock: () -> Long) : ObdLink {
    override val name = "Demo vehicle"
    private val start = clock()
    @Volatile var engineOn = true
    private var codes = mutableListOf(0x0171, 0x0301)

    private val route = listOf(
        -35.3081 to 149.1244, -35.3030 to 149.1275, -35.2975 to 149.1290, -35.2905 to 149.1298,
        -35.2820 to 149.1290, -35.2785 to 149.1305, -35.2795 to 149.1370, -35.2860 to 149.1420,
        -35.2950 to 149.1445, -35.3040 to 149.1420, -35.3105 to 149.1350, -35.3081 to 149.1244,
    )
    private val legs = route.zipWithNext { a, b -> haversineM(a.first, a.second, b.first, b.second) }
    private val loopM = legs.sum()

    private fun seconds() = (clock() - start) / 1000.0
    fun speedKmh(): Double = if (!engineOn) 0.0 else {
        val t = seconds() % 90
        val ramp = min(1.0, t / 12) * min(1.0, abs(90 - t) / 10)
        if (t > 82) 0.0 else (52 + 12 * sin(seconds() / 7)) * ramp
    }

    private var travelled = 0.0
    private var lastT = 0.0

    @Synchronized
    fun fix(wallMs: Long): Fix {
        val t = seconds()
        travelled += speedKmh() / 3.6 * (t - lastT)
        lastT = t
        var d = travelled % loopM
        var i = 0
        while (d > legs[i]) { d -= legs[i]; i++ }
        val a = route[i]; val b = route[i + 1]; val f = d / legs[i]
        return Fix(a.first + (b.first - a.first) * f, a.second + (b.second - a.second) * f, speedKmh(), 5.0, wallMs)
    }

    private val supported = listOf(Pid.LOAD, Pid.COOLANT, Pid.STFT, Pid.LTFT, Pid.MAP, Pid.RPM, Pid.SPEED,
        Pid.TIMING, Pid.IAT, Pid.THROTTLE, Pid.O2, Pid.VOLTAGE)

    override fun voltage() = 14.1

    @Synchronized
    override fun request(payload: ByteArray): List<ByteArray> {
        fun out(vararg v: Int) = listOf(ByteArray(v.size) { v[it].toByte() })
        val service = payload[0].toInt() and 0xFF
        val speed = speedKmh()
        when (service) {
            1 -> {
                val p = payload[1].toInt() and 0xFF
                if (p % 0x20 == 0) {
                    var mask = 0L
                    for (s in supported) if (s.code > p && s.code <= p + 0x20) mask = mask or (1L shl (32 - (s.code - p)))
                    if (supported.any { it.code > p + 0x20 }) mask = mask or 1
                    return out(0x41, p, (mask shr 24).toInt(), (mask shr 16).toInt(), (mask shr 8).toInt(), mask.toInt())
                }
                val pid = Pid.of(p)?.takeIf { it in supported } ?: throw NoData()
                val rpm = if (!engineOn) 0.0 else 800 + speed * 38 + 40 * sin(seconds() * 3)
                val raw = when (pid) {
                    Pid.LOAD -> ((18 + speed * 0.6) * 2.55).toInt()
                    Pid.COOLANT -> min(88.0, 45 + seconds()).toInt() + 40
                    Pid.STFT -> 130
                    Pid.LTFT -> 132
                    Pid.MAP -> (32 + speed * 0.55).toInt()
                    Pid.RPM -> (rpm * 4).toInt()
                    Pid.SPEED -> speed.toInt()
                    Pid.TIMING -> ((14 + 64) * 2)
                    Pid.IAT -> 70
                    Pid.THROTTLE -> ((12 + speed * 0.3) * 2.55).toInt()
                    Pid.O2 -> (90 + 70 * sin(seconds() * 4)).toInt() * 256 + 128
                    Pid.VOLTAGE -> 14100
                    Pid.MAF, Pid.FUEL_LEVEL -> throw NoData()
                }
                return if (pid.bytes == 2) out(0x41, p, raw shr 8, raw) else out(0x41, p, raw)
            }
            3 -> return out(0x43, codes.size, *codes.flatMap { listOf(it shr 8, it and 0xFF) }.toIntArray())
            7 -> return out(0x47, 0)
            4 -> { codes.clear(); return out(0x44) }
            9 -> {
                val p = payload[1].toInt()
                val text = if (p == 2) "DEMOVIN0000000000" else "DEMO-CALID"
                return listOf(byteArrayOf(0x49, p.toByte(), 1) + text.toByteArray())
            }
        }
        throw NoData()
    }
}
