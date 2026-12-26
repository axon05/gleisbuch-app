package io.github.axon05.gleisbuch.app.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import androidx.compose.ui.res.stringResource

/** Ob gerade Internet da ist; aktualisiert sich, wenn das Netz kommt oder geht. */
@Composable
fun rememberOnline(): Boolean {
    val context = LocalContext.current
    val online by produceState(initialValue = true, context) {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun now() = manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        value = now()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { value = true }
            override fun onLost(network: Network) { value = now() }
        }
        manager.registerDefaultNetworkCallback(callback)
        awaitDispose { manager.unregisterNetworkCallback(callback) }
    }
    return online
}

/** Schmaler Hinweis oben, solange kein Netz da ist. Neue Sichtungen landen dann im Postausgang. */
@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    AnimatedVisibility(!rememberOnline(), modifier, enter = expandVertically(), exit = shrinkVertically()) {
        Text(
            stringResource(R.string.offline_banner),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer)
                .statusBarsPadding().padding(vertical = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
