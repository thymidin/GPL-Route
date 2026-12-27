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
import fr.gplroute.domain.Etat
import fr.gplroute.domain.Planner
import fr.gplroute.model.Etape
import fr.gplroute.model.FiltreHoraire
import fr.gplroute.model.Guidage
import fr.gplroute.model.PointGuidage
import fr.gplroute.model.RouteStation
import fr.gplroute.model.TypeEtape
import fr.gplroute.model.OsmStation
import fr.gplroute.model.PlanResult
import fr.gplroute.model.Route
import fr.gplroute.data.Variantes
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDateTime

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
    /** Ville de passage facultative ; null = champ masqué */
    val etape: String? = null,
    val etapePoint: LatLon? = null,
    val eviterAutoroutes: Boolean = false,
    val sansPrix: Boolean = false,
    val filtre: FiltreHoraire = FiltreHoraire.MAINTENANT,
    /** Heure choisie pour le filtre « À une heure » */
    val heure: LocalDateTime? = null,
    val appli: AppliNav = AppliNav.WAZE,
    val apparence: Apparence = Apparence.AUTO,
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
                // Champ vide : on ne sait pas, et surtout pas « réservoir plein ».
                ModeGpl.DERNIER_PLEIN -> kmDepuisPlein.nombre()?.let { (plein - it).coerceAtLeast(0.0) }
            }
        }
}

/** Façon d'estimer le GPL restant. */
enum class ModeGpl { JAUGE, DERNIER_PLEIN }

/** Applis de navigation. [court] : libellé du sélecteur. */
enum class AppliNav(val nom: String, val court: String, val paquet: String) {
    WAZE("Waze", "Waze", "com.waze"),
    MAPS("Google Maps", "Maps", "com.google.android.apps.maps"),
    KITE("Kite", "Kite", "app.kite"),
    ROOLE("Roole Map", "Roole", "com.roole.roolemap"),
}

enum class Apparence(val nom: String) { AUTO("Automatique"), JOUR("Jour"), NUIT("Nuit") }

enum class Ecran { ACCUEIL, REGLAGES, A_PROPOS, EN_ROUTE }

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
    /** Trajets proposés, et celui qui est affiché */
    val trajets: List<Route> = emptyList(),
    val choisi: Int = 0,
    /** Trajet en cours de calcul après un changement */
    val enCours: Int? = null,
    val avis: String? = null,
) {
    companion object { const val STEPS = 5 }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("gpltrajet", Context.MODE_PRIVATE)

    var form by mutableStateOf(loadForm())
        private set
    var ui by mutableStateOf(UiState())
        private set
    /** Trajet en cours, gardé même si Android ferme l'appli. Oublié après un jour. */
    var guidage by mutableStateOf(
        Guidage.de(prefs.getString("guidage", null))?.takeIf { System.currentTimeMillis() - it.debut < 24 * 3600_000L }
    )
        private set
    var ecran by mutableStateOf(if (guidage != null) Ecran.EN_ROUTE else Ecran.ACCUEIL)
    var notifDemandee: Boolean
        get() = prefs.getString("notif", null) != null
        set(_) { prefs.edit().putString("notif", "1").apply() }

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
            .putString("etape", f.etape)
            .putString("etapePt", f.etapePoint?.let { "${it.lat},${it.lon}" })
            .putString("sansAutoroute", "${f.eviterAutoroutes}").putString("sansPrix", "${f.sansPrix}")
            .putString("horaires", f.filtre.name).putString("heure", f.heure?.toString())
            .putString("appli", f.appli.name).putString("apparence", f.apparence.name)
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
            etape = prefs.getString("etape", null)?.takeIf { it.isNotBlank() },
            etapePoint = parsePoint(prefs.getString("etapePt", null)),
            eviterAutoroutes = prefs.getString("sansAutoroute", null) == "true",
            sansPrix = prefs.getString("sansPrix", null) == "true",
            filtre = FiltreHoraire.entries.firstOrNull { it.name == prefs.getString("horaires", null) } ?: d.filtre,
            heure = prefs.getString("heure", null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
            appli = AppliNav.entries.firstOrNull { it.name == prefs.getString("appli", null) } ?: d.appli,
            apparence = Apparence.entries.firstOrNull { it.name == prefs.getString("apparence", null) } ?: d.apparence,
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

    var etapeSuggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set
    private var etapeJob: Job? = null

    /** null retire l'étape, "" affiche un champ vide. */
    fun onEtapeChange(text: String?) {
        updateForm(form.copy(etape = text, etapePoint = null))
        etapeJob?.cancel()
        if (text == null || text.trim().length < 3) {
            etapeSuggestions = emptyList(); return
        }
        etapeJob = viewModelScope.launch {
            delay(350)
            etapeSuggestions = withContext(Dispatchers.IO) {
                runCatching { Geocoding.suggest(text) }.getOrDefault(emptyList())
            }
        }
    }

    fun pickEtape(s: Suggestion) {
        etapeJob?.cancel()
        updateForm(form.copy(etape = s.label, etapePoint = s.point))
        etapeSuggestions = emptyList()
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
        choixJob?.cancel()
        session = null
        ui = UiState()
    }

    fun compute() {
        if (ui.busy) return
        val h = form.heure
        if (form.filtre == FiltreHoraire.HEURE && (h == null || h.isBefore(LocalDateTime.now().minusMinutes(5)))) {
            ui = UiState(error = "L'heure choisie est passée : choisissez-en une autre dans « Stations à proposer ».")
            return
        }
        departSuggestions = emptyList()
        arriveeSuggestions = emptyList()
        etapeSuggestions = emptyList()
        val f = form
        val full = f.autonomiePlein
        val start = f.autonomieRestante
        val margin = f.margin.nombre()
        val detour = f.detour.nombre()
        if (f.mode == ModeGpl.DERNIER_PLEIN && f.kmDepuisPlein.nombre() == null) {
            ui = UiState(error = "Indiquez les km roulés au GPL depuis votre dernier plein.")
            return
        }
        if (full == null || start == null || margin == null || detour == null || full <= 0 || detour <= 0) {
            ui = UiState(error = "Vérifiez les réglages de la voiture : réservoir, consommation et réserve.")
            return
        }
        if (f.depart.isBlank() || f.arrivee.isBlank()) {
            ui = UiState(error = "Indiquez un départ et une arrivée.")
            return
        }
        val params = Params(
            full, start.coerceAtMost(full), margin, detour, f.sansPrix, f.filtre,
            depart = if (f.filtre == FiltreHoraire.HEURE) f.heure ?: LocalDateTime.now() else LocalDateTime.now(),
        )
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
                val etape = f.etape?.takeIf { it.isNotBlank() }?.let { texte ->
                    stepName = "Recherche de la ville de passage"
                    val pt = f.etapePoint ?: withContext(Dispatchers.IO) { Geocoding.geocode(ctx, texte) }
                    Etape(communeDe(texte), pt)
                }
                stepName = "Calcul de l'itinéraire"

                ui = ui.copy(step = "Calcul des itinéraires", stepIndex = 2)
                val pts = listOfNotNull(origin, etape?.point, dest)
                val principal = withContext(Dispatchers.IO) { Routing.route(pts, f.orsKey) }.let {
                    if (etape != null) it.copy(nom = "Par ${etape.nom}", etape = etape) else it
                }
                // Les autres trajets sont un plus : leur échec ne bloque rien.
                val (libre, villes) = coroutineScope {
                    val l = async(Dispatchers.IO) { runCatching { Variantes.sansAutoroute(pts, principal) }.getOrNull() }
                    val v = async(Dispatchers.IO) {
                        if (etape != null) emptyList()
                        else runCatching { Variantes.parVilles(origin, dest, principal) }.getOrDefault(emptyList())
                    }
                    l.await()?.copy(etape = etape) to v.await()
                }
                val trajets = listOf(principal) + villes + listOfNotNull(libre)
                val choisi = if (f.eviterAutoroutes && libre != null) trajets.size - 1 else 0
                val avis = if (f.eviterAutoroutes && libre == null) {
                    "Aucun trajet sans autoroute n'a été trouvé, ou le trajet le plus rapide n'en prend déjà pas."
                } else null

                stepName = "Téléchargement des prix officiels"
                ui = ui.copy(step = "Téléchargement des prix officiels", stepIndex = 3)
                val feed = withContext(Dispatchers.IO) { FuelFeed.load(ctx.cacheDir) }

                ui = ui.copy(step = "Vérification avec OpenStreetMap", stepIndex = 4)
                val bbox = Geo.bbox(trajets.flatMap { it.points }, Analyzer.searchRadiusKm(params) + 1.0)
                val osmTry = withContext(Dispatchers.IO) { runCatching { OsmLpg.fetch(bbox) } }
                stepName = "Sélection des stations"

                ui = ui.copy(step = "Calcul du détour de chaque station", stepIndex = 5)
                val s = Session(origin, dest, feed, osmTry.getOrNull(), osmTry.exceptionOrNull()?.message, params, f.orsKey)
                session = s
                val result = withContext(Dispatchers.IO) { s.analyser(trajets[choisi]) }
                s.resultats[choisi] = result
                ui = UiState(
                    result = result, params = params, departLabel = f.depart, arriveeLabel = f.arrivee,
                    trajets = trajets, choisi = choisi, avis = avis,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui = UiState(error = "$stepName : échec.\n" + (e.message ?: e.toString()))
            }
        }
    }

    private var stepName = ""

    /** Données gardées pour passer d'un trajet à l'autre sans tout retélécharger. */
    private class Session(
        val origin: LatLon, val dest: LatLon, val feed: FuelFeed.Result,
        val osm: List<OsmStation>?, val osmError: String?, val params: Params, val orsKey: String,
    ) {
        val resultats = HashMap<Int, PlanResult>()
        fun analyser(r: Route) = Analyzer.analyze(r, feed, osm, params, origin, dest, osmError, orsKey)
    }

    private var session: Session? = null
    private var choixJob: Job? = null

    /** Affiche un autre trajet, en cherchant ses stations la première fois. */
    fun choisirTrajet(i: Int) {
        val s = session ?: return
        val trajet = ui.trajets.getOrNull(i) ?: return
        choixJob?.cancel()
        s.resultats[i]?.let { ui = ui.copy(result = it, choisi = i, enCours = null, avis = null); return }
        choixJob = viewModelScope.launch {
            ui = ui.copy(enCours = i, avis = null)
            try {
                val r = withContext(Dispatchers.IO) { s.analyser(trajet) }
                s.resultats[i] = r
                if (session === s && ui.result != null) ui = ui.copy(result = r, choisi = i, enCours = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ui.result != null) ui = ui.copy(enCours = null, avis = "Ce trajet n'a pas pu être analysé.\n" + (e.message ?: ""))
            }
        }
    }

    // ---------- Trajet en cours

    private fun garder(ctx: Context, g: Guidage?) {
        guidage = g
        prefs.edit().putString("guidage", g?.json()).apply()
        if (g != null) Notif.afficher(ctx, g) else Notif.retirer(ctx)
    }

    private fun point(rs: RouteStation) = PointGuidage(
        TypeEtape.STATION, rs.cle, rs.nom, rs.lieu, rs.lat, rs.lon, rs.kmAlong, rs.extraKm, rs.prix, rs.phone,
        horairesAuPassage(rs), rs.auPassage?.etat == Etat.FERMEE,
    )

    /** Démarre le trajet, en remplaçant l'arrêt conseillé par la station [cle] si elle est choisie dans la liste. */
    fun demarrer(ctx: Context, cle: String?) {
        val r = ui.result ?: return
        val p = ui.params ?: return
        val choisie = r.stations.firstOrNull { it.cle == cle }
        val prevues = r.stops.map { it.station }
        val arrets = if (choisie == null || prevues.any { it.cle == cle }) prevues
        else Planner.avecChoix(choisie, prevues, r.totalKm, p)
        val arrivee = communeDe(ui.arriveeLabel)
        // La ville de passage n'est pas une étape : Waze enverrait au centre-ville.
        val etapes = arrets.map { point(it) } +
            PointGuidage(TypeEtape.ARRIVEE, "arrivee", arrivee, arrivee, r.destination.lat, r.destination.lon, r.totalKm)
        // Toujours depuis la première étape : un plein indispensable avant la station choisie n'est pas sauté.
        val g = Guidage(
            etapes, 0, r.stations.filter { it.official != null && !it.official.gplRupture }.map { point(it) },
            r.totalKm, p.fullRangeKm, p.startRangeKm, 0.0, System.currentTimeMillis(),
        )
        ecran = Ecran.EN_ROUTE
        partir(ctx, g)
    }

    private fun partir(ctx: Context, g: Guidage) {
        garder(ctx, g)
        Links.naviguer(ctx, Links.effective(form.appli, Links.disponibles(ctx)), g.actuelle.lat, g.actuelle.lon)
    }

    /** Étape terminée : enregistre le plein et lance la navigation vers la suivante. */
    fun etapeSuivante(ctx: Context) {
        val g = guidage ?: return
        if (g.derniere) return
        if (g.actuelle.type == TypeEtape.STATION) updateForm(form.copy(niveau = 1f, kmDepuisPlein = "0"))
        partir(ctx, g.avancer())
    }

    fun remplacer(ctx: Context, p: PointGuidage) {
        guidage?.let { partir(ctx, it.remplacer(p)) }
    }

    fun ignorer(ctx: Context) {
        val g = guidage ?: return
        if (!g.derniere) partir(ctx, g.ignorer())
    }

    /** Fin du trajet. À l'arrivée, le GPL restant est reporté pour le prochain. */
    fun terminer(ctx: Context, arrive: Boolean) {
        val g = guidage
        if (arrive && g != null) {
            val reste = g.resteA(g.actuelle).coerceIn(0.0, g.pleinKm)
            updateForm(
                form.copy(
                    niveau = (reste / g.pleinKm).toFloat().coerceIn(0f, 1f),
                    kmDepuisPlein = "${(g.pleinKm - reste).toInt()}",
                )
            )
        }
        garder(ctx, null)
        ecran = Ecran.ACCUEIL
    }

    /** Bouton de la notification. [index] évite d'avancer deux fois pour le même appui. */
    fun depuisNotification(ctx: Context, action: String?, index: Int) {
        val g = guidage ?: return
        ecran = Ecran.EN_ROUTE
        if (action == Notif.ACTION_SUIVANT && index == g.index) etapeSuivante(ctx)
    }
}
