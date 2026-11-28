package au.openmltriton.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import au.openmltriton.App
import au.openmltriton.core.Dtc
import au.openmltriton.core.Fuel
import au.openmltriton.core.Guide
import au.openmltriton.core.Maintenance
import au.openmltriton.data.FillUp
import au.openmltriton.data.ServiceEntry
import au.openmltriton.data.ServiceItem
import au.openmltriton.drive.DriveState

// ------------------------------------------------------------------ fault codes
@Composable
fun CodesScreen(app: App, s: DriveState, open: (ViewerRequest) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val code = selected
    if (code != null) {
        val info = Dtc.lookup(code)
        Page(info.code, info.source, actions = { Button("Back") { selected = null } }) {
            Card(Modifier.fillMaxWidth()) {
                Label(info.text, 20, weight = FontWeight.SemiBold)
                if (info.also.isNotEmpty()) Secondary("Standard meaning: ${info.also}")
            }
            Card(Modifier.fillMaxWidth()) {
                Label("First checks", 17, weight = FontWeight.SemiBold)
                Secondary("General advice from this app, not from the workshop manual.", 13)
                Guide.checks(info.code).forEach { Label("•  $it", 16) }
            }
            Card(Modifier.fillMaxWidth()) { ManualLinks(app, info.code, listOf(info.code), open) }
        }
        return
    }
    val c = s.codes
    Page("Fault codes", c.message.ifEmpty { if (s.connected) "Connected" else "Not connected" }, actions = {
        Button("Clear codes", kind = Kind.DANGER, enabled = s.connected && !c.busy) { confirm = true }
        Button("Read codes", kind = Kind.FILLED, enabled = s.connected && !c.busy) { app.engine.readCodes() }
    }) {
        val stored = c.stored
        if (stored != null) Card(Modifier.fillMaxWidth()) {
            val all = stored.map { it to "Stored" } + c.pending.filter { it !in stored }.map { it to "Pending" }
            if (all.isEmpty()) Label("No fault codes stored.", 17, colors.green, FontWeight.SemiBold)
            all.forEachIndexed { i, (id, kind) ->
                if (i > 0) Divider()
                ListRow(id, Dtc.lookup(id).text, onClick = { selected = id }) {
                    Label(kind, 14, if (kind == "Stored") colors.orange else colors.secondary); Label("›", 24, colors.secondary)
                }
            }
        }
        Field("Look up a code (works without the car)", query, Modifier.fillMaxWidth()) { query = it }
        val found = remember(query) { if (query.isBlank()) emptyList() else Dtc.search(query).take(30) }
        if (found.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
            found.forEachIndexed { i, d ->
                if (i > 0) Divider()
                ListRow(d.code, "${d.text} · ${d.source}", onClick = { selected = d.code }) { Label("›", 24, colors.secondary) }
            }
        }
        Secondary("There is no factory code list for the ML 2.4 in this app. Check each code's source, and use your manual's pages.", 13)
    }
    if (confirm) Sheet("Clear all fault codes?", { confirm = false }, "Clear", danger = true,
        onConfirm = { confirm = false; app.engine.clearCodes() }) {
        Secondary("This also resets fuel trims and readiness checks. Write the codes down first. Do it with the engine off, ignition on.")
    }
}

// ------------------------------------------------------------------ servicing
@Composable
fun ServiceScreen(app: App, revision: Long, open: (ViewerRequest) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var detail by rememberSaveable { mutableStateOf<Long?>(null) }
    var edit by remember { mutableStateOf<ServiceItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf<Pair<Boolean, ServiceItem?>?>(null) }
    var odometerSheet by remember { mutableStateOf(false) }
    val items = remember(revision) { app.store.serviceItems() }
    val log = remember(revision) { app.store.serviceLog() }
    val odometer = remember(revision) { app.store.odometerKm() }
    val now = System.currentTimeMillis()
    val item = items.firstOrNull { it.id == detail }

    if (item != null) {
        val i = item.item
        val due = Maintenance.due(i, odometer, now)
        Page(i.name, dueText(due), actions = {
            Button("Edit") { edit = item }
            Button("Mark done", kind = Kind.FILLED) { logging = true to item }
            Button("Back") { detail = null }
        }) {
            Card(Modifier.fillMaxWidth()) {
                Label("What to do and check", 17, weight = FontWeight.SemiBold)
                if (i.checks.isBlank()) Secondary("Nothing listed yet. Tap Edit to add checks from your service book.")
                else i.checks.lines().filter { it.isNotBlank() }.forEach { Label("•  $it", 16) }
            }
            Card(Modifier.fillMaxWidth()) {
                ListRow("Interval") { Secondary(interval(i), 16) }
                Divider()
                ListRow("Last done") { Secondary(listOfNotNull(i.lastMs?.let(::date), i.lastKm?.let { "${num(it)} km" }).joinToString(" · ").ifEmpty { "Not recorded" }, 16) }
            }
            Card(Modifier.fillMaxWidth()) { ManualLinks(app, i.name, listOf(i.search.ifBlank { i.name }), open) }
        }
    } else Page("Service", if (odometer == null) "Set your odometer to get due dates" else "Odometer ${num(odometer)} km", actions = {
        Button("Set odometer") { odometerSheet = true }
        Button("Log a service", kind = Kind.FILLED) { logging = true to null }
    }) {
        Segmented(listOf("Due", "Schedule", "History"), tab) { tab = it }
        Secondary("These are not Mitsubishi Australia's schedule for your ute. Each job names its source: edit it to match your service book.", 13)
        when (tab) {
            0 -> {
                Card(Modifier.fillMaxWidth()) {
                    val ordered = items.map { it to Maintenance.due(it.item, odometer, now) }
                        .sortedBy { listOf(Maintenance.State.DUE, Maintenance.State.SOON, Maintenance.State.OK, Maintenance.State.UNKNOWN).indexOf(it.second.state) }
                    ordered.forEachIndexed { n, (it, due) ->
                        if (n > 0) Divider()
                        ListRow(it.item.name, interval(it.item), onClick = { detail = it.id }) {
                            val tint = when (due.state) { Maintenance.State.DUE -> colors.red; Maintenance.State.SOON -> colors.orange
                                Maintenance.State.OK -> colors.green; else -> colors.secondary }
                            Label(dueText(due), 14, tint, FontWeight.SemiBold); Label("›", 24, colors.secondary)
                        }
                    }
                }
                Button("Add a service job") { adding = true }
            }
            1 -> if (odometer == null) Card(Modifier.fillMaxWidth()) { Secondary("Set the odometer to see what is due at each distance.") }
            else Maintenance.schedule(items.map { it.item }, odometer).forEach { m ->
                Card(Modifier.fillMaxWidth()) {
                    Label(if (m.km <= odometer + 250) "Due now" else "At about ${num(m.km.toDouble())} km", 19, weight = FontWeight.Bold)
                    if (m.km > odometer + 250) Secondary("In ${num(m.km - odometer)} km")
                    m.items.forEachIndexed { n, job ->
                        if (n > 0) Divider()
                        ListRow(job.name, job.checks.lines().filter { it.isNotBlank() }.joinToString(" · "),
                            onClick = { detail = items.firstOrNull { it.item.name == job.name }?.id }) { Label("›", 24, colors.secondary) }
                    }
                }
            }
            else -> if (log.isEmpty()) Card(Modifier.fillMaxWidth()) { Secondary("No services recorded yet.") }
            else Card(Modifier.fillMaxWidth()) {
                log.forEachIndexed { n, e ->
                    if (n > 0) Divider()
                    ListRow(e.name, listOfNotNull(date(e.timeMs), e.odometerKm?.let { "${num(it)} km" }, e.cost?.let { "$" + num(it, 2) },
                        e.notes.ifBlank { null }).joinToString(" · ")) { Button("Delete", kind = Kind.DANGER) { app.store.deleteServiceEntry(e.id) } }
                }
            }
        }
    }

    if (odometerSheet) OdometerSheet(app, odometer) { odometerSheet = false }
    edit?.let { ItemSheet(app, it, { edit = null }) { detail = null } }
    if (adding) ItemSheet(app, null, { adding = false }) {}
    logging?.let { (_, target) ->
        var name by remember { mutableStateOf(target?.item?.name ?: "") }
        var km by remember { mutableStateOf(odometer?.let { "%.0f".format(it) } ?: "") }
        var cost by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        val match = target ?: items.firstOrNull { it.item.name.equals(name.trim(), true) }
        Sheet("Log a service", { logging = null }, enabled = name.isNotBlank(), onConfirm = {
            app.store.logService(ServiceEntry(0, System.currentTimeMillis(), parse(km), name.trim(), parse(cost), notes.trim()), match?.id)
            logging = null
        }) {
            Field("What was done", name, Modifier.fillMaxWidth()) { name = it }
            Field("Odometer (km)", km, Modifier.fillMaxWidth(), number = true) { km = it }
            Field("Cost ($)", cost, Modifier.fillMaxWidth(), number = true) { cost = it }
            Field("Notes", notes, Modifier.fillMaxWidth(), lines = 2) { notes = it }
            if (match != null) Secondary("This restarts the reminder for ${match.item.name}.", 13)
        }
    }
}

private fun interval(i: Maintenance.Item) = listOfNotNull(i.everyKm?.let { "every ${num(it.toDouble())} km" }, i.everyMonths?.let { "$it months" })
    .joinToString(" or ").ifEmpty { "no interval" }

private fun dueText(d: Maintenance.Due): String {
    val km = d.kmLeft?.let { if (it <= 0) "${num(-it)} km over" else "${num(it)} km" }
    val days = d.daysLeft?.let { if (it <= 0) "${-it} days over" else "$it days" }
    return when (d.state) {
        Maintenance.State.UNKNOWN -> "Not recorded"
        Maintenance.State.DUE -> "Due" + listOfNotNull(km.takeIf { (d.kmLeft ?: 1.0) <= 0 }, days.takeIf { (d.daysLeft ?: 1) <= 0 }).joinToString(", ", " · ")
        else -> listOfNotNull(km, days).joinToString(" / ") + " left"
    }
}

@Composable
fun OdometerSheet(app: App, current: Double?, close: () -> Unit) {
    var km by remember { mutableStateOf(current?.let { "%.0f".format(it) } ?: "") }
    Sheet("Set odometer", close, enabled = parse(km) != null, onConfirm = { app.store.setOdometer(parse(km)!!); close() }) {
        Secondary("Type the reading on your dash. The app adds each recorded trip to it; correct it now and then.")
        Field("Odometer (km)", km, Modifier.fillMaxWidth(), number = true) { km = it }
    }
}

@Composable
private fun ItemSheet(app: App, existing: ServiceItem?, close: () -> Unit, deleted: () -> Unit) {
    val i = existing?.item
    var name by remember { mutableStateOf(i?.name ?: "") }
    var km by remember { mutableStateOf(i?.everyKm?.toString() ?: "") }
    var months by remember { mutableStateOf(i?.everyMonths?.toString() ?: "") }
    var lastKm by remember { mutableStateOf(i?.lastKm?.let { "%.0f".format(it) } ?: "") }
    var checks by remember { mutableStateOf(i?.checks ?: "") }
    var search by remember { mutableStateOf(i?.search ?: "") }
    Sheet(if (existing == null) "New service job" else "Edit job", close, enabled = name.isNotBlank(), onConfirm = {
        val newKm = parse(lastKm)
        // Typing a "last done" distance also starts the time-based reminder if there was none.
        val lastMs = i?.lastMs ?: if (newKm != null) System.currentTimeMillis() else null
        app.store.saveServiceItem(existing?.id, Maintenance.Item(name.trim(), parse(km)?.toInt()?.takeIf { it > 0 },
            parse(months)?.toInt()?.takeIf { it > 0 }, newKm, lastMs, checks.trim(), search.trim()))
        close()
    }) {
        Field("Name", name, Modifier.fillMaxWidth()) { name = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("Every (km)", km, Modifier.weight(1f), number = true) { km = it }
            Field("Every (months)", months, Modifier.weight(1f), number = true) { months = it }
        }
        Field("Last done at (km)", lastKm, Modifier.fillMaxWidth(), number = true) { lastKm = it }
        Field("What to check (one per line)", checks, Modifier.fillMaxWidth(), lines = 4) { checks = it }
        Field("Words to search for in the manual", search, Modifier.fillMaxWidth()) { search = it }
        if (existing != null) Button("Delete this job", kind = Kind.DANGER) { app.store.deleteServiceItem(existing.id); close(); deleted() }
    }
}

// ------------------------------------------------------------------ fuel
@Composable
fun FuelScreen(app: App, revision: Long) {
    var adding by remember { mutableStateOf(false) }
    val fills = remember(revision) { app.store.fills() }
    val calibration = remember(revision) { app.store.fuelCalibration() }
    val odometer = remember(revision) { app.store.odometerKm() }
    // Real economy straight from the dash readings between full tanks.
    val real = remember(fills) { economy(fills) }
    Page("Fuel", actions = { Button("Add fill-up", kind = Kind.FILLED) { adding = true } }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Real economy", num(real, 1), "L/100 km", Modifier.weight(1f))
            Stat("Estimate correction", calibration?.let { "×" + num(it, 2) } ?: "–", "", Modifier.weight(1f))
            Stat("Spent on fuel", "$" + num(fills.sumOf { it.cost ?: 0.0 }), "", Modifier.weight(1f))
        }
        if (calibration == null) Card(Modifier.fillMaxWidth()) {
            Label("How to make fuel figures accurate", 17, weight = FontWeight.SemiBold)
            Secondary("Fill to full and log it with the dash odometer. Drive as normal, fill to full again and log that. " +
                "Once the app has recorded most of the distance between two full tanks, it corrects its estimates.")
        }
        if (fills.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
            fills.forEachIndexed { i, f ->
                if (i > 0) Divider()
                ListRow("${num(f.litres, 1)} L" + if (f.full) " · full tank" else " · part fill",
                    listOfNotNull(date(f.timeMs), "${num(f.odometerKm)} km", f.cost?.let { "$" + num(it, 2) }).joinToString(" · ")) {
                    Button("Delete", kind = Kind.DANGER) { app.store.deleteFill(f.id) }
                }
            }
        }
    }
    if (adding) {
        var km by remember { mutableStateOf(odometer?.let { "%.0f".format(it) } ?: "") }
        var litres by remember { mutableStateOf("") }
        var cost by remember { mutableStateOf("") }
        var full by remember { mutableStateOf(true) }
        val l = parse(litres); val k = parse(km)
        Sheet("Add fill-up", { adding = false }, enabled = k != null && l != null && l > 0 && l < 250, onConfirm = {
            val price = parse(cost)
            app.store.addFill(FillUp(0, System.currentTimeMillis(), k!!, l!!, price, full))
            if (price != null && price > 0) app.store.fuelPrice = price / l
            app.store.setOdometer(k) // the dash is the most accurate reading we ever get
            adding = false
        }) {
            Field("Odometer (km)", km, Modifier.fillMaxWidth(), number = true) { km = it }
            Field("Litres", litres, Modifier.fillMaxWidth(), number = true) { litres = it }
            Field("Total cost ($)", cost, Modifier.fillMaxWidth(), number = true) { cost = it }
            ListRow("Filled to full") { Toggle(full) { full = it } }
        }
    }
}

private fun economy(fills: List<FillUp>): Double? {
    val sorted = fills.sortedBy { it.odometerKm }
    val first = sorted.indexOfFirst { it.full }
    val last = sorted.indexOfLast { it.full }
    if (first < 0 || last <= first) return null
    val km = sorted[last].odometerKm - sorted[first].odometerKm
    if (km < 50) return null
    return sorted.subList(first + 1, last + 1).sumOf { it.litres } / km * 100
}
