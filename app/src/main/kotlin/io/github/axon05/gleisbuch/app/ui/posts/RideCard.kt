package io.github.axon05.gleisbuch.app.ui.posts

import io.github.axon05.gleisbuch.app.ui.components.FaceMarker
import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import androidx.compose.material.icons.filled.Flag
import androidx.compose.ui.platform.LocalContext
import io.github.axon05.gleisbuch.app.ui.social.ReportDialog
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import androidx.compose.ui.graphics.lerp
import io.github.axon05.gleisbuch.app.ui.components.RailMenuItem
import io.github.axon05.gleisbuch.app.ui.components.RailMenu
import io.github.axon05.gleisbuch.app.ui.components.popSpring
import io.github.axon05.gleisbuch.app.ui.components.expandSpring
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.components.morphBounds
import io.github.axon05.gleisbuch.shared.TrwlTag
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Euro
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.DirectionsRailway
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import io.github.axon05.gleisbuch.app.data.GleisbuchTags
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import io.github.axon05.gleisbuch.app.ui.checkin.transportIcon
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.app.ui.ride.RidePeopleSheet
import io.github.axon05.gleisbuch.app.ui.ride.PeopleKind
import androidx.compose.foundation.border
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.zIndex
import io.github.axon05.gleisbuch.app.data.RidePeople
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import kotlin.time.Clock
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.heightIn
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.LocalFilmCamera
import io.github.axon05.gleisbuch.app.ui.components.lineStop
import io.github.axon05.gleisbuch.app.ui.components.LINE_GUTTER
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.relativeToNow
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.UserSummary
import io.github.axon05.gleisbuch.shared.toSummary
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/**
 * Die zuletzt angetippte Fahrt. Ihre Seite beginnt damit, statt mit einem Ladekreis: Nur so kann die Karte in die
 * Seite hineinwachsen. Frisch geladen wird trotzdem.
 */
object RidePreview {
    @Volatile var last: TrwlStatus? = null
}

/** Was man mit einer Fahrt-Karte tun kann. Kommt von oben, damit nicht jeder Bildschirm es durchreichen muss. */
class RideActions(
    val open: (Long) -> Unit,
    val like: suspend (id: Long, liked: Boolean) -> Unit,
    val people: suspend (TrwlStatus) -> RidePeople,
    /** Schon Geladenes, ohne Anfrage. */
    val known: (Long) -> RidePeople? = { null },
    val user: suspend (username: String) -> TrwlUser,
    val follow: suspend (username: String, follow: Boolean) -> Unit,
    /** Eigener Benutzername, damit man sich selbst keinen Folgen-Knopf anbietet. */
    val me: () -> String?,
    /** Auf denselben Zug einchecken, mit demselben Ein- und Ausstieg. */
    val join: (TrwlStatus) -> Unit = {},
    /** Eigenen Check-in bearbeiten: öffnet die Fahrt mit dem Formular. */
    val edit: (Long) -> Unit = {},
    val delete: suspend (Long) -> Unit = {},
    /** Fremden Check-in beim Team von Träwelling melden. */
    val report: suspend (Long, io.github.axon05.gleisbuch.shared.ReportReason, String?) -> Unit = { _, _, _ -> },
)

val LocalRideActions = staticCompositionLocalOf {
    RideActions(
        open = {}, like = { _, _ -> }, people = { RidePeople() },
        user = { error("no Träwelling") }, follow = { _, _ -> }, me = { null },
    )
}

/**
 * Eine Fahrt von Träwelling in der Zeitleiste: Linie, von wo nach wo, Zeiten mit Verspätung, Strecke.
 * Ein Tipp öffnet die Fahrt in der App, das Herz liked sie direkt bei Träwelling.
 */
@Composable
fun RideCard(initial: TrwlStatus, onAuthor: (UserSummary) -> Unit, modifier: Modifier = Modifier, rail: FeedRail? = null) {
    // Im Feed hängt der Beitrag an der Linie, dann rückt alles nach rechts.
    val start = if (rail != null) FEED_GUTTER else 16.dp
    val actions = LocalRideActions.current
    val scope = rememberCoroutineScope()
    // Eigener Zustand fürs Herz: sofort umschalten, bei Fehler zurück.
    var status by remember(initial) { mutableStateOf(initial) }
    val host = io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost.current
    val seenOn = initial.checkin.let { railColor(it.lineName, it.category, it.operator?.name, it.routeColor, it.routeTextColor) }
    androidx.compose.runtime.SideEffect { host.tints[initial.user.username.lowercase()] = seenOn }
    val toggleLike = {
        val before = status
        val liked = !before.liked
        status = before.copy(liked = liked, likes = (before.likes + if (liked) 1 else -1).coerceAtLeast(0))
        scope.launch { runCatching { actions.like(before.id, liked) }.onFailure { status = before } }
        Unit
    }
    val ride = status.checkin
    val author = status.user.toSummary()
    var deleting by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    if (reporting) ReportRideDialog(status.id) { reporting = false }
    if (deleting) DeleteRideDialog(delete = { actions.delete(status.id) }, onDismiss = { deleting = false })
    Column(modifier.fillMaxWidth().feedRail(rail)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onAuthor(author) }
                .padding(start = if (rail != null) 9.dp else 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val farewell = io.github.axon05.gleisbuch.app.ui.auth.LocalFarewell.current
            Box(Modifier.feedStop(rail).then(if (farewell.watching) Modifier.onGloballyPositioned { farewell.posts[status.id] = it.boundsInRoot() } else Modifier)) { Avatar(author, size = if (rail != null) 32 else 36) }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(author.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                    listOf("@${author.handle}", parse(status.createdAt)?.relativeToNow().orEmpty())
                        .filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Erst, was jemand sagt, dann die Fahrt dazu.
        status.body?.takeIf { it.isNotBlank() }?.let { body ->
            SpeechText(
                body, railColor(ride.lineName, ride.category, ride.operator?.name, ride.routeColor, ride.routeTextColor),
                Modifier.padding(start = start, end = 16.dp, bottom = 10.dp), onMention = { onAuthor(mentioned(it)) },
            )
        }
        // Liker und Mitfahrende kommen nach; erst wenn die Karte sichtbar ist, sonst fragt der Feed halb Träwelling ab.
        var people by remember(status.id, status.likes) { mutableStateOf(actions.known(status.id) ?: RidePeople()) }
        var sheet by remember { mutableStateOf<PeopleKind?>(null) }
        sheet?.let { kind -> RidePeopleSheet(kind, people, onDismiss = { sheet = null }, onAuthor = onAuthor) }
        LaunchedEffect(status.id, status.likes) {
            if (status.likes == 0 && status.checkin.tripUuid == null) return@LaunchedEffect
            // Erst fragen, wenn die Karte kurz stehen bleibt. Wer durchwischt, löst sonst Dutzende Anfragen aus,
            // und die Drosselung lässt dann auch die sichtbaren Karten warten. Wie ein Güterzug vor dem ICE.
            delay(500)
            people = runCatching { actions.people(status) }.getOrDefault(RidePeople())
        }
        GleisCard(
            Modifier.fillMaxWidth().padding(start = start, end = 16.dp).morphBounds("ride-${status.id}"),
            onClick = { RidePreview.last = status; actions.open(status.id) },
        ) {
            // Unten und rechts weniger Polster: Der Herz-Knopf bringt seine eigene Luft mit.
            Column(Modifier.padding(start = 16.dp, end = 6.dp, top = 16.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Rechts die drei Punkte, im selben Knopfmaß wie das Herz unten: oben und unten bündig.
                Row(
                    Modifier.layout { measurable, constraints ->
                        val pull = 10.dp.roundToPx()
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height - pull) { placeable.place(0, -pull / 2) }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(transportIcon(ride.category), contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    LineBadge(ride.lineName.ifBlank { "?" }, ride.routeColor, ride.routeTextColor, ride.category, ride.operator?.name)
                    Text(
                        listOfNotNull(ride.operator?.name, ride.journeyNumber?.let { "Nr. $it" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    RideMenu(
                        color = railColor(ride.lineName, ride.category, ride.operator?.name, ride.routeColor, ride.routeTextColor),
                        canJoin = status.checkin.hafasId != null && status.user.username != actions.me(),
                        onJoin = { actions.join(status) },
                        onOpen = { actions.open(status.id) },
                        own = actions.me()?.equals(status.user.username, ignoreCase = true) == true,
                        onEdit = { actions.edit(status.id) },
                        onDelete = { deleting = true },
                        onReport = { reporting = true },
                    )
                }
                // Start und Ziel hängen an der Linie, mit der gefahren wurde, in ihrer Farbe.
                val line = railColor(ride.lineName, ride.category, ride.operator?.name, ride.routeColor, ride.routeTextColor)
                // Sie fährt nur beim Öffnen des Feeds vor, nicht bei jeder Karte, die man heranscrollt.
                val drawn = remember(status.id, rail?.stagger) { Stagger(done = rail?.stagger?.still != false) }
                // Gerade unterwegs, egal wer: Das Fahrzeug fährt auf der Linie mit, dahinter ist sie voll, davor blass.
                val now = rememberNow(running = status.minutesLeft(Clock.System.now()) > 0)
                val part = status.fraction(now)
                val ahead = if (part != null) line.copy(alpha = 0.35f) else line
                // Steht die Liste, fährt ein Licht einmal vom Start zum Ziel dieser Fahrt.
                val camera = LocalFilmCamera.current
                val front by remember(camera, status.id) { androidx.compose.runtime.derivedStateOf { camera?.front == "ride-${status.id}" } }
                val pass = remember(status.id) { androidx.compose.animation.core.Animatable(1f) }
                LaunchedEffect(front) {
                    if (!front) { pass.snapTo(1f); return@LaunchedEffect }
                    pass.snapTo(0f)
                    pass.animateTo(1f, androidx.compose.animation.core.tween(PASS_MS, easing = io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing))
                }
                Box(Modifier.padding(end = 10.dp)) {
                    var height by remember { mutableIntStateOf(0) }
                    var ends by remember { mutableStateOf(0 to 0) }
                    Column(Modifier.onSizeChanged { height = it.height }) {
                        Stop(ride.origin, departure = true, Modifier.onSizeChanged { ends = it.height to ends.second }.lineStop(drawn, "from", 0, above = null, below = ahead))
                        if (part != null) Row(
                            Modifier.fillMaxWidth().height(34.dp)
                                .drawBehind { drawLine(ahead, Offset(11.dp.toPx(), 0f), Offset(11.dp.toPx(), size.height), 5.dp.toPx()) }
                                .padding(start = LINE_GUTTER),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.ride_underway, status.minutesLeft(now)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        Stop(ride.destination, departure = false, Modifier.onSizeChanged { ends = ends.first to it.height }.lineStop(drawn, "to", 4, above = ahead, below = null))
                    }
                    if (part != null && height > 0) {
                        val at = gliding(part)
                        val from = ends.first / 2f
                        val y = from + (height - ends.second / 2f - from) * at
                        Canvas(Modifier.matchParentSize()) {
                            val x = 11.dp.toPx()
                            drawLine(line, Offset(x, from + 7.dp.toPx()), Offset(x, maxOf(y, from + 7.dp.toPx())), 5.dp.toPx())
                        }
                        val face = LocalMyAvatar.current.takeIf { actions.me()?.equals(status.user.username, ignoreCase = true) == true }
                        if (face != null) FaceMarker(face, line, 28.dp, Modifier.offset { IntOffset(-3.dp.roundToPx(), (y - 14.dp.toPx()).roundToInt()) })
                        else Vehicle(ride.category, line, Modifier.offset { IntOffset(0, (y - 11.dp.toPx()).roundToInt()) })
                    }
                    if (height > 0) Canvas(Modifier.matchParentSize()) {
                        val p = pass.value
                        if (p >= 1f) return@Canvas
                        val x = 11.dp.toPx()
                        val a = ends.first / 2f
                        val b = height - ends.second / 2f
                        // Unterwegs fährt das Licht nur bis zum Fahrzeug.
                        val goal = if (part != null) a + (b - a) * part else b
                        val go = (p / 0.75f).coerceAtMost(1f)
                        val y = a + (goal - a) * go
                        val gone = ((p - 0.75f) / 0.25f).coerceIn(0f, 1f)
                        val tail = (y - 54.dp.toPx()).coerceAtLeast(a)
                        if (y > tail) drawLine(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 1f - gone)), tail, y), Offset(x, tail), Offset(x, y), 5.dp.toPx())
                        // Beide Halte antworten mit einem Ring: der Start beim Losfahren, das Ziel beim Ankommen.
                        fun ring(at: Float, f: Float) { if (f > 0f && f < 1f) drawCircle(line, 7.dp.toPx() + 15.dp.toPx() * f, Offset(x, at), 0.9f * (1f - f), androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx())) }
                        ring(a, p / 0.35f)
                        ring(goal, gone)
                        drawCircle(Color.White.copy(alpha = 0.3f * (1f - gone)), 10.dp.toPx(), Offset(x, y))
                        drawCircle(Color.White.copy(alpha = 1f - gone), 4.5.dp.toPx(), Offset(x, y))
                    }
                }
                // Unten links die Zahlen der Fahrt, unten rechts die Likes. Ein Blick, eine Karte.
                // Der 36-dp-Herzknopf macht die Zeile höher als ihren Text: 10 dp näher an den Endhalt rücken,
                // tippen lässt sich das Herz trotzdem in voller Größe.
                Row(
                    Modifier.layout { measurable, constraints ->
                        val pull = 10.dp.roundToPx()
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height - pull) { placeable.place(0, -pull) }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        pluralStringResource(R.plurals.ride_stats, ride.points, ride.distance / 1000.0, ride.duration.toInt(), ride.points),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    LikeCluster(
                        likes = status.likes,
                        liked = status.liked,
                        likable = status.isLikable,
                        likers = people.likers.map { it.toSummary() },
                        onLike = toggleLike,
                        onLikers = { sheet = PeopleKind.LIKERS },
                    )
                }
                val tags = remember(status) { status.shownTags() }
                if (tags.isNotEmpty()) RideTags(tags, railColor(ride.lineName, ride.category, ride.operator?.name, ride.routeColor, ride.routeTextColor), Modifier.padding(top = 4.dp, bottom = 2.dp))
            }
        }
        // Wer im selben Zug saß, zweigt von der Linie ab: Bilder, Namen, antippbar.
        val riders = remember(people) { people.coRiders.map { it.user.toSummary() }.distinctBy { it.id } }
        AnimatedVisibility(
            visible = riders.isNotEmpty(),
            enter = fadeIn() + expandVertically(expandSpring()),
            exit = fadeOut() + shrinkVertically(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.fillMaxWidth().feedBranch(rail).padding(start = start, end = 16.dp, top = 4.dp)) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { sheet = PeopleKind.CO_RIDERS }.heightIn(min = 44.dp).padding(end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StackedAvatars(riders, total = riders.size, showCount = false)
                    Text(
                        when (riders.size) {
                            0 -> ""
                            1 -> stringResource(R.string.ride_with_one, riders[0].displayName)
                            2 -> stringResource(R.string.ride_with_two, riders[0].displayName, riders[1].displayName)
                            else -> stringResource(R.string.ride_with_more, riders[0].displayName, riders.size - 1)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }
        // Immer dieselbe Luft bis zum nächsten Halt, ob jemand mitfuhr oder nicht.
        Spacer(Modifier.height(18.dp))
    }
}

/** Was zu einer Fahrt sonst noch gesagt ist: das Event und die Tags, in einer festen Reihenfolge. */
internal fun TrwlStatus.shownTags(): List<TrwlTag> =
    (listOfNotNull(event?.let { TrwlTag(GleisbuchTags.EVENT, it.name) }) + tags).distinctBy { it.key }.filter { it.value.isNotBlank() }
        .sortedBy { tag -> TAG_ORDER.indexOf(tag.key).let { if (it < 0) TAG_ORDER.size else it } }

private val TAG_ORDER = listOf(GleisbuchTags.EVENT) + io.github.axon05.gleisbuch.app.data.TagKeys.ALL + GleisbuchTags.AUTOPILOT

/** Tags als ruhige Zeile in der Karte: Symbol in Linienfarbe, dahinter der Wert. Kein Kasten im Kasten. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RideTags(tags: List<TrwlTag>, line: Color, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { tag ->
            val (icon, label) = tagLabel(tag.key)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Vorgelesen wird, worum es geht: "Ticket", dann der Wert.
                Icon(icon, contentDescription = label?.ifEmpty { null } ?: tag.key.takeIf { label == null }, modifier = Modifier.size(15.dp), tint = lerp(line, MaterialTheme.colorScheme.onSurface, 0.35f))
                Text(tagText(tag), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 5.dp))
            }
        }
    }
}

/** Der Wert, wie man ihn sagen würde: "2. Klasse", "Platz 42". Was für sich spricht (Ticket, Baureihe), steht allein. */
@Composable
internal fun tagText(tag: TrwlTag): String {
    val value = tagValue(tag)
    return when (tag.key) {
        "trwl:travel_class" -> if (value.length <= 2) stringResource(R.string.tag_class_value, value) else value
        "trwl:seat", "trwl:wagon", "trwl:vehicle_number", "trwl:journey_number", "trwl:passenger_rights", "trwl:role" -> "${tagLabel(tag.key).second} $value"
        "trwl:ticket", "trwl:price", "trwl:social_status", "trwl:locomotive_class", "trwl:wagon_class", GleisbuchTags.EVENT, GleisbuchTags.AUTOPILOT -> value
        else -> "${tag.key}: $value"
    }
}

/** Symbol und Bezeichnung zu Träwellings Tag-Schlüsseln. Eigene Schlüssel zeigen wir, wie sie sind. */
@Composable
internal fun tagLabel(key: String): Pair<androidx.compose.ui.graphics.vector.ImageVector, String?> = when (key) {
    "trwl:locomotive_class" -> Icons.Filled.Train to stringResource(R.string.tag_locomotive_class)
    "trwl:wagon_class" -> Icons.Filled.DirectionsRailway to stringResource(R.string.tag_wagon_class)
    "trwl:vehicle_number" -> Icons.Filled.Numbers to stringResource(R.string.tag_vehicle_number)
    "trwl:wagon" -> Icons.Filled.ViewWeek to stringResource(R.string.tag_wagon)
    "trwl:seat" -> Icons.Filled.EventSeat to stringResource(R.string.tag_seat)
    "trwl:ticket" -> Icons.Filled.ConfirmationNumber to stringResource(R.string.tag_ticket)
    "trwl:travel_class" -> Icons.Filled.WorkspacePremium to stringResource(R.string.tag_travel_class)
    "trwl:role" -> Icons.Filled.Badge to stringResource(R.string.tag_role)
    "trwl:passenger_rights" -> Icons.Filled.Gavel to stringResource(R.string.tag_passenger_rights)
    "trwl:journey_number" -> Icons.Filled.Tag to stringResource(R.string.tag_journey_number)
    "trwl:price" -> Icons.Filled.Euro to stringResource(R.string.tag_price)
    "trwl:social_status" -> Icons.Filled.Groups to stringResource(R.string.tag_social_status)
    GleisbuchTags.EVENT -> Icons.Filled.Event to stringResource(R.string.event_title)
    // Der Wert sagt schon alles, eine Bezeichnung davor wäre doppelt.
    GleisbuchTags.AUTOPILOT -> Icons.Filled.AutoMode to ""
    else -> Icons.Filled.Sell to null
}

@Composable
internal fun tagValue(tag: TrwlTag): String = when (tag.key to tag.value) {
    "trwl:social_status" to "open" -> stringResource(R.string.tag_social_open)
    "trwl:social_status" to "open_find_me" -> stringResource(R.string.tag_social_find_me)
    "trwl:social_status" to "open_lets_hang" -> stringResource(R.string.tag_social_hang)
    "trwl:social_status" to "do_not_disturb" -> stringResource(R.string.tag_social_dnd)
    else -> tag.value
}

/** Drei Punkte oben rechts: mitfahren, Fahrt öffnen, eigene bearbeiten oder löschen, fremde melden. */
@Composable
private fun RideMenu(color: Color, canJoin: Boolean, onJoin: () -> Unit, onOpen: () -> Unit, own: Boolean, onEdit: () -> Unit, onDelete: () -> Unit, onReport: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        RailMenu(
            open, { open = false }, color,
            listOfNotNull(
                RailMenuItem(R.string.ride_join, Icons.Filled.Train, onClick = onJoin).takeIf { canJoin },
                RailMenuItem(R.string.ride_open, Icons.AutoMirrored.Filled.OpenInNew, onClick = onOpen),
                RailMenuItem(R.string.ride_edit, Icons.Filled.Edit, onClick = onEdit).takeIf { own },
                RailMenuItem(R.string.ride_delete, Icons.Filled.Delete, danger = true, onClick = onDelete).takeIf { own },
                RailMenuItem(R.string.ride_report, Icons.Filled.Flag, danger = true, onClick = onReport).takeIf { !own },
            ),
        )
    }
}

/** Meldet einen fremden Check-in beim Team von Träwelling und sagt danach, ob es geklappt hat. */
@Composable
internal fun ReportRideDialog(id: Long, onDismiss: () -> Unit) {
    val actions = LocalRideActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    ReportDialog(onDismiss = onDismiss) { reason, note ->
        if (sending) return@ReportDialog
        sending = true
        scope.launch {
            val ok = runCatching { actions.report(id, reason, note) }.isSuccess
            android.widget.Toast.makeText(context, context.getString(if (ok) R.string.report_done else R.string.sightings_error), android.widget.Toast.LENGTH_LONG).show()
            onDismiss()
        }
    }
}

/** Rückfrage vor dem Löschen. Bleibt bei einem Fehler offen und sagt es. */
@Composable
internal fun DeleteRideDialog(delete: suspend () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.ride_delete_title)) },
        text = { Text(stringResource(if (failed) R.string.ride_delete_failed else R.string.ride_delete_text)) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                failed = false
                scope.launch {
                    runCatching { delete() }.onSuccess { onDismiss() }.onFailure { failed = true }
                    busy = false
                }
            }) { Text(stringResource(R.string.ride_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Herz mit Zahl und den ersten Likern, rechts unten in der Karte. Das Herz springt beim Liken,
 * die Zahl rollt hoch oder runter, statt einfach umzuspringen.
 */
@Composable
private fun LikeCluster(likes: Int, liked: Boolean, likable: Boolean, likers: List<UserSummary>, onLike: () -> Unit, onLikers: () -> Unit) {
    val scale = remember { Animatable(1f) }
    var pulses by remember { mutableIntStateOf(0) }
    LaunchedEffect(pulses) {
        if (pulses == 0) return@LaunchedEffect
        scale.snapTo(0.7f)
        scale.animateTo(1f, popSpring())
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (likes > 0 && likers.isNotEmpty()) {
            Box(Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onLikers).padding(4.dp)) {
                StackedAvatars(likers, total = likes, max = 3, size = 22, showCount = false)
            }
        }
        AnimatedContent(
            targetState = likes,
            transitionSpec = {
                val up = targetState > initialState
                (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith (slideOutVertically { if (up) -it else it } + fadeOut())
            },
            label = "likes",
        ) { count ->
            Text(
                if (count > 0) "$count" else "",
                style = MaterialTheme.typography.labelLarge,
                color = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        val haptics = rememberHaptics()
        if (likable) {
            IconButton(
                onClick = {
                    if (!liked) pulses++
                    if (liked) haptics.likeOff() else haptics.likeOn()
                    onLike()
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(if (liked) R.string.unlike else R.string.like),
                    tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
                )
            }
        } else {
            Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

/**
 * Profilbilder übereinander geschoben, wie Fahrgäste an der offenen Tür. Höchstens [max] Bilder, davor die Zahl.
 * Sind die Bilder noch nicht geladen, steht nur die Zahl da.
 */
@Composable
internal fun StackedAvatars(users: List<UserSummary>, total: Int, max: Int = 3, size: Int = 26, showCount: Boolean = true) {
    val ring = MaterialTheme.colorScheme.background
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Erst die Zahl, dann die Gesichter: Die Zahl ist die Nachricht, die Bilder sind die Beweise.
        if (showCount && total > 0) {
            Text(
                "$total",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(end = if (users.isEmpty()) 0.dp else 6.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy((-size / 3).dp)) {
            users.take(max).forEachIndexed { i, user ->
                Avatar(
                    user,
                    size = size,
                    modifier = Modifier.zIndex((max - i).toFloat()).border(2.dp, ring, CircleShape),
                )
            }
        }
    }
}

/** Die Linie wie am Bahnsteig: Form und Farben aus [lineLook], also nach Verkehrsmittel und Region. */
@Composable
internal fun LineBadge(name: String, color: String?, textColor: String?, category: String? = null, operator: String? = null) {
    val look = lineLook(name, category, operator, color, textColor)
    val shape = when (look.shape) {
        LineShape.PILL -> RoundedCornerShape(50)
        LineShape.BOX -> RoundedCornerShape(3.dp)
        LineShape.ROUNDED -> RoundedCornerShape(7.dp)
    }
    Box(
        Modifier
            .clip(shape)
            .background(Color(look.background))
            .then(look.border?.let { Modifier.border(1.5.dp, Color(it), shape) } ?: Modifier)
            .padding(horizontal = if (look.shape == LineShape.PILL) 11.dp else 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(lineLabel(name), color = Color(look.text), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Ein Halt: Uhrzeit (bei Verspätung die echte rot, die geplante daneben), Name, Gleis. */
@Composable
private fun Stop(stop: TrwlStopover, departure: Boolean, modifier: Modifier = Modifier) {
    val planned = parse(if (departure) stop.departurePlanned else stop.arrivalPlanned)
    val real = parse(if (departure) stop.departureReal else stop.arrivalReal)
    val late = planned != null && real != null && (real - planned).inWholeMinutes >= 1
    Row(modifier.heightIn(min = 48.dp).padding(start = LINE_GUTTER, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                stop.station.name,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (stop.cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            stop.platform?.let {
                Text(
                    stringResource(R.string.ride_platform, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (real ?: planned)?.clock().orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (late) {
                // Die geplante Zeit klein darunter. Für die Statistik, nicht für die Laune.
                Text(planned.clock(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal fun parseTime(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun parse(value: String?): Instant? = parseTime(value)

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun Instant.clock(): String = clockOf(this)

/** "14:05" in der Zeitzone des Geräts. */
internal fun clockOf(time: Instant): String = clockFormat.format(time.toJavaInstant().atZone(ZoneId.systemDefault()))



/** Von einer Erwähnung kennen wir nur den Benutzernamen; das Profil lädt den Rest. */
internal fun mentioned(username: String) = UserSummary(id = "trwl-$username", handle = username, displayName = username)

/** So lange fährt das Licht durch eine Karte. */
private const val PASS_MS = 1_500
