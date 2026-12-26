package fr.gplroute.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import fr.gplroute.model.LatLon
import fr.gplroute.model.PlanResult
import java.net.URLEncoder
import java.util.Locale

object Links {
    private fun ll(lat: Double, lon: Double) = String.format(Locale.US, "%.6f,%.6f", lat, lon)

    /** Waze n'accepte qu'une destination par lien. */
    fun waze(ctx: Context, lat: Double, lon: Double) =
        open(ctx, "https://waze.com/ul?ll=${ll(lat, lon)}&navigate=yes", "Waze n'est pas installé.")

    /** Google Maps : trajet avec les arrêts GPL (3 arrêts maximum, limite prudente sur mobile). */
    fun googleMapsTrip(ctx: Context, r: PlanResult) {
        val wps = r.stops.take(3).joinToString("|") { ll(it.station.lat, it.station.lon) }
        val url = buildString {
            append("https://www.google.com/maps/dir/?api=1&travelmode=driving")
            append("&origin=").append(ll(r.origin.lat, r.origin.lon))
            append("&destination=").append(ll(r.destination.lat, r.destination.lon))
            if (wps.isNotEmpty()) append("&waypoints=").append(URLEncoder.encode(wps, "UTF-8"))
        }
        open(ctx, url, "Impossible d'ouvrir Google Maps.")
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
