package io.github.axon05.gleisbuch.app.ui.posts

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first

/**
 * Ist man beim Scrollen fast unten? [lastVisible]: letzter sichtbarer Eintrag, null = noch nichts zu sehen.
 * [total]: Einträge in der Liste. [loaded]: so viele sind geladen. Stehen weniger in der Liste, baut sie sich gerade erst
 * auf (Begrüßung, Platzhalter), und ihr Ende ist nicht das echte Ende.
 */
fun nearEnd(lastVisible: Int?, total: Int, loaded: Int, ahead: Int = 3): Boolean =
    lastVisible != null && total >= loaded && lastVisible >= total - ahead

/**
 * Holt kurz vor dem Ende die nächste Seite, damit das Scrollen nicht stockt. Je [cursor] einmal: Danach muss erst das neue
 * Layout stehen. Vorher zählte nach jeder Seite noch das alte Ende, und die Liste lud sich selbst zehn Seiten weit voraus.
 * Schlägt das Laden fehl, gilt der nächste Versuch erst, wenn man weg- und wieder hingescrollt hat.
 */
@Composable
fun LoadMoreNearEnd(list: LazyListState, cursor: String?, loaded: Int, ahead: Int = 3, load: () -> Unit) {
    val count by rememberUpdatedState(loaded)
    val more by rememberUpdatedState(load)
    LaunchedEffect(list, cursor) {
        if (cursor == null) return@LaunchedEffect
        fun near(extra: Int = 0) = list.layoutInfo.let { nearEnd(it.visibleItemsInfo.lastOrNull()?.index, it.totalItemsCount, count, ahead + extra) }
        // Zwei Bilder warten: Erst dann kennt das Layout die neuen Einträge.
        repeat(2) { withFrameNanos {} }
        while (true) {
            snapshotFlow { near() }.first { it }
            more()
            // Etwas weiter weg: Der Platzhalter "lädt" am Ende verschiebt die Grenze sonst selbst, und es ginge im Kreis.
            snapshotFlow { near(extra = 3) }.first { !it }
        }
    }
}
