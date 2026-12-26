package fr.gplroute.data

import android.content.Context
import android.location.Geocoder
import fr.gplroute.model.LatLon
import org.json.JSONArray
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

/** Adresse → coordonnées : « lat,lon » direct, sinon géocodeur Android, sinon Nominatim (OSM). */
data class Suggestion(val label: String, val detail: String, val point: LatLon)

object Geocoding {

    /** Jusqu'à 5 adresses françaises correspondant au texte saisi (Géoplateforme IGN). */
    fun suggest(query: String): List<Suggestion> {
        val q = query.trim()
        if (q.length < 3) return emptyList()
        val url = "https://data.geopf.fr/geocodage/search?limit=5&autocomplete=1&q=" + URLEncoder.encode(q, "UTF-8")
        val feats = org.json.JSONObject(Http.get(url)).optJSONArray("features") ?: return emptyList()
        val out = ArrayList<Suggestion>()
        for (i in 0 until feats.length()) {
            val f = feats.optJSONObject(i) ?: continue
            val p = f.optJSONObject("properties") ?: continue
            val c = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
            val label = p.optString("label")
            if (label.isBlank()) continue
            val detail = listOf(p.optString("context"), typeLabel(p.optString("type")))
                .filter { it.isNotBlank() }.joinToString(" · ")
            out += Suggestion(label, detail, LatLon(c.getDouble(1), c.getDouble(0)))
        }
        return out
    }

    private fun typeLabel(t: String) = when (t) {
        "housenumber" -> "adresse précise"
        "street" -> "rue"
        "locality" -> "lieu-dit"
        "municipality" -> "commune"
        else -> ""
    }

    private val LATLON = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$""")

    fun geocode(context: Context, query: String): LatLon {
        val q = query.trim()
        if (q.isEmpty()) throw IOException("Adresse vide")
        LATLON.matchEntire(q)?.let {
            return LatLon(it.groupValues[1].toDouble(), it.groupValues[2].toDouble())
        }
        // Géoplateforme IGN (Base Adresse Nationale), gratuite et sans clé
        try {
            val url = "https://data.geopf.fr/geocodage/search?limit=1&q=" + URLEncoder.encode(q, "UTF-8")
            val feats = org.json.JSONObject(Http.get(url)).optJSONArray("features")
            val f = feats?.optJSONObject(0)
            val score = f?.optJSONObject("properties")?.optDouble("score", 0.0) ?: 0.0
            val c = f?.optJSONObject("geometry")?.optJSONArray("coordinates")
            if (c != null && score >= 0.4) return LatLon(c.getDouble(1), c.getDouble(0))
        } catch (e: Exception) {
            // on tente les autres géocodeurs
        }
        if (Geocoder.isPresent()) {
            try {
                @Suppress("DEPRECATION")
                val res = Geocoder(context, Locale.FRANCE).getFromLocationName(q, 1)
                val a = res?.firstOrNull()
                if (a != null) return LatLon(a.latitude, a.longitude)
            } catch (e: Exception) {
                // on tente Nominatim
            }
        }
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=" +
            URLEncoder.encode(q, "UTF-8")
        val arr = JSONArray(Http.get(url, mapOf("Accept-Language" to "fr")))
        if (arr.length() == 0) {
            throw IOException("Adresse introuvable : « $q ». Précisez la ville, par exemple « $q, Lyon ».")
        }
        val o = arr.getJSONObject(0)
        return LatLon(o.getString("lat").toDouble(), o.getString("lon").toDouble())
    }
}
