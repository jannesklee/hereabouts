package de.jannesklee.hereabouts.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.gson.JsonObject
import de.jannesklee.hereabouts.net.Member
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Space covered by the screen's overlays, in pixels, so markers stay visible. */
data class MapPadding(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * The OpenStreetMap map with one marker per person who shares, like the web
 * app: raster tiles straight from tile.openstreetmap.org, no API key. OSM's
 * tile policy asks for visible attribution; GroupMapScreen shows it.
 *
 * The map opens showing everyone. After that the camera only moves when the
 * user asks (everyone button, tapping a person), never on a position update,
 * so zooming around isn't interrupted every few seconds. Following a person
 * flies to them once, then keeps them centred as they move.
 */
@Composable
fun GroupMap(
    members: List<Member>,
    focusedUserId: String?,
    onSelectMember: (String) -> Unit,
    /** Increase to zoom out to everyone again. */
    fitRequest: Int,
    padding: MapPadding,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var fitted by remember { mutableStateOf(false) }
    val onSelect by rememberUpdatedState(onSelectMember)
    val density = context.resources.displayMetrics.density
    val positioned = members.filter { it.isOnMap }

    // MapView needs the activity's lifecycle passed on
    DisposableEffect(lifecycle) {
        var state = Lifecycle.State.CREATED
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
            state = event.targetState
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.uiSettings.apply {
                isLogoEnabled = false
                isAttributionEnabled = false
            }
            m.setMaxZoomPreference(MAX_ZOOM)
            m.setStyle(
                Style.Builder()
                    .fromJson(OSM_STYLE)
                    .withSource(GeoJsonSource(SOURCE_ID))
                    .withLayer(
                        SymbolLayer(LAYER_ID, SOURCE_ID).withProperties(
                            PropertyFactory.iconImage(Expression.get("icon")),
                            PropertyFactory.iconAllowOverlap(true),
                            PropertyFactory.iconIgnorePlacement(true),
                            // The selected person on top when people are in
                            // the same place (a family at home)
                            PropertyFactory.symbolSortKey(Expression.get("order")),
                            PropertyFactory.symbolZOrder(Property.SYMBOL_Z_ORDER_SOURCE),
                        ),
                    ),
            ) { style = it }
            m.addOnMapClickListener { point ->
                val hit = m.queryRenderedFeatures(m.projection.toScreenLocation(point), LAYER_ID).firstOrNull()
                val userId = hit?.getStringProperty("userId") ?: return@addOnMapClickListener false
                onSelect(userId)
                true
            }
            map = m
        }
    }

    // Markers: an image per initial and look, a point per person
    LaunchedEffect(style, members, focusedUserId) {
        val s = style ?: return@LaunchedEffect
        val features = positioned.map { m ->
            val look = when {
                m.userId == focusedUserId -> MarkerLook.FOCUSED
                m.isMe -> MarkerLook.ME
                else -> MarkerLook.NORMAL
            }
            val letter = initial(m.displayName)
            val imageId = "marker-${look.name}-$letter"
            if (s.getImage(imageId) == null) s.addImage(imageId, markerBitmap(letter, look, density))
            val props = JsonObject().apply {
                addProperty("userId", m.userId)
                addProperty("icon", imageId)
                addProperty("order", if (look == MarkerLook.FOCUSED) 1 else 0)
            }
            Feature.fromGeometry(Point.fromLngLat(m.lon!!, m.lat!!), props)
        }
        s.getSourceAs<GeoJsonSource>(SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    // First view: everyone. Only once the map has its size and the overlays
    // have been measured, otherwise the markers can end up under them.
    val overlaysMeasured = padding.top > 0 && padding.bottom > 0
    LaunchedEffect(map, positioned.isNotEmpty(), overlaysMeasured) {
        val m = map ?: return@LaunchedEffect
        if (fitted || positioned.isEmpty() || !overlaysMeasured) return@LaunchedEffect
        mapView.awaitSize()
        fitted = true
        m.moveCamera(fitEveryone(positioned, padding, density))
    }

    LaunchedEffect(fitRequest) {
        val m = map ?: return@LaunchedEffect
        if (fitRequest == 0 || positioned.isEmpty()) return@LaunchedEffect
        m.animateCamera(fitEveryone(positioned, padding, density), 600)
    }

    val focused = positioned.firstOrNull { it.userId == focusedUserId }
    var following by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(map, focused?.userId, focused?.lat, focused?.lon) {
        val m = map
        if (m == null || focused == null) {
            following = null
            return@LaunchedEffect
        }
        val target = LatLng(focused.lat!!, focused.lon!!)
        val pad = doubleArrayOf(
            padding.left.toDouble(), padding.top.toDouble(), padding.right.toDouble(), padding.bottom.toDouble(),
        )
        if (following != focused.userId) {
            val position = CameraPosition.Builder().target(target).zoom(FOCUS_ZOOM).padding(pad).build()
            m.animateCamera(CameraUpdateFactory.newCameraPosition(position), 700)
        } else {
            val position = CameraPosition.Builder(m.cameraPosition).target(target).padding(pad).build()
            m.easeCamera(CameraUpdateFactory.newCameraPosition(position), 500)
        }
        following = focused.userId
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

/** Returns once the view has been laid out with a size. */
private suspend fun View.awaitSize() {
    if (width > 0 && height > 0) return
    suspendCancellableCoroutine { cont ->
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                if (v.width > 0 && v.height > 0) {
                    v.removeOnLayoutChangeListener(this)
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        addOnLayoutChangeListener(listener)
        cont.invokeOnCancellation { removeOnLayoutChangeListener(listener) }
    }
}

/** Everyone in view, with some room around the markers on top of the overlays. */
private fun fitEveryone(points: List<Member>, padding: MapPadding, density: Float) =
    bounds(points.map { it.lat!! to it.lon!! }).let { b ->
        val margin = (FIT_MARGIN_DP * density).toInt()
        CameraUpdateFactory.newLatLngBounds(
            LatLngBounds.from(b.north, b.east, b.south, b.west),
            padding.left + margin,
            padding.top + margin,
            padding.right + margin,
            padding.bottom + margin,
        )
    }

data class Bounds(val west: Double, val south: Double, val east: Double, val north: Double)

/**
 * The area around all points, at least [MIN_SPAN_DEG] wide and high, so one
 * person (or two in the same house) still shows the streets around them.
 */
fun bounds(points: List<Pair<Double, Double>>): Bounds {
    var south = points.minOf { it.first }
    var north = points.maxOf { it.first }
    var west = points.minOf { it.second }
    var east = points.maxOf { it.second }
    if (east - west < MIN_SPAN_DEG) {
        val mid = (east + west) / 2
        west = mid - MIN_SPAN_DEG / 2
        east = mid + MIN_SPAN_DEG / 2
    }
    if (north - south < MIN_SPAN_DEG) {
        val mid = (north + south) / 2
        south = mid - MIN_SPAN_DEG / 2
        north = mid + MIN_SPAN_DEG / 2
    }
    return Bounds(west, south, east, north)
}

private enum class MarkerLook { NORMAL, ME, FOCUSED }

/** A blue circle with the initial; your own with a light ring, the followed person bigger with an amber ring. */
private fun markerBitmap(letter: String, look: MarkerLook, density: Float): Bitmap {
    val diameter = (if (look == MarkerLook.FOCUSED) 40 else 34) * density
    val ringWidth = (if (look == MarkerLook.NORMAL) 2 else 3) * density
    val shadow = 2 * density
    val size = (diameter + 2 * shadow).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f
    val r = diameter / 2
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = 0x40000000
    canvas.drawCircle(c, c + density, r, paint)
    paint.color = when (look) {
        MarkerLook.NORMAL -> 0xFFFFFFFF.toInt()
        MarkerLook.ME -> 0xFFBFE3F7.toInt()
        MarkerLook.FOCUSED -> 0xFFF59E0B.toInt()
    }
    canvas.drawCircle(c, c, r, paint)
    paint.color = 0xFF0082C9.toInt()
    canvas.drawCircle(c, c, r - ringWidth, paint)
    paint.color = 0xFFFFFFFF.toInt()
    paint.textSize = 14 * density * (if (look == MarkerLook.FOCUSED) 1.15f else 1f)
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textAlign = Paint.Align.CENTER
    canvas.drawText(letter, c, c - (paint.descent() + paint.ascent()) / 2, paint)
    return bitmap
}

private const val SOURCE_ID = "people"
private const val LAYER_ID = "people"
private const val MAX_ZOOM = 19.0
private const val FOCUS_ZOOM = 15.0
private const val MIN_SPAN_DEG = 0.01
private const val FIT_MARGIN_DP = 40

// Same raw-tile OSM style as the web app (src/App.vue) and the React Native
// app, on light grey instead of black while tiles load or without connection
private const val OSM_STYLE = """
{
  "version": 8,
  "sources": {
    "osm": {
      "type": "raster",
      "tiles": ["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],
      "tileSize": 256,
      "maxzoom": 19,
      "attribution": "© OpenStreetMap contributors"
    }
  },
  "layers": [
    { "id": "background", "type": "background", "paint": { "background-color": "#e5e7eb" } },
    { "id": "osm", "type": "raster", "source": "osm" }
  ]
}
"""
