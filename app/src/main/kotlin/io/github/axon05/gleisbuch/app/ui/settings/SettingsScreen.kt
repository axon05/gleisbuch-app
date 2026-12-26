package io.github.axon05.gleisbuch.app.ui.settings


import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.requiredWidth
import io.github.axon05.gleisbuch.app.widget.WidgetPreview
import io.github.axon05.gleisbuch.app.data.DemoMode
import io.github.axon05.gleisbuch.app.BuildConfig
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.filled.Info
import io.github.axon05.gleisbuch.app.ui.components.MadeWithPride
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Balance
import io.github.axon05.gleisbuch.app.widget.FeedWidget
import io.github.axon05.gleisbuch.app.widget.StatsWidget
import io.github.axon05.gleisbuch.app.widget.AutopilotWidget
import io.github.axon05.gleisbuch.app.widget.RideWidget
import io.github.axon05.gleisbuch.app.widget.GleisbuchWidget
import io.github.axon05.gleisbuch.app.ui.theme.paletteOf
import androidx.compose.ui.unit.DpSize
import io.github.axon05.gleisbuch.app.widget.FeedWidgetReceiver
import io.github.axon05.gleisbuch.app.widget.StatsWidgetReceiver
import io.github.axon05.gleisbuch.app.widget.AutopilotWidgetReceiver
import io.github.axon05.gleisbuch.app.widget.RideWidgetReceiver
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Sell
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.autopilot.RailPage
import io.github.axon05.gleisbuch.app.ui.theme.gleisbuchBackground
import io.github.axon05.gleisbuch.app.ui.theme.Palette
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.checkin.visibilityLook
import io.github.axon05.gleisbuch.app.ui.components.LineSection
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.navigation.SettingsPage
import io.github.axon05.gleisbuch.app.autopilot.BleCoRiders
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice
import io.github.axon05.gleisbuch.app.ui.theme.paletteFor

internal val themeNames = mapOf(
    ThemeChoice.NACHTGLEIS to (R.string.theme_nachtgleis to R.string.theme_nachtgleis_text),
    ThemeChoice.MORGENROT to (R.string.theme_morgenrot to R.string.theme_morgenrot_text),
    ThemeChoice.TAGESLICHT to (R.string.theme_tageslicht to R.string.theme_tageslicht_text),
    ThemeChoice.SAISONAL to (R.string.theme_saisonal to R.string.theme_saisonal_text),
    ThemeChoice.MATERIAL_YOU to (R.string.theme_material_you to R.string.theme_material_you_text),
    ThemeChoice.SCHLICHT to (R.string.theme_schlicht to R.string.theme_schlicht_text),
    ThemeChoice.PRIDE to (R.string.theme_pride to R.string.theme_pride_text),
    ThemeChoice.FUEHRERSTAND to (R.string.theme_fuehrerstand to R.string.theme_fuehrerstand_text),
    ThemeChoice.NACHTZUG to (R.string.theme_nachtzug to R.string.theme_nachtzug_text),
    ThemeChoice.SALONWAGEN to (R.string.theme_salonwagen to R.string.theme_salonwagen_text),
    ThemeChoice.KIRSCHBLUETE to (R.string.theme_kirschbluete to R.string.theme_kirschbluete_text),
    ThemeChoice.SIGNAL to (R.string.theme_signal to R.string.theme_signal_text),
    ThemeChoice.TRANS to (R.string.theme_trans to R.string.theme_trans_text),
)

private enum class Dialog { LOGOUT, DELETE }

/** Einstellungen als Linie: Jeder Halt ist eine Seite und zeigt gleich, was dort gerade gilt. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onPage: (SettingsPage) -> Unit, viewModel: SettingsViewModel = hiltViewModel(), account: AccountViewModel = hiltViewModel()) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val state by account.state.collectAsStateWithLifecycle()
    val tags by account.defaultTags.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val s = state.shown
    val visibility = visibilityLook(s?.defaultStatusVisibility)?.let { stringResource(it.label) }
    val checkin = listOfNotNull(visibility, tags.joinToString(" · ") { it.value }.ifEmpty { null }).joinToString(" · ").ifEmpty { stringResource(R.string.settings_checkin_hint) }
    RailPage(
        stops = (0..10).toList(),
        planSize = 130.dp,
        onBack = onBack,
        header = { Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) },
        footer = { MadeWithPride() },
    ) {
        Stop(0) { SettingsRow(R.string.settings_checkin, Icons.Filled.Train, checkin) { onPage(SettingsPage.CHECKIN) } }
        Stop(1) { SettingsRow(R.string.settings_privacy, Icons.Filled.Lock, stringResource(if (s?.privateProfile == true) R.string.private_profile else R.string.settings_privacy_hint)) { onPage(SettingsPage.PRIVACY) } }
        Stop(2) { SettingsRow(R.string.settings_profile, Icons.Filled.Person, s?.displayName ?: stringResource(R.string.settings_profile_hint)) { onPage(SettingsPage.PROFILE) } }
        Stop(3) { SettingsRow(R.string.settings_autopilot, Icons.Filled.AutoMode, stringResource(R.string.settings_autopilot_hint)) { onPage(SettingsPage.AUTOPILOT) } }
        Stop(4) { SettingsRow(R.string.profile_design, Icons.Filled.Palette, stringResource(themeNames.getValue(theme).first)) { onPage(SettingsPage.DESIGN) } }
        Stop(5) { SettingsRow(R.string.settings_widgets, Icons.Filled.Widgets, stringResource(R.string.settings_widgets_hint)) { onPage(SettingsPage.WIDGETS) } }
        Stop(6) { SettingsRow(R.string.settings_app, Icons.Filled.BugReport, stringResource(R.string.settings_app_hint)) { onPage(SettingsPage.APP) } }
        Stop(7) { SettingsRow(R.string.settings_feedback, Icons.Filled.Forum, stringResource(R.string.settings_feedback_hint)) { onPage(SettingsPage.FEEDBACK) } }
        Stop(8) { SettingsRow(R.string.settings_legal, Icons.Filled.Balance, stringResource(R.string.settings_legal_hint)) { onPage(SettingsPage.LEGAL) } }
        Stop(9) { SettingsRow(R.string.settings_logout, Icons.AutoMirrored.Filled.ExitToApp) { dialog = Dialog.LOGOUT } }
        Stop(10) { SettingsRow(R.string.settings_delete, Icons.Filled.Delete, danger = true) { dialog = Dialog.DELETE } }
    }

    when (dialog) {
        Dialog.LOGOUT -> Confirm(
            title = R.string.settings_logout,
            text = R.string.settings_logout_text,
            confirm = R.string.settings_logout,
            danger = false,
            onDismiss = { dialog = null },
            onConfirm = viewModel::logout,
        )
        Dialog.DELETE -> Confirm(
            title = R.string.settings_delete_title,
            text = R.string.settings_delete_text,
            confirm = R.string.settings_delete,
            danger = true,
            onDismiss = { dialog = null },
            onConfirm = viewModel::eraseEverything,
        )
        null -> Unit
    }
}

/** Die Unterseiten der Einstellungen. */
@Composable
fun SettingsPageScreen(page: SettingsPage, onBack: () -> Unit, onDebugLog: () -> Unit, onPage: (SettingsPage) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) = when (page) {
    SettingsPage.CHECKIN -> CheckinPage(onBack)
    SettingsPage.PRIVACY -> PrivacyPage(onBack)
    SettingsPage.PROFILE -> ProfilePage(onBack)
    SettingsPage.AUTOPILOT -> SettingsPageFrame(stringResource(R.string.settings_autopilot), onBack) { AutopilotSection(viewModel) }
    SettingsPage.DESIGN -> {
        val current by viewModel.theme.collectAsStateWithLifecycle()
        // Dieselbe Bühne wie bei der Einrichtung, über die ganze Seite.
        io.github.axon05.gleisbuch.app.ui.auth.DesignStage(
            current, tour = false, onPick = viewModel::selectTheme, Modifier.fillMaxSize(),
            above = {
                Row(Modifier.statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack)
                    Text(stringResource(R.string.profile_design), Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                }
            },
        ) { Spacer(Modifier.navigationBarsPadding().height(36.dp)) }
    }
    SettingsPage.WIDGETS -> {
        val theme by viewModel.theme.collectAsStateWithLifecycle()
        val dark = androidx.compose.foundation.isSystemInDarkTheme()
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val line = MaterialTheme.colorScheme.primary
        val stagger = rememberStagger()
        fun <T : GlanceAppWidgetReceiver> pin(receiver: Class<T>, widget: GleisbuchWidget) {
            // Android fragt selbst nach; erst danach liegt das Widget auf dem Startbildschirm.
            scope.launch { runCatching { GlanceAppWidgetManager(context).requestPinGlanceAppWidget(receiver, preview = widget.apply { fixed = sample(context).copy(palette = paletteOf(context, theme, dark)) }, previewSize = DpSize(300.dp, 130.dp)) } }
        }
        SettingsPageFrame(stringResource(R.string.settings_widgets), onBack) {
            Text(stringResource(R.string.widget_size_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LineSection(stringResource(R.string.widget_ride), Icons.Filled.Train, line, stagger, 0, first = true) {
                Text(stringResource(R.string.widget_ride_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                WidgetPreview(::RideWidget, Modifier.padding(top = 10.dp).clip(RoundedCornerShape(24.dp)).pinOnTap { pin(RideWidgetReceiver::class.java, RideWidget()) })
            }
            LineSection(stringResource(R.string.widget_autopilot), Icons.Filled.AutoMode, line, stagger, 1) {
                Text(stringResource(R.string.widget_autopilot_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                WidgetPreview(::AutopilotWidget, Modifier.padding(top = 10.dp).clip(RoundedCornerShape(24.dp)).pinOnTap { pin(AutopilotWidgetReceiver::class.java, AutopilotWidget()) })
            }
            LineSection(stringResource(R.string.widget_stats), Icons.Filled.Person, line, stagger, 2) {
                Text(stringResource(R.string.widget_stats_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                WidgetPreview(::StatsWidget, Modifier.padding(top = 10.dp).clip(RoundedCornerShape(24.dp)).pinOnTap { pin(StatsWidgetReceiver::class.java, StatsWidget()) })
            }
            LineSection(stringResource(R.string.widget_feed), Icons.Filled.Group, line, stagger, 3, last = true) {
                Text(stringResource(R.string.widget_feed_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                WidgetPreview(::FeedWidget, Modifier.padding(top = 10.dp).clip(RoundedCornerShape(24.dp)).pinOnTap { pin(FeedWidgetReceiver::class.java, FeedWidget()) })
            }
        }
    }
    SettingsPage.FEEDBACK -> FeedbackPage(onBack)
    SettingsPage.LEGAL -> LegalPage(onBack, onLicenses = { onPage(SettingsPage.LICENSES) })
    SettingsPage.LICENSES -> LicensesPage(onBack)
    SettingsPage.APP -> {
        val line = MaterialTheme.colorScheme.primary
        val stagger = rememberStagger()
        SettingsPageFrame(stringResource(R.string.settings_app), onBack) {
            val context = LocalContext.current
            val haptics = io.github.axon05.gleisbuch.app.ui.components.rememberHaptics()
            var taps by remember { mutableIntStateOf(0) }
            // Wie bei Android selbst: siebenmal auf die Version tippen macht zum Entwickler.
            val developer = DemoMode.on || taps >= 7
            val count = if (developer) 4 else 3
            val greeting by viewModel.greeting.collectAsStateWithLifecycle()
            SettingsStop(stringResource(R.string.greeting_film), Icons.Filled.WavingHand, line, stagger, 0, count, stringResource(R.string.greeting_film_text), checked = greeting, onChecked = viewModel::setGreeting)
            SettingsStop(stringResource(R.string.debug_log_title), Icons.Filled.Description, line, stagger, 1, count, stringResource(R.string.debug_log_text), onClick = onDebugLog)
            SettingsStop(stringResource(R.string.app_version), Icons.Filled.Info, line, stagger, 2, count, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", onClick = {
                if (taps < 7) { taps++; if (taps == 7) haptics.confirm() else if (taps > 2) haptics.select() }
            })
            if (developer) SettingsStop(
                stringResource(R.string.demo_mode), Icons.Filled.BugReport, line, stagger, 3, count, stringResource(R.string.demo_mode_text),
                checked = DemoMode.on, onChecked = { DemoMode.switch(context, it) },
            )
        }
    }
}

/** Modell an oder aus, Mitfahrer per Bluetooth an oder aus. Bluetooth fragt beim Einschalten nach dem Recht. */
@Composable
private fun AutopilotSection(viewModel: SettingsViewModel, account: AccountViewModel = hiltViewModel()) {
    val model by viewModel.autopilotModel.collectAsStateWithLifecycle()
    val tag by viewModel.autopilotTag.collectAsStateWithLifecycle()
    val coRiders by viewModel.coRiders.collectAsStateWithLifecycle()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) viewModel.setCoRiders(true)
    }
    val line = MaterialTheme.colorScheme.primary
    val stagger = rememberStagger()
    val state by account.state.collectAsStateWithLifecycle()
    val again by viewModel.autopilotWelcome.collectAsStateWithLifecycle()
    val res = androidx.compose.ui.platform.LocalResources.current
    var problem by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(account) { account.errors.collect { problem = it.text(res) } }
    LineSection(stringResource(R.string.welcome_autopilot_visibility), Icons.Filled.Visibility, line, stagger, 0, first = true) {
        Text(stringResource(R.string.autopilot_visibility_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        io.github.axon05.gleisbuch.app.ui.checkin.VisibilityChoice(state.shown?.defaultStatusVisibility, line) { problem = null; account.change("defaultStatusVisibility", it) }
        (problem ?: state.failed?.takeIf { state.shown == null }?.text(res))?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
    SettingsStop(stringResource(R.string.autopilot_model), Icons.Filled.AutoMode, line, stagger, 1, 5, stringResource(R.string.autopilot_model_text), checked = model, onChecked = viewModel::setAutopilotModel)
    SettingsStop(stringResource(R.string.autopilot_tag), Icons.Filled.Sell, line, stagger, 2, 5, stringResource(R.string.autopilot_tag_text), checked = tag, onChecked = viewModel::setAutopilotTag)
    SettingsStop(stringResource(R.string.co_riders), Icons.Filled.Group, line, stagger, 3, 5, stringResource(R.string.co_riders_text), checked = coRiders, onChecked = { on ->
        if (on) ask.launch(BleCoRiders.permissions().toTypedArray()) else viewModel.setCoRiders(false)
    })
    SettingsStop(
        stringResource(R.string.welcome_again), Icons.Filled.Replay, line, stagger, 4, 5,
        stringResource(if (again == true) R.string.welcome_again_ready else R.string.welcome_again_text), onClick = viewModel::showAutopilotWelcome,
    )
}

@Composable
private fun Confirm(title: Int, text: Int, confirm: Int, danger: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(text)) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) {
                Text(
                    stringResource(confirm),
                    color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Ein Halt der Übersicht: Symbol, Name, darunter was gerade gilt. */
@Composable
private fun SettingsRow(title: Int, icon: ImageVector, text: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { haptics.select(); onClick() }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = ink)
            }
            if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!danger) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Die Vorschau selbst ist der Knopf. Sie enthält eine Android-Ansicht, darum liegt der Tipp darüber. */
@Composable
private fun Modifier.pinOnTap(onTap: () -> Unit): Modifier {
    val label = stringResource(R.string.widget_add)
    return clickable(onClickLabel = label, role = Role.Button, onClick = onTap)
}
