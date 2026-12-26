package io.github.axon05.gleisbuch.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.DefaultTag
import io.github.axon05.gleisbuch.app.data.SettingsError
import io.github.axon05.gleisbuch.app.data.TagKeys
import io.github.axon05.gleisbuch.app.data.Transport
import io.github.axon05.gleisbuch.app.ui.autopilot.ChipIcon
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.checkin.PurposeChoice
import io.github.axon05.gleisbuch.app.ui.checkin.TagSheet
import io.github.axon05.gleisbuch.app.ui.checkin.VisibilityChoice
import io.github.axon05.gleisbuch.app.ui.checkin.transportIcon
import io.github.axon05.gleisbuch.app.ui.components.DashedCard
import io.github.axon05.gleisbuch.app.ui.components.LineSection
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.posts.tagLabel
import io.github.axon05.gleisbuch.app.ui.posts.tagValue
import io.github.axon05.gleisbuch.app.ui.social.PrivacySection
import io.github.axon05.gleisbuch.shared.TrwlSettings
import io.github.axon05.gleisbuch.shared.TrwlTag
import io.github.axon05.gleisbuch.shared.UserSummary

/** Lädt die Konto-Einstellungen und zeigt darunter, wenn eine Änderung nicht geklappt hat. */
@Composable
private fun AccountPage(title: Int, onBack: () -> Unit, viewModel: AccountViewModel, content: @Composable (TrwlSettings) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val res = LocalResources.current
    LaunchedEffect(viewModel) { viewModel.errors.collect { snack.showSnackbar(it.text(res)) } }
    Box {
        SettingsPageFrame(stringResource(title), onBack) {
            val shown = state.shown
            when {
                shown != null -> content(shown)
                state.failed != null -> {
                    DashedCard(state.failed!!.text(res), "", Modifier.fillMaxWidth())
                    OutlinedButton(viewModel::refresh, modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.retry)) }
                }
                else -> LoadingIndicator(Modifier.align(Alignment.CenterHorizontally).padding(32.dp))
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

internal fun SettingsError.text(res: android.content.res.Resources): String = when (this) {
    SettingsError.Offline -> res.getString(R.string.checkin_error_offline)
    SettingsError.SignInAgain -> res.getString(R.string.account_sign_in_again)
    SettingsError.Simulation -> res.getString(R.string.account_simulation)
    SettingsError.NotApplied -> res.getString(R.string.account_not_applied)
    is SettingsError.Rejected -> message.ifBlank { res.getString(R.string.sightings_error) }
}

/**
 * Samsung zeigt Pille und Now Bar nur für ausgewählte Apps. Der Schalter in den Entwickleroptionen hebt das auf, aber
 * davon erfährt die App nichts: Deshalb ist das eine Hilfe und keine Fehlermeldung.
 */
private fun samsungHoldsBackPill(context: android.content.Context): Boolean =
    android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true) && android.os.Build.VERSION.SDK_INT >= 36 &&
        !context.getSystemService(android.app.NotificationManager::class.java).canPostPromotedNotifications()

@Composable
private fun SamsungPillHelp(line: Color) {
    var open by rememberSaveable { mutableStateOf(false) }
    StopChip(stringResource(R.string.live_samsung), line, { open = !open }, selected = open) { ChipIcon(Icons.Filled.Timelapse) }
    AnimatedVisibility(open) {
        Text(stringResource(R.string.live_samsung_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Womit jeder Check-in von Hand beginnt. */
@Composable
internal fun CheckinPage(onBack: () -> Unit, viewModel: AccountViewModel = hiltViewModel()) {
    val line = MaterialTheme.colorScheme.primary
    val stagger = rememberStagger()
    val purpose by viewModel.purpose.collectAsStateWithLifecycle()
    val live by viewModel.liveRide.collectAsStateWithLifecycle()
    val toot by viewModel.toot.collectAsStateWithLifecycle()
    val context = LocalContext.current
    AccountPage(R.string.settings_checkin, onBack, viewModel) { s ->
        Text(stringResource(R.string.settings_checkin_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
        LineSection(stringResource(R.string.checkin_visibility), Icons.Filled.Visibility, line, stagger, 0, first = true) {
            VisibilityChoice(s.defaultStatusVisibility, line) { viewModel.change("defaultStatusVisibility", it) }
        }
        LineSection(stringResource(R.string.checkin_purpose), Icons.Filled.Work, line, stagger, 1) { PurposeChoice(purpose, line, viewModel::setPurpose) }
        if (s.mastodon != null) LineSection(stringResource(R.string.settings_mastodon), Icons.Filled.Share, line, stagger, 2) {
            StopChip(stringResource(R.string.checkin_toot), line, { viewModel.setToot(!toot) }, selected = toot) { ChipIcon(Icons.Filled.Share) }
            Text(stringResource(R.string.settings_mastodon_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LineSection(stringResource(R.string.live_setting), Icons.Filled.Timelapse, line, stagger, 3) {
            StopChip(stringResource(R.string.live_setting_chip), line, { viewModel.setLiveRide(!live) }, selected = live) { ChipIcon(Icons.Filled.Timelapse) }
            Text(stringResource(R.string.live_setting_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (live && remember { samsungHoldsBackPill(context) }) SamsungPillHelp(line)
        }
        LineSection(stringResource(R.string.default_tags), Icons.Filled.Sell, line, stagger, 4, last = true) { DefaultTags(viewModel, line) }
    }
}

private val TRANSPORT_LOOKS = mapOf(
    Transport.EXPRESS to ("express" to R.string.tt_express), Transport.REGIONAL to ("regional" to R.string.tt_regional),
    Transport.SUBURBAN to ("suburban" to R.string.tt_suburban), Transport.SUBWAY to ("subway" to R.string.tt_subway),
    Transport.TRAM to ("tram" to R.string.tt_tram), Transport.BUS to ("bus" to R.string.tt_bus), Transport.FERRY to ("ferry" to R.string.tt_ferry),
)

/** Alles außer Fernverkehr: So weit reicht das Deutschlandticket. */
private val LOCAL = TRANSPORT_LOOKS.keys - Transport.EXPRESS

/** Tags, die jeder neue Check-in von selbst bekommt, auf Wunsch nur in bestimmten Verkehrsmitteln. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DefaultTags(viewModel: AccountViewModel, line: Color) {
    val tags by viewModel.defaultTags.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LaunchedEffect(Unit) { viewModel.loadSuggestions() }
    /** Schlüssel, dessen Wert gerade gewählt wird, und welche Regel er ersetzt (-1: neue). */
    var editing by remember { mutableStateOf<Pair<String, Int>?>(null) }
    fun replace(i: Int, tag: DefaultTag) = viewModel.setDefaultTags(tags.toMutableList().also { it[i] = tag })
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.default_tags_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        tags.forEachIndexed { i, tag ->
            val (icon, label) = tagLabel(tag.key)
            Column {
                StopChip("${label ?: tag.key}: ${tagValue(TrwlTag(tag.key, tag.value))}", line, { editing = tag.key to i }, selected = true) { ChipIcon(icon) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 12.dp)) {
                    StopChip(stringResource(R.string.default_tags_everywhere), line, { haptics.select(); replace(i, tag.copy(transports = emptySet())) }, selected = tag.transports.isEmpty()) { ChipIcon(Icons.Filled.Check) }
                    TRANSPORT_LOOKS.forEach { (t, look) ->
                        StopChip(stringResource(look.second), line, { haptics.select(); replace(i, tag.copy(transports = if (t in tag.transports) tag.transports - t else tag.transports + t)) }, selected = t in tag.transports) {
                            ChipIcon(transportIcon(look.first))
                        }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(TagKeys.TICKET, TagKeys.TRAVEL_CLASS, TagKeys.SOCIAL_STATUS).forEach { key ->
                val (icon, label) = tagLabel(key)
                StopChip("+ ${label ?: key}", line, { haptics.select(); editing = key to -1 }) { ChipIcon(icon) }
            }
            StopChip(stringResource(R.string.tags_own), line, { editing = "" to -1 }) { ChipIcon(Icons.Filled.Edit) }
        }
    }
    editing?.let { (key, at) ->
        TagSheet(
            key, tags.getOrNull(at)?.value.orEmpty(), suggestions, line,
            onSave = { k, v ->
                editing = null
                if (at >= 0) replace(at, tags[at].copy(value = v))
                // Das Deutschlandticket gilt nie im Fernverkehr, also gleich so vorschlagen.
                else viewModel.setDefaultTags(tags + DefaultTag(k, v, if (k == TagKeys.TICKET && v == "Deutschlandticket") LOCAL else emptySet()))
            },
            onRemove = if (at >= 0) ({ editing = null; viewModel.setDefaultTags(tags.filterIndexed { i, _ -> i != at }) }) else null,
            onDismiss = { editing = null },
        )
    }
}

private val HIDE_DAYS = listOf(null, 1, 7, 14, 30, 90, 365)
private val FRIEND_CHECKIN = listOf("forbidden" to R.string.friend_checkin_nobody, "friends" to R.string.friend_checkin_friends, "list" to R.string.friend_checkin_trusted)

/** Wer was sieht, wer was darf, und die eigenen Daten. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrivacyPage(onBack: () -> Unit, viewModel: AccountViewModel = hiltViewModel()) {
    val line = MaterialTheme.colorScheme.primary
    val stagger = rememberStagger()
    val haptics = rememberHaptics()
    val people by viewModel.people.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.loadPeople() }
    AccountPage(R.string.settings_privacy, onBack, viewModel) { s ->
        val n = 8
        SettingsStop(stringResource(R.string.private_profile), Icons.Filled.Lock, line, stagger, 0, n, stringResource(R.string.private_profile_text), checked = s.privateProfile, onChecked = { viewModel.change("privateProfile", it) })
        SettingsStop(stringResource(R.string.prevent_index), Icons.Filled.SearchOff, line, stagger, 1, n, stringResource(R.string.prevent_index_text), checked = s.preventIndex, onChecked = { viewModel.change("preventIndex", it) })
        SettingsStop(stringResource(R.string.likes_enabled), Icons.Filled.Favorite, line, stagger, 2, n, stringResource(R.string.likes_enabled_text), checked = s.likesEnabled, onChecked = { viewModel.change("likesEnabled", it) })
        SettingsStop(stringResource(R.string.points_enabled), Icons.Filled.Star, line, stagger, 3, n, stringResource(R.string.points_enabled_text), checked = s.pointsEnabled, onChecked = { viewModel.change("pointsEnabled", it) })
        LineSection(stringResource(R.string.hide_days), Icons.Filled.Schedule, line, stagger, 4) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HIDE_DAYS.forEach { d ->
                    StopChip(if (d == null) stringResource(R.string.hide_never) else pluralStringResource(R.plurals.hide_after, d, d), line, { haptics.select(); viewModel.change("privacyHideDays", d) }, selected = s.privacyHideDays == d) { ChipIcon(Icons.Filled.Schedule) }
                }
            }
            Text(stringResource(R.string.hide_days_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LineSection(stringResource(R.string.friend_checkin), Icons.Filled.Group, line, stagger, 5) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FRIEND_CHECKIN.forEach { (value, label) ->
                    StopChip(stringResource(label), line, { haptics.select(); viewModel.change("friendCheckin", value) }, selected = s.friendCheckin == value) {
                        ChipIcon(when (value) { "forbidden" -> Icons.Filled.Block; "friends" -> Icons.Filled.Group; else -> Icons.Filled.VerifiedUser })
                    }
                }
            }
        }
        LineSection(stringResource(R.string.trusted_title), Icons.Filled.VerifiedUser, line, stagger, 6) {
            Text(stringResource(R.string.trusted_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                people.trusted?.forEach { u -> StopChip(u.displayName, line, { viewModel.setTrusted(u, false) }, selected = true) { Avatar(u, size = 30) } }
                StopChip(stringResource(R.string.trusted_add), line, { picking = true }, enabled = people.trusted != null) { ChipIcon(Icons.Filled.Add) }
            }
        }
        LineSection(stringResource(R.string.muted_title), Icons.AutoMirrored.Filled.VolumeOff, line, stagger, 7, last = true) {
            val muted = people.muted
            Text(stringResource(if (muted.isNullOrEmpty()) R.string.muted_none else R.string.muted_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                muted?.forEach { u -> StopChip(u.displayName, line, { viewModel.unmute(u) }) { Avatar(u, size = 30) } }
            }
        }
        PrivacySection()
    }
    if (picking) PeoplePicker(people.followings, people.trusted.orEmpty(), line, onPick = { viewModel.setTrusted(it, true) }, onDismiss = { picking = false })
}

/** Aus denen wählen, denen man folgt. Bleibt offen, damit mehrere in einem Zug gehen. */
@Composable
private fun PeoplePicker(all: List<UserSummary>?, chosen: List<UserSummary>, line: Color, onPick: (UserSummary) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = all.orEmpty().filter { u -> chosen.none { it.id == u.id } && (u.displayName.contains(query.trim(), true) || u.handle.contains(query.trim(), true)) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.trusted_add), style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(query, { query = it }, singleLine = true, label = { Text(stringResource(R.string.search_people_hint)) }, modifier = Modifier.fillMaxWidth())
            if (all == null) LoadingIndicator()
            else if (shown.isEmpty()) Text(stringResource(R.string.trusted_nobody), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(shown, key = { it.id }) { u -> StopChip(u.displayName, line, { onPick(u) }) { Avatar(u, size = 30) } }
            }
        }
    }
}

/** Name, Bild und Text, wie andere sie sehen. */
@Composable
internal fun ProfilePage(onBack: () -> Unit, viewModel: AccountViewModel = hiltViewModel()) {
    val line = MaterialTheme.colorScheme.primary
    val stagger = rememberStagger()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) viewModel.setPicture(uri) }
    fun web(path: String) = CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse("https://traewelling.de/$path"))
    AccountPage(R.string.settings_profile, onBack, viewModel) { s ->
        // Auf den gespeicherten Stand gestellt: Schneidet Träwelling etwas ab, steht danach das Ergebnis im Feld.
        var name by remember(s.displayName) { mutableStateOf(s.displayName) }
        var bio by remember(s.bio) { mutableStateOf(s.bio.orEmpty()) }
        LineSection(stringResource(R.string.profile_picture), Icons.Filled.PhotoCamera, line, stagger, 0, first = true) {
            Avatar(UserSummary(id = "", handle = s.username, displayName = s.displayName, avatarUrl = s.profilePicture), size = 96)
            StopChip(stringResource(R.string.profile_picture_new), line, { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy) { ChipIcon(Icons.Filled.PhotoCamera) }
            if (s.profilePictureSet) StopChip(stringResource(R.string.profile_picture_remove), line, viewModel::removePicture, enabled = !busy) { ChipIcon(Icons.Filled.Block) }
            if (busy) LoadingIndicator()
        }
        LineSection(stringResource(R.string.profile_name), Icons.Filled.Person, line, stagger, 1) {
            OutlinedTextField(name, { name = it.take(50) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Save(name.isNotBlank() && name.trim() != s.displayName) { viewModel.change("displayName", name.trim()) }
        }
        LineSection(stringResource(R.string.profile_bio), Icons.Filled.Edit, line, stagger, 2) {
            OutlinedTextField(bio, { bio = it.take(255) }, minLines = 3, supportingText = { Text("${bio.length} / 255") }, modifier = Modifier.fillMaxWidth())
            Save(bio.trim() != s.bio.orEmpty()) { viewModel.change("bio", bio.trim()) }
        }
        SettingsStop(stringResource(R.string.settings_mastodon), Icons.Filled.Share, line, stagger, 3, 5, s.mastodon ?: stringResource(R.string.mastodon_none), onClick = { web("settings/login-providers") })
        SettingsStop(stringResource(R.string.profile_web), Icons.AutoMirrored.Filled.OpenInNew, line, stagger, 4, 5, stringResource(R.string.profile_web_text), onClick = { web("settings") })
    }
}

@Composable
private fun Save(visible: Boolean, onClick: () -> Unit) = AnimatedVisibility(visible) {
    Button(onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.save)) }
}
