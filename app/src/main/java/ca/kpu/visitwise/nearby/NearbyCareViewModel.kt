package ca.kpu.visitwise.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.remote.GeoPoint
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.repository.NearbyCareRepository
import ca.kpu.visitwise.data.repository.NearbyCareResult
import ca.kpu.visitwise.data.repository.NearbyPlace
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the search for nearby care is up to. */
sealed interface NearbyStatus {
    /** The screen has just opened and has not asked for anything yet. */
    data object NotStarted : NearbyStatus

    /** The patient has not allowed the app to know where the phone is. */
    data object NeedsPermission : NearbyStatus

    /** Location is turned off for the whole phone. */
    data object LocationOff : NearbyStatus

    /** Finding where the phone is. */
    data object Locating : NearbyStatus

    /** The phone could not tell where it is, for example indoors without a network location. */
    data object LocationUnavailable : NearbyStatus

    /** Asking OpenStreetMap for places near the phone. */
    data object Searching : NearbyStatus

    /** Places to show, nearest first. */
    data class Found(val places: List<NearbyPlace>) : NearbyStatus

    /** No hospital, clinic or doctor's office nearby. */
    data object NothingFound : NearbyStatus

    /** OpenStreetMap could not be reached. */
    data class Failed(val error: NetworkError) : NearbyStatus
}

/**
 * Everything the Find care nearby screen shows.
 *
 * @property here Where the phone is, once known; the map marks it.
 * @property selectedPlaceId The place picked on the map or in the list, or null.
 */
data class NearbyCareUiState(
    val status: NearbyStatus = NearbyStatus.NotStarted,
    val here: GeoPoint? = null,
    val selectedPlaceId: String? = null,
) {
    /** The places found, or none while there are none to show. */
    val places: List<NearbyPlace> get() = (status as? NearbyStatus.Found)?.places.orEmpty()

    /** True while waiting for the location or for OpenStreetMap. */
    val isBusy: Boolean get() = status == NearbyStatus.Locating || status == NearbyStatus.Searching
}

/**
 * Holds the Find care nearby screen: finds where the phone is, then the hospitals, clinics and
 * doctors' offices around it.
 *
 * The location is found here rather than in the Activity, so a search keeps going when the
 * screen is rotated. The Activity asks for the location permission, since only an Activity can.
 */
class NearbyCareViewModel(
    private val locationSource: LocationSource,
    private val repository: NearbyCareRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(NearbyCareUiState())

    /** The screen's current state. */
    val uiState: StateFlow<NearbyCareUiState> = _uiState.asStateFlow()

    /** The running search, cancelled when a new one starts so an old answer cannot replace a newer one. */
    private var searchJob: Job? = null

    /**
     * Finds where the phone is and looks for care around it. Called once the location permission
     * is allowed, and by the Try again button. The Activity checks the permission first.
     */
    fun findNearby() {
        searchJob?.cancel()
        if (!locationSource.isLocationOn()) {
            _uiState.update { it.copy(status = NearbyStatus.LocationOff) }
            return
        }
        _uiState.update { it.copy(status = NearbyStatus.Locating) }
        searchJob = viewModelScope.launch {
            val here = locationSource.currentLocation()
            if (here == null) {
                _uiState.update { it.copy(status = NearbyStatus.LocationUnavailable) }
                return@launch
            }
            _uiState.update { it.copy(status = NearbyStatus.Searching, here = here, selectedPlaceId = null) }
            val status = when (val result = repository.findNear(here)) {
                is NearbyCareResult.Found -> NearbyStatus.Found(result.places)
                NearbyCareResult.NothingFound -> NearbyStatus.NothingFound
                is NearbyCareResult.Failed -> NearbyStatus.Failed(result.error)
            }
            _uiState.update { it.copy(status = status) }
        }
    }

    /**
     * Records that the location permission is missing: it is being asked for, or was refused.
     * Stops any search, since it could no longer find the phone.
     */
    fun onPermissionNeeded() {
        searchJob?.cancel()
        _uiState.update { it.copy(status = NearbyStatus.NeedsPermission) }
    }

    /** Picks the place with [placeId] (null to pick none); ignores places no longer listed. */
    fun select(placeId: String?) {
        _uiState.update { state ->
            val known = placeId == null || state.places.any { it.place.id == placeId }
            if (known) state.copy(selectedPlaceId = placeId) else state
        }
    }

    companion object {
        /** Creates this ViewModel with the shared objects from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                NearbyCareViewModel(container.locationSource, container.nearbyCareRepository)
            }
        }
    }
}
