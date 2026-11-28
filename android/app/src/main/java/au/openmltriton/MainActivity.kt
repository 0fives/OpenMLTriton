package au.openmltriton

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import au.openmltriton.drive.TrackingService
import au.openmltriton.ui.AppTheme
import au.openmltriton.ui.CarSections
import au.openmltriton.ui.CodesScreen
import au.openmltriton.ui.DriveScreen
import au.openmltriton.ui.FuelScreen
import au.openmltriton.ui.Label
import au.openmltriton.ui.ManualScreen
import au.openmltriton.ui.ManualViewer
import au.openmltriton.ui.ServiceScreen
import au.openmltriton.ui.SettingsScreen
import au.openmltriton.ui.TripsScreen
import au.openmltriton.ui.ViewerRequest
import au.openmltriton.ui.colors
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Root(application as App, this) }
    }
}

private val icons: Map<CarSections, ImageVector> = mapOf(
    CarSections.DRIVE to Icons.Outlined.Speed, CarSections.TRIPS to Icons.Outlined.Route,
    CarSections.CODES to Icons.Outlined.WarningAmber, CarSections.SERVICE to Icons.Outlined.Build,
    CarSections.FUEL to Icons.Outlined.LocalGasStation, CarSections.MANUAL to Icons.Outlined.MenuBook,
    CarSections.SETTINGS to Icons.Outlined.Settings,
)

@Composable
private fun Root(app: App, activity: MainActivity) {
    val context = LocalContext.current
    val state by app.engine.state.collectAsState()
    // The database has no observers; look for changes once a second.
    var revision by remember { mutableStateOf(app.store.revision) }
    LaunchedEffect(Unit) { while (true) { revision = app.store.revision; delay(500) } }

    val theme = remember(revision) { app.store.theme }
    val systemDark = isSystemInDarkTheme()
    val dark = theme == "dark" || (theme == "auto" && systemDark)
    val keepOn = remember(revision) { app.store.keepScreenOn }

    var section by rememberSaveable { mutableStateOf(CarSections.DRIVE) }
    var trip by rememberSaveable { mutableStateOf<Long?>(null) }
    var viewer by remember { mutableStateOf<ViewerRequest?>(null) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { TrackingService.start(context) }
    LaunchedEffect(Unit) {
        val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = wanted.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) TrackingService.start(context) else permissions.launch(missing.toTypedArray())
    }
    LaunchedEffect(keepOn) {
        if (keepOn) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    AppTheme(dark) {
        val bar = colors.sidebar.toArgb()
        LaunchedEffect(dark) {
            @Suppress("DEPRECATION")
            run {
                activity.window.statusBarColor = bar
                activity.window.navigationBarColor = bar
            }
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        BackHandler(enabled = viewer == null && (trip != null || section != CarSections.DRIVE)) {
            if (trip != null) trip = null else section = CarSections.DRIVE
        }
        val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
        val content: @Composable (Modifier) -> Unit = { m ->
            Box(m.background(colors.bg)) {
                val open: (ViewerRequest) -> Unit = { viewer = it }
                when (section) {
                    CarSections.DRIVE -> DriveScreen(app, state)
                    CarSections.TRIPS -> TripsScreen(app, revision, trip) { trip = it }
                    CarSections.CODES -> CodesScreen(app, state, open)
                    CarSections.SERVICE -> ServiceScreen(app, revision, open)
                    CarSections.FUEL -> FuelScreen(app, revision)
                    CarSections.MANUAL -> ManualScreen(app, "", open)
                    CarSections.SETTINGS -> SettingsScreen(app, state, revision)
                }
            }
        }
        val select: (CarSections) -> Unit = { if (it == section) trip = null; section = it }
        val flip = { app.store.theme = if (dark) "light" else "dark" }
        Box(Modifier.fillMaxSize().background(colors.bg)) {
            if (landscape) Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(104.dp).fillMaxHeight().background(colors.sidebar).verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CarSections.values().forEach { NavItem(it.title, icons.getValue(it), it == section, Modifier.fillMaxWidth()) { select(it) } }
                    NavItem(if (dark) "Light" else "Dark", if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, false, Modifier.fillMaxWidth(), flip)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(colors.line))
                content(Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize()) {
                content(Modifier.weight(1f).fillMaxWidth())
                Box(Modifier.height(1.dp).fillMaxWidth().background(colors.line))
                Row(Modifier.fillMaxWidth().background(colors.sidebar).padding(4.dp)) {
                    CarSections.values().forEach { NavItem(it.title, icons.getValue(it), it == section, Modifier.weight(1f)) { select(it) } }
                    NavItem(if (dark) "Light" else "Dark", if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, false, Modifier.weight(1f), flip)
                }
            }
            viewer?.let { ManualViewer(app, it) { viewer = null } }
        }
    }
}

@Composable
private fun NavItem(title: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = if (selected) colors.blue else colors.secondary
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (selected) colors.blue.copy(alpha = 0.14f) else colors.sidebar)
        .clickable(onClick = onClick).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, title, Modifier.size(26.dp), tint)
        Label(title, 11, tint, lines = 1)
    }
}
