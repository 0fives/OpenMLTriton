package au.openmltriton.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import au.openmltriton.core.Fuel
import au.openmltriton.core.Maintenance
import au.openmltriton.core.TripStats
import au.openmltriton.core.worthKeeping

data class Trip(val id: Long, val stats: TripStats, val finished: Boolean, val demo: Boolean)
data class Point(val timeMs: Long, val lat: Double?, val lon: Double?, val speed: Double?, val rpm: Double?, val coolant: Double?, val litresPerHour: Double?)
data class FillUp(val id: Long, val timeMs: Long, val odometerKm: Double, val litres: Double, val cost: Double?, val full: Boolean)
data class ServiceItem(val id: Long, val item: Maintenance.Item)
data class ServiceEntry(val id: Long, val timeMs: Long, val odometerKm: Double?, val name: String, val cost: Double?, val notes: String)

/** All data lives on the head unit. Writes are committed immediately so a power cut loses seconds at most. */
class Store(context: Context, name: String? = "openmltriton.db") : SQLiteOpenHelper(context, name, null, 1) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Bumped on every change so screens know to reload. */
    @Volatile var revision = 0L
        private set

    private fun changed() { revision++ }

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE trips(id INTEGER PRIMARY KEY AUTOINCREMENT, start INTEGER NOT NULL, finish INTEGER NOT NULL,
            distance REAL, duration INTEGER, moving INTEGER, idle INTEGER, max_speed REAL, max_rpm REAL, max_coolant REAL,
            avg_throttle REAL, avg_trim REAL, fuel REAL, engine_ms INTEGER, finished INTEGER NOT NULL, demo INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE points(trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE, t INTEGER NOT NULL,
            lat REAL, lon REAL, speed REAL, rpm REAL, coolant REAL, lph REAL)""")
        db.execSQL("CREATE INDEX points_trip ON points(trip_id, t)")
        db.execSQL("CREATE TABLE fills(id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER NOT NULL, odo REAL NOT NULL, litres REAL NOT NULL, cost REAL, full INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE service_items(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, every_km INTEGER, every_months INTEGER, last_km REAL, last_t INTEGER, checks TEXT NOT NULL DEFAULT '', search TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE service_log(id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER NOT NULL, odo REAL, name TEXT NOT NULL, cost REAL, notes TEXT NOT NULL)")
        for (d in au.openmltriton.core.DefaultService.items) {
            db.insert("service_items", null, ContentValues().apply {
                put("name", d.name); put("every_km", d.everyKm); put("every_months", d.everyMonths); put("checks", d.checks); put("search", d.search)
            })
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    private fun Cursor.double(i: Int) = if (isNull(i)) null else getDouble(i)
    private fun Cursor.long(i: Int) = if (isNull(i)) null else getLong(i)
    private fun <T> query(sql: String, vararg args: Any, map: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c ->
            ArrayList<T>(c.count).also { while (c.moveToNext()) it.add(map(c)) }
        }

    // ---- settings
    var theme: String
        get() = prefs.getString("theme", "auto")!!
        set(v) { prefs.edit().putString("theme", v).apply(); changed() }
    var demo: Boolean
        get() = prefs.getBoolean("demo", false)
        set(v) { prefs.edit().putBoolean("demo", v).commit(); changed() }
    var autoStart: Boolean
        get() = prefs.getBoolean("auto", true)
        set(v) { prefs.edit().putBoolean("auto", v).apply(); changed() }
    var keepScreenOn: Boolean
        get() = prefs.getBoolean("screen", true)
        set(v) { prefs.edit().putBoolean("screen", v).apply(); changed() }
    var fuelPrice: Double?
        get() = prefs.getString("price", null)?.toDoubleOrNull()
        set(v) { prefs.edit().putString("price", v?.toString()).apply(); changed() }

    fun setOdometer(km: Double, nowMs: Long = System.currentTimeMillis()) {
        // Distance recorded before this moment is already included in the dash reading.
        prefs.edit().putString("odo", km.toString()).putString("odo_after_trip", maxTripId().toString()).putLong("odo_t", nowMs).apply()
        changed()
    }

    /** Dash reading entered by the owner plus everything driven (and recorded) since. */
    fun odometerKm(): Double? {
        val base = prefs.getString("odo", null)?.toDoubleOrNull() ?: return null
        val after = prefs.getString("odo_after_trip", "0")!!.toLong()
        val extra = query("SELECT COALESCE(SUM(distance),0) FROM trips WHERE id > ? AND demo = 0", after) { it.getDouble(0) }.first()
        return base + extra / 1000
    }

    fun rawSettings(): Map<String, Any?> = prefs.all
    fun restoreSettings(values: Map<String, Any?>) {
        val e = prefs.edit().clear()
        for ((k, v) in values) when (v) {
            is Boolean -> e.putBoolean(k, v)
            is String -> e.putString(k, v)
            is Long -> if (k == "odo_t") e.putLong(k, v) else e.putString(k, v.toString())
        }
        e.apply()
        changed()
    }

    // ---- trips
    private fun maxTripId() = query("SELECT COALESCE(MAX(id),0) FROM trips") { it.getLong(0) }.first()

    private fun values(s: TripStats, finished: Boolean) = ContentValues().apply {
        put("start", s.startMs); put("finish", s.endMs); put("distance", s.distanceM); put("duration", s.durationMs)
        put("moving", s.movingMs); put("idle", s.idleMs); put("max_speed", s.maxSpeedKmh); put("max_rpm", s.maxRpm)
        put("max_coolant", s.maxCoolant); put("avg_throttle", s.avgThrottle); put("avg_trim", s.avgLongTrim)
        put("fuel", s.fuelL); put("engine_ms", s.engineDataMs); put("finished", if (finished) 1 else 0)
    }

    fun startTrip(s: TripStats, demo: Boolean): Long {
        val v = values(s, false).apply { put("demo", if (demo) 1 else 0) }
        return writableDatabase.insertOrThrow("trips", null, v).also { changed() }
    }

    fun updateTrip(id: Long, s: TripStats) {
        writableDatabase.update("trips", values(s, false), "id=?", arrayOf(id.toString()))
    }

    fun finishTrip(id: Long, s: TripStats) {
        if (s.worthKeeping()) writableDatabase.update("trips", values(s, true), "id=?", arrayOf(id.toString()))
        else writableDatabase.delete("trips", "id=?", arrayOf(id.toString()))
        changed()
    }

    /** After a power cut, close anything that was still open. */
    fun recoverTrips() {
        for (t in trips(includeOpen = true).filter { !it.finished }) finishTrip(t.id, t.stats)
    }

    private fun trip(c: Cursor) = Trip(
        c.getLong(0), TripStats(c.getLong(1), c.getLong(2), c.getDouble(3), c.getLong(4), c.getLong(5), c.getLong(6),
            c.getDouble(7), c.getDouble(8), c.double(9), c.double(10), c.double(11), c.double(12), c.getLong(13)),
        c.getInt(14) == 1, c.getInt(15) == 1,
    )

    private val tripColumns = "id,start,finish,distance,duration,moving,idle,max_speed,max_rpm,max_coolant,avg_throttle,avg_trim,fuel,engine_ms,finished,demo"

    fun trips(includeOpen: Boolean = false): List<Trip> =
        query("SELECT $tripColumns FROM trips ${if (includeOpen) "" else "WHERE finished=1"} ORDER BY start DESC", map = ::trip)

    fun trip(id: Long): Trip? = query("SELECT $tripColumns FROM trips WHERE id=?", id, map = ::trip).firstOrNull()

    fun deleteTrip(id: Long) { writableDatabase.delete("trips", "id=?", arrayOf(id.toString())); changed() }
    fun deleteDemoTrips() { writableDatabase.delete("trips", "demo=1", null); changed() }

    fun addPoint(tripId: Long, p: Point) {
        writableDatabase.insert("points", null, ContentValues().apply {
            put("trip_id", tripId); put("t", p.timeMs); put("lat", p.lat); put("lon", p.lon)
            put("speed", p.speed); put("rpm", p.rpm); put("coolant", p.coolant); put("lph", p.litresPerHour)
        })
    }

    fun points(tripId: Long): List<Point> =
        query("SELECT t,lat,lon,speed,rpm,coolant,lph FROM points WHERE trip_id=? ORDER BY t", tripId) {
            Point(it.getLong(0), it.double(1), it.double(2), it.double(3), it.double(4), it.double(5), it.double(6))
        }

    // ---- fuel
    fun fills(): List<FillUp> = query("SELECT id,t,odo,litres,cost,full FROM fills ORDER BY t DESC") {
        FillUp(it.getLong(0), it.getLong(1), it.getDouble(2), it.getDouble(3), it.double(4), it.getInt(5) == 1)
    }

    fun addFill(f: FillUp) {
        writableDatabase.insertOrThrow("fills", null, ContentValues().apply {
            put("t", f.timeMs); put("odo", f.odometerKm); put("litres", f.litres); put("cost", f.cost); put("full", if (f.full) 1 else 0)
        })
        changed()
    }

    fun deleteFill(id: Long) { writableDatabase.delete("fills", "id=?", arrayOf(id.toString())); changed() }

    /** Multiplier learnt from fill-ups, or null until two full tanks have been logged. */
    fun fuelCalibration(): Double? = Fuel.calibration(
        fills().map { Fuel.Fill(it.timeMs, it.odometerKm, it.litres, it.full) },
    ) { from, to ->
        query("SELECT COALESCE(SUM(fuel),0), COALESCE(SUM(distance),0) FROM trips WHERE finished=1 AND demo=0 AND fuel IS NOT NULL AND start>=? AND start<?", from, to) {
            it.getDouble(0) to it.getDouble(1) / 1000
        }.first()
    }

    // ---- servicing
    fun serviceItems(): List<ServiceItem> = query("SELECT id,name,every_km,every_months,last_km,last_t,checks,search FROM service_items ORDER BY id") {
        ServiceItem(it.getLong(0), Maintenance.Item(it.getString(1), it.long(2)?.toInt(), it.long(3)?.toInt(), it.double(4), it.long(5), it.getString(6), it.getString(7)))
    }

    fun saveServiceItem(id: Long?, i: Maintenance.Item) {
        val v = ContentValues().apply {
            put("name", i.name); put("every_km", i.everyKm); put("every_months", i.everyMonths); put("last_km", i.lastKm); put("last_t", i.lastMs); put("checks", i.checks); put("search", i.search)
        }
        if (id == null) writableDatabase.insertOrThrow("service_items", null, v)
        else writableDatabase.update("service_items", v, "id=?", arrayOf(id.toString()))
        changed()
    }

    fun deleteServiceItem(id: Long) { writableDatabase.delete("service_items", "id=?", arrayOf(id.toString())); changed() }

    fun serviceLog(): List<ServiceEntry> = query("SELECT id,t,odo,name,cost,notes FROM service_log ORDER BY t DESC, id DESC") {
        ServiceEntry(it.getLong(0), it.getLong(1), it.double(2), it.getString(3), it.double(4), it.getString(5))
    }

    /** Record a service; if it matches a reminder, that reminder restarts from here. */
    fun logService(e: ServiceEntry, itemId: Long?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("service_log", null, ContentValues().apply {
                put("t", e.timeMs); put("odo", e.odometerKm); put("name", e.name); put("cost", e.cost); put("notes", e.notes)
            })
            if (itemId != null) db.update("service_items", ContentValues().apply { put("last_km", e.odometerKm); put("last_t", e.timeMs) },
                "id=?", arrayOf(itemId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
    }

    fun deleteServiceEntry(id: Long) { writableDatabase.delete("service_log", "id=?", arrayOf(id.toString())); changed() }

    fun touched() = changed()

    companion object {
        val TABLES = listOf("trips", "points", "fills", "service_items", "service_log")
    }
}
