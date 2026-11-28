package au.openmltriton.drive

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import au.openmltriton.core.DemoDrive
import au.openmltriton.core.Elm327
import au.openmltriton.core.Fix
import au.openmltriton.core.Fuel
import au.openmltriton.core.NoData
import au.openmltriton.core.Obd
import au.openmltriton.core.ObdException
import au.openmltriton.core.ObdLink
import au.openmltriton.core.Pid
import au.openmltriton.core.Sample
import au.openmltriton.core.TripRecorder
import au.openmltriton.core.TripStats
import au.openmltriton.data.Point
import au.openmltriton.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentLinkedQueue

data class CodesState(val busy: Boolean = false, val stored: List<String>? = null, val pending: List<String> = emptyList(), val message: String = "")

data class DriveState(
    val running: Boolean = false,
    val demo: Boolean = false,
    val connected: Boolean = false,
    val status: String = "Starting…",
    val adapter: String = "",
    val voltage: Double? = null,
    val values: Map<Pid, Double> = emptyMap(),
    val supported: List<Pid> = emptyList(),
    val vin: String? = null,
    val calibrationId: String? = null,
    val fix: Fix? = null,
    val gps: String = "Waiting for GPS",
    val trip: TripStats? = null,
    val codes: CodesState = CodesState(),
    val error: String? = null,
)

/** Owns the adapter and GPS on one background thread and records trips. */
class DriveEngine(private val context: Context, private val store: Store) {
    private val _state = MutableStateFlow(DriveState())
    val state: StateFlow<DriveState> = _state
    private val jobs = ConcurrentLinkedQueue<() -> Unit>()
    @Volatile private var thread: Thread? = null
    @Volatile private var lastLocation: Location? = null
    private var listening = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) { lastLocation = location }
        @Deprecated("Needed on old Android versions")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    @Synchronized
    fun start() {
        if (thread?.isAlive == true) return
        thread = Thread({ loop() }, "drive").also { it.start() }
    }

    @Synchronized
    fun stop() {
        val t = thread ?: return
        thread = null
        t.interrupt()
        try { t.join(3000) } catch (_: InterruptedException) { }
    }

    private fun update(f: DriveState.() -> DriveState) {
        synchronized(_state) { _state.value = _state.value.f() }
    }

    fun log(): List<String> = elm?.log?.let { synchronized(it) { it.toList() } } ?: lastLog

    // ---- GPS
    @SuppressLint("MissingPermission")
    private fun listenForGps(): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return "Location permission needed"
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return "No GPS on this device"
        if (LocationManager.GPS_PROVIDER !in manager.allProviders) return "No GPS on this device"
        if (!listening) {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            listening = true
        }
        return if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) "Waiting for GPS" else "GPS is switched off"
    }

    private fun stopGps() {
        if (listening) (context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)?.removeUpdates(listener)
        listening = false
    }

    private fun currentFix(): Fix? {
        val l = lastLocation ?: return null
        val age = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000
        if (age > 3500) return null
        return Fix(l.latitude, l.longitude, if (l.hasSpeed()) l.speed * 3.6 else null,
            if (l.hasAccuracy()) l.accuracy.toDouble() else 99.0, l.time)
    }

    // ---- adapter
    private var link: ObdLink? = null
    private var elm: Elm327? = null
    private var lastLog: List<String> = emptyList()
    private var supported: List<Pid> = emptyList()
    private var failures = 0
    private var rotate = 0
    private var hadEngineData = false
    private val latest = HashMap<Pid, Pair<Double, Long>>()

    private fun drop(why: String) {
        elm?.let { lastLog = synchronized(it.log) { it.log.toList() } }
        try { link?.close() } catch (_: Exception) { }
        link = null; elm = null; supported = emptyList(); latest.clear(); failures = 0
        update { copy(connected = false, status = why, values = emptyMap(), voltage = null, adapter = "") }
    }

    private fun identify(l: ObdLink) {
        val found = Obd.supported(l)
        supported = Pid.values().filter { it.code in found }
        failures = 0
        val vin = Obd.info(l, 2)
        val cal = Obd.info(l, 4)
        update { copy(connected = true, status = "Connected", adapter = l.name, supported = this@DriveEngine.supported, vin = vin, calibrationId = cal) }
    }

    /** One round of readings. Important sensors every time; the rest take turns so slow cars stay responsive. */
    private fun poll(l: ObdLink, now: Long): Map<Pid, Double> {
        val core = listOf(Pid.RPM, Pid.SPEED, if (Pid.MAF in supported) Pid.MAF else Pid.MAP, Pid.THROTTLE).filter { it in supported }
        val others = supported - core.toSet()
        val extra = if (others.isEmpty()) emptyList() else List(minOf(3, others.size)) { others[(rotate++) % others.size] }
        var engineSilent = false
        for (pid in core + extra) {
            try {
                latest[pid] = Obd.read(l, pid) to now
                if (pid == Pid.RPM) hadEngineData = true
                failures = 0
            } catch (e: ObdException) {
                latest.remove(pid)
                if (pid == Pid.RPM) { engineSilent = true; failures++; break }
                if (e !is NoData) failures++
            }
        }
        if (engineSilent && hadEngineData) {
            // The adapter is there but the engine computer stopped answering: ignition off.
            latest.clear()
            latest[Pid.RPM] = 0.0 to now
        }
        return latest.filterValues { now - it.second < 15_000 }.mapValues { it.value.first }
    }

    // ---- codes
    fun readCodes() = codeJob("Reading codes…") { l ->
        val stored = Obd.readCodes(l)
        val pending = try { Obd.readCodes(l, true) } catch (e: ObdException) { emptyList() }
        CodesState(stored = stored, pending = pending)
    }

    fun clearCodes() = codeJob("Clearing codes…") { l ->
        Obd.clearCodes(l)
        CodesState(stored = Obd.readCodes(l), message = "Codes cleared")
    }

    private fun codeJob(working: String, work: (ObdLink) -> CodesState) {
        update { copy(codes = CodesState(busy = true, message = working)) }
        jobs.add {
            val result = try {
                val l = link
                if (l == null) CodesState(message = "Not connected to the car") else work(l)
            } catch (e: NoData) {
                CodesState(message = "The car did not answer - check the ignition is on") // not the same as "no faults"
            } catch (e: Exception) {
                CodesState(message = e.message ?: "Could not talk to the car")
            }
            update { copy(codes = result) }
        }
    }

    // ---- main loop
    private fun loop() {
        val adapter = UsbAdapter(context)
        val recorder = TripRecorder()
        var tripId: Long? = null
        var tripDemo = false
        var demo: DemoDrive? = null
        var nextConnect = 0L
        var ticks = 0
        var clockOffset = 0L
        val me = Thread.currentThread()
        update { DriveState(running = true) }
        fun closeTrip(stats: TripStats?) {
            val id = tripId
            if (id != null && stats != null) store.finishTrip(id, stats)
            tripId = null
        }
        try {
            store.recoverTrips()
            while (thread === me) {
                val started = SystemClock.elapsedRealtime()
                try {
                    if (store.demo != (demo != null)) { // switched between demo and real
                        closeTrip(recorder.finish())
                        drop("Switching…"); stopGps(); lastLocation = null; hadEngineData = false; nextConnect = 0
                        demo = if (store.demo) DemoDrive { SystemClock.elapsedRealtime() } else null
                        update { copy(demo = demo != null, fix = null, codes = CodesState(), vin = null, calibrationId = null, supported = emptyList()) }
                    }
                    var gps = "Demo GPS"
                    val d = demo
                    if (d == null) gps = listenForGps()
                    if (link == null && started >= nextConnect) {
                        try {
                            val l: ObdLink = d ?: adapter.connect().also { elm = it }
                            link = l
                            update { copy(status = "Talking to the car…", adapter = l.name) }
                            identify(l)
                        } catch (e: Exception) {
                            drop(e.message ?: "Could not connect")
                            nextConnect = SystemClock.elapsedRealtime() + 5000
                        }
                    }
                    while (true) (jobs.poll() ?: break).invoke()

                    var values: Map<Pid, Double> = emptyMap()
                    link?.let { l ->
                        values = poll(l, SystemClock.elapsedRealtime())
                        if (ticks % 15 == 0) {
                            val v = try { l.voltage() } catch (e: ObdException) { null }
                            update { copy(voltage = v) }
                        }
                        if (failures >= 4) { drop("Lost the car - reconnecting"); nextConnect = SystemClock.elapsedRealtime() + 3000 }
                    }
                    val fix = if (d != null) d.fix(System.currentTimeMillis()) else currentFix()
                    // Head units without internet often have the wrong time: trust GPS once we have it.
                    if (d == null && fix != null) clockOffset = fix.timeMs - System.currentTimeMillis()
                    val wall = System.currentTimeMillis() + clockOffset
                    val sample = Sample(SystemClock.elapsedRealtime(), wall, fix, values)
                    val result = recorder.add(sample)
                    result.ended?.let { closeTrip(it) }
                    val stats = recorder.stats
                    if (result.started && stats != null) { tripDemo = d != null; tripId = store.startTrip(stats, tripDemo) }
                    val id = tripId
                    if (id != null && stats != null) {
                        store.addPoint(id, Point(wall, fix?.takeIf { it.accuracyM <= 30 }?.lat, fix?.takeIf { it.accuracyM <= 30 }?.lon,
                            fix?.speedKmh ?: values[Pid.SPEED], values[Pid.RPM], values[Pid.COOLANT], Fuel.litresPerHour(values)))
                        if (ticks % 5 == 0) store.updateTrip(id, stats)
                    }
                    update {
                        copy(values = values, fix = fix, trip = stats, error = null,
                            gps = if (fix != null) (if (d != null) "Demo GPS" else "GPS ±%.0f m".format(fix.accuracyM)) else gps)
                    }
                } catch (e: InterruptedException) {
                    throw e
                } catch (e: Exception) { // never let one bad reading stop trip recording
                    drop(e.message ?: e.javaClass.simpleName)
                    update { copy(error = e.message) }
                    nextConnect = SystemClock.elapsedRealtime() + 5000
                }
                ticks++
                Thread.sleep((1000 - (SystemClock.elapsedRealtime() - started)).coerceIn(100, 1000))
            }
        } catch (_: InterruptedException) {
        } finally {
            closeTrip(recorder.finish())
            try { link?.close() } catch (_: Exception) { }
            link = null; elm = null
            stopGps()
            update { copy(running = false, connected = false, status = "Stopped", trip = null) }
        }
    }
}
