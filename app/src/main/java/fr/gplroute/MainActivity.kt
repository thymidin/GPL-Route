package fr.gplroute

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import fr.gplroute.ui.App
import fr.gplroute.ui.GplTheme
import fr.gplroute.ui.MainViewModel
import fr.gplroute.ui.Notif
import org.osmdroid.config.Configuration
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().apply {
            userAgentValue = packageName // exigé par la politique des tuiles OSM
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        // L'en-tête est toujours bleu : icônes de la barre d'état en blanc.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            GplTheme(vm.form.apparence) {
                Surface(Modifier.fillMaxSize()) {
                    App(vm)
                }
            }
        }
        traiter(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        traiter(intent)
    }

    /** Appui sur la notification du trajet. L'action est effacée pour ne servir qu'une fois. */
    private fun traiter(i: Intent?) {
        val action = i?.action ?: return
        if (action != Notif.ACTION_SUIVANT && action != Notif.ACTION_OUVRIR) return
        vm.depuisNotification(this, action, i.getIntExtra(Notif.EXTRA_INDEX, -1))
        i.setAction(null)
    }
}
