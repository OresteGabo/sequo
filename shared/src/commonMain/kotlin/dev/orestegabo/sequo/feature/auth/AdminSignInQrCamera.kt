package dev.orestegabo.sequo.feature.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal expect fun AdminSignInQrCamera(
    modifier: Modifier,
    torchEnabled: Boolean,
    onTorchAvailable: (Boolean) -> Unit,
    onScan: (String) -> Unit,
    onUnavailable: () -> Unit,
)
