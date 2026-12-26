package fr.gplroute.ui

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import fr.gplroute.MainActivity
import fr.gplroute.R
import fr.gplroute.model.Guidage
import fr.gplroute.model.TypeEtape
import kotlin.math.roundToInt

/** Notification du trajet en cours : passe à l'étape suivante sans chercher l'appli. */
object Notif {
    const val ACTION_SUIVANT = "fr.gplroute.SUIVANT"
    const val ACTION_OUVRIR = "fr.gplroute.OUVRIR"
    const val EXTRA_INDEX = "index"
    private const val CANAL = "trajet"
    private const val ID = 1

    private fun intent(ctx: Context, action: String, index: Int, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).setAction(action).putExtra(EXTRA_INDEX, index)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    @SuppressLint("MissingPermission")
    fun afficher(ctx: Context, g: Guidage) {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(
            NotificationChannel(CANAL, "Trajet en cours", NotificationManager.IMPORTANCE_LOW)
        )
        val a = g.actuelle
        val texte = when (a.type) {
            TypeEtape.STATION -> listOfNotNull(a.nom, a.prix, "km ${a.km.roundToInt()}").joinToString(", ")
            TypeEtape.PASSAGE -> "Ville de passage, km ${a.km.roundToInt()}"
            TypeEtape.ARRIVEE -> "Dernière étape"
        }
        val b = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_navigate)
            .setColor(0xFF0B4A94.toInt())
            .setContentTitle("En route vers ${a.lieu}")
            .setContentText(texte)
            .setContentIntent(intent(ctx, ACTION_OUVRIR, g.index, 1))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
        g.suivante?.let { s ->
            val action = if (a.type == TypeEtape.STATION) "Plein fait, vers ${s.lieu}" else "Continuer vers ${s.lieu}"
            b.addAction(R.drawable.ic_navigate, action, intent(ctx, ACTION_SUIVANT, g.index, 2))
        }
        if (a.type == TypeEtape.STATION) b.addAction(R.drawable.ic_warning, "Pas de GPL ici", intent(ctx, ACTION_OUVRIR, g.index, 1))
        runCatching { nm.notify(ID, b.build()) }
    }

    fun retirer(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID)
}
