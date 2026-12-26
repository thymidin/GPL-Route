package fr.gplroute.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import fr.gplroute.R
import fr.gplroute.domain.Reliability
import fr.gplroute.model.LatLon
import fr.gplroute.model.PlanResult
import fr.gplroute.domain.Geo
import fr.gplroute.model.Route
import fr.gplroute.model.RouteStation
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/** Plan IGN (Géoplateforme) : fond de carte public français, gratuit et sans clé. */
private val PLAN_IGN = object : OnlineTileSourceBase(
    "PlanIGNV2", 3, 19, 256, ".png", arrayOf("https://data.geopf.fr/wmts"), "© IGN",
) {
    override fun getTileURLString(pMapTileIndex: Long): String =
        baseUrl + "?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=GEOGRAPHICALGRIDSYSTEMS.PLANIGNV2" +
            "&STYLE=normal&FORMAT=image/png&TILEMATRIXSET=PM" +
            "&TILEMATRIX=" + MapTileIndex.getZoom(pMapTileIndex) +
            "&TILEROW=" + MapTileIndex.getY(pMapTileIndex) +
            "&TILECOL=" + MapTileIndex.getX(pMapTileIndex)
}

/** Fond adouci pour laisser ressortir le trajet ; inversé et assombri la nuit. */
private fun filtreFond(nuit: Boolean): ColorMatrixColorFilter {
    val m = ColorMatrix().apply { setSaturation(if (nuit) 0.15f else 0.45f) }
    if (nuit) {
        val k = -0.78f
        m.postConcat(
            ColorMatrix(
                floatArrayOf(
                    k, 0f, 0f, 0f, 212f,
                    0f, k, 0f, 0f, 220f,
                    0f, 0f, k, 0f, 230f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
        )
    }
    return ColorMatrixColorFilter(m)
}

private class MapMemo {
    var cadre: PlanResult? = null
    var centre: String? = null
}

@Composable
fun RouteMap(
    result: PlanResult, trajets: List<Route>, choisi: Int, selection: String?,
    onSelect: (RouteStation) -> Unit, onTrajet: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val c = C
    val memo = remember { MapMemo() }
    val traces = remember(trajets) { trajets.map { t -> Geo.decimate(t.points, 0.3).map { GeoPoint(it.lat, it.lon) } } }
    val map = remember {
        MapView(ctx).apply {
            setTileSource(PLAN_IGN)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            // Sans ça, les noms de villes sont minuscules sur un écran dense.
            tilesScaleFactor = (resources.displayMetrics.density * 0.62f).coerceAtLeast(1f)
            setMinZoomLevel(4.0)
        }
    }
    DisposableEffect(Unit) {
        map.onResume()
        onDispose {
            map.onPause()
            map.onDetach()
        }
    }
    AndroidView(
        factory = { map },
        modifier = modifier,
        update = { m ->
            val pins = Pins(ctx)
            m.overlayManager.tilesOverlay.setColorFilter(filtreFond(c.dark))
            m.overlays.clear()

            val pts = result.displayPoints.map { GeoPoint(it.lat, it.lon) }
            val d = ctx.resources.displayMetrics.density
            // Les autres trajets, en gris : on les touche pour les choisir.
            traces.forEachIndexed { i, trace ->
                if (i != choisi) for ((couleur, largeur) in listOf(c.surface.toArgb() to 8f, c.discret.toArgb() to 4f)) {
                    m.overlays.add(
                        Polyline(m).apply {
                            setPoints(trace)
                            outlinePaint.color = couleur
                            outlinePaint.strokeWidth = largeur * d
                            outlinePaint.strokeCap = Paint.Cap.ROUND
                            outlinePaint.strokeJoin = Paint.Join.ROUND
                            setOnClickListener { _, _, _ -> onTrajet(i); true }
                        }
                    )
                }
            }
            for ((couleur, largeur) in listOf(c.surface.toArgb() to 9f, (if (c.dark) c.bleu else c.panneau).toArgb() to 5f)) {
                m.overlays.add(
                    Polyline(m).apply {
                        setPoints(pts)
                        outlinePaint.color = couleur
                        outlinePaint.strokeWidth = largeur * d
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                        outlinePaint.strokeJoin = Paint.Join.ROUND
                        setOnClickListener { _, _, _ -> false }
                    }
                )
            }

            fun poser(p: LatLon, image: BitmapDrawable, clic: (() -> Unit)?) {
                m.overlays.add(
                    Marker(m).apply {
                        position = GeoPoint(p.lat, p.lon)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = image
                        setInfoWindow(null)
                        setOnMarkerClickListener { _, _ -> clic?.invoke(); clic != null }
                    }
                )
            }

            poser(result.origin, pins.borne(c.panneau.toArgb()), null)
            poser(result.destination, pins.borne(c.panneau.toArgb()), null)

            // Les autres stations d'abord, les arrêts conseillés par-dessus.
            val arrets = result.stops.map { it.station.cle }
            for (rs in result.stations.filter { it.cle !in arrets }.sortedBy { it.cle == selection }) {
                val couleur = when {
                    rs.official == null || rs.official.gplRupture -> 0xFF7A8794.toInt()
                    rs.score >= Reliability.RELIABLE -> 0xFF08744A.toInt()
                    else -> 0xFFC46A00.toInt()
                }
                poser(LatLon(rs.lat, rs.lon), pins.point(couleur, rs.cle == selection)) { onSelect(rs) }
            }
            result.stops.forEachIndexed { i, s ->
                poser(LatLon(s.station.lat, s.station.lon), pins.arret(i + 1, s.station.prix, c.panneau.toArgb(), c.jaune.toArgb())) {
                    onSelect(s.station)
                }
            }

            if (memo.cadre !== result && pts.size >= 2) {
                memo.cadre = result
                val boite = BoundingBox.fromGeoPoints(traces.flatten().ifEmpty { pts })
                val marge = (38 * d).toInt()
                if (m.isLayoutOccurred) m.zoomToBoundingBox(boite, false, marge)
                else m.addOnFirstLayoutListener { _, _, _, _, _ -> m.zoomToBoundingBox(boite, false, marge) }
            } else if (selection != null && selection != memo.centre) {
                result.stations.firstOrNull { it.cle == selection }?.let {
                    m.controller.animateTo(GeoPoint(it.lat, it.lon), maxOf(m.zoomLevelDouble, 11.0), 500L)
                }
            }
            memo.centre = selection
            m.invalidate()
        },
    )
}

/** Dessine les repères de la carte. */
private class Pins(private val ctx: Context) {
    private val d = ctx.resources.displayMetrics.density
    private val police: Typeface = ResourcesCompat.getFont(ctx, R.font.barlow_cond_bold) ?: Typeface.DEFAULT_BOLD
    private fun plein(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }

    private fun image(w: Float, h: Float, dessin: (Canvas) -> Unit): BitmapDrawable {
        val b = Bitmap.createBitmap((w * d).toInt(), (h * d).toInt(), Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        cv.scale(d, d)
        dessin(cv)
        return BitmapDrawable(ctx.resources, b)
    }

    /** Départ ou arrivée. */
    fun borne(bleu: Int) = image(24f, 24f) {
        it.drawCircle(12f, 12f, 11f, plein(0xFFFFFFFF.toInt()))
        it.drawCircle(12f, 12f, 9f, plein(bleu))
        it.drawCircle(12f, 12f, 4f, plein(0xFFFFFFFF.toInt()))
    }

    /** Station non retenue : simple point, entouré d'une grande zone de toucher. */
    fun point(couleur: Int, choisi: Boolean) = image(32f, 32f) {
        val r = if (choisi) 13f else 7.5f
        it.drawCircle(16f, 16f, r, plein(0xFFFFFFFF.toInt()))
        it.drawCircle(16f, 16f, r - 2f, plein(couleur))
    }

    /** Arrêt conseillé : étiquette jaune avec le numéro et le prix. */
    fun arret(numero: Int, prix: String?, bleu: Int, jaune: Int): BitmapDrawable {
        val noir = 0xFF1D1700.toInt()
        val texte = plein(noir).apply { typeface = police; textSize = 16f }
        val tp = prix ?: ""
        val lp = if (tp.isEmpty()) 0f else texte.measureText(tp) + 9f
        val w = 34f + lp
        return image(w, 34f) {
            it.drawRoundRect(RectF(0f, 0f, w, 34f), 17f, 17f, plein(0xFFFFFFFF.toInt()))
            it.drawRoundRect(RectF(2f, 2f, w - 2f, 32f), 15f, 15f, plein(jaune))
            it.drawCircle(17f, 17f, 11.5f, plein(bleu))
            val n = plein(0xFFFFFFFF.toInt()).apply { typeface = police; textSize = 16f; textAlign = Paint.Align.CENTER }
            it.drawText("$numero", 17f, 22.6f, n)
            if (tp.isNotEmpty()) it.drawText(tp, 32.5f, 22.6f, texte)
        }
    }
}
