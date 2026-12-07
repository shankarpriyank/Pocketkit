package app.pocketkit.ui.platform

import androidx.compose.runtime.Composable

/** Handles the system Back gesture while [enabled] (Android); iOS has no system Back. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
