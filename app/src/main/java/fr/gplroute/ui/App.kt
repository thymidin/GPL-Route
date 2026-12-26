package fr.gplroute.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

@Composable
fun App(vm: MainViewModel) {
    val ui = vm.ui
    val result = ui.result
    val params = ui.params
    BackHandler(enabled = result != null) { vm.clearResult() }
    if (result == null || params == null) {
        FormScreen(vm)
    } else {
        ResultScreen(result, params, ui.departLabel, ui.arriveeLabel, onBack = vm::clearResult)
    }
}
