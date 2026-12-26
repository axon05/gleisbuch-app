package io.github.axon05.gleisbuch.app.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.app.data.AccountSettings
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.DefaultTag
import io.github.axon05.gleisbuch.app.data.SettingsEditor
import io.github.axon05.gleisbuch.app.data.SettingsError
import io.github.axon05.gleisbuch.app.data.SettingsRepository
import io.github.axon05.gleisbuch.app.data.SocialRepository
import io.github.axon05.gleisbuch.shared.TrwlTagSuggestion
import io.github.axon05.gleisbuch.shared.UserSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/** Die Listen rund um Vertrauen und Ruhe. null: lädt noch. */
data class PeopleLists(val trusted: List<UserSummary>? = null, val muted: List<UserSummary>? = null, val followings: List<UserSummary>? = null)

/** Was zum Träwelling-Konto gehört, und womit neue Check-ins vorbelegt sind. */
@HiltViewModel
class AccountViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val account: AccountSettings,
    private val settings: SettingsRepository,
    private val social: SocialRepository,
    private val checkins: CheckinRepository,
) : ViewModel() {
    val state: StateFlow<SettingsEditor.State> = account.state
    private val own = MutableSharedFlow<SettingsError>(extraBufferCapacity = 4)
    val errors: Flow<SettingsError> = merge(account.errors, own)

    val purpose = settings.defaultPurpose.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val toot = settings.toot.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val liveRide = settings.liveRide.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val defaultTags = settings.defaultTags.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _people = MutableStateFlow(PeopleLists())
    val people: StateFlow<PeopleLists> = _people.asStateFlow()
    private val _suggestions = MutableStateFlow<List<TrwlTagSuggestion>>(emptyList())
    val suggestions: StateFlow<List<TrwlTagSuggestion>> = _suggestions.asStateFlow()
    private val _busy = MutableStateFlow(false)
    /** Das neue Profilbild ist gerade unterwegs. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    init { refresh() }

    fun refresh() { viewModelScope.launch { account.refresh() } }
    fun change(field: String, value: Any?) { viewModelScope.launch { account.change(field, value) } }
    fun setPurpose(value: Int) { viewModelScope.launch { settings.setDefaultPurpose(value) } }
    fun setToot(on: Boolean) { viewModelScope.launch { settings.setToot(on) } }
    fun setLiveRide(on: Boolean) { viewModelScope.launch { settings.setLiveRide(on) } }
    fun setDefaultTags(tags: List<DefaultTag>) { viewModelScope.launch { settings.setDefaultTags(tags) } }

    fun loadSuggestions() {
        viewModelScope.launch { runCatching { checkins.tagSuggestions() }.onSuccess { _suggestions.value = it } }
    }

    fun loadPeople() {
        viewModelScope.launch { runCatching { social.trusted() }.onSuccess { l -> _people.value = _people.value.copy(trusted = l) } }
        viewModelScope.launch { runCatching { social.muted() }.onSuccess { l -> _people.value = _people.value.copy(muted = l) } }
        viewModelScope.launch { runCatching { social.followings() }.onSuccess { l -> _people.value = _people.value.copy(followings = l) } }
    }

    fun setTrusted(user: UserSummary, on: Boolean) = editPeople(
        { it.copy(trusted = it.trusted.orEmpty().filterNot { u -> u.id == user.id } + listOfNotNull(user.takeIf { on })) },
    ) { social.setTrusted(user.handle, on) }

    fun unmute(user: UserSummary) = editPeople({ it.copy(muted = it.muted?.filterNot { u -> u.id == user.id }) }) { social.setMute(user.handle, false) }

    /** Sofort zeigen, bei Fehler zurück. */
    private fun editPeople(change: (PeopleLists) -> PeopleLists, send: suspend () -> Unit) {
        val before = _people.value
        _people.value = change(before)
        viewModelScope.launch {
            runCatching { send() }.onFailure {
                _people.value = before
                own.emit(SettingsEditor.errorOf(it))
            }
        }
    }

    fun setPicture(uri: Uri) = picture { account.setPicture(squareJpeg(uri)) }
    fun removePicture() = picture { account.removePicture() }

    private fun picture(work: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { work() }.onFailure { own.emit(SettingsEditor.errorOf(it)) }
            _busy.value = false
        }
    }

    /** Mittig quadratisch, 512 Pixel: Träwelling verzerrt das Bild sonst. */
    private suspend fun squareJpeg(uri: Uri): ByteArray = withContext(Dispatchers.Default) {
        val full = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val small = minOf(info.size.width, info.size.height)
            if (small > 1024) d.setTargetSampleSize(small / 512)
        }
        val side = minOf(full.width, full.height)
        val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        val out = ByteArrayOutputStream()
        Bitmap.createScaledBitmap(square, 512, 512, true).compress(Bitmap.CompressFormat.JPEG, 90, out)
        out.toByteArray()
    }
}
