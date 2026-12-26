package io.github.axon05.gleisbuch.app.ui.posts

/**
 * Wie ein Linienlabel aussieht: Form, Füllung, Schrift, Rand. Angelehnt an die Gestaltung vor Ort,
 * also S-Bahn als Kapsel, U-Bahn als Kasten, Fernzug als weißes Schild. Logos und Schriften der
 * Verkehrsunternehmen verwenden wir nicht, nur ihre Formsprache und die Linienfarbe aus den Fahrplandaten.
 */
enum class LineShape { PILL, BOX, ROUNDED }

/** Farben als ARGB, damit das ohne Compose testbar bleibt. */
data class LineLook(val shape: LineShape, val background: Long, val text: Long, val border: Long? = null)

private const val WHITE = 0xFFFFFFFF
private const val INK = 0xFF282D37

/** Region aus dem Betreiber. Bewusst grob: Ein Treffer im Namen reicht. */
private enum class Region { BERLIN, HAMBURG, MUNICH, VIENNA, SWISS, AUSTRIA, NETHERLANDS, OTHER }

private fun region(operator: String?): Region {
    val o = operator?.lowercase() ?: return Region.OTHER
    return when {
        "berlin" in o || "bvg" in o -> Region.BERLIN
        "hamburg" in o || "hochbahn" in o || "hvv" in o -> Region.HAMBURG
        "münchen" in o || "munchen" in o || "mvg" in o || "mvv" in o -> Region.MUNICH
        "wiener linien" in o -> Region.VIENNA
        "sbb" in o || "schweizerische" in o || "bls" in o || "zvv" in o -> Region.SWISS
        "öbb" in o || "österreich" in o -> Region.AUSTRIA
        o == "ns" || o.startsWith("ns ") || "nederlandse" in o -> Region.NETHERLANDS
        else -> Region.OTHER
    }
}

private fun normalizedCategory(category: String?): String = when (category?.lowercase()) {
    "nationalexpress", "national", "express", "longdistance", "long_distance", "highspeed_rail" -> "long"
    "regionalexp", "regional", "regional_rail", "regional_fast_rail" -> "regional"
    "suburban" -> "suburban"
    "subway", "metro" -> "subway"
    "tram" -> "tram"
    "bus", "coach" -> "bus"
    "ferry" -> "ferry"
    else -> "other"
}

/** "RE1 (26823)" → "RE1": Die Zugnummer in Klammern gehört nicht ins Label. */
fun lineLabel(name: String): String = name.replace(Regex("""\s*\(\d+\)\s*$"""), "").replace(Regex("""^S\s+(?=\d)"""), "S").ifBlank { "?" }

/** Verkehrsart aus dem Namen, wo nur der bekannt ist (Benachrichtigungen, Logbuch). Nur, was eindeutig ist. */
internal fun categoryOf(name: String): String? {
    val n = name.trim()
    return when {
        Regex("""^(ICE|IC|EC|ECE|TGV|RJ|RJX|NJ|FLX|EST)(\s?\d.*)?$""").matches(n) -> "national"
        Regex("""^(RE|RB|RRX|IRE|MEX)\s?\d.*""").matches(n) -> "regional"
        Regex("""^S\s?\d.*""").matches(n) -> "suburban"
        Regex("""^U\s?\d.*""").matches(n) -> "subway"
        else -> null
    }
}

fun lineLook(name: String, category: String?, operator: String?, color: String?, textColor: String?): LineLook {
    // Ohne Angabe verrät der Name die Art. Eine mitgegebene Farbe hat Vorrang, etwa die des Autopiloten.
    val kind = normalizedCategory(category ?: if (color == null) categoryOf(name) else null)
    val region = region(operator)
    val given = color.argb()
    fun filled(shape: LineShape, fallback: Long, text: Long? = null): LineLook {
        val bg = given ?: fallback
        return LineLook(shape, bg, textColor.argb() ?: text ?: readableOn(bg))
    }
    val night = kind == "bus" && Regex("""^N\s?\d""").containsMatchIn(name.trim())

    return when (kind) {
        // Fernverkehr: weißes Schild mit dunkler Schrift, wie an deutschen Bahnsteigen.
        // Die Schweiz roter Kasten, die Niederlande gelb mit Blau. Jedes Land hat seinen eigenen Stolz.
        "long" -> when (region) {
            Region.SWISS -> LineLook(LineShape.BOX, 0xFFEB0000, WHITE)
            Region.AUSTRIA -> LineLook(LineShape.BOX, 0xFFE2002A, WHITE)
            Region.NETHERLANDS -> LineLook(LineShape.BOX, 0xFFFFC917, 0xFF003082)
            else -> LineLook(LineShape.BOX, WHITE, INK, border = 0xFFAFB4BB)
        }
        "regional" -> when (region) {
            Region.SWISS -> LineLook(LineShape.BOX, WHITE, 0xFF000000, border = 0xFF000000)
            Region.NETHERLANDS -> LineLook(LineShape.BOX, 0xFFFFC917, 0xFF003082)
            else -> filled(LineShape.BOX, 0xFF646973)
        }
        // S-Bahn: in Deutschland und Österreich eine Kapsel, in Hamburg ein abgerundeter Kasten,
        // in der Schweiz weiß mit schwarzem Rand.
        "suburban" -> when (region) {
            Region.HAMBURG -> filled(LineShape.ROUNDED, 0xFF009252).whiteText()
            Region.SWISS -> LineLook(LineShape.BOX, WHITE, 0xFF000000, border = 0xFF000000)
            Region.AUSTRIA -> filled(LineShape.PILL, 0xFF0F5DA6).whiteText()
            else -> filled(LineShape.PILL, 0xFF408335).whiteText()
        }
        // U-Bahn: ein Kasten. Wien rundet die Ecken ab, der Rest bleibt eckig.
        "subway" -> when (region) {
            Region.VIENNA -> filled(LineShape.ROUNDED, 0xFFE20210)
            else -> filled(LineShape.BOX, 0xFF1455C0)
        }
        "tram" -> when (region) {
            Region.BERLIN, Region.MUNICH, Region.VIENNA -> filled(LineShape.BOX, 0xFFC50014)
            else -> filled(LineShape.ROUNDED, 0xFFC50014)
        }
        "bus" -> when {
            night && given == null -> LineLook(LineShape.PILL, 0xFF0C3992, 0xFFFFD800)
            region == Region.BERLIN -> filled(LineShape.BOX, 0xFF95276E)
            region == Region.MUNICH -> filled(LineShape.BOX, 0xFF00586A)
            region == Region.HAMBURG -> filled(LineShape.BOX, 0xFFE2001A)
            region == Region.VIENNA -> filled(LineShape.BOX, 0xFF0A295D)
            else -> filled(LineShape.PILL, 0xFF814997)
        }
        "ferry" -> filled(LineShape.PILL, 0xFF309FD1)
        else -> filled(LineShape.ROUNDED, 0xFF4BE38F)
    }
}

/** S-Bahn-Schilder tragen weiße Schrift, auch auf mittelhellem Grün. Nur auf sehr hellen Farben wie Gelb bliebe sie unlesbar. */
private fun LineLook.whiteText(): LineLook = if (1.05 / (luminance(background) + 0.05) >= 2.0) copy(text = WHITE) else this

/** Hex wie "f26522" oder "#F26522" zu ARGB. */
private fun String?.argb(): Long? = this?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { 0xFF000000 or it }

/** Weiß oder Schwarz, je nachdem was auf [background] besser lesbar ist (relative Leuchtdichte nach WCAG). */
fun readableOn(background: Long): Long {
    val luminance = luminance(background)
    // Kontrast gegen Weiß vs. gegen Schwarz.
    return if ((1.05) / (luminance + 0.05) >= (luminance + 0.05) / 0.05) WHITE else 0xFF000000
}

private fun luminance(background: Long): Double {
    fun channel(shift: Int): Double {
        val c = ((background shr shift) and 0xFF) / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}
