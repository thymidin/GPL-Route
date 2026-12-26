package fr.gplroute.domain

import fr.gplroute.model.LatLon
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val R = 6371.0
    private const val KM_PER_DEG_LAT = 110.574
    private const val KM_PER_DEG_LON_EQ = 111.320

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * R * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Garde un point tous les [minKm] environ (plus le dernier). */
    fun decimate(points: List<LatLon>, minKm: Double): List<LatLon> {
        if (points.size <= 2) return points
        val out = ArrayList<LatLon>()
        out.add(points.first())
        var last = points.first()
        for (i in 1 until points.size - 1) {
            val p = points[i]
            if (haversineKm(last.lat, last.lon, p.lat, p.lon) >= minKm) {
                out.add(p)
                last = p
            }
        }
        out.add(points.last())
        return out
    }

    /** [sud, ouest, nord, est] élargi de [padKm]. */
    fun bbox(points: List<LatLon>, padKm: Double): DoubleArray {
        var s = 90.0; var w = 180.0; var n = -90.0; var e = -180.0
        for (p in points) {
            if (p.lat < s) s = p.lat
            if (p.lat > n) n = p.lat
            if (p.lon < w) w = p.lon
            if (p.lon > e) e = p.lon
        }
        val padLat = padKm / KM_PER_DEG_LAT
        val padLon = padKm / (KM_PER_DEG_LON_EQ * cos(Math.toRadians((s + n) / 2)).coerceAtLeast(0.1))
        return doubleArrayOf(s - padLat, w - padLon, n + padLat, e + padLon)
    }

    /** Projette un point sur la polyligne : distance à la route et position le long de la route. */
    class Projector(private val pts: List<LatLon>) {
        private val cum = DoubleArray(pts.size)
        private val segLen = DoubleArray(maxOf(pts.size - 1, 0))
        val totalKm: Double

        init {
            for (i in 0 until pts.size - 1) {
                segLen[i] = haversineKm(pts[i].lat, pts[i].lon, pts[i + 1].lat, pts[i + 1].lon)
                cum[i + 1] = cum[i] + segLen[i]
            }
            totalKm = if (pts.isEmpty()) 0.0 else cum[pts.size - 1]
        }

        private fun segmentAt(km: Double): Int {
            if (pts.size < 2) return 0
            var lo = 0
            var hi = pts.size - 2
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (cum[mid] <= km) lo = mid else hi = mid - 1
            }
            return lo
        }

        /** Point de la route situé à [km] du départ. */
        fun pointAt(km: Double): LatLon {
            if (pts.size < 2) return pts.first()
            val i = segmentAt(km.coerceIn(0.0, totalKm))
            val len = segLen[i]
            val t = if (len <= 0.0) 0.0 else ((km - cum[i]) / len).coerceIn(0.0, 1.0)
            val a = pts[i]
            val b = pts[i + 1]
            return LatLon(a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon))
        }

        /** Cap de circulation (0–359°) sur la route à [km] du départ. */
        fun bearingAt(km: Double): Int {
            if (pts.size < 2) return 0
            var i = segmentAt(km.coerceIn(0.0, totalKm))
            while (i < pts.size - 2 && segLen[i] < 0.01) i++
            val a = pts[i]
            val b = pts[i + 1]
            val f1 = Math.toRadians(a.lat)
            val f2 = Math.toRadians(b.lat)
            val dl = Math.toRadians(b.lon - a.lon)
            val y = sin(dl) * cos(f2)
            val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl)
            val deg = Math.toDegrees(kotlin.math.atan2(y, x))
            return ((deg + 360.0) % 360.0).toInt()
        }

        /** @return Pair(distance à la route en km, km depuis le départ) */
        fun project(lat: Double, lon: Double): Pair<Double, Double> {
            val kx = KM_PER_DEG_LON_EQ * cos(Math.toRadians(lat))
            val ky = KM_PER_DEG_LAT
            var bestD = Double.MAX_VALUE
            var bestAlong = 0.0
            for (i in 0 until pts.size - 1) {
                val a = pts[i]
                val b = pts[i + 1]
                val ax = (a.lon - lon) * kx
                val ay = (a.lat - lat) * ky
                val bx = (b.lon - lon) * kx
                val by = (b.lat - lat) * ky
                val dx = bx - ax
                val dy = by - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val cx = ax + t * dx
                val cy = ay + t * dy
                val d = sqrt(cx * cx + cy * cy)
                if (d < bestD) {
                    bestD = d
                    bestAlong = cum[i] + t * segLen[i]
                }
            }
            return bestD to bestAlong
        }
    }
}
