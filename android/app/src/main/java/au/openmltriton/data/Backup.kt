package au.openmltriton.data

import android.content.ContentValues
import android.database.Cursor
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One JSON file holding everything, for a USB stick. Streamed, so long trip histories are fine. */
object Backup {
    private const val FORMAT = "openmltriton-backup"

    fun write(store: Store, out: OutputStream) {
        JsonWriter(out.bufferedWriter()).use { w ->
            val db = store.readableDatabase
            w.beginObject()
            w.name("format").value(FORMAT)
            w.name("version").value(1L)
            w.name("settings").beginObject()
            for ((k, v) in store.rawSettings()) {
                w.name(k)
                when (v) {
                    is Boolean -> w.value(v)
                    is Long -> w.value(v)
                    else -> w.value(v?.toString())
                }
            }
            w.endObject()
            db.beginTransaction() // a consistent snapshot while driving
            try {
                for (table in Store.TABLES) {
                    w.name(table).beginArray()
                    db.rawQuery("SELECT * FROM $table", null).use { c ->
                        while (c.moveToNext()) {
                            w.beginObject()
                            for (i in 0 until c.columnCount) {
                                w.name(c.getColumnName(i))
                                when (c.getType(i)) {
                                    Cursor.FIELD_TYPE_NULL -> w.nullValue()
                                    Cursor.FIELD_TYPE_INTEGER -> w.value(c.getLong(i))
                                    Cursor.FIELD_TYPE_FLOAT -> w.value(c.getDouble(i))
                                    else -> w.value(c.getString(i))
                                }
                            }
                            w.endObject()
                        }
                    }
                    w.endArray()
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            w.endObject()
        }
    }

    /** Replace everything with the backup. Nothing changes unless the whole file reads correctly. */
    fun restore(store: Store, input: InputStream) {
        val db = store.writableDatabase
        val settings = HashMap<String, Any?>()
        var recognised = false
        db.beginTransaction()
        try {
            JsonReader(input.bufferedReader()).use { r ->
                r.beginObject()
                while (r.hasNext()) {
                    val name = r.nextName()
                    when {
                        name == "format" -> {
                            require(r.nextString() == FORMAT) { "That is not an OpenMLTriton backup" }
                            recognised = true
                            for (t in Store.TABLES.reversed()) db.delete(t, null, null)
                        }
                        name == "settings" -> {
                            r.beginObject()
                            while (r.hasNext()) {
                                val k = r.nextName()
                                settings[k] = when (r.peek()) {
                                    JsonToken.BOOLEAN -> r.nextBoolean()
                                    JsonToken.NUMBER -> r.nextLong()
                                    JsonToken.NULL -> { r.nextNull(); null }
                                    else -> r.nextString()
                                }
                            }
                            r.endObject()
                        }
                        name in Store.TABLES -> {
                            require(recognised) { "That is not an OpenMLTriton backup" }
                            r.beginArray()
                            while (r.hasNext()) {
                                val v = ContentValues()
                                r.beginObject()
                                while (r.hasNext()) {
                                    val column = r.nextName()
                                    require(column.matches(Regex("[a-z_]+"))) { "Bad backup file" }
                                    when (r.peek()) {
                                        JsonToken.NULL -> { r.nextNull(); v.putNull(column) }
                                        JsonToken.NUMBER -> {
                                            val s = r.nextString()
                                            val l = s.toLongOrNull()
                                            if (l != null) v.put(column, l) else v.put(column, s.toDouble())
                                        }
                                        else -> v.put(column, r.nextString())
                                    }
                                }
                                r.endObject()
                                db.insertOrThrow(name, null, v)
                            }
                            r.endArray()
                        }
                        else -> r.skipValue()
                    }
                }
                r.endObject()
            }
            require(recognised) { "That is not an OpenMLTriton backup" }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        store.restoreSettings(settings)
    }

    /** Trips as a spreadsheet. */
    fun tripsCsv(store: Store, out: OutputStream) {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val calibration = store.fuelCalibration() ?: 1.0
        out.bufferedWriter().use { w ->
            w.write("start,end,km,minutes,idle_minutes,max_speed_kmh,fuel_litres_estimate,l_per_100km,demo\n")
            for (t in store.trips()) {
                val s = t.stats
                w.write(listOf(date.format(Date(s.startMs)), date.format(Date(s.endMs)), "%.2f".format(Locale.US, s.km),
                    s.durationMs / 60000, s.idleMs / 60000, s.maxSpeedKmh.toInt(),
                    s.fuelL?.let { "%.2f".format(Locale.US, it * calibration) } ?: "",
                    s.litresPer100?.let { "%.1f".format(Locale.US, it * calibration) } ?: "", if (t.demo) 1 else 0).joinToString(",") + "\n")
            }
        }
    }
}
