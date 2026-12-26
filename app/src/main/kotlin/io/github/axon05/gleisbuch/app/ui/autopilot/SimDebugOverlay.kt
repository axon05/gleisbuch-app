package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.autopilot.SimDebugFeed
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.toJavaInstant

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

/**
 * Debug-Overlay im Simulationsmodus: Sim-Uhr, Tempo, Zustand, Kandidaten mit Prozent, Halte bis zum Ziel und die
 * letzten Entscheidungen. Bewusst nüchtern, Terminal-Optik; es ist ein Werkzeug, keine Anzeigetafel.
 */
@Composable
fun SimDebugOverlay(modifier: Modifier = Modifier, small: Boolean = false) {
    val s by SimDebugFeed.snapshot.collectAsStateWithLifecycle()
    var open by rememberSaveable(small) { mutableStateOf(!small) }
    var now by remember { mutableStateOf("") }
    var speed by remember { mutableStateOf(1.0) }
    LaunchedEffect(Unit) {
        while (true) {
            now = timeFormat.format(SimDebugFeed.clock().toJavaInstant())
            speed = SimDebugFeed.speed()
            delay(250)
        }
    }
    val mono = FontFamily.Monospace
    Column(
        modifier.padding(horizontal = 8.dp, vertical = 4.dp).fillMaxWidth()
            .background(Color(0xD9101010), RoundedCornerShape(12.dp))
            .clickable { open = !open }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .animateContentSize(),
    ) {
        val x = if (speed >= 10) "%.0f".format(speed) else "%.2g".format(speed)
        Text(
            "SIM $now  ×$x  ${s.state}",
            color = Color(0xFFFF8A80), fontFamily = mono, fontWeight = FontWeight.Bold, fontSize = 12.sp,
        )
        if (!open) return@Column
        val small = 10.5.sp
        s.where?.let { Text(it, color = Color.White, fontFamily = mono, fontSize = small) }
        s.note?.let { Text("» $it", color = Color(0xFF80D8FF), fontFamily = mono, fontSize = small) }
        s.fix?.let { Text("gps $it", color = Color(0xFFB0BEC5), fontFamily = mono, fontSize = small) }
        s.candidates.take(6).forEach {
            Text(it, color = if (it.startsWith("✕")) Color(0xFF90A4AE) else Color(0xFFB9F6CA), fontFamily = mono, fontSize = small, maxLines = 1)
        }
        if (s.candidates.size > 6) Text("… ${s.candidates.size - 6} more", color = Color(0xFF90A4AE), fontFamily = mono, fontSize = small)
        s.lines.forEach { Text(it, color = Color(0xFFFFE082), fontFamily = mono, fontSize = small, maxLines = 1) }
    }
}
