package fr.gplroute.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.gplroute.data.DeviceLocation
import fr.gplroute.data.FuelFeed
import fr.gplroute.data.Geocoding
import fr.gplroute.data.OsmLpg
import fr.gplroute.data.Routing
import fr.gplroute.domain.Analyzer
import fr.gplroute.data.Suggestion
import fr.gplroute.domain.Geo
import fr.gplroute.model.LatLon
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import fr.gplroute.model.Params
import fr.gplroute.model.PlanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

const val MY_POSITION = "Ma position"

data class FormState(
    val depart: String = "",
    val arrivee: String = "",
    val mode: ModeGpl = ModeGpl.JAUGE,
    /** Mode jauge : niveau lu sur la voiture, de 0 (vide) à 1 (plein) */
    val niveau: Float = 0.5f,
    /** Mode dernier plein : km roulés au GPL depuis */
    val kmDepuisPlein: String = "",
    /** Capacité utile du réservoir GPL, en litres */
    val reservoir: String = "40",
    /** Consommation au GPL, en L/100 km */
    val conso: String = "9",
    val margin: String = "50",
    /** Allongement maximal accepté, en minutes */
    val detour: String = "10",
    val orsKey: String = "",
    /** Coordonnées de l'adresse choisie dans la liste (null = à rechercher au calcul) */
    val departPoint: LatLon? = null,
    val arriveePoint: LatLon? = null,
) {
    /** Km parcourables avec un plein, ou null si les réglages sont incomplets. */
    val autonomiePlein: Double?
        get() {
            val l = reservoir.nombre() ?: return null
            val c = conso.nombre() ?: return null
            return if (l > 0 && c >= 1) l / c * 100 else null
        }

    /** Km de GPL restants selon le mode choisi. */
    val autonomieRestante: Double?
        get() {
            val plein = autonomiePlein ?: return null
            return when (mode) {
                ModeGpl.JAUGE -> plein * niveau
                ModeGpl.DERNIER_PLEIN -> (plein - (kmDepuisPlein.nombre() ?: 0.0)).coerceAtLeast(0.0)
            }
        }
}

/** Façon d'estimer le GPL restant. */
enum class ModeGpl { JAUGE, DERNIER_PLEIN }

fun String.nombre(): Double? = trim().replace(',', '.').toDoubleOrNull()

data class UiState(
    val busy: Boolean = false,
    val step: String? = null,
    /** Avancement du calcul, de 1 à [STEPS] */
    val stepIndex: Int = 0,
    val error: String? = null,
    val result: PlanResult? = null,
    /** Paramètres et libellés ayant servi au résultat affiché */
    val params: Params? = null,
    val departLabel: String = "",
    val arriveeLabel: String = "",
) {
    companion object { const val STEPS = 5 }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("gpltrajet", Context.MODE_PRIVATE)

    var form by mutableStateOf(loadForm())
        private set
    var ui by mutableStateOf(UiState())
        private set

    fun updateForm(f: FormState) {
        form = f
        prefs.edit()
            .putString("depart", f.depart).putString("arrivee", f.arrivee)
            .putString("mode", f.mode.name).putString("niveau", "${f.niveau}")
            .putString("kmPlein", f.kmDepuisPlein)
            .putString("reservoir", f.reservoir).putString("conso", f.conso)
            .putString("margin", f.margin).putString("detourMin", f.detour)
            .putString("ors", f.orsKey)
            .putString("departPt", f.departPoint?.let { "${it.lat},${it.lon}" })
            .putString("arriveePt", f.arriveePoint?.let { "${it.lat},${it.lon}" })
            .apply()
    }

    private fun loadForm(): FormState {
        val d = FormState()
        // Anciennes versions : l'autonomie d'un plein était saisie en km, on la convertit.
        val ancien = prefs.getString("full", null)?.nombre()?.takeIf { it > 0 }
        val consoDefaut = ancien?.let { String.format(java.util.Locale.FRANCE, "%.1f", 40.0 / it * 100).removeSuffix(",0") } ?: d.conso
        return FormState(
            depart = prefs.getString("depart", d.depart) ?: d.depart,
            arrivee = prefs.getString("arrivee", d.arrivee) ?: d.arrivee,
            mode = ModeGpl.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: d.mode,
            niveau = prefs.getString("niveau", null)?.toFloatOrNull()?.coerceIn(0f, 1f) ?: d.niveau,
            kmDepuisPlein = prefs.getString("kmPlein", d.kmDepuisPlein) ?: d.kmDepuisPlein,
            reservoir = prefs.getString("reservoir", d.reservoir) ?: d.reservoir,
            conso = prefs.getString("conso", consoDefaut) ?: consoDefaut,
            margin = prefs.getString("margin", d.margin) ?: d.margin,
            detour = prefs.getString("detourMin", d.detour) ?: d.detour,
            orsKey = prefs.getString("ors", d.orsKey) ?: d.orsKey,
            departPoint = parsePoint(prefs.getString("departPt", null)),
            arriveePoint = parsePoint(prefs.getString("arriveePt", null)),
        )
    }

    private fun parsePoint(s: String?): LatLon? {
        val parts = s?.split(",") ?: return null
        if (parts.size != 2) return null
        val la = parts[0].toDoubleOrNull() ?: return null
        val lo = parts[1].toDoubleOrNull() ?: return null
        return LatLon(la, lo)
    }

    // ---------- Suggestions d'adresses
    var departSuggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set
    var arriveeSuggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set
    private var departJob: Job? = null
    private var arriveeJob: Job? = null

    fun onDepartChange(text: String) {
        updateForm(form.copy(depart = text, departPoint = null))
        departJob?.cancel()
        if (text.trim().equals(MY_POSITION, true) || text.trim().length < 3) {
            departSuggestions = emptyList(); return
        }
        departJob = viewModelScope.launch {
            delay(350)
            departSuggestions = withContext(Dispatchers.IO) {
                runCatching { Geocoding.suggest(text) }.getOrDefault(emptyList())
            }
        }
    }

    fun onArriveeChange(text: String) {
        updateForm(form.copy(arrivee = text, arriveePoint = null))
        arriveeJob?.cancel()
        if (text.trim().length < 3) {
            arriveeSuggestions = emptyList(); return
        }
        arriveeJob = viewModelScope.launch {
            delay(350)
            arriveeSuggestions = withContext(Dispatchers.IO) {
                runCatching { Geocoding.suggest(text) }.getOrDefault(emptyList())
            }
        }
    }

    fun pickDepart(s: Suggestion) {
        departJob?.cancel()
        updateForm(form.copy(depart = s.label, departPoint = s.point))
        departSuggestions = emptyList()
    }

    fun pickArrivee(s: Suggestion) {
        arriveeJob?.cancel()
        updateForm(form.copy(arrivee = s.label, arriveePoint = s.point))
        arriveeSuggestions = emptyList()
    }

    fun useMyPosition() {
        departJob?.cancel()
        departSuggestions = emptyList()
        updateForm(form.copy(depart = MY_POSITION, departPoint = null))
    }

    fun swap() {
        departJob?.cancel()
        arriveeJob?.cancel()
        departSuggestions = emptyList()
        arriveeSuggestions = emptyList()
        // « Ma position » n'a de sens qu'au départ
        val nouvelleArrivee = if (form.depart == MY_POSITION) "" else form.depart
        updateForm(
            form.copy(
                depart = form.arrivee, departPoint = form.arriveePoint,
                arrivee = nouvelleArrivee, arriveePoint = form.departPoint,
            )
        )
    }

    fun clearResult() {
        ui = UiState()
    }

    fun compute() {
        if (ui.busy) return
        departSuggestions = emptyList()
        arriveeSuggestions = emptyList()
        val f = form
        val full = f.autonomiePlein
        val start = f.autonomieRestante
        val margin = f.margin.nombre()
        val detour = f.detour.nombre()
        if (full == null || start == null || margin == null || detour == null || full <= 0 || detour <= 0) {
            ui = UiState(error = "Vérifiez les réglages de « Ma voiture » : réservoir, consommation et réserve.")
            return
        }
        if (f.depart.isBlank() || f.arrivee.isBlank()) {
            ui = UiState(error = "Indiquez un départ et une arrivée.")
            return
        }
        val params = Params(full, start.coerceAtMost(full), margin, detour)
        val ctx = getApplication<Application>()

        viewModelScope.launch {
            ui = UiState(busy = true, step = "Recherche des adresses", stepIndex = 1)
            try {
                stepName = "Recherche de l'adresse de départ"
                val origin = f.departPoint ?: if (f.depart.trim().equals(MY_POSITION, ignoreCase = true)) {
                    DeviceLocation.current(ctx) ?: throw IOException("Position introuvable : activez la localisation du téléphone ou saisissez une adresse.")
                } else {
                    withContext(Dispatchers.IO) { Geocoding.geocode(ctx, f.depart) }
                }
                stepName = "Recherche de l'adresse d'arrivée"
                val dest = f.arriveePoint ?: withContext(Dispatchers.IO) { Geocoding.geocode(ctx, f.arrivee) }
                stepName = "Calcul de l'itinéraire"

                ui = ui.copy(step = "Calcul de l'itinéraire", stepIndex = 2)
                val route = withContext(Dispatchers.IO) { Routing.route(origin, dest, f.orsKey) }

                stepName = "Téléchargement des prix officiels"
                ui = ui.copy(step = "Téléchargement des prix officiels", stepIndex = 3)
                val feed = withContext(Dispatchers.IO) { FuelFeed.load(ctx.cacheDir) }

                ui = ui.copy(step = "Vérification avec OpenStreetMap", stepIndex = 4)
                val bbox = Geo.bbox(route.points, Analyzer.searchRadiusKm(params) + 1.0)
                val osmTry = withContext(Dispatchers.IO) { runCatching { OsmLpg.fetch(bbox) } }
                val osm = osmTry.getOrNull()
                val osmError = osmTry.exceptionOrNull()?.message
                stepName = "Sélection des stations"

                ui = ui.copy(step = "Calcul du détour de chaque station", stepIndex = 5)
                val result = withContext(Dispatchers.IO) {
                    Analyzer.analyze(route, feed, osm, params, origin, dest, osmError, f.orsKey)
                }
                ui = UiState(result = result, params = params, departLabel = f.depart, arriveeLabel = f.arrivee)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui = UiState(error = "$stepName : échec.\n" + (e.message ?: e.toString()))
            }
        }
    }

    private var stepName = ""
}
