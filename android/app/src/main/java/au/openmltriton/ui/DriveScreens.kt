package au.openmltriton.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import au.openmltriton.App
import au.openmltriton.core.Fuel
import au.openmltriton.core.Pid
import au.openmltriton.data.Point
import au.openmltriton.data.Trip
import au.openmltriton.drive.DriveState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

@Composable
fun DriveScreen(app: App, s: DriveState) {
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    val calibration = remember(app.store.revision) { app.store.fuelCalibration() }
    val trail = remember { mutableStateListOf<GeoPoint>() }
    val fix = s.fix
    if (s.trip == null && trail.size > 1) trail.clear()
    if (fix != null && trail.lastOrNull()?.let { it.lat == fix.lat && it.lon == fix.lon } != true) {
        if (s.trip == null) trail.clear()
        trail.add(GeoPoint(fix.lat, fix.lon, fix.speedKmh))
        if (trail.size > 1500) trail.removeRange(0, 300)
    }

    val speed = fix?.speedKmh ?: s.values[Pid.SPEED]
    val perHour = Fuel.litresPerHour(s.values)?.let { it * (calibration ?: 1.0) }
    Page("Drive", (if (s.demo) "DEMO MODE · " else "") + s.status + " · " + s.gps) {
        if (!s.connected) Card(Modifier.fillMaxWidth()) {
            Label(s.status, 17, weight = FontWeight.SemiBold)
            Secondary("Trips are still recorded from GPS. Turn on Demo mode in Settings to try the app without the car.")
        }
        val stats: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat("Speed", num(speed), "km/h", Modifier.weight(1f), 56)
                    Stat("Engine", num(s.values[Pid.RPM]), "rpm", Modifier.weight(1f), 56)
                }
                val t = s.trip
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat("Trip", num(t?.km, 1), "km", Modifier.weight(1f))
                    Stat("Time", if (t == null) "–" else duration(t.durationMs), "", Modifier.weight(1f), 24)
                    Stat("Fuel used", num(t?.fuelL?.let { it * (calibration ?: 1.0) }, 2), "L est.", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val coolant = s.values[Pid.COOLANT]
                    Stat("Coolant", num(coolant), "°C", Modifier.weight(1f), tint = if ((coolant ?: 0.0) > 105) colors.red else colors.text)
                    Stat("Battery", num(s.voltage ?: s.values[Pid.VOLTAGE], 1), "V", Modifier.weight(1f))
                    val economy = if (perHour != null && (speed ?: 0.0) > 10) perHour / speed!! * 100 else null
                    Stat(if (economy != null) "Economy" else "Fuel rate", num(economy ?: perHour, 1),
                        if (economy != null) "L/100 km" else "L/h", Modifier.weight(1f))
                }
            }
        }
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            stats(Modifier.weight(1.15f))
            RouteMap(trail.toList(), true, Modifier.weight(1f).height(350.dp))
        } else {
            stats(Modifier.fillMaxWidth())
            RouteMap(trail.toList(), true, Modifier.fillMaxWidth().height(300.dp))
        }
        val others = s.values.entries.filter { it.key !in setOf(Pid.RPM, Pid.SPEED, Pid.COOLANT) }.sortedBy { it.key.code }
        if (others.isNotEmpty()) {
            Label("All sensors", 20, weight = FontWeight.Bold)
            Grid(others, if (wide) 5 else 2) { e, m -> Stat(e.key.label, num(e.value, if (e.key.unit in listOf("V", "%", "g/s")) 1 else 0), e.key.unit, m, 24) }
        }
        if (calibration == null && s.connected) Secondary("Fuel figures are rough until two full fill-ups are logged on the Fuel screen.")
    }
}

@Composable
fun TripsScreen(app: App, revision: Long, open: Long?, onOpen: (Long?) -> Unit) {
    if (open != null) { TripDetail(app, open) { onOpen(null) }; return }
    val trips by produceState<List<Trip>?>(null, revision) { value = withContext(Dispatchers.IO) { app.store.trips() } }
    val calibration = remember(revision) { app.store.fuelCalibration() ?: 1.0 }
    val list = trips
    Page("Trips", if (list == null) "" else "${list.size} ${if (list.size == 1) "trip" else "trips"} · ${num(list.sumOf { it.stats.km })} km recorded", scroll = false) {
        if (list != null && list.isEmpty()) Card(Modifier.fillMaxWidth()) {
            Label("No trips yet", 18, weight = FontWeight.SemiBold)
            Secondary("A trip starts by itself when the engine runs or the ute moves, and ends when you switch off.")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list ?: emptyList(), key = { it.id }) { t ->
                val s = t.stats
                Card(Modifier.fillMaxWidth(), onClick = { onOpen(t.id) }) {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Label(dayTime(s.startMs) + if (t.demo) "  · Demo" else "", 18, weight = FontWeight.SemiBold)
                            Secondary("${duration(s.durationMs)} · top ${num(s.maxSpeedKmh)} km/h" +
                                (s.litresPer100?.let { " · ${num(it * calibration, 1)} L/100 km" } ?: ""))
                        }
                        Label("${num(s.km, 1)} km", 22, colors.blue, FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Chart(title: String, unit: String, values: List<Double?>, tint: Color) {
    val present = values.filterNotNull()
    if (present.size < 2) return
    val low = present.minOrNull()!!; val high = present.maxOrNull()!!
    Card(Modifier.fillMaxWidth()) {
        Row {
            Label(title, 16, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Secondary("${num(low)} – ${num(high)} $unit")
        }
        Spacer(Modifier.height(8.dp))
        // Thin out long trips: one point per pixel column is plenty.
        val step = max(1, values.size / 600)
        val thin = values.filterIndexed { i, _ -> i % step == 0 }
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val range = (high - low).takeIf { it > 0 } ?: 1.0
            val path = Path()
            var pen = false
            thin.forEachIndexed { i, v ->
                if (v == null) pen = false else {
                    val p = Offset(i * size.width / max(1, thin.size - 1), (size.height - (v - low) / range * size.height).toFloat())
                    if (pen) path.lineTo(p.x, p.y) else path.moveTo(p.x, p.y)
                    pen = true
                }
            }
            drawPath(path, tint, style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun TripDetail(app: App, id: Long, back: () -> Unit) {
    val data by produceState<Pair<Trip?, List<Point>>?>(null, id) { value = withContext(Dispatchers.IO) { app.store.trip(id) to app.store.points(id) } }
    var confirm by remember { mutableStateOf(false) }
    val trip = data?.first ?: run { Page("Trip", actions = { Button("Back", onClick = back) }) { Secondary("Loading…") }; return }
    val points = data!!.second
    val s = trip.stats
    val calibration = remember { app.store.fuelCalibration() }
    val price = app.store.fuelPrice
    val fuel = s.fuelL?.let { it * (calibration ?: 1.0) }
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    val route = remember(points) { points.mapNotNull { p -> if (p.lat != null && p.lon != null) GeoPoint(p.lat, p.lon, p.speed) else null } }
    Page(dayTime(s.startMs), if (trip.demo) "Demo trip" else "", actions = {
        Button("Delete", kind = Kind.DANGER) { confirm = true }
        Button("Back", onClick = back)
    }) {
        if (route.size > 1) {
            RouteMap(route, false, Modifier.fillMaxWidth().height(330.dp))
            Secondary("Route colour: blue under 50 km/h · purple 50–90 · red over 90. Green dot is the start.")
        } else Card(Modifier.fillMaxWidth()) { Secondary("No GPS route was recorded for this trip.") }
        val cells = listOf(
            Triple("Distance", num(s.km, 1), "km"),
            Triple("Total time", duration(s.durationMs), ""),
            Triple("Moving", duration(s.movingMs), ""),
            Triple("Idling", duration(s.idleMs), ""),
            Triple("Average speed", num(s.avgMovingKmh), "km/h"),
            Triple("Top speed", num(s.maxSpeedKmh), "km/h"),
            Triple("Fuel used", num(fuel, 2), "L est."),
            Triple("Economy", num(s.litresPer100?.let { it * (calibration ?: 1.0) }, 1), "L/100 km"),
            Triple("Fuel cost", if (fuel != null && price != null) "$" + num(fuel * price, 2) else "–", ""),
            Triple("Max revs", num(s.maxRpm.takeIf { it > 0 }), "rpm"),
            Triple("Max coolant", num(s.maxCoolant), "°C"),
            Triple("Avg throttle", num(s.avgThrottle), "%"),
            Triple("Long fuel trim", num(s.avgLongTrim, 1), "%"),
            Triple("Engine data", num(if (s.durationMs > 0) s.engineDataMs * 100.0 / s.durationMs else 0.0), "% of trip"),
            Triple("Finished", dayTime(s.endMs), ""),
        )
        Grid(cells, if (wide) 5 else 2) { c, m -> Stat(c.first, c.second, c.third, m, if (c.second.length > 9) 17 else 26) }
        if (calibration == null && fuel != null) Secondary("Fuel is an uncalibrated estimate. Log two full fill-ups to improve it.")
        Chart("Speed", "km/h", points.map { it.speed }, colors.blue)
        Chart("Engine speed", "rpm", points.map { it.rpm }, colors.green)
        Chart("Coolant temperature", "°C", points.map { it.coolant }, colors.orange)
        Chart("Fuel rate", "L/h est.", points.map { p -> p.litresPerHour?.let { it * (calibration ?: 1.0) } }, colors.red)
        Spacer(Modifier.width(1.dp).padding(4.dp))
    }
    if (confirm) Sheet("Delete this trip?", { confirm = false }, "Delete", danger = true,
        onConfirm = { app.store.deleteTrip(id); confirm = false; back() }) {
        Secondary("The route and statistics are removed and the distance no longer counts towards the odometer.")
    }
}
