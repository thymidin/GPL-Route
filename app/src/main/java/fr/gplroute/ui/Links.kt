package fr.gplroute.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import fr.gplroute.model.LatLon
import java.util.Locale

object Links {
    private fun ll(lat: Double, lon: Double) = String.format(Locale.US, "%.6f,%.6f", lat, lon)

    fun page(ctx: Context, url: String) = open(ctx, url, "Aucun navigateur trouvé.")

    /** Liens compris par chaque appli pour aller à un point, du meilleur au secours. */
    private fun liens(appli: AppliNav, lat: Double, lon: Double): List<Intent> {
        val p = ll(lat, lon)
        return when (appli) {
            // Sans « navigate=yes », Waze ne fait que centrer la carte.
            AppliNav.WAZE -> listOf("https://waze.com/ul?ll=$p&navigate=yes", "waze://?ll=$p&navigate=yes")
            AppliNav.MAPS -> listOf("https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=$p", "google.navigation:q=$p")
            AppliNav.KITE -> listOf("geo:$p?q=$p")
            AppliNav.ROOLE -> listOf("geo:$p?q=$p", "google.navigation:q=$p")
        }.map {
            // Le lien vise l'appli elle-même : son site ne peut pas s'ouvrir à la place.
            Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(appli.paquet).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** Applis installées qui acceptent une destination. */
    fun disponibles(ctx: Context): List<AppliNav> = AppliNav.entries.filter { a ->
        liens(a, 46.0, 2.0).any { runCatching { ctx.packageManager.queryIntentActivities(it, 0).isNotEmpty() }.getOrDefault(false) }
    }

    /** L'appli voulue si elle est installée, sinon la première qui l'est. */
    fun effective(voulue: AppliNav, installees: List<AppliNav>): AppliNav =
        if (voulue in installees) voulue else installees.firstOrNull() ?: voulue

    /** Navigation vers un point. */
    fun naviguer(ctx: Context, appli: AppliNav, lat: Double, lon: Double) {
        for (lien in liens(appli, lat, lon)) {
            try {
                ctx.startActivity(lien)
                return
            } catch (e: ActivityNotFoundException) {
                // lien suivant
            }
        }
        Toast.makeText(ctx, "${appli.nom} n'est pas installé.", Toast.LENGTH_LONG).show()
    }

    /** Fiche du lieu dans l'appli de cartes (téléphone, avis…). */
    fun placeCard(ctx: Context, lat: Double, lon: Double, label: String) {
        val q = Uri.encode("${ll(lat, lon)}($label)")
        open(ctx, "geo:${ll(lat, lon)}?q=$q", "Aucune appli de cartes trouvée.")
    }

    fun dial(ctx: Context, phone: String) {
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.replace(" ", "")))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "Aucune appli téléphone.", Toast.LENGTH_SHORT).show()
        }
    }

    fun open(ctx: Context, url: String, errorMsg: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, errorMsg, Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("unused")
    fun latLon(p: LatLon) = ll(p.lat, p.lon)
}
