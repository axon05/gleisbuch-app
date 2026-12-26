package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.theme.Trans
import io.github.axon05.gleisbuch.app.ui.theme.Morgenrot
import io.github.axon05.gleisbuch.app.ui.theme.Nachtgleis
import io.github.axon05.gleisbuch.app.ui.theme.Tageslicht
import io.github.axon05.gleisbuch.app.ui.theme.seasonalPalette
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.axon05.gleisbuch.app.ui.theme.Fuehrerstand
import io.github.axon05.gleisbuch.app.ui.theme.Kirschbluete
import io.github.axon05.gleisbuch.app.ui.theme.Nachtzug
import io.github.axon05.gleisbuch.app.ui.theme.Pride
import io.github.axon05.gleisbuch.app.ui.theme.Salonwagen
import io.github.axon05.gleisbuch.app.ui.theme.SchlichtDunkel
import io.github.axon05.gleisbuch.app.ui.theme.SchlichtHell
import io.github.axon05.gleisbuch.app.ui.theme.Signal
import kotlin.test.Test
import kotlin.test.assertTrue

/** Jedes neue Design muss lesbar sein: Schrift mindestens 4,5 zu 1 (WCAG AA), Signal 7 zu 1 (AAA). */
class ThemeContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private val all = mapOf("Nachtgleis" to Nachtgleis, "Morgenrot" to Morgenrot, "Tageslicht" to Tageslicht, "Winter" to seasonalPalette(1), "Frühling" to seasonalPalette(4),
        "Sommer" to seasonalPalette(7), "Herbst" to seasonalPalette(10), "Schlicht hell" to SchlichtHell, "Schlicht dunkel" to SchlichtDunkel, "Pride" to Pride, "Führerstand" to Fuehrerstand,
            "Nachtzug" to Nachtzug, "Salonwagen" to Salonwagen, "Kirschblüte" to Kirschbluete, "Signal" to Signal, "Trans" to Trans)

    /** Die Linien sind der Plan: Jede muss sich vom Grund abheben, und keine zwei dürfen gleich aussehen. */
    @Test
    fun `lines stand out and differ`() {
        for ((name, p) in all) {
            for ((i, line) in p.lines.withIndex()) {
                val c = contrast(line, p.canvas)
                assertTrue(c >= 3f, "$name, Linie $i: %.2f".format(c))
            }
            // Grau in Grau und die Farben der Flagge sind gewollt.
            if (p === SchlichtHell || p === SchlichtDunkel || p === Trans) continue
            for (i in p.lines.indices) for (j in 0 until i) {
                val (a, b) = p.lines[i] to p.lines[j]
                val far = kotlin.math.sqrt((a.red - b.red).let { it * it } + (a.green - b.green).let { it * it } + (a.blue - b.blue).let { it * it })
                assertTrue(far >= 0.25f, "$name, Linien $j und $i: %.2f".format(far))
            }
        }
    }

    @Test
    fun `text is readable in every theme`() {
        all.forEach { (name, p) ->
            val need = if (p === Signal) 7f else 4.5f
            for ((what, pair) in mapOf(
                "ink" to (p.ink to p.surfaceHighest), "muted" to (p.muted to p.surfaceHigh), "muted on canvas" to (p.muted to p.canvas),
                "accent" to (p.accent to p.surface), "accent on canvas" to (p.accent to p.canvas), "button" to (p.onAccent to p.accent),
                "soft" to (p.onAccentSoft to p.accentSoft), "highlight" to (p.highlight to p.surface),
            )) {
                val c = contrast(pair.first, pair.second)
                assertTrue(c >= need, "$name, $what: %.2f".format(c))
            }
        }
    }
}
