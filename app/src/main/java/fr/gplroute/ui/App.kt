package fr.gplroute.ui

import androidx.activity.compose.BackHandler
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/** Appli de navigation utilisée, et celles qui sont installées. */
val LocalApplis = staticCompositionLocalOf<List<AppliNav>> { emptyList() }
val LocalAppliNav = staticCompositionLocalOf { AppliNav.WAZE }

@Composable
fun App(vm: MainViewModel) {
    val ui = vm.ui
    val result = ui.result
    val params = ui.params
    val ctx = LocalContext.current
    val guidage = vm.guidage
    // La permission de notification est demandée au premier départ, une seule fois, sans bloquer Waze.
    var cible by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.demarrer(ctx, cible) }
    var aConfirmer by remember { mutableStateOf(false) }
    val lancer = {
        val aDemander = Build.VERSION.SDK_INT >= 33 && !vm.notifDemandee &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (aDemander) {
            vm.notifDemandee = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else vm.demarrer(ctx, cible)
    }
    // Un trajet déjà commencé n'est jamais effacé sans demander.
    val demarrer: (String?) -> Unit = { cle ->
        cible = cle
        if (guidage != null) aConfirmer = true else lancer()
    }
    val reprendre = { vm.ecran = Ecran.EN_ROUTE }
    val applis = remember(vm.ecran, result) { Links.disponibles(ctx) }
    BackHandler(enabled = result != null) { vm.clearResult() }
    BackHandler(enabled = vm.ecran != Ecran.ACCUEIL) {
        vm.ecran = if (vm.ecran == Ecran.A_PROPOS) Ecran.REGLAGES else Ecran.ACCUEIL
    }
    CompositionLocalProvider(LocalAppliNav provides Links.effective(vm.form.appli, applis), LocalApplis provides applis) {
        when {
            vm.ecran == Ecran.REGLAGES -> ReglagesScreen(vm)
            vm.ecran == Ecran.EN_ROUTE && guidage != null -> EnRouteScreen(vm, guidage)
            vm.ecran == Ecran.A_PROPOS -> AProposScreen { vm.ecran = Ecran.REGLAGES }
            result == null || params == null -> FormScreen(vm)
            else -> ResultScreen(
                result, params, ui, guidage, vm::choisirTrajet, demarrer, reprendre,
                onAppli = { vm.updateForm(vm.form.copy(appli = it)) }, onBack = vm::clearResult,
            )
        }
        if (aConfirmer && guidage != null) {
            AlertDialog(
                onDismissRequest = { aConfirmer = false },
                title = { Text("Remplacer le trajet en cours ?") },
                text = { Text("Vous êtes en route vers ${guidage.actuelle.lieu}. Ce trajet sera effacé.") },
                confirmButton = { TextButton(onClick = { aConfirmer = false; lancer() }) { Text("Remplacer") } },
                dismissButton = { TextButton(onClick = { aConfirmer = false; reprendre() }) { Text("Reprendre l'ancien") } },
            )
        }
    }
}
