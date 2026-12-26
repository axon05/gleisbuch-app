package io.github.axon05.gleisbuch.app.ui.social

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.components.SectionTitle
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.relativeToNow

/** Einstellungen → Privatsphäre: blockierte Konten. */
@Composable
fun PrivacySection(viewModel: PrivacyViewModel = hiltViewModel()) {
    val blockedList by viewModel.blocked.collectAsStateWithLifecycle()
    Column {
        if (blockedList.isNotEmpty()) {
            SectionTitle(stringResource(R.string.settings_blocked), Modifier.padding(top = 16.dp, bottom = 8.dp))
            GleisCard(Modifier.fillMaxWidth()) {
                blockedList.forEachIndexed { index, user ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ListItem(
                        leadingContent = { Avatar(user, size = 36) },
                        headlineContent = { Text(user.displayName) },
                        supportingContent = { Text("@${user.handle}") },
                        trailingContent = {
                            IconButton(onClick = { viewModel.unblock(user.handle) }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.unblock))
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        }

    }
}
