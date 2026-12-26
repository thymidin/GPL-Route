package fr.gplroute.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import fr.gplroute.R
import kotlin.math.roundToInt

private const val DEPOT = "https://github.com/thymidin/GPL-Route"

/** Écran secondaire : bandeau bleu avec retour, puis contenu défilant. */
@Composable
private fun EcranSecondaire(titre: String, onBack: () -> Unit, contenu: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(C.fond).imePadding()) {
        Row(
            Modifier.fillMaxWidth().background(C.panneau).statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphButton(R.drawable.ic_back, "Retour", Color.White, onClick = onBack)
            Text(titre, style = Type.panneau, color = Color.White, modifier = Modifier.padding(start = 4.dp))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(30.dp),
        ) { contenu() }
    }
}

@Composable
private fun Groupe(titre: String, contenu: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(titre, style = Type.titre, color = C.encre)
        contenu()
    }
}

@Composable
private fun Note(texte: String) = Text(texte, style = Type.petit, color = C.discret)

@Composable
fun ReglagesScreen(vm: MainViewModel) {
    val f = vm.form
    EcranSecondaire("Réglages", { vm.ecran = Ecran.ACCUEIL }) {
        Groupe("Ma voiture") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChampNombre("Réservoir GPL (L)", f.reservoir, Modifier.weight(1f)) { vm.updateForm(vm.form.copy(reservoir = it)) }
                ChampNombre("Conso (L/100 km)", f.conso, Modifier.weight(1f), decimal = true) { vm.updateForm(vm.form.copy(conso = it)) }
            }
            ChampNombre("Réserve à garder (km)", f.margin, Modifier.fillMaxWidth()) { vm.updateForm(vm.form.copy(margin = it)) }
            f.autonomiePlein?.let { Text("Un plein permet de rouler ${it.roundToInt()} km.", style = Type.corps, color = C.encre) }
            Note(
                "Réservoir : litres réellement utilisables, soit 80 % de sa taille. " +
                    "Conso : litres remis à la pompe, divisés par les km roulés, fois 100."
            )
        }
        Groupe("Navigation") {
            Choix(AppliNav.entries.map { it to it.nom }, f.appli) { vm.updateForm(vm.form.copy(appli = it)) }
            Interrupteur(
                "Éviter les autoroutes",
                "Affiche d'abord le trajet sans autoroute. Réglez aussi cette option dans ${f.appli.nom}.",
                f.eviterAutoroutes,
            ) { vm.updateForm(vm.form.copy(eviterAutoroutes = it)) }
        }
        Groupe("Stations") {
            Interrupteur(
                "Montrer aussi les stations sans prix",
                "Connues d'OpenStreetMap mais sans prix GPL déclaré à l'État : beaucoup n'en vendent pas ou plus.",
                f.sansPrix,
            ) { vm.updateForm(vm.form.copy(sansPrix = it)) }
        }
        Groupe("Apparence") {
            Choix(Apparence.entries.map { it to it.nom }, f.apparence) { vm.updateForm(vm.form.copy(apparence = it)) }
        }
        Groupe("Service d'itinéraire") {
            OutlinedTextField(
                value = f.orsKey,
                onValueChange = { vm.updateForm(vm.form.copy(orsKey = it)) },
                label = { Text("Clé OpenRouteService (facultative)", style = Type.petit) },
                singleLine = true,
                textStyle = Type.corps,
                modifier = Modifier.fillMaxWidth(),
            )
            Note("Laissez vide pour utiliser le service gratuit OSRM.")
        }
        Lignes(listOf("À propos de GPL Route" to { vm.ecran = Ecran.A_PROPOS }))
    }
}

@Composable
private fun Interrupteur(titre: String, note: String, actif: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!actif) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(titre, style = Type.nom, color = C.encre)
            Note(note)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = actif, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = C.bleu, checkedThumbColor = C.surface),
        )
    }
}

/** Liste de lignes à toucher. */
@Composable
private fun Lignes(lignes: List<Pair<String, () -> Unit>>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface)) {
        lignes.forEachIndexed { i, (texte, action) ->
            if (i > 0) HorizontalDivider(color = C.trait, modifier = Modifier.padding(start = 16.dp))
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = action).padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(texte, style = Type.nom, color = C.encre, modifier = Modifier.weight(1f))
                Glyph(R.drawable.ic_open, C.discret)
            }
        }
    }
}

@Composable
fun AProposScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    EcranSecondaire("À propos", onBack) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(76.dp).clip(RoundedCornerShape(18.dp)).background(C.panneau), contentAlignment = Alignment.Center) {
                Glyph(R.drawable.ic_launcher_fg, Color.Unspecified, 108.dp)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text("GPL Route", style = Type.panneau, color = C.encre)
                Text("Version $version bêta", style = Type.corps, color = C.discret)
                Text("par thymidin", style = Type.petit, color = C.discret)
            }
        }
        Text(
            "Trouve où faire le plein de GPL sur votre trajet, en France, et vous y conduit avec votre appli de navigation.",
            style = Type.corps, color = C.encre,
        )
        Lignes(
            listOf(
                "Nouvelles versions" to { Links.page(ctx, "$DEPOT/releases/latest") },
                "Signaler un problème" to { Links.page(ctx, "$DEPOT/issues/new") },
                "Code source" to { Links.page(ctx, DEPOT) },
            )
        )
        Groupe("Fiabilité") {
            Note(
                "Prix, horaires et ruptures sont déclarés par les stations. Une pompe peut être en panne sans être signalée : " +
                    "appelez avant un arrêt indispensable. L'autonomie affichée est une estimation."
            )
        }
        Groupe("Vie privée") {
            Note(
                "Pas de compte, pas de publicité, pas de suivi. Vos réglages restent sur ce téléphone. " +
                    "Pour calculer un trajet, les adresses et positions saisies sont envoyées aux services ci-dessous " +
                    "et, si l'IGN ne trouve pas une adresse, au service de recherche d'Android."
            )
        }
        Groupe("Sources") {
            Note(
                "Prix : prix-carburants.gouv.fr, Licence Ouverte.\n" +
                    "Stations et recherche d'adresses : © contributeurs OpenStreetMap, licence ODbL.\n" +
                    "Carte, adresses et trajets sans autoroute : © IGN, Géoplateforme.\n" +
                    "Itinéraires : OSRM (FOSSGIS), ou OpenRouteService avec une clé.\n" +
                    "Police Barlow, licence OFL. Carte affichée avec osmdroid, licence Apache 2.0."
            )
            Note("GPL Route n'est lié ni à Waze, ni à Google, ni à ces services.")
        }
    }
}
