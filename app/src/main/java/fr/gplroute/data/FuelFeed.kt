package fr.gplroute.data

import android.util.Xml
import fr.gplroute.model.DayHours
import fr.gplroute.model.Station
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.time.LocalDateTime
import java.util.zip.ZipInputStream
import kotlin.math.abs

/**
 * Flux instantané officiel « Prix des carburants » (Licence Ouverte Etalab).
 * Archive ZIP contenant un XML : <pdv> avec latitude/longitude ×100000,
 * <prix nom="GPLc" maj="…" valeur="…">, <rupture nom="GPLc" debut fin>, <horaires>, <services>.
 */
object FuelFeed {
    /** Flux avec types et dates de rupture (source actuelle du jeu v2), puis l'ancien flux en secours. */
    private val URLS = listOf(
        "https://donnees.roulez-eco.fr/opendata/instantane_ruptures",
        "https://donnees.roulez-eco.fr/opendata/instantane",
    )
    private const val MAX_AGE_MS = 30 * 60 * 1000L

    data class Result(val stations: List<Station>, val downloadedAt: Long, val stale: Boolean)

    fun load(cacheDir: File): Result {
        val file = File(cacheDir, "instantane.zip")
        var stale = false
        val tooOld = !file.exists() || System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS
        if (tooOld) {
            val tmp = File(cacheDir, "instantane.zip.part")
            try {
                downloadFirstWorking(tmp)
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            } catch (e: Exception) {
                tmp.delete()
                if (!file.exists()) throw e
                stale = true // on garde l'ancienne copie
            }
        }
        val stations = ZipInputStream(BufferedInputStream(FileInputStream(file))).use { zip ->
            var entry = zip.nextEntry
            while (entry != null && !entry.name.endsWith(".xml", ignoreCase = true)) {
                entry = zip.nextEntry
            }
            requireNotNull(entry) { "Fichier XML absent de l'archive officielle" }
            parse(zip)
        }
        return Result(stations, file.lastModified(), stale)
    }

    /** Télécharge la première source qui répond et qui contient bien un ZIP. */
    private fun downloadFirstWorking(dest: File) {
        var last: Exception? = null
        for (url in URLS) {
            try {
                Http.download(url, dest)
                val isZip = dest.inputStream().use { s ->
                    val h = ByteArray(2)
                    s.read(h) == 2 && h[0] == 'P'.code.toByte() && h[1] == 'K'.code.toByte()
                }
                if (isZip) return
                last = java.io.IOException("Réponse inattendue de $url (pas une archive ZIP)")
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: java.io.IOException("Prix officiels indisponibles")
    }

    private class MutableDay(val closed: Boolean) {
        val ranges = ArrayList<Pair<String, String>>()
    }

    private class Builder(
        val id: String,
        val lat: Double?,
        val lon: Double?,
        val cp: String,
        val autoroute: Boolean,
    ) {
        var adresse = ""
        var ville = ""
        var automate24 = false
        val hours = HashMap<Int, MutableDay>()
        val services = ArrayList<String>()
        var price: Double? = null
        var maj: LocalDateTime? = null
        var ruptureOpen = false
        var ruptureStart: LocalDateTime? = null
        /** Rupture « définitive » = la station ne vend pas (ou plus) de GPL */
        var ruptureDefinitive = false

        fun build(): Station? {
            val la = lat ?: return null
            val lo = lon ?: return null
            // Station sans prix GPL déclaré, ou GPL arrêté définitivement : elle n'en vend pas.
            if (price == null || ruptureDefinitive) return null
            // Une rupture est ignorée si un prix a été déclaré après son début.
            val m = maj
            val rs = ruptureStart
            val rupture = ruptureOpen && (m == null || rs == null || !m.isAfter(rs))
            return Station(
                id = id, lat = la, lon = lo, cp = cp, ville = ville, adresse = adresse,
                autoroute = autoroute, gplPrice = price, gplUpdated = maj, gplRupture = rupture,
                automate24 = automate24,
                hours = hours.mapValues { DayHours(it.value.closed, it.value.ranges.toList()) },
                services = services.toList(),
            )
        }
    }

    fun parse(input: InputStream): List<Station> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null) // encodage lu dans l'en-tête XML (ISO-8859-1)
        val out = ArrayList<Station>(2000)
        var b: Builder? = null
        var day: Int? = null
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "pdv" -> {
                        b = Builder(
                            id = p.attr("id"),
                            lat = coord(p.attr("latitude")),
                            lon = coord(p.attr("longitude")),
                            cp = p.attr("cp"),
                            autoroute = p.attr("pop") == "A",
                        )
                        day = null
                    }
                    "adresse" -> { val t = p.nextText().trim(); b?.adresse = t }
                    "ville" -> { val t = p.nextText().trim(); b?.ville = t }
                    "horaires" -> b?.automate24 = p.attr("automate-24-24") == "1"
                    "jour" -> {
                        val id = p.attr("id").toIntOrNull()
                        day = id
                        if (id != null) b?.hours?.put(id, MutableDay(p.attr("ferme") == "1"))
                    }
                    "horaire" -> {
                        val d = day
                        if (d != null) {
                            b?.hours?.get(d)?.ranges?.add(
                                hhmm(p.attr("ouverture")) to hhmm(p.attr("fermeture"))
                            )
                        }
                    }
                    "service" -> { val t = p.nextText().trim(); b?.services?.add(t) }
                    "prix" -> if (isGpl(p)) {
                        b?.price = price(p.attr("valeur"))
                        b?.maj = date(p.attr("maj"))
                    }
                    "rupture" -> if (isGpl(p)) {
                        val type = p.attr("type").lowercase()
                        val fin = date(p.attr("fin"))
                        if (type.startsWith("d")) {
                            // « definitive » / « définitive »
                            b?.ruptureDefinitive = true
                        } else if (fin == null || fin.isAfter(LocalDateTime.now())) {
                            // rupture temporaire en cours
                            b?.ruptureOpen = true
                            b?.ruptureStart = date(p.attr("debut"))
                        }
                    }
                }
            } else if (ev == XmlPullParser.END_TAG && p.name == "pdv") {
                b?.build()?.let { out.add(it) }
                b = null
            }
            ev = p.next()
        }
        return out
    }

    private fun XmlPullParser.attr(name: String): String = getAttributeValue(null, name) ?: ""

    private fun isGpl(p: XmlPullParser): Boolean {
        val nom = p.attr("nom")
        return nom.equals("GPLc", ignoreCase = true) || (nom.isEmpty() && p.attr("id") == "4")
    }

    /** Coordonnées fournies ×100000 (PTV_GEODECIMAL) ; tolère aussi des degrés décimaux. */
    private fun coord(s: String): Double? {
        val v = s.trim().toDoubleOrNull() ?: return null
        return if (abs(v) > 1000) v / 100000.0 else v
    }

    /** Prix en euros, ou en millièmes d'euro selon les versions du flux. */
    private fun price(s: String): Double? {
        val v = s.trim().toDoubleOrNull() ?: return null
        return if (v > 20) v / 1000.0 else v
    }

    private fun date(s: String): LocalDateTime? {
        val t = s.trim()
        if (t.isEmpty()) return null
        return runCatching { LocalDateTime.parse(t.replace(' ', 'T')) }.getOrNull()
    }

    private fun hhmm(s: String): String = s.trim().replace('.', ':')
}
