package dev.orestegabo.sequo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import dev.orestegabo.sequo.core.auth.AppleSignInResult
import dev.orestegabo.sequo.core.auth.GoogleSignInFailureReason
import dev.orestegabo.sequo.core.auth.GoogleSignInResult
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.ui.orders.LocalOrdersScreenshotMode
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSProcessInfo
import kotlin.coroutines.resume
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

@OptIn(ExperimentalNativeApi::class)
fun MainViewController(
    onGoogleSignIn: (((GoogleSignInResult) -> Unit) -> Unit) = { complete ->
        complete(GoogleSignInResult.Failure(GoogleSignInFailureReason.NotConfigured))
    },
    onAppleSignIn: ((String, (AppleSignInResult) -> Unit) -> Unit) = { _, complete -> complete(AppleSignInResult.Unavailable) },
    onGoogleSignOut: () -> Unit = {},
    onHomeEntered: (AppLanguage) -> Unit = {},
    openNotificationsRequest: Int = 0,
) = ComposeUIViewController {
    val arguments = remember { NSProcessInfo.processInfo.arguments }
    val refundPreview = Platform.isDebugBinary && arguments.contains("--refund-preview")
    val ordersScreenshotMode = Platform.isDebugBinary && arguments.contains("--orders-screenshots")
    if (refundPreview) {
        RefundOrderPreview(if (arguments.contains("--refund-preview-fr")) AppLanguage.French else AppLanguage.English)
    } else CompositionLocalProvider(LocalOrdersScreenshotMode provides ordersScreenshotMode) {
        App(
            onGoogleSignIn = {
                suspendCancellableCoroutine { continuation ->
                    onGoogleSignIn { result ->
                        if (continuation.isActive) {
                            continuation.resume(result)
                        }
                    }
                }
            },
            onAppleSignIn = { nonce ->
                suspendCancellableCoroutine { continuation ->
                    onAppleSignIn(nonce) { result ->
                        if (continuation.isActive) continuation.resume(result)
                    }
                }
            },
            onGoogleSignOut = { onGoogleSignOut() },
            onHomeEntered = onHomeEntered,
            openNotificationsRequest = openNotificationsRequest,
            ownerAppleLinkAvailable = true,
        )
    }
}
