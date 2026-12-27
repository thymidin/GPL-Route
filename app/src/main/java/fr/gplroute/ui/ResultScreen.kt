package fr.gplroute.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.gplroute.R
import fr.gplroute.domain.Etat
import fr.gplroute.domain.Reliability
import fr.gplroute.model.FiltreHoraire
import fr.gplroute.model.Guidage
import fr.gplroute.model.Params
import fr.gplroute.model.PlanResult
import fr.gplroute.model.PlannedStop
import fr.gplroute.model.RouteStation
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.roundToInt

private enum class Tri(val texte: String) { TRAJET("Trajet"), PRIX("Prix"), DETOUR("Détour") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    r: PlanResult, p: Params, ui: UiState, enCours: Guidage?, onTrajet: (Int) -> Unit, onDemarrer: (String?) -> Unit,
    onReprendre: () -> Unit, onAppli: (AppliNav) -> Unit, onBack: () -> Unit,
) {
    val depart = ui.departLabel
    val arrivee = ui.arriveeLabel
    val liste = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var tri by rememberSaveable { mutableStateOf(Tri.TRAJET) }

    val arrets = remember(r) { r.stops.map { it.station.cle } }
    val autres = remember(r, tri) {
        val l = r.stations.filter { it.cle !in arrets }.distinctBy { it.cle }
        when (tri) {
            Tri.TRAJET -> l.sortedBy { it.kmAlong }
            Tri.PRIX -> l.sortedBy { it.official?.gplPrice ?: Double.MAX_VALUE }
            Tri.DETOUR -> l.sortedBy { it.extraMin }
        }
    }
    // Avec un filtre d'horaires, les stations dont l'ouverture n'est pas sûre sont listées à part.
    val (sures, incertaines) = remember(autres) {
        if (p.filtre == FiltreHoraire.TOUTES) autres to emptyList() else autres.partition { it.auPassage?.etat == Etat.OUVERTE }
    }
    val moinsChere = remember(r) {
        r.stations.filter { Reliability.prixRecent(it.official, LocalDateTime.now()) }
            .minByOrNull { it.official?.gplPrice ?: Double.MAX_VALUE }?.cle
    }

    // Positions dans la liste : bilan, avis, départ, arrêts, arrivée, titre, autres stations.
    val etape = r.route.etape
    val rangEtape = r.stops.count { it.station.kmAlong < r.kmEtape }
    val premierArret = 1 + r.warnings.size + 1
    val premiereAutre = premierArret + r.stops.size + (if (etape != null) 1 else 0) + 2
    fun montrer(rs: RouteStation) {
        selection = rs.cle
        val i = arrets.indexOf(rs.cle)
        val cible = if (i >= 0) premierArret + i + (if (etape != null && i >= rangEtape) 1 else 0) else {
            val k = (sures + incertaines).indexOfFirst { it.cle == rs.cle }
            premiereAutre + k + (if (k >= sures.size) 1 else 0)
        }
        scope.launch { liste.animateScrollToItem(cible.coerceAtLeast(0)) }
    }

    fun LazyListScope.stations(l: List<RouteStation>) = items(l, key = { it.cle }) { rs ->
        LigneStation(rs, ouverte = rs.cle == selection, moinsChere = rs.cle == moinsChere, onAller = { onDemarrer(rs.cle) }) {
            selection = if (selection == rs.cle) null else rs.cle
        }
    }

    Column(Modifier.fillMaxSize().background(C.panneau)) {
        PanneauTrajet(r, arrivee, onBack)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val feuille = maxHeight * 0.62f
            BottomSheetScaffold(
                sheetPeekHeight = feuille,
                sheetContainerColor = C.surface,
                sheetContentColor = C.encre,
                sheetShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                sheetShadowElevation = 10.dp,
                sheetDragHandle = {
                    Box(Modifier.padding(vertical = 9.dp).size(38.dp, 4.dp).clip(CircleShape).background(C.trait))
                },
                containerColor = C.fond,
                sheetContent = {
                    LazyColumn(
                        state = liste,
                        contentPadding = PaddingValues(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item { Bilan(r, p, ui, enCours, onTrajet, onReprendre, onAppli) { onDemarrer(null) } }
                        items(r.warnings) { Avis(it, C.orange, Modifier.padding(horizontal = 20.dp, vertical = 5.dp)) }

                        item {
                            EtapeRoute(haut = false, bas = true, repere = { Borne() }) {
                                Text(communeDe(depart), style = Type.nom, color = C.encre)
                                Text("Départ avec ${p.startRangeKm.roundToInt()} km de GPL", style = Type.petit, color = C.discret)
                            }
                        }
                        for (i in 0..r.stops.size) {
                            if (etape != null && i == rangEtape) {
                                item {
                                    EtapeRoute(haut = true, bas = true, repere = { Borne() }) {
                                        Text("Passage par ${etape.nom}", style = Type.nom, color = C.encre)
                                        Text("Km ${r.kmEtape.roundToInt()}, sans arrêt", style = Type.petit, color = C.discret)
                                    }
                                }
                            }
                            r.stops.getOrNull(i)?.let { s ->
                                item { EtapeRoute(haut = true, bas = true, repere = { Pastille(i + 1) }) { Arret(s, s.station.cle == moinsChere) } }
                            }
                        }
                        item {
                            EtapeRoute(haut = true, bas = false, repere = { Borne() }) {
                                Text(communeDe(arrivee), style = Type.nom, color = C.encre)
                                Text("Arrivée à ${r.totalKm.roundToInt()} km", style = Type.petit, color = C.discret)
                            }
                        }

                        item {
                            Column(
                                Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    when (autres.size) {
                                        0 -> "Aucune autre station sur ce trajet"
                                        1 -> "1 autre station sur ce trajet"
                                        else -> "${autres.size} autres stations sur ce trajet"
                                    },
                                    style = Type.titre, color = C.encre,
                                )
                                if (autres.size > 1) Choix(Tri.entries.map { it to it.texte }, tri) { tri = it }
                            }
                        }
                        stations(sures)
                        if (incertaines.isNotEmpty()) item {
                            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp)) {
                                Text("Ouverture non garantie", style = Type.nom, color = C.encre)
                                Text(
                                    "Guichet fermé avec automate, ou horaires non déclarés : appelez avant d'y aller.",
                                    style = Type.petit, color = C.discret,
                                )
                            }
                        }
                        stations(incertaines)
                        item {
                            Text(
                                "Prix officiels téléchargés ${ilYa(r.feedDownloadedAt)}. Itinéraire : ${r.route.provider}.",
                                style = Type.petit, color = C.discret, modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                },
            ) {
                Box(Modifier.fillMaxWidth().height(maxHeight - feuille + 18.dp)) {
                    RouteMap(r, ui.trajets, ui.choisi, selection, ::montrer, onTrajet, Modifier.fillMaxSize())
                    Text(
                        "© IGN, © OpenStreetMap",
                        style = Type.petit.copy(fontSize = Type.petit.fontSize * 0.8f), color = C.discret,
                        modifier = Modifier.align(Alignment.TopEnd).background(C.surface.copy(alpha = 0.75f)).padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

/** En-tête façon panneau d'autoroute : lieux à gauche, kilomètres à droite. */
@Composable
private fun PanneauTrajet(r: PlanResult, arrivee: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(C.panneau).statusBarsPadding().padding(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphButton(R.drawable.ic_back, "Nouveau trajet", Color.White, onClick = onBack)
        Column(
            Modifier.weight(1f).border(2.dp, Color.White, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            r.stops.take(2).forEachIndexed { i, s ->
                LignePanneau(s.station.lieu, s.station.kmAlong.roundToInt()) { Pastille(i + 1, 22.dp) }
            }
            if (r.stops.size > 2) {
                Text("puis ${r.stops.size - 2} autre${if (r.stops.size > 3) "s" else ""} arrêt${if (r.stops.size > 3) "s" else ""}", style = Type.petit, color = Color.White.copy(alpha = 0.85f))
            }
            LignePanneau(communeDe(arrivee), r.totalKm.roundToInt())
        }
    }
}

@Composable
private fun LignePanneau(lieu: String, km: Int, repere: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (repere != null) {
            repere()
            Spacer(Modifier.width(9.dp))
        }
        Text(lieu, style = Type.panneau, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text("$km", style = Type.panneau, color = Color.White)
    }
}

/** La réponse d'abord : combien de pleins, et ce qu'il restera. */
@Composable
private fun Bilan(
    r: PlanResult, p: Params, ui: UiState, enCours: Guidage?, onTrajet: (Int) -> Unit,
    onReprendre: () -> Unit, onAppli: (AppliNav) -> Unit, onDemarrer: () -> Unit,
) {
    val appli = LocalAppliNav.current
    val profil = remember(r, p) { profilAutonomie(r, p) }
    val reste = profil.last().autonomie.roundToInt()
    val panne = profil.firstOrNull { it.autonomie <= 0.0 }
    Column(Modifier.padding(top = 6.dp, bottom = 14.dp)) {
    enCours?.let { TrajetEnCours(it, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), onReprendre) }
    if (ui.trajets.size > 1) ChoixTrajet(ui, onTrajet)
    Column(Modifier.padding(horizontal = 20.dp)) {
        ui.avis?.let { Avis(it, C.orange, Modifier.padding(bottom = 12.dp)) }
        Text(
            when {
                panne != null && r.stops.isEmpty() -> "Pas de plein possible sur ce trajet"
                r.stops.isEmpty() -> "Pas besoin de faire le plein"
                r.stops.size == 1 -> "Un plein à faire, à ${r.stops[0].station.lieu}"
                else -> "${r.stops.size} pleins à faire"
            },
            style = Type.titre, color = C.encre,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            if (panne != null) "${duree(r.route.durationMin)} de route. Passage à l'essence vers le km ${panne.km.roundToInt()}" +
                (r.stops.firstOrNull { it.essenceKm > 0 }?.let { ", jusqu'au plein à ${it.station.lieu}." } ?: ".")
            else {
                val detours = r.stops.sumOf { it.station.extraMin }.roundToInt()
                duree(r.route.durationMin) + " de route" + (if (detours > 0) ", $detours min de détour" else "") +
                    ". Il restera environ $reste\u00A0km de GPL à l'arrivée."
            },
            style = Type.corps, color = C.discret,
        )
        Spacer(Modifier.height(14.dp))
        ChoixAppli(Modifier.padding(bottom = 10.dp), onAppli)
        BoutonPrincipal("Démarrer avec ${appli.nom}", Modifier.fillMaxWidth(), R.drawable.ic_navigate, onDemarrer)
        r.stops.firstOrNull()?.station?.let {
            Text(
                "D'abord ${it.nom}${if (it.commune.isNotEmpty()) " à ${it.commune}" else ""}, puis la suite après le plein.",
                style = Type.petit, color = C.discret, modifier = Modifier.padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        GrapheAutonomie(r, p)
        if (r.route.sansAutoroute) {
            Text(
                "Pensez à activer « Éviter les autoroutes » dans ${LocalAppliNav.current.nom}, sinon il vous y ramènera.",
                style = Type.petit, color = C.discret, modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
    }
}

/** Les trajets possibles, à toucher ici ou sur la carte. */
@Composable
private fun ChoixTrajet(ui: UiState, onTrajet: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ui.trajets.forEachIndexed { i, t ->
            val actif = i == (ui.enCours ?: ui.choisi)
            Column(
                Modifier.clip(RoundedCornerShape(10.dp)).background(if (actif) C.panneau else C.creux)
                    .selectable(selected = actif, role = Role.RadioButton) { onTrajet(i) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(t.nom, style = Type.nom, color = if (actif) Color.White else C.encre, maxLines = 1)
                Text(
                    if (i == ui.enCours) "Recherche des stations" else "${duree(t.durationMin)}, ${t.distanceKm.roundToInt()} km",
                    style = Type.petit, color = if (actif) Color.White.copy(alpha = 0.85f) else C.discret, maxLines = 1,
                )
            }
        }
    }
}

/** Une étape de la feuille de route, accrochée au trait de la route. */
@Composable
private fun EtapeRoute(haut: Boolean, bas: Boolean, repere: @Composable () -> Unit, contenu: @Composable () -> Unit) {
    val route = C.bleu
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).drawBehind {
            val x = 13.dp.toPx()
            val y = 25.dp.toPx()
            if (haut) drawLine(route, Offset(x, 0f), Offset(x, y), 4.dp.toPx())
            if (bas) drawLine(route, Offset(x, y), Offset(x, size.height), 4.dp.toPx())
        }.padding(vertical = 12.dp),
    ) {
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { repere() }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(top = 1.dp)) { contenu() }
    }
}

@Composable
private fun Borne() {
    Box(Modifier.size(20.dp).clip(CircleShape).background(C.bleu), contentAlignment = Alignment.Center) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(C.surface))
    }
}

@Composable
private fun Arret(s: PlannedStop, moinsChere: Boolean) {
    val rs = s.station
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Entete(rs, moinsChere, detaillee = true)
        Text(
            if (s.essenceKm > 0) "Vous roulerez environ ${s.essenceKm.roundToInt()}\u00A0km à l'essence avant d'y arriver."
            else "Vous arriverez avec environ ${s.rangeLeftOnArrivalKm.roundToInt()}\u00A0km de GPL.",
            style = Type.corps, color = C.encre,
        )
        s.raison?.let { Text(it, style = Type.petit, color = C.discret) }
        Details(rs)
        s.backup?.let {
            Text(
                "En secours, plus tôt sur la route : ${it.nom}${if (it.commune.isNotEmpty()) " à ${it.commune}" else ""}, km ${it.kmAlong.roundToInt()}.",
                style = Type.petit, color = C.discret,
            )
        }
        Spacer(Modifier.height(6.dp))
        Contacts(rs)
        Spacer(Modifier.height(8.dp))
    }
}

/** Nom, commune, kilomètre et prix. */
@Composable
private fun Entete(rs: RouteStation, moinsChere: Boolean, detaillee: Boolean) {
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(rs.nom, style = Type.nom, color = C.encre, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                (if (rs.commune.isNotEmpty()) "${rs.commune}, " else "") + "km ${rs.kmAlong.roundToInt()}, ${rs.detour}",
                style = Type.petit, color = C.discret,
            )
            if (!detaillee) when (rs.auPassage?.etat) {
                Etat.OUVERTE -> Text("Ouverte à votre passage", style = Type.petit, color = C.vert)
                Etat.AUTOMATE -> Text("Guichet fermé à votre passage", style = Type.petit, color = C.orange)
                Etat.FERMEE -> Text("Fermée à votre passage", style = Type.petit, color = C.rouge)
                else -> Text("Horaires inconnus", style = Type.petit, color = C.discret)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            val rupture = rs.official?.gplRupture == true
            Text(
                if (rupture) "Rupture" else rs.prix ?: "Prix inconnu",
                style = if (rs.prix != null && !rupture) Type.prix else Type.petit,
                color = if (rupture) C.rouge else if (rs.prix != null) C.encre else C.discret,
            )
            if (moinsChere) Text("le moins cher", style = Type.petit, color = C.vert)
            else if (rs.prix != null && !rupture && !Reliability.prixRecent(rs.official, LocalDateTime.now())) {
                Text(rs.official?.gplUpdated?.let { ilYa(it) } ?: "date inconnue", style = Type.petit, color = C.orange)
            }
        }
    }
}

@Composable
private fun Details(rs: RouteStation) {
    val st = rs.official
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Fiabilite(rs)
        horairesAuPassage(rs)?.let {
            Text(it, style = Type.petit, color = when (rs.auPassage?.etat) {
                Etat.FERMEE -> C.rouge
                Etat.OUVERTE -> C.encre
                else -> C.orange
            })
        }
        if (st != null) {
            Text(
                "${nomPropre(st.adresse)}, ${st.cp} ${rs.commune}" + if (st.autoroute) ", sur l'autoroute" else "",
                style = Type.petit, color = C.discret,
            )
        }
    }
}

/** Pourquoi on peut, ou non, compter sur cette station. */
@Composable
private fun Fiabilite(rs: RouteStation) {
    val st = rs.official
    val (couleur, texte) = when {
        st == null -> C.discret to "Aucun prix déclaré à l'État : à vérifier avant d'y aller"
        st.gplRupture -> C.rouge to "Plus de GPL en ce moment, selon la station"
        else -> {
            val maj = st.gplUpdated?.let { "prix mis à jour ${ilYa(it)}" } ?: "date du prix inconnue"
            when {
                rs.score >= Reliability.RELIABLE -> C.vert to "Fiable, $maj"
                rs.score >= Reliability.ACCEPTABLE -> C.orange to "Assez fiable, $maj"
                else -> C.rouge to "Peu fiable, $maj"
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(couleur))
        Spacer(Modifier.width(7.dp))
        Text(texte, style = Type.petit, color = couleur)
    }
}

@Composable
private fun Contacts(rs: RouteStation) {
    val ctx = LocalContext.current
    val tel = rs.phone
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (tel != null) BoutonSecondaire("Appeler", Modifier.weight(1f), R.drawable.ic_phone) { Links.dial(ctx, tel) }
        BoutonSecondaire("Voir la fiche", Modifier.weight(1f), R.drawable.ic_place) { Links.placeCard(ctx, rs.lat, rs.lon, rs.nom) }
    }
}

@Composable
private fun LigneStation(rs: RouteStation, ouverte: Boolean, moinsChere: Boolean, onAller: () -> Unit, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(if (ouverte) C.fond else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .animateContentSize().padding(horizontal = 20.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Entete(rs, moinsChere, detaillee = ouverte)
        if (ouverte) {
            Details(rs)
            Spacer(Modifier.height(3.dp))
            BoutonSecondaire("Faire le plein ici plutôt", Modifier.fillMaxWidth(), R.drawable.ic_navigate, onAller)
            Contacts(rs)
        }
    }
    HorizontalDivider(color = C.trait, modifier = Modifier.padding(horizontal = 20.dp))
}
