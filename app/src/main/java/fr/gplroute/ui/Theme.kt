package fr.gplroute.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import fr.gplroute.R

/**
 * Identité visuelle : la signalisation routière française.
 * Bleu des panneaux d'autoroute pour le trajet, jaune « déviation » pour les arrêts GPL.
 */
@Immutable
data class Palette(
    val dark: Boolean,
    val fond: Color,
    val surface: Color,
    val creux: Color,
    val encre: Color,
    val discret: Color,
    val trait: Color,
    /** Bleu lisible en texte ou en tracé sur [surface] */
    val bleu: Color,
    val vert: Color,
    val orange: Color,
    val rouge: Color,
) {
    val panneau = Color(0xFF0B4A94)
    val panneauFonce = Color(0xFF083A76)
    val jaune = Color(0xFFFFC400)
    val surJaune = Color(0xFF1D1700)
}

private val Jour = Palette(
    dark = false,
    fond = Color(0xFFEDF1F5), surface = Color(0xFFFFFFFF), creux = Color(0xFFE3E9EF),
    encre = Color(0xFF14202C), discret = Color(0xFF55636F), trait = Color(0xFFD3DAE1),
    bleu = Color(0xFF0B4A94), vert = Color(0xFF08744A), orange = Color(0xFFA85600), rouge = Color(0xFFBC2419),
)

private val Nuit = Palette(
    dark = true,
    fond = Color(0xFF101820), surface = Color(0xFF18232D), creux = Color(0xFF22303C),
    encre = Color(0xFFE9EFF4), discret = Color(0xFF9FB0BF), trait = Color(0xFF2E3D4A),
    bleu = Color(0xFF7DB4F5), vert = Color(0xFF55CC95), orange = Color(0xFFF2A950), rouge = Color(0xFFFF8F82),
)

val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

/** Version étroite, réservée aux noms de lieux et aux chiffres, comme sur un panneau. */
val BarlowPanneau = FontFamily(
    Font(R.font.barlow_cond_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_cond_bold, FontWeight.Bold),
)

object Type {
    val chiffre = TextStyle(fontFamily = BarlowPanneau, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 46.sp)
    val panneau = TextStyle(fontFamily = BarlowPanneau, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp)
    val prix = TextStyle(fontFamily = BarlowPanneau, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp)
    val titre = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 27.sp)
    val nom = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val corps = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp)
    val bouton = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val petit = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp)
}

private val LocalPalette = staticCompositionLocalOf { Jour }

/** Couleurs du thème courant. */
val C: Palette
    @Composable get() = LocalPalette.current

@Composable
fun GplTheme(apparence: Apparence = Apparence.AUTO, content: @Composable () -> Unit) {
    val nuit = when (apparence) {
        Apparence.AUTO -> isSystemInDarkTheme()
        Apparence.JOUR -> false
        Apparence.NUIT -> true
    }
    val p = if (nuit) Nuit else Jour
    val scheme = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.bleu,
        onPrimary = if (p.dark) Color(0xFF06264D) else Color.White,
        background = p.fond, onBackground = p.encre,
        surface = p.surface, onSurface = p.encre,
        onSurfaceVariant = p.discret, outline = p.trait, error = p.rouge,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
