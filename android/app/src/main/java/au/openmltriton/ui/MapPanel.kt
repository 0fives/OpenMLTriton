package au.openmltriton.ui

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Dimension
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.util.LatLongUtils
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.layer.overlay.FixedPixelCircle
import org.mapsforge.map.layer.overlay.Polyline
import org.mapsforge.map.layer.renderer.TileRendererLayer
import org.mapsforge.map.reader.MapFile
import org.mapsforge.map.scalebar.DefaultMapScaleBar
import org.mapsforge.map.scalebar.MetricUnitAdapter
import org.mapsforge.map.rendertheme.internal.MapsforgeThemes
import java.io.File
import kotlin.math.cos
import kotlin.math.max

/** Offline map files (mapsforge .map) copied onto the head unit. */
object MapFiles {
    private const val MAGIC = "mapsforge binary OSM"
    val version = mutableStateOf(0)

    private fun folders(c: Context) = listOfNotNull(File(c.filesDir, "maps"), c.getExternalFilesDir("maps"))

    private fun valid(f: File) = try {
        f.inputStream().use { val b = ByteArray(MAGIC.length); it.read(b) == b.size && String(b) == MAGIC }
    } catch (e: Exception) { false }

    fun current(c: Context): File? = folders(c).flatMap { it.listFiles()?.toList() ?: emptyList() }
        .filter { it.name.endsWith(".map") && valid(it) }.maxByOrNull { it.lastModified() }

    /** Copy a map from a USB stick. The old map is only replaced once the new one is complete and valid. */
    fun import(c: Context, uri: Uri, progress: (String) -> Unit) {
        val folder = File(c.filesDir, "maps").apply { mkdirs() }
        val part = File(folder, "import.part")
        try {
            c.contentResolver.openInputStream(uri)!!.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 20)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        total += n
                        if (total % (20L shl 20) < n) progress("Copying map… ${total shr 20} MB")
                    }
                }
            }
            require(valid(part)) { "That file is not a mapsforge .map file" }
            MapFile(part).close()
            val target = File(folder, "map_${System.currentTimeMillis()}.map")
            require(part.renameTo(target)) { "Could not save the map" }
            folder.listFiles()?.filter { it != target }?.forEach { it.delete() }
            version.value++
            progress("Map installed")
        } catch (e: Throwable) {
            part.delete()
            progress("Map not installed: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

data class GeoPoint(val lat: Double, val lon: Double, val speed: Double?)

private fun speedColour(speed: Double?) = when {
    speed == null || speed < 50 -> 0xFF007AFF.toInt()
    speed < 90 -> 0xFFAF52DE.toInt()
    else -> 0xFFFF3B30.toInt()
}

private fun paint(colour: Int, style: Style, width: Float) = AndroidGraphicFactory.INSTANCE.createPaint().apply {
    color = colour; setStyle(style); strokeWidth = width
}

private class Holder(val view: MapView, val dispose: () -> Unit) {
    val overlays = mutableListOf<org.mapsforge.map.layer.Layer>()
    var drawn: Any? = null
    var zoomed = false
}

private fun create(context: Context, file: File): Holder {
    val view = MapView(context)
    view.isClickable = true
    view.mapScaleBar.isVisible = true
    (view.mapScaleBar as? DefaultMapScaleBar)?.let {
        it.distanceUnitAdapter = MetricUnitAdapter.INSTANCE
        it.scaleBarMode = DefaultMapScaleBar.ScaleBarMode.SINGLE
    }
    view.setBuiltInZoomControls(true)
    val cache = AndroidUtil.createTileCache(context, "tiles", view.model.displayModel.tileSize, 1f, view.model.frameBufferModel.overdrawFactor)
    val map = MapFile(file)
    val renderer = TileRendererLayer(cache, map, view.model.mapViewPosition, AndroidGraphicFactory.INSTANCE)
    renderer.setXmlRenderTheme(MapsforgeThemes.DEFAULT)
    view.layerManager.layers.add(renderer)
    view.setCenter(map.startPosition() ?: map.boundingBox().centerPoint)
    view.setZoomLevel(12)
    return Holder(view) { view.destroyAll() }
}

/** Invert brightness but keep hues, so the day map works at night and the route keeps its colours. */
private fun nightPaint() = Paint().apply {
    val r = 0.299f; val g = 0.587f; val b = 0.114f
    colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
        0.9f * (1 - 2 * r), 0.9f * (-2 * g), 0.9f * (-2 * b), 0f, 235f,
        0.9f * (-2 * r), 0.9f * (1 - 2 * g), 0.9f * (-2 * b), 0f, 235f,
        0.9f * (-2 * r), 0.9f * (-2 * g), 0.9f * (1 - 2 * b), 0f, 240f,
        0f, 0f, 0f, 1f, 0f,
    )))
}

/**
 * The route on a real map, or as a plain line when no map file is installed.
 * `follow` keeps the newest point centred (live driving); otherwise the whole route is shown.
 */
@Composable
fun RouteMap(points: List<GeoPoint>, follow: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val version = MapFiles.version.value
    val file = remember(version) { MapFiles.current(context) }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(colors.card)) {
        if (file == null) {
            Sketch(points)
            Secondary("No map installed - add one in Settings", 13, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        } else key(file.path) {
            val holder = remember { runCatching { create(context, file) } }
            val h = holder.getOrNull()
            if (h == null) {
                Sketch(points)
                Secondary("The map file could not be opened", 13, Modifier.align(Alignment.BottomCenter).padding(8.dp))
            } else {
                DisposableEffect(Unit) { onDispose { h.dispose() } }
                val dark = colors.dark
                AndroidView({ h.view }, Modifier.fillMaxSize()) { view ->
                    view.setLayerType(View.LAYER_TYPE_HARDWARE, if (dark) nightPaint() else null)
                    val signature = Triple(points.size, points.lastOrNull(), follow)
                    if (h.drawn != signature) {
                        h.drawn = signature
                        draw(h, points)
                        val last = points.lastOrNull()
                        if (follow) {
                            if (last != null) {
                                view.setCenter(LatLong(last.lat, last.lon))
                                if (!h.zoomed) { view.setZoomLevel(15); h.zoomed = true }
                            }
                        } else if (points.isNotEmpty()) {
                            view.post { fit(view, points) }
                        }
                    }
                }
            }
        }
    }
}

private fun draw(h: Holder, points: List<GeoPoint>) {
    val layers = h.view.layerManager.layers
    h.overlays.forEach { layers.remove(it) }
    h.overlays.clear()
    if (points.isEmpty()) return
    val density = h.view.context.resources.displayMetrics.density
    // One line per stretch of similar speed.
    var line: Polyline? = null
    var colour = 0
    for (i in 1 until points.size) {
        val c = speedColour(points[i].speed)
        if (line == null || c != colour) {
            colour = c
            line = Polyline(paint(c, Style.STROKE, 5 * density), AndroidGraphicFactory.INSTANCE)
            line.latLongs.add(LatLong(points[i - 1].lat, points[i - 1].lon))
            h.overlays.add(line)
        }
        line.latLongs.add(LatLong(points[i].lat, points[i].lon))
    }
    fun dot(p: GeoPoint, c: Int) = FixedPixelCircle(LatLong(p.lat, p.lon), 8 * density,
        paint(c, Style.FILL, 0f), paint(0xFFFFFFFF.toInt(), Style.STROKE, 2 * density))
    h.overlays.add(dot(points.first(), 0xFF34C759.toInt()))
    h.overlays.add(dot(points.last(), 0xFF1C1C1E.toInt()))
    h.overlays.forEach { layers.add(it) }
}

private fun fit(view: MapView, points: List<GeoPoint>) {
    if (view.width <= 0 || view.height <= 0) return
    val box = BoundingBox(points.minOf { it.lat }, points.minOf { it.lon }, points.maxOf { it.lat }, points.maxOf { it.lon })
    view.setCenter(box.centerPoint)
    val zoom = LatLongUtils.zoomForBounds(Dimension((view.width * 0.85).toInt(), (view.height * 0.85).toInt()), box, view.model.displayModel.tileSize)
    view.setZoomLevel(zoom.toInt().coerceIn(5, 17).toByte())
}

@Composable
private fun Sketch(points: List<GeoPoint>) {
    if (points.size < 2) return
    Canvas(Modifier.fillMaxSize().padding(24.dp)) {
        val minLat = points.minOf { it.lat }; val maxLat = points.maxOf { it.lat }
        val minLon = points.minOf { it.lon }; val maxLon = points.maxOf { it.lon }
        val squash = cos(Math.toRadians((minLat + maxLat) / 2))
        val w = max((maxLon - minLon) * squash, 1e-5); val h = max(maxLat - minLat, 1e-5)
        val scale = minOf(size.width / w, size.height / h)
        fun at(p: GeoPoint) = Offset(
            (((p.lon - minLon) * squash - w / 2) * scale + size.width / 2).toFloat(),
            ((h / 2 - (p.lat - minLat)) * scale + size.height / 2).toFloat())
        for (i in 1 until points.size) drawLine(Color(speedColour(points[i].speed)), at(points[i - 1]), at(points[i]), 5.dp.toPx(), StrokeCap.Round)
        drawCircle(Color(0xFF34C759), 7.dp.toPx(), at(points.first()))
        drawCircle(Color(0xFF8E8E93), 7.dp.toPx(), at(points.last()))
    }
}
