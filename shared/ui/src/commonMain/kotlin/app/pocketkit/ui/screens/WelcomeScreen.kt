package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.warmShadow
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk

/** First run: what Pocketkit is and the privacy promise, then Get started. */
@Composable
fun WelcomeScreen(toolCount: Int, onStart: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Pk.colors.paper).statusBarsPadding().navigationBarsPadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            val shape = RoundedCornerShape(22.dp)
            Box(Modifier.size(72.dp).warmShadow(shape, 6.dp, Pk.colors.shadow).clip(shape).background(Pk.colors.accent), contentAlignment = Alignment.Center) {
                Icon(PkIcons.Logo, contentDescription = "Pocketkit", tint = Pk.colors.onAccent, modifier = Modifier.size(40.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Every tool, in your pocket.", style = Pk.type.displayLarge.copy(fontSize = Pk.type.displayLarge.fontSize * 1.1f), color = Pk.colors.ink)
                Text(
                    "$toolCount tools for text, data, passwords, codes and more, with photos, PDFs and video on the way. Quick to find, simple to use.",
                    style = Pk.type.body15.copy(fontSize = Pk.type.rowTitle.fontSize), color = Pk.colors.ink2,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Point(PkIcons.WifiOff, "Works offline", "Every tool runs on this phone, even in flight mode.")
                Point(PkIcons.ShieldCheck, "Your files stay yours", "Pocketkit has no internet access at all. Android enforces it.")
                Point(PkIcons.Share, "Opens from any app", "Share a file or text to Pocketkit and it shows the tools that fit.")
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            PkButton("Get started", onStart, Modifier.fillMaxWidth(), large = true)
        }
    }
}

@Composable
private fun Point(icon: ImageVector, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Pk.colors.accentTint), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Pk.colors.accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Pk.type.rowTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = Pk.colors.ink)
            Text(body, style = Pk.type.body15, color = Pk.colors.ink2)
        }
    }
}
