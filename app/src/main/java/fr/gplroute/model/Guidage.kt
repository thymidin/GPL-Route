package fr.gplroute.model

import org.json.JSONArray
import org.json.JSONObject

enum class TypeEtape { STATION, PASSAGE, ARRIVEE }

/** Un point vers lequel on se fait guider. */
data class PointGuidage(
    val type: TypeEtape,
    val cle: String,
    val nom: String,
    /** Commune, ou nom court affiché sur le panneau */
    val lieu: String,
    val lat: Double,
    val lon: Double,
    val km: Double,
    val extraKm: Double = 0.0,
    val prix: String? = null,
    val tel: String? = null,
    val horaires: String? = null,
    /** Fermée au moment prévu du passage */
    val fermee: Boolean = false,
) {
    fun json(): JSONObject = JSONObject()
        .put("type", type.name).put("cle", cle).put("nom", nom).put("lieu", lieu)
        .put("lat", lat).put("lon", lon).put("km", km).put("extra", extraKm)
        .put("prix", prix ?: "").put("tel", tel ?: "").put("horaires", horaires ?: "").put("fermee", if (fermee) "1" else "")

    companion object {
        fun de(o: JSONObject) = PointGuidage(
            type = TypeEtape.valueOf(o.getString("type")), cle = o.getString("cle"), nom = o.getString("nom"), lieu = o.getString("lieu"),
            lat = o.getDouble("lat"), lon = o.getDouble("lon"), km = o.getDouble("km"), extraKm = o.optDouble("extra", 0.0),
            prix = o.optString("prix").ifBlank { null }, tel = o.optString("tel").ifBlank { null },
            horaires = o.optString("horaires").ifBlank { null }, fermee = o.optString("fermee") == "1",
        )
    }
}

/** Trajet en cours : les étapes dans l'ordre, et les autres stations en cas de pompe en panne. */
data class Guidage(
    val etapes: List<PointGuidage>,
    val index: Int,
    val stations: List<PointGuidage>,
    val totalKm: Double,
    val pleinKm: Double,
    /** Autonomie GPL estimée au point [kmRepere] : départ, ou dernier plein */
    val autonomie: Double,
    val kmRepere: Double,
    val debut: Long,
) {
    val actuelle: PointGuidage get() = etapes[index.coerceIn(0, etapes.lastIndex)]
    val suivante: PointGuidage? get() = etapes.getOrNull(index + 1)
    val derniere: Boolean get() = index >= etapes.lastIndex

    /** Km de GPL restants en arrivant à [p]. */
    fun resteA(p: PointGuidage): Double = autonomie - (p.km - kmRepere) - p.extraKm / 2

    /** Étape terminée : on repart avec un plein si c'était une station. */
    fun avancer(): Guidage {
        val a = actuelle
        val g = copy(index = index + 1)
        return if (a.type == TypeEtape.STATION) g.copy(autonomie = pleinKm - a.extraKm / 2, kmRepere = a.km) else g
    }

    /** Stations encore joignables après une pompe en panne, de la plus proche à la plus loin. */
    fun secours(): List<PointGuidage> {
        val a = actuelle
        val reste = resteA(a) - a.extraKm / 2
        return stations.filter { it.cle != a.cle && it.km >= a.km - 0.5 && (it.km - a.km) + it.extraKm / 2 <= reste }
            .sortedWith(compareBy({ it.fermee }, { it.km })).take(4)
    }

    /** Stations suivantes, hors de portée au GPL : on les atteint à l'essence. */
    fun secoursEssence(): List<PointGuidage> =
        stations.filter { it.cle != actuelle.cle && it.km >= actuelle.km - 0.5 }.sortedBy { it.km }.take(3)

    /** Remplace l'arrêt en cours par [p] ; les arrêts prévus avant [p] deviennent inutiles. */
    fun remplacer(p: PointGuidage): Guidage {
        val suite = etapes.drop(index + 1).filter { it.type != TypeEtape.STATION || (it.km > p.km + 1 && it.cle != p.cle) }
        val (avant, apres) = suite.partition { it.type == TypeEtape.PASSAGE && it.km < p.km }
        return copy(
            etapes = etapes.take(index) + avant + p + apres, stations = stations.filter { it.cle != actuelle.cle },
            autonomie = autonomie - actuelle.extraKm, // détour fait pour rien
        )
    }

    /** Continue sans faire le plein ici. */
    fun ignorer(): Guidage = copy(index = index + 1, autonomie = autonomie - actuelle.extraKm)

    fun json(): String = JSONObject()
        .put("etapes", JSONArray().also { t -> etapes.forEach { e -> t.put(e.json()) } })
        .put("stations", JSONArray().also { t -> stations.forEach { e -> t.put(e.json()) } })
        .put("index", index).put("total", totalKm).put("plein", pleinKm)
        .put("autonomie", autonomie).put("repere", kmRepere).put("debut", "$debut").toString()

    companion object {
        fun de(texte: String?): Guidage? = runCatching {
            val o = JSONObject(texte ?: return null)
            fun liste(n: String): List<PointGuidage> {
                val t = o.getJSONArray(n)
                return (0 until t.length()).map { PointGuidage.de(t.getJSONObject(it)) }
            }
            Guidage(
                etapes = liste("etapes"), index = o.getDouble("index").toInt(), stations = liste("stations"),
                totalKm = o.getDouble("total"), pleinKm = o.getDouble("plein"),
                autonomie = o.getDouble("autonomie"), kmRepere = o.getDouble("repere"), debut = o.getString("debut").toLong(),
            ).takeIf { it.etapes.isNotEmpty() && it.index in it.etapes.indices }
        }.getOrNull()
    }
}
