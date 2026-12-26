package fr.gplroute.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import fr.gplroute.R
import fr.gplroute.data.Suggestion
import kotlin.math.roundToInt

private fun String.km(defaut: Int): Int = trim().replace(',', '.').toDoubleOrNull()?.roundToInt() ?: defaut

@Composable
fun FormScreen(vm: MainViewModel) {
    val f = vm.form
    val ui = vm.ui
    val focus = LocalFocusManager.current

    Column(Modifier.fillMaxSize().background(C.fond).imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            PanneauSaisie(vm)
            Suggestions(vm.departSuggestions) { vm.pickDepart(it); focus.clearFocus() }
            Suggestions(vm.arriveeSuggestions) { vm.pickArrivee(it); focus.clearFocus() }

            Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                ui.error?.let { Avis(it, C.rouge) }

                GplRestant(vm)

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Détour accepté pour un plein", style = Type.nom, color = C.encre)
                    Choix(
                        listOf(5, 10, 15, 20).map { it to "$it min" },
                        choisi = f.detour.km(10),
                    ) { vm.updateForm(vm.form.copy(detour = "$it")) }
                }

                Vehicule(vm)

                Text(
                    "Prix déclarés à l'État (prix-carburants.gouv.fr), vérifiés avec OpenStreetMap. " +
                        "Une pompe peut être en panne sans être signalée : appelez avant un arrêt indispensable.",
                    style = Type.petit, color = C.discret,
                )
            }
        }
        BarreLancement(ui) { focus.clearFocus(); vm.compute() }
    }
}

/** GPL restant : lu sur la jauge, ou calculé depuis le dernier plein. */
@Composable
private fun GplRestant(vm: MainViewModel) {
    val f = vm.form
    val focus = LocalFocusManager.current
    val plein = f.autonomiePlein
    val restant = f.autonomieRestante
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("GPL restant", style = Type.nom, color = C.encre)
        Choix(
            listOf(ModeGpl.JAUGE to "Jauge", ModeGpl.DERNIER_PLEIN to "Dernier plein"),
            choisi = f.mode,
        ) { focus.clearFocus(); vm.updateForm(vm.form.copy(mode = it)) }

        when (f.mode) {
            ModeGpl.JAUGE -> Column {
                val reserve = if (plein != null) ((f.margin.nombre() ?: 0.0) / plein).toFloat() else 0f
                JaugeGpl(f.niveau, reserve) { vm.updateForm(vm.form.copy(niveau = it)) }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("Vide", "1/2", "Plein").forEach { Text(it, style = Type.petit, color = C.discret) }
                }
            }
            ModeGpl.DERNIER_PLEIN -> Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChampNombre("Km roulés au GPL depuis", f.kmDepuisPlein, Modifier.weight(1f)) {
                    vm.updateForm(vm.form.copy(kmDepuisPlein = it))
                }
                BoutonSecondaire("Plein fait", Modifier.height(56.dp)) {
                    focus.clearFocus()
                    vm.updateForm(vm.form.copy(kmDepuisPlein = "0"))
                }
            }
        }

        Row(verticalAlignment = Alignment.Bottom) {
            Text(restant?.roundToInt()?.toString() ?: "?", style = Type.chiffre, color = C.encre)
            Text(" km environ", style = Type.panneau.copy(fontSize = 19.sp), color = C.encre, modifier = Modifier.padding(bottom = 5.dp))
            Spacer(Modifier.weight(1f))
            if (plein != null) {
                Text("sur ${plein.roundToInt()} par plein", style = Type.petit, color = C.discret, modifier = Modifier.padding(bottom = 8.dp))
            }
        }

        when (f.mode) {
            ModeGpl.JAUGE -> Avis(
                "Une jauge GPL est rarement précise.\nElle ne baisse pas régulièrement et peut indiquer vide alors qu'il reste du GPL. " +
                    "Pour un long trajet, «\u00A0Dernier plein\u00A0» est plus sûr.",
                C.orange,
            )
            ModeGpl.DERNIER_PLEIN -> Text(
                "Calculé avec ${f.reservoir} L et ${f.conso} L/100 km, à régler dans « Ma voiture ». Ne comptez pas les km roulés à l'essence.",
                style = Type.petit, color = C.discret,
            )
        }
    }
}

/** Départ et arrivée, sur un panneau directionnel d'autoroute. */
@Composable
private fun PanneauSaisie(vm: MainViewModel) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val f = vm.form
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) vm.useMyPosition()
    }
    val localiser = {
        val ok = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        focus.clearFocus()
        if (ok) vm.useMyPosition()
        else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    Column(
        Modifier.fillMaxWidth().background(C.panneau).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 20.dp)
    ) {
        Text("GPL Route", style = Type.panneau, color = Color.White, modifier = Modifier.padding(start = 2.dp, bottom = 12.dp))
        Row(
            Modifier.fillMaxWidth().border(2.dp, Color.White, RoundedCornerShape(12.dp)).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                ChampLieu("Départ", "Adresse ou ville", f.depart, vm::onDepartChange, ImeAction.Next) {
                    if (f.depart.isEmpty()) GlyphButton(R.drawable.ic_locate, "Partir de ma position", Color.White, onClick = localiser)
                    else GlyphButton(R.drawable.ic_clear, "Effacer le départ", Color.White.copy(alpha = 0.8f)) { vm.onDepartChange("") }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.35f), thickness = 1.dp)
                ChampLieu("Arrivée", "Adresse ou ville", f.arrivee, vm::onArriveeChange, ImeAction.Done) {
                    if (f.arrivee.isNotEmpty()) {
                        GlyphButton(R.drawable.ic_clear, "Effacer l'arrivée", Color.White.copy(alpha = 0.8f)) { vm.onArriveeChange("") }
                    }
                }
            }
            GlyphButton(R.drawable.ic_swap, "Inverser départ et arrivée", Color.White) { vm.swap() }
        }
    }
}

@Composable
private fun ChampLieu(
    libelle: String, indication: String, valeur: String, onChange: (String) -> Unit, action: ImeAction,
    bouton: @Composable () -> Unit,
) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 9.dp)) {
            Text(libelle, style = Type.petit, color = Color.White.copy(alpha = 0.8f))
            BasicTextField(
                value = valeur,
                onValueChange = onChange,
                singleLine = true,
                textStyle = Type.panneau.copy(color = Color.White, fontSize = 19.sp),
                cursorBrush = SolidColor(C.jaune),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = action),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = libelle },
                decorationBox = { champ ->
                    Box {
                        if (valeur.isEmpty()) {
                            Text(indication, style = Type.panneau.copy(fontSize = 19.sp), color = Color.White.copy(alpha = 0.55f), maxLines = 1)
                        }
                        champ()
                    }
                },
            )
        }
        bouton()
    }
}

@Composable
private fun Suggestions(liste: List<Suggestion>, onChoix: (Suggestion) -> Unit) {
    if (liste.isEmpty()) return
    Column(Modifier.fillMaxWidth().background(C.surface)) {
        liste.forEachIndexed { i, s ->
            if (i > 0) HorizontalDivider(color = C.trait, modifier = Modifier.padding(start = 54.dp))
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoix(s) }.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(R.drawable.ic_place, C.bleu)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(s.label, style = Type.nom, color = C.encre)
                    if (s.detail.isNotBlank()) Text(s.detail, style = Type.petit, color = C.discret)
                }
            }
        }
    }
}

/** Réglages qu'on ne change presque jamais : repliés par défaut. */
@Composable
private fun Vehicule(vm: MainViewModel) {
    var ouvert by rememberSaveable { mutableStateOf(false) }
    val f = vm.form
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { ouvert = !ouvert }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Ma voiture", style = Type.nom, color = C.encre)
                Text("${f.reservoir} L à ${f.conso} L/100 km, réserve de ${f.margin} km", style = Type.petit, color = C.discret)
            }
            Box(Modifier.rotate(if (ouvert) 180f else 0f)) {
                Glyph(R.drawable.ic_more, C.discret, description = if (ouvert) "Replier" else "Modifier")
            }
        }
        AnimatedVisibility(ouvert) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChampNombre("Réservoir GPL (L)", f.reservoir, Modifier.weight(1f)) { vm.updateForm(vm.form.copy(reservoir = it)) }
                    ChampNombre("Conso (L/100 km)", f.conso, Modifier.weight(1f), decimal = true) { vm.updateForm(vm.form.copy(conso = it)) }
                }
                ChampNombre("Réserve à garder (km)", f.margin, Modifier.fillMaxWidth()) { vm.updateForm(vm.form.copy(margin = it)) }
                Text(
                    "Réservoir : litres réellement utilisables, soit 80 % de sa taille. " +
                        "Conso : litres remis à la pompe, divisés par les km roulés, fois 100.",
                    style = Type.petit, color = C.discret,
                )
                OutlinedTextField(
                    value = f.orsKey,
                    onValueChange = { vm.updateForm(vm.form.copy(orsKey = it)) },
                    label = { Text("Clé OpenRouteService", style = Type.petit) },
                    supportingText = { Text("Facultative. Sans clé, un service d'itinéraire gratuit est utilisé.", style = Type.petit) },
                    singleLine = true,
                    textStyle = Type.corps,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ChampNombre(libelle: String, valeur: String, modifier: Modifier, decimal: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = valeur,
        onValueChange = { t -> onChange(t.filter { it.isDigit() || (decimal && it in ",.") }.take(4)) },
        label = { Text(libelle, style = Type.petit) },
        singleLine = true,
        textStyle = Type.corps,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

/** Bouton de lancement, remplacé par l'avancement pendant le calcul. */
@Composable
private fun BarreLancement(ui: UiState, onLancer: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.surface).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        if (!ui.busy) {
            BoutonPrincipal("Trouver où faire le plein", Modifier.fillMaxWidth(), onClick = onLancer)
        } else {
            Column(Modifier.fillMaxWidth().height(52.dp), verticalArrangement = Arrangement.Center) {
                Text(ui.step ?: "", style = Type.nom, color = C.encre)
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in 1..UiState.STEPS) {
                        Box(
                            Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                                .background(if (i <= ui.stepIndex) C.jaune else C.trait)
                        )
                    }
                }
            }
        }
    }
}
