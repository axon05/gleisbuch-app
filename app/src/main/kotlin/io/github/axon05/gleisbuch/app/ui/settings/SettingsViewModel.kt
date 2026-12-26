package io.github.axon05.gleisbuch.app.ui.settings

import kotlinx.coroutines.flow.map
import io.github.axon05.gleisbuch.app.data.Welcome
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.axon05.gleisbuch.app.data.AccountRepository
import io.github.axon05.gleisbuch.app.data.ServerRejectedException
import io.github.axon05.gleisbuch.app.data.SettingsRepository
import io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val accounts: AccountRepository,
) : ViewModel() {

    val theme: StateFlow<ThemeChoice> =
        settings.theme.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeChoice.NACHTGLEIS)

    val autopilotModel: StateFlow<Boolean> =
        settings.autopilotModel.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setAutopilotModel(on: Boolean) {
        viewModelScope.launch { settings.setAutopilotModel(on) }
    }

    val autopilotTag: StateFlow<Boolean> =
        settings.autopilotTag.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setAutopilotTag(on: Boolean) {
        viewModelScope.launch { settings.setAutopilotTag(on) }
    }

    val greeting: StateFlow<Boolean> =
        settings.greeting.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setGreeting(on: Boolean) { viewModelScope.launch { settings.setGreeting(on) } }

    val coRiders: StateFlow<Boolean> =
        settings.coRiders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setCoRiders(on: Boolean) {
        viewModelScope.launch { settings.setCoRiders(on) }
    }

    /** Der Autopilot wurde in dieser Anmeldung noch nicht eingerichtet. null: noch nicht gelesen. */
    val autopilotWelcome: StateFlow<Boolean?> =
        settings.welcome.map { Welcome.Autopilot in it }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun showAutopilotWelcome() {
        viewModelScope.launch { settings.reopenWelcome(Welcome.Autopilot) }
    }

    fun finishWelcome(step: Welcome) {
        viewModelScope.launch { settings.finishWelcome(step) }
    }

    fun selectTheme(choice: ThemeChoice) {
        viewModelScope.launch { settings.setTheme(choice) }
    }

    fun logout() {
        viewModelScope.launch { accounts.logout() }
    }

    /** Löscht alles auf dem Gerät. Android beendet die App dabei. */
    fun eraseEverything() {
        viewModelScope.launch { accounts.eraseEverything() }
    }
}
