package com.ejl191.weather

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ejl191.weather.alerts.AlertNotifier
import com.ejl191.weather.alerts.AlertWorker
import com.ejl191.weather.core.AlertLevel
import com.ejl191.weather.core.Normals
import com.ejl191.weather.core.Place
import com.ejl191.weather.core.UnitSystem
import com.ejl191.weather.core.WeatherReport
import com.ejl191.weather.core.dateOf
import com.ejl191.weather.ui.Look
import com.ejl191.weather.widget.WeatherWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val report: WeatherReport? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val needsPlace: Boolean = false,
    /** Averages for the place in [report], once known. */
    val normals: Normals? = null,
)

data class SearchState(val results: List<Place> = emptyList(), val busy: Boolean = false, val message: String? = null)

class WeatherViewModel(app: Application) : AndroidViewModel(app) {
    private val weather = app as WeatherApp
    private val store = weather.store
    private val locator = Locator(app)
    private val state = MutableStateFlow(UiState())
    private val searching = MutableStateFlow(SearchState())
    private var refreshJob: Job? = null
    private var searchJob: Job? = null

    val ui: StateFlow<UiState> = state
    val search: StateFlow<SearchState> = searching
    val saved = store.saved

    fun hasLocationPermission() = locator.allowed()

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val cached = store.saved.value.active?.let(store::report)
            state.value = UiState(report = cached, loading = true, normals = cached?.let { store.normals(it.place) })
            // A chosen town should not wait for the phone to find itself.
            if (store.saved.value.selected == null) locate() else launch { locate() }
            val place = store.saved.value.active
            if (place == null) {
                state.value = UiState(needsPlace = true)
                return@launch
            }
            // Never leave another town's weather on screen under a new name.
            if (state.value.report?.place != place) state.update { it.copy(report = store.report(place), normals = store.normals(place)) }
            try {
                val report = weather.repository.report(place)
                store.putReport(report)
                state.value = UiState(report = report, normals = store.normals(place))
                WeatherWidget.redrawAll(getApplication())
                loadNormals(report)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(loading = false, error = "Couldn't reach the forecast service. Check your connection and try again.") }
            }
        }
    }

    /** Fetched once a year for each place. Without them the app just leaves the comparison out. */
    private suspend fun loadNormals(report: WeatherReport) {
        val today = report.forecast.run { dateOf(days.firstOrNull() ?: return) }
        if ((store.normals(report.place)?.lastYear ?: 0) >= today.year - 1) return
        try {
            val normals = weather.repository.normals(report.place, today)
            store.putNormals(report.place, normals)
            state.update { if (it.report?.place == report.place) it.copy(normals = normals) else it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private suspend fun locate() {
        val here = locator.find() ?: return
        // Approximate location wanders by a mile or two. Moving that little is not a new place.
        store.update { s -> if (s.here != null && s.here.distanceKm(here) < 4 && s.here.name == here.name) s else s.copy(here = here) }
    }

    fun select(place: Place?) {
        store.update { s ->
            s.copy(selected = place, places = if (place == null || place in s.places) s.places else s.places + place)
        }
        searching.value = SearchState()
        refresh()
        if (store.saved.value.notices) AlertWorker.now(getApplication())
    }

    /** Opens the place an alert was about, if it is still saved. */
    fun open(placeKey: String) {
        val s = store.saved.value
        val place = s.places.firstOrNull { it.key == placeKey }
        if (place == null && s.here?.key != placeKey) return
        if (s.selected == place && state.value.report != null) refresh() else select(place)
    }

    fun setNotices(on: Boolean) {
        store.update { it.copy(notices = on, noticesOffered = true) }
        AlertWorker.sync(getApplication(), on)
        if (on) AlertWorker.now(getApplication())
        else {
            AlertNotifier(getApplication()).clear(store.noticed().map { it.key })
            store.putNoticed(emptyList())
        }
    }

    fun setNoticeLevel(level: AlertLevel) {
        store.update { it.copy(noticeLevel = level) }
        AlertWorker.now(getApplication())
    }

    fun dismissOffer() = store.update { it.copy(noticesOffered = true) }

    fun remove(place: Place) {
        val wasWatched = store.saved.value.notices
        val wasActive = store.saved.value.selected == place
        store.update { it.copy(places = it.places - place, selected = it.selected.takeIf { s -> s != place }) }
        if (wasActive) refresh()
        if (wasWatched) AlertWorker.now(getApplication()) // Clears notices for the removed place.
    }

    fun setUnits(units: UnitSystem) {
        store.update { it.copy(units = units) }
        WeatherWidget.redrawAll(getApplication())
    }

    fun setLook(look: Look) = store.update { it.copy(look = look) }

    fun find(query: String) {
        searchJob?.cancel()
        if (query.trim().length < 2) {
            searching.value = SearchState()
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            searching.update { it.copy(busy = true, message = null) }
            searching.value = try {
                val found = weather.repository.search(query)
                SearchState(found, message = if (found.isEmpty()) "No places match “${query.trim()}”." else null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SearchState(message = "Search is unavailable. Check your connection.")
            }
        }
    }
}
