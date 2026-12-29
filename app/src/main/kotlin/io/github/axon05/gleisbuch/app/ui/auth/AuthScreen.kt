package io.github.axon05.gleisbuch.app.ui.auth

import androidx.compose.foundation.layout.requiredWidth
import kotlinx.coroutines.currentCoroutineContext
import io.github.axon05.gleisbuch.app.ui.settings.SettingsViewModel
import io.github.axon05.gleisbuch.app.ui.theme.GleisbuchTheme
import io.github.axon05.gleisbuch.app.ui.theme.LocalPalette
import io.github.axon05.gleisbuch.app.ui.theme.Nachtgleis
import io.github.axon05.gleisbuch.app.ui.checkin.LineRush
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.MotionDurationScale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.background
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedContent
import android.net.ConnectivityManager
import android.content.ActivityNotFoundException
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.activity.compose.BackHandler
import io.github.axon05.gleisbuch.app.ui.SitePage
import io.github.axon05.gleisbuch.app.ui.openSite
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.axon05.gleisbuch.app.BuildConfig
import io.github.axon05.gleisbuch.app.data.DirectTraewelling
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import kotlinx.coroutines.delay
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R

/** So oft aufs Logo tippen, dann erscheint im Debug-Build die Test-Anmeldung. */
private const val SECRET_TAPS = 7

/** Die Halte des Vorspanns und wie lange er an jedem bleibt. */
private val STAY = listOf(3_200L, 7_000L, 8_500L, 6_500L, 9_000L, 7_000L)
private const val DESIGNS = 4
/** Höhe des Halts im Bild. */
private const val FOCUS = 0.17f

/**
 * Der erste Bildschirm ohne Konto: eine Fahrt durch das, was Gleisbuch kann. Sie läuft von selbst, Wischen übernimmt sie,
 * und der Knopf zum Anmelden ist von Anfang an da. Passwörter gibt es hier nicht. [onBack] nur in der Vorschau (Debug).
 */
@Composable
fun AuthScreen(viewModel: AuthViewModel = hiltViewModel(), settings: SettingsViewModel = hiltViewModel(), onBack: (() -> Unit)? = null) {
    // Die Anmeldung trägt immer Nachtgleis, das Gesicht der App. Das gewählte Design gilt erst dahinter.
    val palette = Nachtgleis
    val view = androidx.compose.ui.platform.LocalView.current
    // Uhr und Akku hell auf dunkel; danach wieder so, wie das eigene Design sie braucht.
    val light = !LocalPalette.current.dark
    DisposableEffect(light) {
        val bars = (view.context as? android.app.Activity)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        fun set(on: Boolean) { bars?.isAppearanceLightStatusBars = on; bars?.isAppearanceLightNavigationBars = on }
        val frame = view.post { set(false) }
        onDispose { if (frame) set(light) }
    }
    GleisbuchTheme(palette) { AuthPage(viewModel, settings, onBack) }
}

@Composable
private fun AuthPage(viewModel: AuthViewModel, settings: SettingsViewModel, onBack: (() -> Unit)?) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val theme by settings.theme.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    var taps by remember { mutableIntStateOf(0) }
    var explain by rememberSaveable { mutableStateOf(false) }
    /** Was schiefging, bevor der Browser überhaupt offen war. */
    var stuck by remember { mutableStateOf<Int?>(null) }
    val secret = taps >= SECRET_TAPS

    LaunchedEffect(viewModel) {
        viewModel.open.collect { url ->
            // Custom Tab statt WebView: Die Anmeldedaten tippt man bei Träwelling im echten Browser, nicht bei uns.
            val tint = CustomTabColorSchemeParams.Builder().setToolbarColor(colors.background.toArgb()).build()
            try {
                // Testversion: Ein eigenes Fenster, denn der Rücksprung aus dem Browser landete in der richtigen App.
                if (io.github.axon05.gleisbuch.app.BuildConfig.TRIAL) context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).setClassName(context, "app.gleisbuch.messung.Anmeldefenster"))
                else CustomTabsIntent.Builder().setShowTitle(true).setDefaultColorSchemeParams(tint).build().launchUrl(context, Uri.parse(url))
            } catch (_: ActivityNotFoundException) {
                stuck = R.string.auth_no_browser
            }
        }
    }
    androidx.lifecycle.compose.LifecycleStartEffect(viewModel) {
        viewModel.onVisible(true)
        onStopOrDispose { viewModel.onVisible(false) }
    }
    if (onBack != null) androidx.activity.compose.BackHandler(onBack = onBack)

    val last = STAY.lastIndex
    val expired by viewModel.expired.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    // Schon einmal angemeldet: gleich zum letzten Halt, ohne die Vorstellung der App.
    LaunchedEffect(expired) { if (expired == true) page = last }
    var touched by rememberSaveable { mutableStateOf(false) }
    val way = remember { FilmWay(page) }
    LaunchedEffect(page) { way.go(page, (1_700 * kotlin.math.abs(page - way.at.value)).toInt().coerceIn(500, 2_600)) }
    /** Zählt Berührungen: Jede hält das Karussell an, fünf Sekunden nach der letzten dreht es weiter. */
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(page, touches, touched, explain, secret, state.busy, state.waiting, expired) {
        // Wer gerade liest, tippt oder sich anmeldet, wird nicht unterbrochen.
        if (explain || secret || state.busy || state.waiting || expired != false || currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        delay(if (touched || touches > 0) RESUME else STAY[page])
        touched = false
        touches = 0
        page = if (page == last) 0 else page + 1
    }
    fun go(to: Int) { touched = true; if (to in 0..last && to != page) { haptics.tab(); page = to } }
    fun signIn() {
        haptics.press()
        touched = true
        stuck = if (context.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null) R.string.auth_offline else null
        if (stuck == null) viewModel.start()
    }

    Box(
        Modifier.fillMaxSize().background(colors.background).pointerInput(Unit) {
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); if (e.type != androidx.compose.ui.input.pointer.PointerEventType.Move) touches++ } }
        },
    ) {
        val small = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp < SMALL
        val focus = if (small) 0.11f else FOCUS
        RideFilm(way, STAY.size, null, focus, pilot = 2)
        BoxWithConstraints(
            Modifier.fillMaxSize().pointerInput(Unit) {
                var pulled = 0f
                detectHorizontalDragGestures(onDragStart = { pulled = 0f }, onDragEnd = { if (pulled < -60.dp.toPx()) go(page + 1) else if (pulled > 60.dp.toPx()) go(page - 1) }) { change, dx -> change.consume(); pulled += dx }
            },
        ) {
            val tall = maxHeight
            val full = maxWidth
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(tall * (focus + 0.09f)))
                AnimatedContent(
                    page, Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = { (fadeIn(tween(420, delayMillis = 480)) + slideInVertically(tween(620, delayMillis = 420, easing = NavMorphEasing)) { it / 10 }) togetherWith fadeOut(tween(260)) },
                    label = "stop",
                ) { p ->
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                    val room = maxHeight
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).shrink(room).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        when (p) {
                            0 -> {
                                AppIcon(
                                    size = 96.dp,
                                    modifier = Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                                        touched = true
                                        if (taps < SECRET_TAPS) {
                                            taps++
                                            if (taps == SECRET_TAPS) haptics.confirm() else if (taps > 2) haptics.select()
                                        }
                                    },
                                )
                                Text(stringResource(R.string.app_name), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black, color = colors.onBackground, maxLines = 1)
                                Text(stringResource(R.string.auth_subtitle), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                            }
                            1 -> Scene(R.string.auth_stop_checkin, R.string.auth_stop_checkin_text) { CheckinScene(it) }
                            2 -> Scene(R.string.auth_stop_autopilot, R.string.auth_stop_autopilot_text) { AutopilotScene(it) }
                            3 -> Scene(R.string.auth_stop_friends, R.string.auth_stop_friends_text) { FriendsScene(it) }
                            DESIGNS -> Scene(R.string.film_designs, null) { DesignStage(theme, tour = true, onPick = { touched = true; settings.selectTheme(it) }, Modifier.requiredWidth(full).height(290.dp), backdrop = false, eye = 0.27f, button = 58.dp) }
                            else -> Scene(if (expired == true) R.string.auth_again else R.string.auth_stop_account, if (expired == true) R.string.auth_again_text else R.string.auth_stop_account_text) {
                                Row(it, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = colors.primary, modifier = Modifier.size(28.dp))
                                    Text(stringResource(R.string.auth_password_note), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
                }
                Dots(page, last + 1, ::go)
                Column(
                    Modifier.fillMaxWidth().heightIn(max = tall * 0.6f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val problem = stuck?.let { stringResource(it) } ?: state.problem?.let { p ->
                        state.serverMessage ?: stringResource(
                            when (p) {
                                AuthProblem.CANCELLED -> R.string.auth_error_cancelled
                                AuthProblem.SUSPENDED -> R.string.auth_error_suspended
                                AuthProblem.TRAEWELLING -> R.string.auth_error_traewelling
                                AuthProblem.EXPIRED -> R.string.auth_error_expired
                                AuthProblem.OFFLINE -> R.string.auth_offline
                            },
                        )
                    }
                    // Das Signal steht auf Rot, bis man es noch einmal versucht.
                    val note = problem ?: if (state.waiting) stringResource(R.string.auth_waiting) else null
                    if (note != null) Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LoginSignal(stop = problem != null)
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = if (problem != null) colors.error else colors.onSurface)
                    }
                    // Darum hat das Träwelling-Team gebeten: Schon vor der Anmeldung ist klar, dass die App nicht von ihnen ist.
                    Text(stringResource(R.string.auth_independent), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.auth_terms), Modifier.padding(top = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    Button(::signIn, modifier = Modifier.fillMaxWidth().height(60.dp), enabled = !state.busy, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(if (problem != null) R.string.retry else R.string.auth_traewelling_button), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    FlowRow(horizontalArrangement = Arrangement.Center) {
                        TextButton(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = if (small) 6.dp else 9.dp), onClick = { context.openSite(SitePage.TERMS) }) { Text(stringResource(R.string.legal_terms), style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge) }
                        TextButton(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = if (small) 6.dp else 9.dp), onClick = { context.openSite(SitePage.PRIVACY) }) { Text(stringResource(R.string.legal_privacy), style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge) }
                        TextButton(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = if (small) 6.dp else 9.dp), onClick = { haptics.select(); touched = true; explain = !explain }) { Text(stringResource(R.string.auth_what_is), style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge) }
                    }
                    AnimatedVisibility(explain) {
                        Text(stringResource(R.string.auth_what_is_text), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                    AnimatedVisibility(secret) {
                        Column(Modifier.fillMaxWidth()) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = { io.github.axon05.gleisbuch.app.data.DemoMode.switch(context, true) }, enabled = !state.busy,
                                shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(56.dp),
                            ) { Text(stringResource(R.string.demo_mode)) }
                            if (BuildConfig.DEBUG) DirectLogin(viewModel, enabled = !state.busy)
                        }
                    }
                }
            }
        }
        // Zurück aus dem Browser: Die Kamera rast die Linie entlang, bis das Konto da ist.
        AnimatedVisibility(state.busy, enter = fadeIn(tween(260)), exit = fadeOut(tween(420))) { LineRush(colors.primary, stringResource(R.string.app_name), stringResource(R.string.film_signing_in)) }
    }
}

/** Ein Lichtsignal: Gelb pulsiert, solange die App wartet, Rot heißt, es ging nicht weiter. */
@Composable
private fun LoginSignal(stop: Boolean) {
    val colors = MaterialTheme.colorScheme
    val time = io.github.axon05.gleisbuch.app.ui.autopilot.rememberMovingTime()
    val amber = Color(0xFFFFC94D)
    val red = Color(0xFFFF5A52)
    androidx.compose.foundation.Canvas(Modifier.size(width = 22.dp, height = 42.dp)) {
        drawRoundRect(colors.surfaceContainerHighest, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width / 2))
        val r = size.width * 0.29f
        val top = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.28f)
        val low = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.72f)
        drawCircle(red.copy(alpha = if (stop) 1f else 0.18f), r, top)
        drawCircle(amber.copy(alpha = if (stop) 0.18f else 0.65f + 0.35f * kotlin.math.sin(time() * 4f)), r, low)
    }
}

/** Ein Halt des Vorspanns: groß, was es gibt, ein Satz dazu, darunter die Szene. */
@Composable
private fun Scene(title: Int, text: Int?, content: @Composable (Modifier) -> Unit) {
    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
    if (text != null) Text(stringResource(text), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    content(Modifier.padding(top = 18.dp).widthIn(max = 460.dp).fillMaxWidth())
}

/** An welchem Halt man ist; antippen fährt hin. */
@Composable
private fun Dots(page: Int, count: Int, onGo: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            val label = stringResource(R.string.film_stop, i + 1, count)
            Box(
                Modifier.size(width = 36.dp, height = 44.dp).selectable(i == page, remember { MutableInteractionSource() }, null, role = Role.Tab) { onGo(i) }.semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                val w by animateDpAsState(if (i == page) 26.dp else 9.dp, tween(360, easing = NavMorphEasing), label = "dot")
                Box(Modifier.size(width = w, height = 9.dp).background(if (i <= page) colors.primary else colors.outlineVariant, CircleShape))
            }
        }
    }
}

/** Nur Debug: Anmeldung mit einer anderen Träwelling-Anwendung als der eingebauten. */
@Composable
private fun DirectLogin(viewModel: AuthViewModel, enabled: Boolean) {
    var clientId by rememberSaveable { mutableStateOf(DirectTraewelling.CLIENT_ID) }
    Spacer(Modifier.height(16.dp))
    Text("Test: andere Träwelling-Anwendung", style = MaterialTheme.typography.titleSmall)
    Text(
        "Träwelling-Anwendung nicht vertraulich, Weiterleitung ${io.github.axon05.gleisbuch.app.data.DirectTraewelling.REDIRECT}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    androidx.compose.material3.OutlinedTextField(
        value = clientId,
        onValueChange = { clientId = it.trim() },
        label = { Text("Client-ID") },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
    androidx.compose.material3.OutlinedButton(
        onClick = { viewModel.start(clientId) },
        enabled = enabled && clientId.isNotBlank(),
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) { Text("Anmelden (Test)") }
}
