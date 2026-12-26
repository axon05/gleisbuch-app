package io.github.axon05.gleisbuch.app.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.axon05.gleisbuch.app.R

/** Die wählbaren Designs. Der Name wird gespeichert, also Einträge nie umbenennen, nur neue anhängen. */
enum class ThemeChoice { NACHTGLEIS, MORGENROT, TAGESLICHT, SAISONAL, MATERIAL_YOU, SCHLICHT, PRIDE, FUEHRERSTAND, NACHTZUG, SALONWAGEN, KIRSCHBLUETE, SIGNAL, TRANS }

/** Alle Farben eines Designs. Wenige benannte Rollen, aus denen das ColorScheme gebaut wird. */
data class Palette(
    val dark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val line: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val highlight: Color,
    /** Der Netzplan hinter allem: Jedes Design hat seinen eigenen. */
    val motif: Motif = Motif.CITY,
    /** Zwei weitere Linienfarben für den Netzplan, passend zu [accent] und [highlight]. */
    val more: List<Color> = listOf(onAccentSoft, androidx.compose.ui.graphics.lerp(accent, highlight, 0.5f)),
) {
    /** Die vier Linien des Netzplans; die erste ist immer die Akzentfarbe, wie Knöpfe und "deine" Fahrt. */
    val lines: List<Color> get() = listOf(accent, highlight) + more

    /** Farben entlang einer Strecke, Halt für Halt. Bei Pride und Trans die Flagge in ihrer Reihenfolge, danach von vorn. */
    val rail: List<Color> get() = when (motif) {
        Motif.PRIDE -> PrideColors
        // Ohne den letzten Streifen: Er ist zugleich der erste der nächsten Runde, sonst stünde Blau doppelt.
        Motif.TRANS -> TransColors.dropLast(1)
        else -> lines
    }
}

// Jedes Design ist ein Netzplan mit eigenem Grund und vier Linien, die man auf einen Blick auseinanderhält.

// Nachtgleis: der Stadtplan bei Nacht, die eigene Linie in Signalgrün. Das einzige grüne Signal, auf das man sich verlassen kann.
val Nachtgleis = Palette(
    dark = true,
    canvas = Color(0xFF080B0C), surface = Color(0xFF111617), surfaceHigh = Color(0xFF192021), surfaceHighest = Color(0xFF222B2C),
    line = Color(0xFF283233), ink = Color(0xFFF2F6F5), muted = Color(0xFF97A5A3), accent = Color(0xFF4BE38F), onAccent = Color(0xFF00210F),
    accentSoft = Color(0xFF123322), onAccentSoft = Color(0xFFB4F5D2), highlight = Color(0xFFFFC94D), motif = Motif.CITY,
    more = listOf(Color(0xFF56AFFF), Color(0xFFC08CFF)),
)

// Morgenrot: Die Linien steigen aus dem Orange nach oben, wie der erste Zug um 5:12. Falls er fährt.
val Morgenrot = Palette(
    dark = true,
    canvas = Color(0xFF140B12), surface = Color(0xFF1F131C), surfaceHigh = Color(0xFF2A1B26), surfaceHighest = Color(0xFF362431),
    line = Color(0xFF3F2B3A), ink = Color(0xFFFDF2EE), muted = Color(0xFFBCA2AC), accent = Color(0xFFFF8148), onAccent = Color(0xFF2E0E00),
    accentSoft = Color(0xFF44200F), onAccentSoft = Color(0xFFFFD9C4), highlight = Color(0xFFFFD05C), motif = Motif.RISE,
    more = listOf(Color(0xFFFF5F8A), Color(0xFF8F9BFF)),
)

// Tageslicht: der gedruckte Netzplan im Schaukasten, mit satten Linien auf Papier.
val Tageslicht = Palette(
    dark = false,
    canvas = Color(0xFFF3F6F2), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFEBF0EB), surfaceHighest = Color(0xFFE0E8E1),
    line = Color(0xFFD3DDD5), ink = Color(0xFF0E1A16), muted = Color(0xFF52655D), accent = Color(0xFF0E7A4E), onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFCDEFDD), onAccentSoft = Color(0xFF00341F), highlight = Color(0xFF9A6200), motif = Motif.PRINT,
    more = listOf(Color(0xFF0B62C4), Color(0xFFC2352B)),
)

private fun Palette.toColorScheme(): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent, onPrimary = onAccent, primaryContainer = accentSoft, onPrimaryContainer = onAccentSoft,
        secondary = muted, onSecondary = canvas, secondaryContainer = surfaceHighest, onSecondaryContainer = ink,
        tertiary = highlight, onTertiary = canvas,
        background = canvas, onBackground = ink, surface = canvas, onSurface = ink,
        surfaceVariant = surfaceHigh, onSurfaceVariant = muted,
        surfaceContainerLowest = canvas, surfaceContainerLow = surface, surfaceContainer = surface,
        surfaceContainerHigh = surfaceHigh, surfaceContainerHighest = surfaceHighest,
        outline = muted.copy(alpha = 0.5f), outlineVariant = line,
    )
}

// Schlicht: Grau, Schwarz, Weiß. Für alle, denen ein Fahrplan aus Zahlen reicht. Hell oder dunkel wie das System.
val SchlichtDunkel = Palette(
    dark = true,
    canvas = Color(0xFF0E0E0F), surface = Color(0xFF1A1A1C), surfaceHigh = Color(0xFF222225), surfaceHighest = Color(0xFF2C2C30),
    line = Color(0xFF303034), ink = Color(0xFFF2F2F3), muted = Color(0xFFA4A4AB), accent = Color(0xFFE8E8EA), onAccent = Color(0xFF17171A),
    accentSoft = Color(0xFF34343A), onAccentSoft = Color(0xFFF2F2F3), highlight = Color(0xFFC9C9D0), motif = Motif.SINGLE,
    more = listOf(Color(0xFF9C9CA5), Color(0xFF77777F)),
)
val SchlichtHell = Palette(
    dark = false,
    canvas = Color(0xFFF7F7F8), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFF0F0F2), surfaceHighest = Color(0xFFE6E6E9),
    line = Color(0xFFDCDCE0), ink = Color(0xFF18181B), muted = Color(0xFF606068), accent = Color(0xFF26262B), onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFE2E2E6), onAccentSoft = Color(0xFF18181B), highlight = Color(0xFF55555E), motif = Motif.SINGLE,
    more = listOf(Color(0xFF6F6F79), Color(0xFF8C8C96)),
)

// Pride: Sechs Linien, ein Netz, alle fahren mit.
val PrideColors = listOf(0xFFE5404B, 0xFFFF9636, 0xFFFFD93D, 0xFF35B565, 0xFF3E7BEB, 0xFF9A55D6).map { Color(it) }
val Pride = Palette(
    dark = true,
    canvas = Color(0xFF0D0A12), surface = Color(0xFF17131E), surfaceHigh = Color(0xFF201A29), surfaceHighest = Color(0xFF2A2235),
    line = Color(0xFF322940), ink = Color(0xFFF7F3FB), muted = Color(0xFFABA1B8), accent = Color(0xFFFF7EB6), onAccent = Color(0xFF3A0520),
    accentSoft = Color(0xFF44203A), onAccentSoft = Color(0xFFFFD8E8), highlight = Color(0xFFFFD93D), motif = Motif.PRIDE,
    more = listOf(Color(0xFF3E7BEB), Color(0xFF9A55D6)),
)

// Trans: Fünf Linien, von beiden Seiten gleich. Man kann also nicht falsch herum einsteigen.
val TransColors = listOf(0xFF5BCEFA, 0xFFF5A9B8, 0xFFFFFFFF, 0xFFF5A9B8, 0xFF5BCEFA).map { Color(it) }
val Trans = Palette(
    dark = true,
    canvas = Color(0xFF090C12), surface = Color(0xFF12161E), surfaceHigh = Color(0xFF1A1F29), surfaceHighest = Color(0xFF232936),
    line = Color(0xFF2B3342), ink = Color(0xFFF5F7FB), muted = Color(0xFFA0A9B8), accent = Color(0xFF5BCEFA), onAccent = Color(0xFF00293A),
    accentSoft = Color(0xFF16384A), onAccentSoft = Color(0xFFCDEFFF), highlight = Color(0xFFF5A9B8), motif = Motif.TRANS,
    more = listOf(Color(0xFFFFFFFF), Color(0xFFF5A9B8)),
)

// Führerstand: ein großer Bogen in Bernstein. Nachts vorn im Zug leuchten nur die Instrumente.
val Fuehrerstand = Palette(
    dark = true,
    canvas = Color(0xFF07090B), surface = Color(0xFF101418), surfaceHigh = Color(0xFF181D22), surfaceHighest = Color(0xFF21272E),
    line = Color(0xFF29313A), ink = Color(0xFFEEF3F6), muted = Color(0xFF8E9BA6), accent = Color(0xFFFFB02E), onAccent = Color(0xFF2B1A00),
    accentSoft = Color(0xFF38290F), onAccentSoft = Color(0xFFFFE1AE), highlight = Color(0xFF4FD8EB), motif = Motif.ARC,
    more = listOf(Color(0xFFFF6B4A), Color(0xFF7FE3A1)),
)

// Nachtzug: Lange, flache Linien durch dunkles Blau, drinnen das warme Leselicht. Einer davon hat sogar Frühstück.
val Nachtzug = Palette(
    dark = true,
    canvas = Color(0xFF080D1E), surface = Color(0xFF10172C), surfaceHigh = Color(0xFF182039), surfaceHighest = Color(0xFF212B49),
    line = Color(0xFF283355), ink = Color(0xFFF1F3FC), muted = Color(0xFF98A3C4), accent = Color(0xFFFFCF8B), onAccent = Color(0xFF332000),
    accentSoft = Color(0xFF36304A), onAccentSoft = Color(0xFFFFE7C4), highlight = Color(0xFF8DB4FF), motif = Motif.NIGHT,
    more = listOf(Color(0xFFDC90FF), Color(0xFFFF8F87)),
)

// Salonwagen: Linien im rechten Winkel wie eine Zierleiste, Creme und Weinrot mit Messing, wie die eleganten Wagen von früher.
val Salonwagen = Palette(
    dark = false,
    canvas = Color(0xFFF6EFE0), surface = Color(0xFFFFFAEF), surfaceHigh = Color(0xFFF1E7D3), surfaceHighest = Color(0xFFE8DBC2),
    line = Color(0xFFDDCDB0), ink = Color(0xFF2B1A17), muted = Color(0xFF705C50), accent = Color(0xFF7E1F2D), onAccent = Color(0xFFFFF6E8),
    accentSoft = Color(0xFFF0D3CD), onAccentSoft = Color(0xFF4A0D17), highlight = Color(0xFF86621A), motif = Motif.TRIM,
    more = listOf(Color(0xFF1F6B57), Color(0xFF2E5C94)),
)

// Kirschblüte: Von der Linie geht ein Ast in Rosa ab, wie ein Nebengleis im April.
val Kirschbluete = Palette(
    dark = false,
    canvas = Color(0xFFFDF4F6), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFFAE9EE), surfaceHighest = Color(0xFFF4DCE4),
    line = Color(0xFFEFD2DC), ink = Color(0xFF2E1A22), muted = Color(0xFF7A5B67), accent = Color(0xFFB03A66), onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFFFD9E4), onAccentSoft = Color(0xFF4E0B26), highlight = Color(0xFF4B7A55), motif = Motif.BRANCH,
    more = listOf(Color(0xFF2C7DA8), Color(0xFF8450B0)),
)

// Signal: höchster Kontrast. Wie der weiße Leitstreifen am Bahnsteig, nur zum Lesen.
val Signal = Palette(
    dark = true,
    canvas = Color(0xFF000000), surface = Color(0xFF0C0C0C), surfaceHigh = Color(0xFF191919), surfaceHighest = Color(0xFF262626),
    line = Color(0xFF6E6E6E), ink = Color(0xFFFFFFFF), muted = Color(0xFFD6D6D6), accent = Color(0xFFFFE600), onAccent = Color(0xFF000000),
    accentSoft = Color(0xFF3D3800), onAccentSoft = Color(0xFFFFF59A), highlight = Color(0xFF5CE1FF), motif = Motif.PLAIN,
    more = listOf(Color(0xFFFFFFFF), Color(0xFFFF7A5C)),
)

/** Material You: Farben aus dem Hintergrundbild, umgerechnet in eine Palette. Ab Android 12, sonst Nachtgleis. */
private fun materialYouPalette(context: Context, dark: Boolean): Palette {
    if (Build.VERSION.SDK_INT < 31) return Nachtgleis
    val c = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    return Palette(
        dark = dark, canvas = c.surface, surface = c.surfaceContainer, surfaceHigh = c.surfaceContainerHigh,
        surfaceHighest = c.surfaceContainerHighest, line = c.outlineVariant, ink = c.onSurface, muted = c.onSurfaceVariant,
        accent = c.primary, onAccent = c.onPrimary, accentSoft = c.primaryContainer,
        onAccentSoft = c.onPrimaryContainer, highlight = c.tertiary, motif = Motif.LOOP, more = listOf(c.secondary, c.error),
    )
}

/** Die aktuelle Palette, z. B. für den Hintergrund. */
val LocalPalette = staticCompositionLocalOf { Nachtgleis }

// Space Grotesk als variable Schrift: eine Datei, jede Stärke. Klare Kanten wie ein Zugzielanzeiger.
private fun spaceGrotesk(weight: FontWeight) = Font(
    resId = R.font.space_grotesk,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val SpaceGrotesk = FontFamily(
    spaceGrotesk(FontWeight.Normal),
    spaceGrotesk(FontWeight.Medium),
    spaceGrotesk(FontWeight.SemiBold),
    spaceGrotesk(FontWeight.Bold),
)

private fun display(size: Int, line: Int, tracking: Double, weight: FontWeight = FontWeight.SemiBold) = TextStyle(
    fontFamily = SpaceGrotesk,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

// Große, eng gesetzte Überschriften; Fließtext bleibt in der Systemschrift, weil die am besten lesbar ist.
private val GleisbuchTypography = Typography().run {
    copy(
        displayLarge = display(52, 56, -1.5),
        displayMedium = display(44, 48, -1.2),
        displaySmall = display(38, 42, -1.0),
        headlineLarge = display(34, 40, -0.8),
        headlineMedium = display(28, 34, -0.5),
        headlineSmall = display(23, 28, -0.3),
        titleLarge = display(20, 26, -0.2),
        titleMedium = display(16, 22, 0.0, FontWeight.Medium),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val GleisbuchShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Der Autopilot stellt sich in jedem Design in Signalgrün vor: seine Linie, sein Halt, seine Knöpfe. */
@Composable
fun AutopilotGreen(content: @Composable () -> Unit) {
    val now = LocalPalette.current
    // Das helle Grün gilt auch in hellen Designs; nur die zarten Flächen richten sich nach dem Hintergrund.
    val green = if (now.dark) Nachtgleis else Tageslicht
    GleisbuchTheme(now.copy(accent = Nachtgleis.accent, onAccent = Nachtgleis.onAccent, accentSoft = green.accentSoft, onAccentSoft = green.onAccentSoft, more = now.lines.drop(2)), content)
}

/** Das Grün des Autopiloten: das helle, in jedem Design dasselbe. Für Flächen, Linien und Zeichen. */
fun pilotGreen(): androidx.compose.ui.graphics.Color = Nachtgleis.accent

/** Dasselbe Grün für Schrift: auf hellem Grund dunkler, sonst wäre sie nicht zu lesen. */
@Composable
fun pilotInk(): androidx.compose.ui.graphics.Color = if (LocalPalette.current.dark) Nachtgleis.accent else Tageslicht.accent

/** Nur Debug: ein anderer Monat, um alle Jahreszeiten anzusehen. */
internal var previewMonth: Int? = null

/** Die Palette zu einer Auswahl. */
@Composable
fun paletteFor(choice: ThemeChoice): Palette = paletteOf(LocalContext.current, choice, isSystemInDarkTheme())

/** Dasselbe ohne Compose, für die Widgets auf dem Startbildschirm. */
fun paletteOf(context: Context, choice: ThemeChoice, systemDark: Boolean): Palette = when (choice) {
    ThemeChoice.NACHTGLEIS -> Nachtgleis
    ThemeChoice.MORGENROT -> Morgenrot
    ThemeChoice.TAGESLICHT -> Tageslicht
    ThemeChoice.SAISONAL -> seasonalPalette(previewMonth ?: java.time.LocalDate.now().monthValue)
    ThemeChoice.MATERIAL_YOU -> materialYouPalette(context, systemDark)
    ThemeChoice.SCHLICHT -> if (systemDark) SchlichtDunkel else SchlichtHell
    ThemeChoice.PRIDE -> Pride
    ThemeChoice.FUEHRERSTAND -> Fuehrerstand
    ThemeChoice.NACHTZUG -> Nachtzug
    ThemeChoice.SALONWAGEN -> Salonwagen
    ThemeChoice.KIRSCHBLUETE -> Kirschbluete
    ThemeChoice.SIGNAL -> Signal
    ThemeChoice.TRANS -> Trans
}

/**
 * Saisonal: Grund, Farben und Linienverlauf wechseln mit der Jahreszeit.
 */
fun seasonalPalette(month: Int): Palette = when (month) {
    // Raureif an der Oberleitung: schön anzusehen, schlecht für den Fahrplan.
    12, 1, 2 -> Palette(
        dark = true,
        canvas = Color(0xFF080E17), surface = Color(0xFF101925), surfaceHigh = Color(0xFF182332), surfaceHighest = Color(0xFF212F41),
        line = Color(0xFF28384C), ink = Color(0xFFF2F8FD), muted = Color(0xFF9AACBF), accent = Color(0xFF8FD3FF), onAccent = Color(0xFF00253A),
        accentSoft = Color(0xFF13334A), onAccentSoft = Color(0xFFCDEBFF), highlight = Color(0xFFFFFFFF), motif = Motif.FORK,
        more = listOf(Color(0xFF6D8BFF), Color(0xFF7FE8C0)),
    )
    3, 4, 5 -> Palette(
        dark = true,
        canvas = Color(0xFF0A100B), surface = Color(0xFF141C15), surfaceHigh = Color(0xFF1D271E), surfaceHighest = Color(0xFF273328),
        line = Color(0xFF2E3C2F), ink = Color(0xFFF5F9F0), muted = Color(0xFFA2B09F), accent = Color(0xFFF2D94A), onAccent = Color(0xFF2B2400),
        accentSoft = Color(0xFF3A3412), onAccentSoft = Color(0xFFFBF0B0), highlight = Color(0xFF7FE08A), motif = Motif.FAN,
        more = listOf(Color(0xFFFF9CC6), Color(0xFF74BFFF)),
    )
    6, 7, 8 -> Palette(
        dark = true,
        canvas = Color(0xFF061217), surface = Color(0xFF0E1D24), surfaceHigh = Color(0xFF162931), surfaceHighest = Color(0xFF1F353F),
        line = Color(0xFF26404B), ink = Color(0xFFEFF9FA), muted = Color(0xFF94AEB5), accent = Color(0xFF5FE3C8), onAccent = Color(0xFF002A20),
        accentSoft = Color(0xFF10392F), onAccentSoft = Color(0xFFC5F5E6), highlight = Color(0xFFFFB857), motif = Motif.SWING,
        more = listOf(Color(0xFF5AB4FF), Color(0xFFFF7D7D)),
    )
    // Laub auf den Gleisen: die bekannteste Jahreszeit der Bahn.
    else -> Palette(
        dark = true,
        canvas = Color(0xFF130D09), surface = Color(0xFF1E1611), surfaceHigh = Color(0xFF291F18), surfaceHighest = Color(0xFF352920),
        line = Color(0xFF3E3026), ink = Color(0xFFFBF4EC), muted = Color(0xFFB5A596), accent = Color(0xFFFF9447), onAccent = Color(0xFF2E1200),
        accentSoft = Color(0xFF442A13), onAccentSoft = Color(0xFFFFD6B5), highlight = Color(0xFFEFD267), motif = Motif.STAIRS,
        more = listOf(Color(0xFFE05CA0), Color(0xFF93C46A)),
    )
}

/** Das Theme der App: Material 3 Expressive mit federnden Animationen und der gewählten Palette. */
@Composable
fun GleisbuchTheme(palette: Palette, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialExpressiveTheme(
            colorScheme = palette.toColorScheme(),
            typography = GleisbuchTypography,
            shapes = GleisbuchShapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

/** Hintergrund der App: Fläche der Palette mit einem schwachen Schein der Akzentfarbe von oben. */
fun Modifier.gleisbuchBackground(palette: Palette, lines: () -> Float = { 1f }): Modifier = this
    .background(palette.canvas)
    .drawBehind {
        if (palette.motif == Motif.PLAIN) return@drawBehind
        drawRect(
            Brush.radialGradient(
                colors = listOf(palette.accent.copy(alpha = if (palette.dark) 0.10f else 0.08f), Color.Transparent),
                center = Offset(size.width * 0.15f, 0f),
                radius = size.width * 1.1f,
            ),
        )
        drawMotif(palette, lines())
    }

/** Kurzform für Bildschirme, die die Farben der aktuellen Palette brauchen. */
val palette: Palette @Composable get() = LocalPalette.current

