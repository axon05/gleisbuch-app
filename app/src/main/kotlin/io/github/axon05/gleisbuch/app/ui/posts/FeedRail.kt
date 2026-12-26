package io.github.axon05.gleisbuch.app.ui.posts

import io.github.axon05.gleisbuch.app.ui.components.verticalGlow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.StrokeCap
import io.github.axon05.gleisbuch.app.ui.components.Skeleton
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.data.FeedItem
import io.github.axon05.gleisbuch.app.ui.autopilot.roundedLine
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import io.github.axon05.gleisbuch.app.ui.components.railColor
import kotlinx.coroutines.delay

/*
 * Der Feed als Linie: Sie kommt aus dem Titel-Widget und läuft durch alle Beiträge. Jedes Profilbild ist ein Halt,
 * und bis zum nächsten hat sie die Farbe der Fahrt, die dort steht.
 */

/** Platz links für die Linie; die Karten beginnen erst dahinter. */
val FEED_GUTTER = 50.dp
internal val FEED_X = 27.dp
private val FEED_STROKE = 6.dp
/** Mitte des Profilbilds im Beitrag: 4 dp Luft oben, 36 dp Bild. */
internal val AVATAR_Y = 22.dp
private const val GLOW = 0.16f
private const val LEAD_MS = 620
private const val POST_MS = 260
/** Nur die ersten Beiträge fahren vor; weiter unten steht die Linie einfach schon da. */
private const val POSTS_GROWING = 4

/** Das Stück Linie eines Beitrags. [above] ist die Farbe des vorigen, [below] die eigene. */
data class FeedRail(val above: Color, val below: Color, val stagger: Stagger, val index: Int, /** Danach kommt nichts mehr: Die Linie endet rund. */ val last: Boolean = false)

/** Farbe eines Beitrags: die seiner Linie. */
@Composable
fun feedColor(item: FeedItem): Color = when (item) {
    is FeedItem.Ride -> item.status.checkin.let { railColor(it.lineName, it.category, it.operator?.name, it.routeColor, it.routeTextColor) }
}

/** Von der Mitte unter dem Titel nach links an den Rand, mit derselben Rundung wie im Autopiloten. */
@Composable
fun FeedLead(color: Color, stagger: Stagger, modifier: Modifier = Modifier) {
    val play = remember(stagger) { stagger.seen.add("feed-lead") }
    val p = remember(stagger) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(stagger) { if (p.value < 1f) { delay(stagger.lag); p.animateTo(1f, tween(LEAD_MS, easing = NavMorphEasing)) } }
    Spacer(
        modifier.fillMaxWidth().height(34.dp).drawWithCache {
            val turn = size.height * 0.42f
            val x = FEED_X.toPx()
            // Oben ein Stück über den eigenen Rand hinaus, damit die Linie wirklich am Titel beginnt.
            val points = listOf(Offset(size.width / 2, -6.dp.toPx()), Offset(size.width / 2, turn), Offset(x, turn), Offset(x, size.height))
            val measure = PathMeasure().apply { setPath(roundedLine(points, 16.dp.toPx()), false) }
            val stroke = FEED_STROKE.toPx()
            onDrawBehind {
                val shown = measure.length * p.value
                val part = Path().also { measure.getSegment(0f, shown, it, true) }
                // Rund am Anfang und an der Spitze; unten geht es im nächsten Beitrag nahtlos weiter.
                clipRect(-size.width, -size.height, size.width * 2, size.height) {
                    drawPath(part, color.copy(alpha = GLOW), style = Stroke(stroke * 3.2f, cap = StrokeCap.Round))
                    drawPath(part, color, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                if (p.value in 0.01f..0.99f) light(measure.getPosition(shown), stroke)
            }
        },
    )
}

/** Zeichnet die Linie hinter einen Beitrag. Ohne [rail] (z. B. im Profil) passiert nichts. */
@Composable
fun Modifier.feedRail(rail: FeedRail?): Modifier {
    if (rail == null) return this
    val key = "feed" to rail.index
    val play = remember(rail.stagger, key) { rail.stagger.seen.add(key) && rail.index < POSTS_GROWING && !rail.stagger.still }
    val p = remember(rail.stagger, key) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(rail.stagger, key) {
        if (p.value < 1f) {
            delay(rail.stagger.lag + LEAD_MS - 60L + rail.index * POST_MS)
            p.animateTo(1f, tween(POST_MS, easing = LinearEasing))
        }
    }
    return drawBehind {
        val x = FEED_X.toPx()
        val stop = AVATAR_Y.toPx()
        // Noch nicht losgefahren, aber es wird schon gescrollt: Dann steht sie gleich ganz da.
        val tip = size.height * if (rail.stagger.still && p.value == 0f) 1f else p.value
        val stroke = FEED_STROKE.toPx()
        // Der Schein der Linie, wie im Autopiloten.
        val open = p.value < 1f || rail.last
        verticalGlow(rail.above.copy(alpha = GLOW), x, 0f, minOf(stop, tip), stroke * 3.2f, roundBottom = true)
        if (tip > stop) verticalGlow(rail.below.copy(alpha = GLOW), x, stop, tip, stroke * 3.2f, roundTop = true, roundBottom = open)
        drawLine(rail.above, Offset(x, 0f), Offset(x, minOf(stop, tip)), stroke)
        if (tip > stop) verticalGlow(rail.below, x, stop, tip, stroke, roundTop = true, roundBottom = open)
        if (p.value in 0.01f..0.99f) light(Offset(x, tip), stroke)
    }
}

/** Das Profilbild als Halt: weißer Ring wie ein Umsteigepunkt, außen etwas Hintergrund, damit er sich abhebt. */
@Composable
fun Modifier.feedStop(rail: FeedRail?): Modifier {
    if (rail == null) return this
    val canvas = MaterialTheme.colorScheme.background
    return drawBehind { drawCircle(canvas, size.minDimension / 2 + 2.dp.toPx()) }.border(2.dp, Color.White, CircleShape).padding(2.dp)
}

/** Mitfahrende: Ein dünner Abzweig führt von der Linie des Feeds zu ihren Bildern. */
fun Modifier.feedBranch(rail: FeedRail?): Modifier = if (rail == null) this else drawBehind {
    val x = FEED_X.toPx()
    val y = size.height / 2
    val r = 12.dp.toPx()
    val path = Path().apply { moveTo(x, 0f); lineTo(x, y - r); quadraticTo(x, y, x + r, y); lineTo(FEED_GUTTER.toPx() + 2.dp.toPx(), y) }
    drawPath(path, rail.below, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
}

/** Platzhalter für einen Beitrag, der noch lädt: Der Halt ist schon an der Linie, der Rest kommt gleich. */
@Composable
fun FeedGhost(color: Color, stagger: Stagger, index: Int) {
    val rail = FeedRail(color, color, stagger, index)
    Column(Modifier.fillMaxWidth().feedRail(rail).padding(bottom = 18.dp)) {
        Row(Modifier.padding(start = 9.dp, top = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.feedStop(rail)) { Skeleton(Modifier.size(32.dp), shape = CircleShape) }
            Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Skeleton(Modifier.width(90.dp).height(12.dp))
                Skeleton(Modifier.width(150.dp).height(10.dp))
            }
        }
        GleisCard(Modifier.fillMaxWidth().padding(start = FEED_GUTTER, end = 16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Skeleton(Modifier.width(64.dp).height(24.dp))
                repeat(2) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Skeleton(Modifier.size(14.dp), shape = CircleShape)
                        Spacer(Modifier.width(18.dp))
                        Skeleton(Modifier.fillMaxWidth(if (it == 0) 0.6f else 0.45f).height(16.dp))
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.light(at: Offset, stroke: Float) {
    drawCircle(Color.White.copy(alpha = 0.28f), stroke * 1.7f, at)
    drawCircle(Color.White, stroke * 0.7f, at)
}
