package fr.gplroute.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/** Appli de navigation choisie dans les réglages. */
val LocalAppliNav = staticCompositionLocalOf { AppliNav.WAZE }

@Composable
fun App(vm: MainViewModel) {
    val ui = vm.ui
    val result = ui.result
    val params = ui.params
    BackHandler(enabled = result != null) { vm.clearResult() }
    BackHandler(enabled = vm.ecran != Ecran.ACCUEIL) {
        vm.ecran = if (vm.ecran == Ecran.A_PROPOS) Ecran.REGLAGES else Ecran.ACCUEIL
    }
    CompositionLocalProvider(LocalAppliNav provides vm.form.appli) {
        when {
            vm.ecran == Ecran.REGLAGES -> ReglagesScreen(vm)
            vm.ecran == Ecran.A_PROPOS -> AProposScreen { vm.ecran = Ecran.REGLAGES }
            result == null || params == null -> FormScreen(vm)
            else -> ResultScreen(result, params, ui, vm::choisirTrajet, onBack = vm::clearResult)
        }
    }
}
