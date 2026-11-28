package au.openmltriton.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import au.openmltriton.App
import au.openmltriton.data.Backup
import au.openmltriton.drive.DriveState
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

val Themes = listOf("auto", "light", "dark")

@Composable
fun SettingsScreen(app: App, s: DriveState, revision: Long) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("") }
    var restoreFrom by remember { mutableStateOf<android.net.Uri?>(null) }
    var pending by remember { mutableStateOf("") }
    var odometerSheet by remember { mutableStateOf(false) }
    val store = app.store
    val odometer = remember(revision) { store.odometerKm() }
    val mapVersion = MapFiles.version.value
    val map = remember(mapVersion) { MapFiles.current(context) }

    fun background(work: () -> String) = thread { message = try { work() } catch (e: Exception) { "Failed: ${e.message}" } }

    fun export(kind: String, out: OutputStream) = out.use {
        when (kind) {
            "backup" -> Backup.write(store, it)
            "csv" -> Backup.tripsCsv(store, it)
            else -> {
                val text = "OpenMLTriton diagnostic log\nAndroid ${android.os.Build.VERSION.RELEASE} ${android.os.Build.MODEL}\n" +
                    "status: ${s.status}\nadapter: ${s.adapter}\ngps: ${s.gps}\nsensors: ${s.supported.joinToString { p -> p.name }}\n\n" +
                    app.engine.log().joinToString("\n")
                it.write(text.toByteArray())
            }
        }
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val kind = pending
        if (uri != null) background { export(kind, app.contentResolver.openOutputStream(uri)!!); "Saved." }
    }
    fun save(kind: String, name: String) {
        pending = kind
        try {
            create.launch(name)
        } catch (e: Exception) { // some head units ship without a file picker
            val folder = context.getExternalFilesDir("exports") ?: File(context.filesDir, "exports")
            background { folder.mkdirs(); val f = File(folder, name); export(kind, f.outputStream()); "No file picker on this unit. Saved to ${f.absolutePath}" }
        }
    }
    val openMap = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) thread { MapFiles.import(context.applicationContext, uri) { message = it } }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }
    fun pick(action: () -> Unit) = try { action() } catch (e: Exception) { message = "This head unit cannot open that screen or file picker." }
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

    Page("Settings", message) {
        Card(Modifier.fillMaxWidth()) {
            Label("Appearance", 17, weight = FontWeight.SemiBold)
            ListRow("Theme") { Segmented(listOf("Auto", "Light", "Dark"), Themes.indexOf(store.theme).coerceAtLeast(0)) { store.theme = Themes[it] } }
            Divider()
            ListRow("Keep screen on") { Toggle(store.keepScreenOn) { store.keepScreenOn = it } }
        }
        Card(Modifier.fillMaxWidth()) {
            Label("Car", 17, weight = FontWeight.SemiBold)
            ListRow("Odometer", odometer?.let { "${num(it)} km" } ?: "Not set") { Button("Set") { odometerSheet = true } }
            Divider()
            ListRow("Start with the head unit", "Some units need the app allowed to auto-start in their own settings.") { Toggle(store.autoStart) { store.autoStart = it } }
            Divider()
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val always = androidx.core.content.ContextCompat.checkSelfPermission(context,
                    android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                ListRow("Location in the background", if (always) "Allowed all the time" else
                    "To record after a restart without opening the app, choose Location, then Allow all the time.") {
                    if (!always) Button("Open settings") {
                        pick {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", context.packageName, null)))
                        }
                    }
                }
                Divider()
            }
            ListRow("Demo mode", "A pretend drive, for trying the app. Demo trips never count towards the odometer.") { Toggle(store.demo) { store.demo = it } }
            Divider()
            ListRow("Delete demo trips") { Button("Delete", kind = Kind.DANGER) { store.deleteDemoTrips(); message = "Demo trips deleted." } }
        }
        Card(Modifier.fillMaxWidth()) {
            Label("Offline map", 17, weight = FontWeight.SemiBold)
            ListRow(if (map == null) "No map installed" else "Map installed", map?.let { "${num(it.length() / 1_048_576.0)} MB" }
                ?: "Copy australia.map to a USB stick, then install it here. It needs about 1.7 GB free.") {
                Button("Install from USB", kind = Kind.FILLED) { pick { openMap.launch(arrayOf("*/*")) } }
            }
            Secondary("Map data © OpenStreetMap contributors. Rendered with Mapsforge.", 12)
        }
        Card(Modifier.fillMaxWidth()) {
            Label("Backup", 17, weight = FontWeight.SemiBold)
            ListRow("Trips, fuel, service and settings", "Manuals and the map are not included.") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button("Save to USB") { save("backup", "openmltriton-backup-$stamp.json") }
                    Button("Restore", kind = Kind.DANGER) { pick { openBackup.launch(arrayOf("*/*")) } }
                }
            }
            Divider()
            ListRow("Trips as a spreadsheet") { Button("Export CSV") { save("csv", "openmltriton-trips-$stamp.csv") } }
            Divider()
            ListRow("Diagnostic log", "Save this if the adapter does not work.") { Button("Save log") { save("log", "openmltriton-log-$stamp.txt") } }
        }
        Card(Modifier.fillMaxWidth()) {
            Label("Vehicle information", 17, weight = FontWeight.SemiBold)
            ListRow("Adapter") { Secondary(s.adapter.ifEmpty { "Not connected" }, 15) }
            ListRow("VIN") { Secondary(s.vin ?: "–", 15) }
            ListRow("Calibration ID") { Secondary(s.calibrationId ?: "–", 15) }
            ListRow("Sensors reported") { Secondary(if (s.supported.isEmpty()) "–" else "${s.supported.size}", 15) }
            if (s.supported.isNotEmpty()) Secondary(s.supported.joinToString { it.label }, 13)
        }
        Secondary("OpenMLTriton 1.0 · works fully offline · does not write to the engine computer except to clear fault codes.", 13)
    }
    if (odometerSheet) OdometerSheet(app, odometer) { odometerSheet = false }
    restoreFrom?.let { uri ->
        Sheet("Restore this backup?", { restoreFrom = null }, "Restore", danger = true, onConfirm = {
            restoreFrom = null
            background {
                app.engine.stop()
                try {
                    val input: InputStream = app.contentResolver.openInputStream(uri)!!
                    input.use { Backup.restore(app.store, it) }
                    "Backup restored."
                } finally { app.engine.start() }
            }
        }) { Secondary("All trips, fuel and service records on this head unit are replaced by the backup.") }
    }
}
