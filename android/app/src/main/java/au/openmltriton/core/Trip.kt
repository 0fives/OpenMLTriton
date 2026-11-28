package au.openmltriton.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Fix(val lat: Double, val lon: Double, val speedKmh: Double?, val accuracyM: Double, val timeMs: Long)

/** One reading of everything, taken about once a second. `monoMs` never jumps; `wallMs` is the calendar time. */
data class Sample(
    val monoMs: Long,
    val wallMs: Long,
    val fix: Fix? = null,
    val obd: Map<Pid, Double> = emptyMap(),
)

fun haversineM(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(bLat - aLat)
    val dLon = Math.toRadians(bLon - aLon)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(min(1.0, sqrt(h)))
}

/** Fuel estimate. The 2007 Triton is unlikely to report fuel flow, so it is worked out from air intake. */
object Fuel {
    private const val AFR = 14.7
    private const val PETROL_G_PER_L = 745.0
    const val DISPLACEMENT_L = 2.351
    private const val VOLUMETRIC_EFFICIENCY = 0.75

    enum class Method { AIR_FLOW, PRESSURE, NONE }

    fun method(obd: Map<Pid, Double>): Method = when {
        Pid.MAF in obd -> Method.AIR_FLOW
        Pid.MAP in obd && Pid.RPM in obd -> Method.PRESSURE
        else -> Method.NONE
    }

    /** Litres per hour before fill-up calibration, or null if the car reports too little. */
    fun litresPerHour(obd: Map<Pid, Double>): Double? {
        val rpm = obd[Pid.RPM]
        if (rpm != null && rpm < 300) return 0.0
        val air = when (method(obd)) {
            Method.AIR_FLOW -> obd.getValue(Pid.MAF)
            Method.PRESSURE -> {
                val kelvin = (obd[Pid.IAT] ?: 30.0) + 273.15
                obd.getValue(Pid.MAP) * DISPLACEMENT_L * VOLUMETRIC_EFFICIENCY *
                    (obd.getValue(Pid.RPM) / 120.0) / (8.314 * kelvin) * 28.97
            }
            Method.NONE -> return null
        }
        return air / AFR / PETROL_G_PER_L * 3600
    }

    data class Fill(val timeMs: Long, val odometerKm: Double, val litres: Double, val full: Boolean)

    /**
     * Compare real fill-ups with the estimate over the same period (full tank to full tank).
     * `estimated` returns (uncalibrated litres, km tracked) between two times. Periods the app
     * mostly missed are ignored. Returns the multiplier to apply to estimates, or null.
     */
    fun calibration(fills: List<Fill>, estimated: (Long, Long) -> Pair<Double, Double>): Double? {
        val sorted = fills.sortedBy { it.timeMs }
        var actual = 0.0
        var guess = 0.0
        var start = -1
        for (i in sorted.indices) {
            if (!sorted[i].full) continue
            if (start >= 0) {
                val litres = sorted.subList(start + 1, i + 1).sumOf { it.litres }
                val km = sorted[i].odometerKm - sorted[start].odometerKm
                val (estL, trackedKm) = estimated(sorted[start].timeMs, sorted[i].timeMs)
                if (km > 50 && estL > 1 && trackedKm >= km * 0.85 && trackedKm <= km * 1.15) {
                    actual += litres
                    guess += estL
                }
            }
            start = i
        }
        return if (guess > 0) max(0.5, min(2.0, actual / guess)) else null
    }
}

data class TripStats(
    val startMs: Long,
    val endMs: Long,
    val distanceM: Double = 0.0,
    val durationMs: Long = 0,
    val movingMs: Long = 0,
    val idleMs: Long = 0,
    val maxSpeedKmh: Double = 0.0,
    val maxRpm: Double = 0.0,
    val maxCoolant: Double? = null,
    val avgThrottle: Double? = null,
    val avgLongTrim: Double? = null,
    val fuelL: Double? = null,
    val engineDataMs: Long = 0,
) {
    val km get() = distanceM / 1000
    val avgMovingKmh get() = if (movingMs > 0) km / (movingMs / 3_600_000.0) else 0.0
    /** Only meaningful once there is some distance and engine data covered most of the trip. */
    val litresPer100: Double?
        get() = fuelL?.takeIf { distanceM >= 1000 && engineDataMs >= durationMs * 0.8 }?.let { it / km * 100 }
}

/**
 * Turns a stream of samples into trips. A trip starts when the engine runs (or, without engine
 * data, when the car moves) and ends after it has been off or still for a while.
 */
class TripRecorder(
    private val engineOffEndMs: Long = 60_000,
    private val stillEndMs: Long = 5 * 60_000,
) {
    var stats: TripStats? = null
        private set
    val active get() = stats != null

    private var last: Sample? = null
    private var anchor: Fix? = null
    private var offSince: Long? = null
    private var stillSince: Long? = null
    private var movingSince: Long? = null
    private var throttleSum = 0.0
    private var throttleMs = 0L
    private var trimSum = 0.0
    private var trimMs = 0L

    data class Update(val started: Boolean = false, val ended: TripStats? = null)

    private fun gpsSpeed(s: Sample) = s.fix?.takeIf { it.accuracyM <= 30 }?.speedKmh
    private fun speed(s: Sample): Double? = gpsSpeed(s) ?: s.obd[Pid.SPEED]

    fun add(s: Sample): Update {
        val rpm = s.obd[Pid.RPM]
        val spd = speed(s)
        val moving = (spd ?: 0.0) >= 3
        val engineOn = rpm != null && rpm >= 300
        val previous = last
        last = s
        // A long gap means the head unit slept or lost power: close what we had.
        if (stats != null && previous != null && s.monoMs - previous.monoMs > stillEndMs) {
            val done = finish()
            last = s
            return Update(ended = done)
        }

        if (stats == null) {
            movingSince = if ((spd ?: 0.0) >= 8) (movingSince ?: s.monoMs) else null
            val byMotion = rpm == null && movingSince?.let { s.monoMs - it >= 5_000 } == true
            if (!engineOn && !byMotion) return Update()
            stats = TripStats(startMs = s.wallMs, endMs = s.wallMs)
            anchor = s.fix?.takeIf { it.accuracyM <= 30 }
            offSince = null; stillSince = null
            throttleSum = 0.0; throttleMs = 0; trimSum = 0.0; trimMs = 0
            return Update(started = true)
        }

        var t = stats!!
        val dt = if (previous == null) 0L else (s.monoMs - previous.monoMs).coerceIn(0, 10_000)

        // Distance: GPS between good fixes; the car's speed sensor fills gaps in GPS.
        var metres = 0.0
        val fix = s.fix?.takeIf { it.accuracyM <= 30 }
        if (fix != null) {
            val a = anchor
            if (a == null) anchor = fix
            else if (fix.timeMs != a.timeMs) {
                val d = haversineM(a.lat, a.lon, fix.lat, fix.lon)
                val seconds = max(1.0, (fix.timeMs - a.timeMs) / 1000.0)
                val plausible = d / seconds < 70 // 250 km/h: anything faster is a GPS jump
                // Ignore drift while parked: need real movement beyond the noise.
                if (!plausible) anchor = fix
                else if (moving && d >= 3) { metres = d; anchor = fix }
                else if (!moving) anchor = fix
            }
        } else {
            val v = s.obd[Pid.SPEED]
            if (v != null && v > 0) metres = v / 3.6 * dt / 1000.0
            anchor = null
        }

        val litres = Fuel.litresPerHour(s.obd)?.let { it * dt / 3_600_000.0 }
        s.obd[Pid.THROTTLE]?.let { throttleSum += it * dt; throttleMs += dt }
        s.obd[Pid.LTFT]?.let { trimSum += it * dt; trimMs += dt }
        val coolant = s.obd[Pid.COOLANT]
        t = t.copy(
            endMs = t.startMs + t.durationMs + dt,
            distanceM = t.distanceM + metres,
            durationMs = t.durationMs + dt,
            movingMs = t.movingMs + if (moving) dt else 0,
            idleMs = t.idleMs + if (!moving && engineOn) dt else 0,
            maxSpeedKmh = max(t.maxSpeedKmh, spd ?: 0.0),
            maxRpm = max(t.maxRpm, rpm ?: 0.0),
            maxCoolant = if (coolant == null) t.maxCoolant else max(coolant, t.maxCoolant ?: coolant),
            avgThrottle = if (throttleMs > 0) throttleSum / throttleMs else null,
            avgLongTrim = if (trimMs > 0) trimSum / trimMs else null,
            fuelL = if (litres == null) t.fuelL else (t.fuelL ?: 0.0) + litres,
            engineDataMs = t.engineDataMs + if (rpm != null) dt else 0,
        )
        stats = t

        offSince = if (rpm != null && !engineOn && !moving) (offSince ?: s.monoMs) else null
        // With engine data, idling at the lights keeps the trip open.
        stillSince = if (!moving && !engineOn) (stillSince ?: s.monoMs) else null
        val ended = offSince?.let { s.monoMs - it >= engineOffEndMs } == true ||
            stillSince?.let { s.monoMs - it >= stillEndMs } == true
        return if (ended) Update(ended = finish()) else Update()
    }

    /** Close the current trip (also used when the app is shut down). */
    fun finish(): TripStats? {
        var t = stats ?: return null
        // Do not count the wait used to detect the end.
        val idleTail = max(offSince?.let { (last?.monoMs ?: it) - it } ?: 0, stillSince?.let { (last?.monoMs ?: it) - it } ?: 0)
        t = t.copy(durationMs = max(0, t.durationMs - idleTail))
        t = t.copy(endMs = t.startMs + t.durationMs, engineDataMs = min(t.engineDataMs, t.durationMs))
        stats = null; anchor = null; last = null; offSince = null; stillSince = null; movingSince = null
        return t
    }
}

/** Very short blips (starting the engine to move the ute) are not worth keeping. */
fun TripStats.worthKeeping() = distanceM >= 200 || engineDataMs >= 3 * 60_000

object Maintenance {
    data class Item(
        val name: String, val everyKm: Int?, val everyMonths: Int?, val lastKm: Double?, val lastMs: Long?,
        /** What to look at, one line each. */
        val checks: String = "",
        /** Words used to find the matching pages in the workshop manual. */
        val search: String = "",
    )
    enum class State { OK, SOON, DUE, UNKNOWN }
    data class Due(val state: State, val kmLeft: Double?, val daysLeft: Long?)

    private const val DAY = 86_400_000L

    data class Milestone(val km: Int, val items: List<Item>)

    /** The next odometer readings at which something is due, with everything due at each. */
    fun schedule(items: List<Item>, odometerKm: Double, count: Int = 6): List<Milestone> {
        val marks = sortedMapOf<Int, MutableList<Item>>()
        for (item in items) {
            val every = item.everyKm?.takeIf { it > 0 } ?: continue
            // Without a recorded last service, assume the usual multiples of the interval.
            var next = item.lastKm?.let { it + every } ?: ((Math.floor(odometerKm / every) + 1) * every)
            if (next < odometerKm) next = odometerKm // overdue: due now
            repeat(count) {
                val key = (Math.round(next / 500.0) * 500).toInt()
                val list = marks.getOrPut(key) { mutableListOf() }
                if (item !in list) list.add(item)
                next += every
            }
        }
        return marks.entries.take(count).map { Milestone(it.key, it.value) }
    }

    fun due(item: Item, odometerKm: Double?, nowMs: Long): Due {
        val kmLeft = if (item.everyKm != null && item.lastKm != null && odometerKm != null)
            item.lastKm + item.everyKm - odometerKm else null
        val daysLeft = if (item.everyMonths != null && item.lastMs != null)
            (item.lastMs + (item.everyMonths * 30.44 * DAY).toLong() - nowMs) / DAY else null
        val state = when {
            kmLeft == null && daysLeft == null -> State.UNKNOWN
            (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0) -> State.DUE
            (kmLeft != null && kmLeft <= 1000) || (daysLeft != null && daysLeft <= 30) -> State.SOON
            else -> State.OK
        }
        return Due(state, kmLeft, daysLeft)
    }
}
