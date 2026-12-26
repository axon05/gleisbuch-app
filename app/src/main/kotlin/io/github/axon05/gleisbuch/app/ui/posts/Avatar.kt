package io.github.axon05.gleisbuch.app.ui.posts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.ui.components.shimmer
import io.github.axon05.gleisbuch.shared.UserSummary

/** Rundes Profilbild von Träwelling. Ohne Bild steht da der erste Buchstabe des Namens auf der Akzentfläche. */
@Composable
fun Avatar(user: UserSummary, size: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            user.displayName.firstOrNull()?.uppercase() ?: "?",
            style = if (size >= 64) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        // Das Bild von Träwelling legt sich über den Buchstaben; ohne Netz bleibt der Buchstabe stehen.
        user.avatarUrl?.let { url ->
            // Bis das Bild da ist, zieht der Schimmer über den Buchstaben: Man sieht, dass noch etwas kommt.
            var loading by remember(url) { mutableStateOf(true) }
            if (loading) Box(Modifier.matchParentSize().shimmer())
            coil3.compose.AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                onState = { loading = it is coil3.compose.AsyncImagePainter.State.Loading },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
