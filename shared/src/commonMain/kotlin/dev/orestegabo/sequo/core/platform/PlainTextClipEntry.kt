package dev.orestegabo.sequo.core.platform

import androidx.compose.ui.platform.ClipEntry

internal expect fun plainTextClipEntry(text: String): ClipEntry

internal expect fun ClipEntry.readPlainText(): String?
