package io.github.axon05.gleisbuch.app.ui.posts

import io.github.axon05.gleisbuch.app.data.DebugLog
import io.github.axon05.gleisbuch.app.data.FeedItem
import io.github.axon05.gleisbuch.app.data.StatusChange
import io.github.axon05.gleisbuch.shared.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Was eine Post-Liste gerade zeigt. */
sealed interface PostListState {
    data object Loading : PostListState
    data object Error : PostListState
    data class Content(
        val posts: List<FeedItem>,
        val nextCursor: String?,
        val refreshing: Boolean = false,
        val loadingMore: Boolean = false,
    ) : PostListState
}

/**
 * Eine Liste von Fahrten mit Seiten und Aktualisieren. Feed und Profile benutzen dieselbe Logik, nur [load] unterscheidet sich.
 */
class PostList(
    private val scope: CoroutineScope,
    /** Name im Logbuch, z. B. "feed" oder "profile:axon". */
    private val name: String = "list",
    private val load: suspend (cursor: String?) -> Page<FeedItem>,
) {
    /**
     * Frisch vorangestellte Einträge (der eigene Check-in) mit Zeitpunkt. Träwelling liefert einen neuen Check-in
     * nicht immer sofort im Dashboard mit; ohne das hier verschwände er beim nächsten Laden gleich wieder.
     * Bleibt angeheftet, bis die Quelle ihn selbst liefert, höchstens [PIN_MS].
     */
    private val pinned = LinkedHashMap<String, Pair<FeedItem, Long>>()
    private val _state = MutableStateFlow<PostListState>(PostListState.Loading)
    val state: StateFlow<PostListState> = _state.asStateFlow()

    init {
        reload()
    }

    /** Setzt einen frischen Eintrag oben in die Liste, z. B. den gerade gemachten Check-in. */
    fun prepend(item: FeedItem) {
        synchronized(pinned) { pinned[item.key] = item to System.currentTimeMillis() }
        val before = _state.value
        _state.update { (it as? PostListState.Content)?.let { c -> c.copy(posts = listOf(item) + c.posts.filterNot { p -> p.key == item.key }) } ?: it }
        DebugLog.i("list", "$name: prepend ${item.key} (state was ${before.describe()}, pinned until the source has it)")
    }

    /** Eigener Check-in bearbeitet oder gelöscht: überall nachziehen, auch in den angehefteten. */
    fun apply(change: StatusChange) {
        val key = "ride-${change.id}"
        synchronized(pinned) {
            val old = pinned[key]
            if (old != null) when (change) {
                is StatusChange.Updated -> pinned[key] = FeedItem.Ride(change.status) to old.second
                is StatusChange.Deleted -> pinned.remove(key)
            }
        }
        _state.update { (it as? PostListState.Content)?.let { c -> c.copy(posts = c.posts.apply(change)) } ?: it }
    }

    fun reload() {
        DebugLog.d("list", "$name: reload")
        _state.value = PostListState.Loading
        fetchFirst()
    }

    fun refresh() {
        DebugLog.d("list", "$name: refresh (state was ${_state.value.describe()})")
        _state.update { (it as? PostListState.Content)?.copy(refreshing = true) ?: PostListState.Loading }
        fetchFirst()
    }

    fun loadMore() {
        val current = _state.value as? PostListState.Content ?: return
        val cursor = current.nextCursor ?: return
        if (current.loadingMore) return
        _state.value = current.copy(loadingMore = true)
        scope.launch {
            runCatching { load(cursor) }
                .onSuccess { page ->
                    DebugLog.d("list", "$name: more +${page.items.size} (next=${page.nextCursor != null})")
                    _state.update {
                        (it as? PostListState.Content)?.copy(
                            posts = it.posts + page.items,
                            nextCursor = page.nextCursor,
                            loadingMore = false,
                        ) ?: it
                    }
                }
                .onFailure { _state.update { (it as? PostListState.Content)?.copy(loadingMore = false) ?: it } }
        }
    }

    private fun fetchFirst() {
        scope.launch {
            val started = System.currentTimeMillis()
            _state.value = runCatching { load(null) }
                .map { page ->
                    val fresh = page.items
                    val keys = fresh.mapTo(HashSet()) { it.key }
                    val now = System.currentTimeMillis()
                    // Angeheftete, die die Quelle inzwischen selbst liefert, oder zu alte: loslassen.
                    val keep = synchronized(pinned) {
                        pinned.entries.removeAll { (key, v) ->
                            val drop = key in keys || now - v.second > PIN_MS
                            if (drop) DebugLog.d("list", "$name: unpin $key (${if (key in keys) "source has it" else "expired"})")
                            drop
                        }
                        pinned.values.map { it.first }
                    }
                    if (keep.isNotEmpty()) {
                        DebugLog.w("list", "$name: source is missing ${keep.joinToString { it.key }}; keeping them on top")
                    }
                    DebugLog.d("list", "$name: first page ${fresh.size} items in ${now - started} ms, top=${fresh.take(3).joinToString { it.key }}")
                    PostListState.Content(keep + fresh, page.nextCursor)
                }
                .getOrElse { e ->
                    DebugLog.e("list", "$name: first page failed", e)
                    PostListState.Error
                }
        }
    }
}

/** Höchstens so lange bleibt ein eigener Check-in angeheftet, falls Träwelling ihn nie im Dashboard zeigt. */
private const val PIN_MS = 30 * 60 * 1000L

private fun PostListState.describe(): String = when (this) {
    PostListState.Loading -> "loading"
    PostListState.Error -> "error"
    is PostListState.Content -> "content(${posts.size}${if (refreshing) ", refreshing" else ""})"
}

/** Fahrten in der Zeitleiste: geänderte ersetzen, gelöschte herausnehmen. */
fun List<FeedItem>.apply(change: StatusChange): List<FeedItem> = when (change) {
    is StatusChange.Updated -> map { if (it is FeedItem.Ride && it.key == "ride-${change.id}") FeedItem.Ride(change.status) else it }
    is StatusChange.Deleted -> filterNot { it is FeedItem.Ride && it.key == "ride-${change.id}" }
}
