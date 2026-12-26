package io.github.axon05.gleisbuch.app.ui.ride

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.RidePeople
import io.github.axon05.gleisbuch.app.ui.posts.LocalRideActions
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.shared.UserSummary
import io.github.axon05.gleisbuch.shared.toSummary
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Welche Liste das Sheet zeigt. */
enum class PeopleKind { LIKERS, CO_RIDERS }

/**
 * Sheet von unten mit Likern oder Mitfahrenden, jeweils mit Folgen-Knopf. Mitfahrende zeigen ihren Abschnitt,
 * denn "im selben Zug" heißt bei einem ICE von Hamburg nach München noch lange nicht "zusammen gefahren".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RidePeopleSheet(kind: PeopleKind, people: RidePeople, onDismiss: () -> Unit, onAuthor: (UserSummary) -> Unit) {
    val actions = LocalRideActions.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    // Folgen-Status nach Benutzername. Liker bringen ihn mit, Mitfahrende holen wir einzeln.
    val users = remember { mutableStateMapOf<String, TrwlUser>() }
    LaunchedEffect(kind, people) {
        people.likers.forEach { users[it.username.lowercase()] = it }
        if (kind == PeopleKind.CO_RIDERS) {
            val missing = people.coRiders.map { it.user.username }.distinct().filter { it.lowercase() !in users }.take(30)
            coroutineScope {
                missing.map { name -> async { runCatching { actions.user(name) }.getOrNull() } }.awaitAll()
            }.filterNotNull().forEach { users[it.username.lowercase()] = it }
        }
    }
    val me = actions.me()?.lowercase()
    val follow: (TrwlUser) -> Unit = { user ->
        val key = user.username.lowercase()
        val on = !(user.following || user.followPending)
        users[key] = user.copy(following = on && !user.privateProfile, followPending = on && user.privateProfile)
        scope.launch { runCatching { actions.follow(user.username, on) }.onFailure { users[key] = user } }
    }
    val open: (UserSummary) -> Unit = { summary ->
        scope.launch { sheet.hide() }.invokeOnCompletion {
            onDismiss()
            onAuthor(summary)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Text(
            when (kind) {
                PeopleKind.LIKERS -> pluralStringResource(R.plurals.ride_liked_by, people.likers.size, people.likers.size)
                PeopleKind.CO_RIDERS -> stringResource(R.string.ride_co_riders_title)
            },
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
            when (kind) {
                PeopleKind.LIKERS -> items(people.likers, key = { it.id }) { liker ->
                    val user = users[liker.username.lowercase()] ?: liker
                    PersonRow(user.toSummary(), null, user.takeIf { it.username.lowercase() != me }, open, follow)
                }
                PeopleKind.CO_RIDERS -> items(people.coRiders, key = { it.id }) { other ->
                    val user = users[other.user.username.lowercase()]
                    PersonRow(
                        other.user.toSummary(),
                        "${other.checkin.origin.station.name} → ${other.checkin.destination.station.name}",
                        user?.takeIf { it.username.lowercase() != me },
                        open,
                        follow,
                    )
                }
            }
            item { Box(Modifier.padding(bottom = 16.dp)) }
        }
    }
}
