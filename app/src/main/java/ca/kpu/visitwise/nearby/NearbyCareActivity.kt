package ca.kpu.visitwise.nearby

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.DimenRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.networkErrorText
import ca.kpu.visitwise.core.openAppSettings
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.remote.GeoPoint
import ca.kpu.visitwise.data.remote.MedicalPlace
import ca.kpu.visitwise.data.repository.NearbyCareRepository
import ca.kpu.visitwise.data.repository.NearbyPlace
import ca.kpu.visitwise.databinding.ActivityNearbyCareBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.Locale

/**
 * Find care nearby: hospitals, clinics and doctors' offices around the phone, from
 * OpenStreetMap, on a map and in a list nearest first. Each place has buttons to get directions
 * (in the phone's maps app) and, when the map has a number, to call it.
 *
 * The map is drawn by MapLibre with OpenFreeMap's free map style, so no API key is needed.
 */
class NearbyCareActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNearbyCareBinding

    private val viewModel: NearbyCareViewModel by viewModels { NearbyCareViewModel.Factory }

    private val adapter = NearbyPlaceAdapter(
        onPlaceClick = { place -> viewModel.select(place.id) },
        onDirectionsClick = ::openDirections,
        onCallClick = { _, phone -> call(phone) },
    )

    /** The map, once MapLibre has it ready, and its style once loaded; null until then. */
    private var map: MapLibreMap? = null
    private var mapStyle: Style? = null

    /** What the map shows, so it is only redrawn and moved when that changes. */
    private var shownPlaces: List<NearbyPlace>? = null
    private var shownHere: GeoPoint? = null
    private var shownSelection: String? = null

    /** The selected place the list last scrolled to, so it only scrolls when the selection changes. */
    private var scrolledToSelection: String? = null

    /**
     * Asks for location. Both permissions are asked for together, as Android 12 and newer
     * require; the patient can then pick "approximate", which is enough here.
     */
    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasLocationPermission()) viewModel.findNearby() else onLocationRefused()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // MapLibre must be set up before the layout's MapView is created.
        MapLibre.getInstance(this)
        enableLightEdgeToEdge()
        binding = ActivityNearbyCareBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.nearby_title, showUpArrow = true)
        binding.scrollContent.adapter = adapter
        binding.buttonAction.setOnClickListener { onActionClick() }
        binding.mapView.onCreate(savedInstanceState)
        binding.mapView.getMapAsync(::onMapReady)
        observeState()
        // Only on first opening; after a rotation the ViewModel is already on its way.
        if (viewModel.uiState.value.status == NearbyStatus.NotStarted) findNearbyWithPermission()
    }

    override fun onStart() {
        super.onStart()
        binding.mapView.onStart()
        // The patient may be back from Settings, having allowed location or turned it on.
        val status = viewModel.uiState.value.status
        val mayWorkNow = (status == NearbyStatus.NeedsPermission && hasLocationPermission()) ||
            status == NearbyStatus.LocationOff
        if (mayWorkNow) viewModel.findNearby()
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
    }

    override fun onPause() {
        binding.mapView.onPause()
        super.onPause()
    }

    override fun onStop() {
        binding.mapView.onStop()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.mapView.onSaveInstanceState(outState)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        binding.mapView.onLowMemory()
    }

    override fun onDestroy() {
        map = null
        mapStyle = null
        binding.mapView.onDestroy()
        super.onDestroy()
    }

    /** Searches if location is allowed; otherwise asks for it first. */
    private fun findNearbyWithPermission() {
        if (hasLocationPermission()) {
            viewModel.findNearby()
        } else {
            viewModel.onPermissionNeeded()
            locationPermission.launch(LOCATION_PERMISSIONS)
        }
    }

    /** Either location permission is enough: approximate finds places within a few kilometres. */
    private fun hasLocationPermission(): Boolean = LOCATION_PERMISSIONS.any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Keeps the explanation on screen. Once Android stops asking (after two refusals), the
     * Snackbar offers the app's settings page, the only place left to allow it.
     */
    private fun onLocationRefused() {
        viewModel.onPermissionNeeded()
        val willAskAgain = LOCATION_PERMISSIONS.any { shouldShowRequestPermissionRationale(it) }
        if (!willAskAgain) {
            Snackbar.make(binding.root, R.string.nearby_permission_settings, Snackbar.LENGTH_LONG)
                .setAction(R.string.action_open_settings) { openAppSettings() }
                .show()
        }
    }

    /** The button under the status: what it does depends on what is in the way. */
    private fun onActionClick() {
        when (viewModel.uiState.value.status) {
            NearbyStatus.LocationOff -> openLocationSettings()
            else -> findNearbyWithPermission()
        }
    }

    private fun openLocationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            openAppSettings()
        }
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: NearbyCareUiState) {
        binding.progress.isVisible = state.isBusy
        binding.textStatus.text = statusText(state.status)
        val action = actionText(state.status)
        binding.buttonAction.isVisible = action != null
        if (action != null) binding.buttonAction.setText(action)
        adapter.submitList(state.places.map { NearbyPlaceRow(it, it.place.id == state.selectedPlaceId) }) {
            scrollToSelection(state)
        }
        renderMap(state)
    }

    private fun statusText(status: NearbyStatus): String = when (status) {
        NearbyStatus.NotStarted, NearbyStatus.Locating -> getString(R.string.nearby_locating)
        NearbyStatus.NeedsPermission -> getString(R.string.nearby_needs_permission)
        NearbyStatus.LocationOff -> getString(R.string.nearby_location_off)
        NearbyStatus.LocationUnavailable -> getString(R.string.nearby_location_unavailable)
        NearbyStatus.Searching -> getString(R.string.nearby_searching)
        is NearbyStatus.Found -> resources.getQuantityString(
            R.plurals.nearby_found,
            status.places.size,
            status.places.size,
            SEARCH_RADIUS_KM,
        )
        NearbyStatus.NothingFound -> getString(R.string.nearby_nothing_found, SEARCH_RADIUS_KM)
        is NearbyStatus.Failed -> getString(R.string.nearby_failed, getString(networkErrorText(status.error)))
    }

    /** The button's label, or null when there is nothing for the patient to do. */
    private fun actionText(status: NearbyStatus): Int? = when (status) {
        NearbyStatus.NeedsPermission -> R.string.nearby_allow_location
        NearbyStatus.LocationOff -> R.string.nearby_turn_on_location
        NearbyStatus.LocationUnavailable, is NearbyStatus.Failed -> R.string.nearby_try_again
        else -> null
    }

    /** Brings a place picked on the map into view in the list. */
    private fun scrollToSelection(state: NearbyCareUiState) {
        val selected = state.selectedPlaceId
        if (selected == scrolledToSelection) return
        scrolledToSelection = selected
        val index = state.places.indexOfFirst { it.place.id == selected }
        if (index >= 0) binding.scrollContent.smoothScrollToPosition(index)
    }

    // ---- The map ----

    private fun onMapReady(map: MapLibreMap) {
        this.map = map
        map.uiSettings.apply {
            // The "i" button and the OpenStreetMap line credit the map; MapLibre's logo is optional.
            isLogoEnabled = false
            // Turning and tilting only confuse a map that is just for finding places.
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
        }
        map.cameraPosition = CameraPosition.Builder().target(CANADA).zoom(CANADA_ZOOM).build()
        map.addOnMapClickListener(::onMapClick)
        map.setStyle(Style.Builder().fromUri(MAP_STYLE_URL)) { style ->
            addPlaceLayers(style)
            mapStyle = style
            renderMap(viewModel.uiState.value)
        }
    }

    /**
     * Adds the dots: the places in the primary colour, the selected place larger, and the
     * patient in the secondary colour on top. Each has a white ring so it shows on any map colour.
     */
    private fun addPlaceLayers(style: Style) {
        val primary = MaterialColors.getColor(binding.mapView, androidx.appcompat.R.attr.colorPrimary)
        val here = ContextCompat.getColor(this, R.color.slate_secondary)
        val ring = circleStrokeColor(Color.WHITE)
        val ringWidth = circleStrokeWidth(dp(R.dimen.nearby_marker_stroke))
        listOf(SOURCE_PLACES, SOURCE_SELECTED, SOURCE_HERE).forEach { style.addSource(GeoJsonSource(it)) }
        style.addLayer(
            CircleLayer(LAYER_PLACES, SOURCE_PLACES)
                .withProperties(circleColor(primary), circleRadius(dp(R.dimen.nearby_marker_radius)), ring, ringWidth),
        )
        style.addLayer(
            CircleLayer(LAYER_SELECTED, SOURCE_SELECTED)
                .withProperties(
                    circleColor(primary),
                    circleRadius(dp(R.dimen.nearby_marker_selected_radius)),
                    ring,
                    ringWidth,
                ),
        )
        style.addLayer(
            CircleLayer(LAYER_HERE, SOURCE_HERE)
                .withProperties(circleColor(here), circleRadius(dp(R.dimen.nearby_marker_radius)), ring, ringWidth),
        )
    }

    /** Draws what changed since last time, and moves the map to show it. */
    private fun renderMap(state: NearbyCareUiState) {
        val map = map ?: return
        val style = mapStyle ?: return
        if (state.places != shownPlaces || state.here != shownHere) {
            shownPlaces = state.places
            shownHere = state.here
            style.getSourceAs<GeoJsonSource>(SOURCE_PLACES)
                ?.setGeoJson(FeatureCollection.fromFeatures(state.places.map { it.place.toFeature() }))
            style.getSourceAs<GeoJsonSource>(SOURCE_HERE)
                ?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(state.here?.let { Feature.fromGeometry(it.toPoint()) })))
            fitCamera(map, state)
        }
        if (state.selectedPlaceId != shownSelection) {
            shownSelection = state.selectedPlaceId
            val selected = state.places.firstOrNull { it.place.id == state.selectedPlaceId }?.place
            style.getSourceAs<GeoJsonSource>(SOURCE_SELECTED)
                ?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(selected?.toFeature())))
            if (selected != null) map.animateCamera(CameraUpdateFactory.newLatLng(selected.location.toLatLng()))
        }
    }

    /** Shows the patient and the nearest few places together, or just the patient. */
    private fun fitCamera(map: MapLibreMap, state: NearbyCareUiState) {
        val here = state.here ?: return
        val nearest = state.places.take(PLACES_IN_FIRST_VIEW).map { it.place.location.toLatLng() }
        val update = if (nearest.isEmpty()) {
            CameraUpdateFactory.newLatLngZoom(here.toLatLng(), STREET_ZOOM)
        } else {
            val bounds = LatLngBounds.Builder().includes(nearest + here.toLatLng()).build()
            CameraUpdateFactory.newLatLngBounds(bounds, resources.getDimensionPixelSize(R.dimen.spacing_large) * 2)
        }
        map.animateCamera(update)
    }

    /** Picks the place under the finger, allowing a finger-sized area around it. */
    private fun onMapClick(point: LatLng): Boolean {
        val map = map ?: return false
        val screen = map.projection.toScreenLocation(point)
        val slop = resources.getDimension(R.dimen.min_touch_target) / 2
        val area = RectF(screen.x - slop, screen.y - slop, screen.x + slop, screen.y + slop)
        val feature = map.queryRenderedFeatures(area, LAYER_SELECTED, LAYER_PLACES).firstOrNull() ?: return false
        viewModel.select(feature.getStringProperty(PROPERTY_ID))
        return true
    }

    /** A dimension from dimens.xml in dp, which is what MapLibre's style sizes are measured in. */
    private fun dp(@DimenRes id: Int): Float = resources.getDimension(id) / resources.displayMetrics.density

    // ---- Actions ----

    /**
     * Opens the phone's maps app at the place, from where the patient can ask for directions.
     * Without one, opens the place on openstreetmap.org in the browser.
     */
    private fun openDirections(place: MedicalPlace) {
        // Locale.ROOT keeps a "." as the decimal point, whatever the phone's language.
        val lat = String.format(Locale.ROOT, "%.6f", place.location.latitude)
        val lon = String.format(Locale.ROOT, "%.6f", place.location.longitude)
        val inMapsApp = Intent(Intent.ACTION_VIEW, "geo:$lat,$lon?q=$lat,$lon(${Uri.encode(place.name)})".toUri())
        val inBrowser = Intent(
            Intent.ACTION_VIEW,
            "https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=$BROWSER_ZOOM/$lat/$lon".toUri(),
        )
        if (!tryStart(inMapsApp) && !tryStart(inBrowser)) {
            Snackbar.make(binding.root, R.string.nearby_no_maps_app, Snackbar.LENGTH_LONG).show()
        }
    }

    /** Opens the phone's dialler with [phone] filled in; the patient presses call themselves. */
    private fun call(phone: String) {
        if (!tryStart(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)))) {
            Snackbar.make(binding.root, R.string.nearby_no_phone_app, Snackbar.LENGTH_LONG).show()
        }
    }

    /** Starts [intent], or returns false when no app on the phone can handle it. */
    private fun tryStart(intent: Intent): Boolean =
        try {
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }

    private companion object {
        val LOCATION_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )

        /** OpenFreeMap's free map style, made for MapLibre and needing no API key. */
        const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

        /** The search radius in whole kilometres, for the status text. */
        const val SEARCH_RADIUS_KM = NearbyCareRepository.SEARCH_RADIUS_METRES / 1_000

        /** Before the phone's location is known, the map shows Canada. */
        val CANADA = LatLng(56.0, -96.0)
        const val CANADA_ZOOM = 2.5

        /** Close enough to read street names, when no place was found to fit the view to. */
        const val STREET_ZOOM = 14.0

        /** Zoom for a place opened on openstreetmap.org. */
        const val BROWSER_ZOOM = 17

        /** How many of the nearest places the first view fits on screen with the patient. */
        const val PLACES_IN_FIRST_VIEW = 8

        const val SOURCE_PLACES = "places"
        const val SOURCE_SELECTED = "selected-place"
        const val SOURCE_HERE = "here"
        const val LAYER_PLACES = "places-dots"
        const val LAYER_SELECTED = "selected-place-dot"
        const val LAYER_HERE = "here-dot"

        /** The feature property holding a place's ID, read back when a dot is tapped. */
        const val PROPERTY_ID = "id"

        fun GeoPoint.toLatLng(): LatLng = LatLng(latitude, longitude)

        fun GeoPoint.toPoint(): Point = Point.fromLngLat(longitude, latitude)

        fun MedicalPlace.toFeature(): Feature =
            Feature.fromGeometry(location.toPoint()).also { it.addStringProperty(PROPERTY_ID, id) }
    }
}
