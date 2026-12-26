package io.github.axon05.gleisbuch.app.ui.posts

import androidx.compose.animation.core.tween
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.FeedItem
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.components.SkeletonSightingCard
import io.github.axon05.gleisbuch.shared.UserSummary

/** Fügt die Posts einer [PostList] in eine LazyColumn ein: Platzhalter, Fehler, leer oder die Karten. */
fun LazyListScope.postItems(
    state: PostListState,
    list: PostList,
    onAuthor: (UserSummary) -> Unit,
    empty: @Composable () -> Unit,
    /** Mit Linie durch alle Beiträge ([FeedRail]); [lead] ist die Farbe, mit der sie ankommt. */
    stagger: Stagger? = null,
    lead: @Composable () -> Color = { Color.Unspecified },
    /** Darüber klappt gerade etwas weg: Dann folgen die Karten sofort, statt mit eigener Feder hinterherzulaufen. */
    glide: Boolean = true,
    /** Beim Öffnen kommen die Karten nacheinander: Alle in einem Bild aufzubauen hält die Animation sichtbar an. */
    limit: Int = Int.MAX_VALUE,
) {
    when (state) {
        PostListState.Loading -> items(GHOSTS, key = { "skeleton-$it" }) { if (stagger != null) FeedGhost(MaterialTheme.colorScheme.primary, stagger, it) else SkeletonSightingCard(Modifier.padding(horizontal = 16.dp)) }
        PostListState.Error -> item(key = "error") {
            GleisCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.sightings_error), style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(onClick = list::reload, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }
        is PostListState.Content -> {
            if (state.posts.isEmpty()) {
                item(key = "empty") { empty() }
            }
            itemsIndexed(if (limit < state.posts.size) state.posts.take(limit) else state.posts, key = { _, it -> it.key }, contentType = { _, it -> it::class }) { i, item ->
                val rail = stagger?.let { FeedRail(above = if (i == 0) lead() else feedColor(state.posts[i - 1]), below = feedColor(item), it, i, last = i == state.posts.lastIndex && !state.loadingMore) }
                when (item) {
                    is FeedItem.Ride -> RideCard(item.status, onAuthor = onAuthor, modifier = Modifier.animateItem(fadeInSpec = tween(if (glide) 220 else 90), placementSpec = if (glide) spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold) else null), rail = rail)
                }
            }
            // Karten, die noch auf ihr Bild warten, halten ihren Platz mit einem Platzhalter frei.
            if (limit < minOf(GHOSTS, state.posts.size) && stagger != null) items((limit until minOf(GHOSTS, state.posts.size)).toList(), key = { "skeleton-$it" }) {
                FeedGhost(MaterialTheme.colorScheme.primary, stagger, it)
            }
            // Älteres lädt nach: Die Linie läuft in der Farbe der letzten Fahrt weiter, wie beim Öffnen der App.
            if (state.loadingMore) item(key = "more") {
                if (stagger != null && state.posts.isNotEmpty()) FeedGhost(feedColor(state.posts.last()), remember { Stagger(done = true) }, 0)
                else SkeletonSightingCard(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

/** So viele Platzhalter füllen einen Bildschirm. */
private const val GHOSTS = 3
