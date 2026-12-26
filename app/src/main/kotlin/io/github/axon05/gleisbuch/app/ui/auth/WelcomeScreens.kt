package io.github.axon05.gleisbuch.app.ui.auth

import androidx.compose.material.icons.filled.ThumbUp
import io.github.axon05.gleisbuch.app.ui.autopilot.railPalette
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import io.github.axon05.gleisbuch.app.ui.settings.themeNames
import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import android.os.Build
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Commute
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.axon05.gleisbuch.app.ui.autopilot.ChipIcon
import io.github.axon05.gleisbuch.app.ui.autopilot.Spoken
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.theme.pilotGreen
import io.github.axon05.gleisbuch.app.autopilot.BleCoRiders
import io.github.axon05.gleisbuch.app.data.Welcome
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.checkin.PURPOSES
import io.github.axon05.gleisbuch.app.ui.checkin.VISIBILITY_LOOKS
import io.github.axon05.gleisbuch.app.ui.checkin.visibilityLook
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.settings.AccountViewModel
import io.github.axon05.gleisbuch.app.ui.settings.SettingsViewModel
import io.github.axon05.gleisbuch.app.ui.settings.text

/** Eine mögliche Antwort. [say]: So sagt der Autopilot in eigenen Worten, was er verstanden hat. [selected]: Das gilt gerade. Gefüllt wird sie erst, wenn man die Frage schon beantwortet hat. */
internal class Option(val label: String, val icon: ImageVector, val selected: Boolean = false, val say: String? = null, /** Führt nicht zur nächsten Frage, sondern hinaus. */ val stay: Boolean = false, val choose: () -> Unit)

/**
 * Eine Frage der Einrichtung. [reply] und [replyIcon] stehen danach in der Sprechblase, [after] klein darunter.
 */
internal class Question(
    val text: String, val hint: String?, val options: List<Option>, val reply: String, val replyIcon: ImageVector,
    val after: String? = null, val problem: String? = null,
    /** Zeigt, was die Frage bedeutet. */
    val scene: (@Composable () -> Unit)? = null,
)

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier, error: Boolean = false) =
    Text(text, modifier, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)

/** Was der Autopilot zu jeder Sichtbarkeit sagt, nach ihrem Wert bei Träwelling. */
private val REFLECTIONS = mapOf(
    0 to R.string.intro_say_public, 1 to R.string.intro_say_unlisted, 2 to R.string.intro_say_followers,
    3 to R.string.intro_say_private, 4 to R.string.intro_say_signed_in, 5 to R.string.intro_say_trusted,
)

/** Wer sieht die Check-ins? Der Hinweis nennt, was im Träwelling-Konto gilt; geändert wird dort nur, was man antippt. */
@Composable
private fun visibilityQuestion(account: AccountViewModel, text: Int, hint: Int, scene: (@Composable () -> Unit)? = null): Question {
    val state by account.state.collectAsStateWithLifecycle()
    val res = LocalResources.current
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(account) { account.errors.collect { problem = it.text(res) } }
    val now = visibilityLook(state.shown?.defaultStatusVisibility)
    // Ohne Netz weiß die App nicht, was gilt; dann geht es trotzdem weiter, und es bleibt, wie es ist.
    val keep = if (now == null) listOf(Option(stringResource(R.string.welcome_keep), Icons.Filled.Check, say = stringResource(R.string.intro_say_keep)) { }) else emptyList()
    return Question(
        text = stringResource(text),
        hint = listOfNotNull(now?.let { stringResource(R.string.welcome_now, stringResource(it.label)) }, stringResource(hint)).joinToString(" "),
        options = VISIBILITY_LOOKS.map { v ->
            Option(stringResource(v.label), v.icon, v == now, stringResource(REFLECTIONS.getValue(v.value))) { problem = null; if (v != now) account.change("defaultStatusVisibility", v.value) }
        } + keep,
        reply = stringResource(now?.label ?: R.string.welcome_keep), replyIcon = now?.icon ?: Icons.Filled.Visibility,
        after = now?.let { stringResource(it.text) }, problem = problem, scene = scene,
    )
}

/** Halte der ersten Fahrt. */
private enum class First { Hello, Audience, Design }

/**
 * Einmal nach der Anmeldung: die erste Fahrt. Sie beginnt am eigenen Profilbild und hält bei jeder Frage. Gespeichert wird
 * nur, was jemand antippt. [onAutopilot]: Danach soll gleich der Autopilot aufgehen.
 */
@Composable
fun WelcomeScreen(onAutopilot: () -> Unit, account: AccountViewModel = hiltViewModel(), settings: SettingsViewModel = hiltViewModel()) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val state by account.state.collectAsStateWithLifecycle()
    val theme by settings.theme.collectAsStateWithLifecycle()
    val avatar = LocalMyAvatar.current
    val me = rememberFace()
    // Übersteht eine Unterbrechung: Es geht am selben Halt weiter.
    var at by rememberSaveable { mutableIntStateOf(0) }
    /** Kurz nach einer Antwort: Man sieht, was sie bewirkt, dann geht es weiter. */
    var settling by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val farewell = LocalFarewell.current
    val way = remember { FilmWay(at) }
    /** Welche Weichen nach rechts stehen, ein Bit je Halt, und bis wohin schon geantwortet ist: Dort ist die eigene Antwort gefüllt. */
    var turns by rememberSaveable { mutableIntStateOf(0b010) }
    var answered by rememberSaveable { mutableIntStateOf(0) }
    /** Was Gleisbuch zur Antwort sagt, während es weiterfährt. */
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(at) {
        if (way.at.value != at.toFloat()) {
            haptics.swoosh()
            way.go(at, if (kotlin.math.abs(at - way.at.value) > 1.2f) 1_800 else if (at > way.at.value) 3_000 else 1_500)
            haptics.threshold()
        }
    }
    val asking by remember { derivedStateOf { way.at.value == at.toFloat() && !leaving } }
    val panel = remember { Animatable(1f) }
    LaunchedEffect(asking) { panel.animateTo(if (asking || leaving) 1f else 0f, tween(520, easing = NavMorphEasing)) }
    fun next() { if (at < First.entries.lastIndex) { answered = maxOf(answered, at + 1); at++ } }
    fun answer(o: Option, right: Boolean) {
        if (settling || !asking) return
        haptics.select()
        o.choose()
        said = o.say
        turns = if (right) turns or (1 shl at) else turns and (1 shl at).inv()
        settling = true
        scope.launch { beat(700); settling = false; next() }
    }
    fun back() { if (!settling && asking) { haptics.select(); said = null; at-- } }
    fun leave(pilot: Boolean) {
        if (leaving) return
        leaving = true
        haptics.arrive()
        farewell.start(pilot, if (at == First.Design.ordinal) DESIGN_EYE else FOCUS) {
            // Danach stellt sich gleich der Autopilot vor, auch wenn sein Vorspann schon einmal lief.
            if (pilot) { settings.showAutopilotWelcome(); onAutopilot() }
            settings.finishWelcome(Welcome.Account)
        }
    }
    BackHandler(enabled = at > 0) { back() }

    val audience = visibilityQuestion(account, R.string.welcome_visibility, R.string.welcome_visibility_text)
    // Träwelling hat die Änderung nicht angenommen: zurück an den Halt, dort steht warum.
    LaunchedEffect(audience.problem) { if (audience.problem != null && !leaving && at > First.Audience.ordinal) at = First.Audience.ordinal }

    val rail = railPalette()
    val green = pilotGreen()
    Box(Modifier.fillMaxSize().background(colors.background)) {
        RideFilm(way, First.entries.size, me, FOCUS, turns = turns, ask = First.Audience.ordinal, open = { 1f - panel.value })
        // Unterwegs steht unten, was Gleisbuch verstanden hat, wie beim Autopiloten.
        AnimatedContent(
            said.takeIf { !asking && !leaving }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 72.dp),
            transitionSpec = { (fadeIn(tween(320)) + slideInVertically(tween(420, easing = NavMorphEasing)) { it / 2 }) togetherWith fadeOut(tween(180)) }, contentAlignment = Alignment.Center, label = "said",
        ) { t -> if (t == null) Spacer(Modifier.fillMaxWidth()) else Spoken(t, Modifier.fillMaxWidth(), style = if (t.length < 32) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val lead = maxHeight * (FOCUS + 0.1f)
            val room = maxHeight - lead
            val row = ((room - 280.dp) / STOPS.size).coerceIn(46.dp, 76.dp)
            AnimatedVisibility(
                asking, Modifier.fillMaxSize(),
                enter = fadeIn(tween(300)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 260f)) { it / 8 }, exit = fadeOut(tween(160)), label = "stop",
            ) {
                // Beim Ausblenden steht noch der alte Halt da, nicht schon der nächste.
                // Ohne Animationen kommt der nächste Halt sofort, ohne Ausblenden dazwischen: Dann rückt die Seite hier nach.
                val here = remember { mutableIntStateOf(at) }
                if (asking) here.intValue = at
                val s = First.entries[here.intValue]
                var spoken by remember(s) { mutableStateOf(false) }
                val rest by animateFloatAsState(if (spoken) 1f else 0f, tween(320), label = "rest")
                val rise = Modifier.graphicsLayer { alpha = rest }
                @Composable
                fun Chips(options: List<Option>, pick: (Option, Boolean) -> Unit = ::answer) =
                    AnswerChips(options, { askColor(rail, green, s.ordinal, it) }, rest, settling || s.ordinal < answered, spoken && asking && !settling, pick)
                // Der ganze Platz unter dem Halt: oben die Frage, in der Mitte, worum es geht, unten am Daumen die Antwort.
                Column(
                    Modifier.fillMaxSize().padding(top = lead).verticalScroll(rememberScrollState()).shrink(room).heightIn(min = room).padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    val wide = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    when (s) {
                        First.Hello -> {
                            Ask({ spoken = true }, rest, stringResource(R.string.first_hello, state.shown?.displayName ?: ""), stringResource(R.string.first_hello_text))
                            Journey(wide, row, STOPS.map { (icon, label) -> Triple(icon, stringResource(label), null) }) {
                                Go(stringResource(R.string.first_depart), Modifier.fillMaxWidth()) { haptics.press(); next() }
                            }
                        }
                        First.Audience -> {
                            Ask({ spoken = true }, rest, audience.text, null)
                            Box(rise) { AudienceScene(state.shown?.defaultStatusVisibility, avatar) }
                            Muted(audience.problem ?: audience.hint.orEmpty(), rise, error = audience.problem != null)
                            val keep = stringResource(R.string.welcome_keep)
                            Chips(audience.options.filter { it.label != keep } + Option(keep, Icons.Filled.Check, say = stringResource(R.string.intro_say_keep)) { })
                        }
                        // Die Designwahl füllt die ganze Seite, siehe unten.
                        First.Design -> {
                        }
                    }
                }
            }
        }
        // Der letzte Halt: Das Design füllt den ganzen Bildschirm, und so bleibt es stehen, bis der Schluss alles flutet.
        AnimatedVisibility(at == First.Design.ordinal && (asking || leaving), Modifier.fillMaxSize(), enter = fadeIn(tween(520)), exit = fadeOut(tween(260)), label = "design") {
            DesignStage(
                theme, tour = false, onPick = settings::selectTheme, Modifier.fillMaxSize(),
            ) {
                Text(stringResource(R.string.film_designs), Modifier.padding(top = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Go(stringResource(R.string.first_design_take), Modifier.padding(horizontal = 24.dp).navigationBarsPadding().padding(top = 6.dp, bottom = 20.dp).widthIn(max = 460.dp).fillMaxWidth()) { leave(pilot = true) }
            }
        }
        if (!leaving) FilledTonalButton(onClick = { leave(pilot = false) }, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)) { Text(stringResource(R.string.chat_skip)) }
        if (at > 0 && !leaving) Box(Modifier.statusBarsPadding().padding(12.dp)) { CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) { back() } }
    }
}

/** Höhe des Halts im Bild, dieselbe wie beim Autopiloten. */
private const val FOCUS = 0.27f

/** Eine Frage, gesprochen wie beim Autopiloten; danach erscheint der Hinweis. */
@Composable
private fun Ask(onSpoken: () -> Unit, rest: Float, title: String, text: String?) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Spoken(title, Modifier, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, onSpoken = onSpoken)
    if (text != null) Text(text, Modifier.padding(top = 10.dp).graphicsLayer { alpha = rest }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun Go(label: String, modifier: Modifier, onClick: () -> Unit) = Button(onClick, modifier = modifier.height(60.dp), shapes = ButtonDefaults.shapes()) { Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }

/** Die drei Halte mit ihrem Zeichen und Namen. */
private val STOPS = listOf(
    Icons.Filled.Visibility to R.string.checkin_visibility,
    Icons.Filled.Palette to R.string.profile_design,
    Icons.Filled.AutoMode to R.string.settings_autopilot,
)

/** Eine Strecke mit [stops] (Zeichen, Text, kleine Zeile darüber) in den Linienfarben des Designs. Sie mündet in [end]. */
@Composable
private fun Journey(modifier: Modifier, row: Dp, stops: List<Triple<ImageVector, String, String?>>, onStop: ((Int) -> Unit)? = null, end: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val rail = railPalette()
    val grow = remember { Animatable(0f) }
    // Die Linie wächst von oben, jeder Halt erscheint, wenn sie ankommt.
    LaunchedEffect(Unit) { beat(900); grow.animateTo(stops.size + 1f, tween(1_700, easing = NavMorphEasing)) }
    Column(modifier) {
        stops.forEachIndexed { i, (icon, text, label) ->
            Row(
                Modifier.fillMaxWidth().height(row).then(if (onStop != null) Modifier.clickable(role = Role.Button) { onStop(i) } else Modifier).drawBehind {
                    val x = 40.dp.toPx()
                    val w = 9.dp.toPx()
                    val y = size.height / 2
                    val here = (grow.value - i).coerceIn(0f, 1f) * size.height
                    // Eine Farbe reicht von Halt zu Halt; die erste kommt weich aus dem Netz oben.
                    val above = rail[(i + rail.size - 1) % rail.size]
                    val into = minOf(here, y)
                    if (into > 0f) if (i == 0) drawLine(Brush.verticalGradient(listOf(rail[0].copy(alpha = 0f), rail[0]), 0f, y), Offset(x, 0f), Offset(x, into), w)
                    else drawLine(above, Offset(x, -1f), Offset(x, into), w)
                    if (here > y) { drawLine(rail[i % rail.size], Offset(x, y), Offset(x, here + 1f), w); halt(Offset(x, y), 9.dp.toPx(), colors.background) }
                }.graphicsLayer { alpha = ((grow.value - i - 0.4f) * 2.5f).coerceIn(0f, 1f) }.padding(start = 72.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CompositionLocalProvider(LocalContentColor provides if (icon === Icons.Filled.AutoMode) pilotGreen() else rail[i % rail.size]) { ChipIcon(icon, 36.dp) }
                Column(Modifier.weight(1f)) {
                    if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Das letzte Stück führt in den Knopf.
        Box(Modifier.fillMaxWidth().height(22.dp).drawBehind {
            val p = (grow.value - stops.size).coerceIn(0f, 1f)
            if (p > 0f) drawLine(rail[(stops.size - 1) % rail.size], Offset(40.dp.toPx(), -1f), Offset(40.dp.toPx(), (size.height + 6.dp.toPx()) * p), 9.dp.toPx())
        })
        end()
    }
}

/** Beim ersten Öffnen des Autopiloten nach der Anmeldung: ein Film zeigt, was er kann, und fragt unterwegs seine Einstellungen ab. */
@Composable
fun AutopilotWelcomeScreen(onLater: () -> Unit, account: AccountViewModel = hiltViewModel(), settings: SettingsViewModel = hiltViewModel()) {
    val state by account.state.collectAsStateWithLifecycle()
    val shown = state.shown
    val avatar = LocalMyAvatar.current
    val tag by settings.autopilotTag.collectAsStateWithLifecycle()
    val coRiders by settings.coRiders.collectAsStateWithLifecycle()
    /** „Ja“ gesagt, aber Android die Erlaubnis verweigert: Das bleibt sonst unbemerkt aus. */
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val all = granted.values.all { it }
        if (all) settings.setCoRiders(true)
        refused = !all
    }
    val yes = stringResource(R.string.welcome_yes)
    val no = stringResource(R.string.welcome_no)
    @Composable
    fun yesNo(text: Int, hint: Int, sayYes: Int, sayNo: Int, on: Boolean, scene: @Composable () -> Unit, problem: String? = null, change: (Boolean) -> Unit) = Question(
        stringResource(text), stringResource(hint),
        listOf(Option(yes, Icons.Filled.Check, on, stringResource(sayYes)) { change(true) }, Option(no, Icons.Filled.Close, !on, stringResource(sayNo)) { change(false) }),
        if (on) yes else no, if (on) Icons.Filled.Check else Icons.Filled.Close, problem = problem, scene = scene,
    )
    // Übersteht eine Unterbrechung: Es geht bei der Frage weiter, bei der man war.
    val station = rememberSaveable { mutableIntStateOf(-1) }
    val right = rememberSaveable { mutableIntStateOf(0) }
    val farewell = LocalFarewell.current
    AutopilotIntro(
        remember { IntroState(station, right) },
        listOf(
            // "Später" lässt die Einrichtung offen: Beim nächsten Öffnen stellt er sich wieder vor.
            Question(
                stringResource(R.string.intro_ask_now), stringResource(R.string.intro_ask_now_text),
                listOf(
                    Option(stringResource(R.string.intro_now), Icons.Filled.AutoMode, say = stringResource(R.string.intro_say_now)) { },
                    Option(stringResource(R.string.intro_later), Icons.Filled.Schedule, stay = true) { farewell.start(pilot = false, from = PILOT_EYE, back = true) { station.intValue = -1; onLater() } },
                ),
                yes, Icons.Filled.Check,
            ),
            visibilityQuestion(account, R.string.intro_ask_visibility, R.string.intro_ask_visibility_text, { AudienceScene(shown?.defaultStatusVisibility, avatar) }),
            // Er entscheidet immer aus dem ganzen Weg. Gefragt wird trotzdem, aber beide Antworten sind ein Ja.
            Question(
                stringResource(R.string.intro_ask_model), stringResource(R.string.intro_ask_model_text),
                listOf(R.string.welcome_yes to Icons.Filled.Check, R.string.intro_sure to Icons.Filled.ThumbUp).map { (label, icon) ->
                    Option(stringResource(label), icon, say = stringResource(R.string.intro_say_model_on)) { settings.setAutopilotModel(true) }
                }, yes, Icons.Filled.Check, scene = { AutopilotScene(Modifier.fillMaxWidth(), small = true) },
            ),
            yesNo(R.string.intro_ask_tag, R.string.intro_ask_tag_text, R.string.intro_say_tag_on, R.string.intro_say_tag_off, tag, { TagScene() }, change = settings::setAutopilotTag),
            yesNo(R.string.intro_ask_riders, R.string.co_riders_text, R.string.intro_say_riders_on, R.string.intro_say_riders_off, coRiders, { RidersScene() }, if (refused) stringResource(R.string.intro_riders_refused) else null) { on ->
                refused = false
                if (on) ask.launch(BleCoRiders.permissions().toTypedArray()) else settings.setCoRiders(false)
            },
        ),
    ) { settings.finishWelcome(Welcome.Autopilot) }
}
