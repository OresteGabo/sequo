package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.platform.PlatformBackHandler

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.orestegabo.sequo.core.catalog.rememberProductFavorites
import dev.orestegabo.sequo.ui.catalog.LocalProductFavorites
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.account.AccountDataClient
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalApiClient
import dev.orestegabo.sequo.core.auth.AppleSignInResult
import dev.orestegabo.sequo.core.auth.AuthApiClient
import dev.orestegabo.sequo.core.auth.AuthApiException
import dev.orestegabo.sequo.core.auth.AuthUserMessage
import dev.orestegabo.sequo.core.auth.AuthRepository
import dev.orestegabo.sequo.core.auth.AuthSignInAttempt
import dev.orestegabo.sequo.core.auth.BiometricPromptConfig
import dev.orestegabo.sequo.core.auth.LocalFixtureAccount
import dev.orestegabo.sequo.core.auth.CurrentUser
import dev.orestegabo.sequo.core.auth.DisplayEmailUpdateException
import dev.orestegabo.sequo.core.auth.DisplayEmailUpdateFailure
import dev.orestegabo.sequo.core.auth.GoogleSignInFailureReason
import dev.orestegabo.sequo.core.auth.GoogleSignInResult
import dev.orestegabo.sequo.core.auth.SecureSessionCache
import dev.orestegabo.sequo.core.auth.SecureSessionUnlockResult
import dev.orestegabo.sequo.core.auth.canApproveAdminLogin
import dev.orestegabo.sequo.core.auth.endsLocalSession
import dev.orestegabo.sequo.core.auth.rememberAuthDeviceId
import dev.orestegabo.sequo.core.auth.rememberAuthSessionStore
import dev.orestegabo.sequo.core.auth.rememberBiometricAuthenticator
import dev.orestegabo.sequo.core.auth.rememberSecureTokenStorage
import dev.orestegabo.sequo.feature.auth.AccountSwitchConfirmationDialog
import dev.orestegabo.sequo.feature.auth.AdminLoginApprovalDialog
import dev.orestegabo.sequo.feature.auth.AdminLoginQrApprovalDialog
import dev.orestegabo.sequo.feature.auth.AuthScreen
import dev.orestegabo.sequo.feature.auth.ForegroundAdminApprovalState
import dev.orestegabo.sequo.feature.auth.OwnerAppleLinkDialog
import dev.orestegabo.sequo.feature.auth.SavedAccountBeforeGoogleDialog
import dev.orestegabo.sequo.feature.legal.LegalInitialTab
import dev.orestegabo.sequo.feature.legal.LegalScreen
import dev.orestegabo.sequo.feature.settings.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.AppThemePreference
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.feature.settings.rememberAppPreferencesStore
import dev.orestegabo.sequo.feature.splash.SplashScreen
import dev.orestegabo.sequo.model.SequoSection
import dev.orestegabo.sequo.theme.SequoTheme
import dev.orestegabo.sequo.ui.app.SequoShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

@Composable
@Preview
fun App(
    onGoogleSignIn: suspend () -> GoogleSignInResult = {
        GoogleSignInResult.Failure(GoogleSignInFailureReason.NotConfigured)
    },
    onAppleSignIn: suspend (nonce: String) -> AppleSignInResult = { AppleSignInResult.Unavailable },
    onGoogleSignOut: suspend () -> Unit = {},
    onHomeEntered: (AppLanguage) -> Unit = {},
    openNotificationsRequest: Int = 0,
    ownerAppleLinkAvailable: Boolean = false,
) {
    val appPreferencesStore = rememberAppPreferencesStore()
    val productFavorites = rememberProductFavorites()
    val appScope = rememberCoroutineScope()
    var language by rememberSaveable { mutableStateOf(AppLanguage.English) }
    var themePreference by rememberSaveable { mutableStateOf(AppThemePreference.System) }
    var shoppingPreferences by remember { mutableStateOf(ShoppingPreferences()) }
    val systemDensity = LocalDensity.current
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (themePreference) {
        AppThemePreference.System -> systemDarkTheme
        AppThemePreference.Light -> false
        AppThemePreference.Dark -> true
    }

    LaunchedEffect(appPreferencesStore) {
        shoppingPreferences = appPreferencesStore.getShoppingPreferences()
        appPreferencesStore.getLanguage()?.let { language = it }
        appPreferencesStore.getThemePreference()?.let { themePreference = it }
    }

    CompositionLocalProvider(
        LocalProductFavorites provides productFavorites,
        LocalShoppingPreferences provides ShoppingPreferencesControl(shoppingPreferences) { selected ->
            shoppingPreferences = selected
            appScope.launch { appPreferencesStore.saveShoppingPreferences(selected) }
        },
        LocalDensity provides if (shoppingPreferences.largerText) {
            Density(systemDensity.density, systemDensity.fontScale * 1.15f)
        } else systemDensity,
    ) {
        SequoTheme(darkTheme = darkTheme) {
            SequoApp(
                language = language,
                onLanguageChange = { selectedLanguage ->
                    language = selectedLanguage
                    appScope.launch { appPreferencesStore.saveLanguage(selectedLanguage) }
                },
                themePreference = themePreference,
                onThemePreferenceChange = { selectedTheme ->
                    themePreference = selectedTheme
                    appScope.launch { appPreferencesStore.saveThemePreference(selectedTheme) }
                },
                onGoogleSignIn = onGoogleSignIn,
                onAppleSignIn = onAppleSignIn,
                onGoogleSignOut = onGoogleSignOut,
                onHomeEntered = onHomeEntered,
                openNotificationsRequest = openNotificationsRequest,
                ownerAppleLinkAvailable = ownerAppleLinkAvailable,
            )
        }
    }
}

@Composable
private fun SequoApp(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themePreference: AppThemePreference,
    onThemePreferenceChange: (AppThemePreference) -> Unit,
    onGoogleSignIn: suspend () -> GoogleSignInResult,
    onAppleSignIn: suspend (nonce: String) -> AppleSignInResult,
    onGoogleSignOut: suspend () -> Unit,
    onHomeEntered: (AppLanguage) -> Unit,
    openNotificationsRequest: Int,
    ownerAppleLinkAvailable: Boolean,
) {
    var showSplash by rememberSaveable { mutableStateOf(shouldShowInAppSplash) }
    var isAuthenticated by rememberSaveable { mutableStateOf(false) }
    var guestMode by rememberSaveable { mutableStateOf(false) }
    var legalScreenTab by rememberSaveable { mutableStateOf<LegalInitialTab?>(null) }
    var authErrorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var deletionReceiptVisible by rememberSaveable { mutableStateOf(false) }
    var deletionInProgress by remember { mutableStateOf(false) }
    var sessionClosing by remember { mutableStateOf(false) }
    var sessionRevalidationInProgress by remember { mutableStateOf(false) }
    var googleSignInInProgress by remember { mutableStateOf(false) }
    var appleSignInInProgress by remember { mutableStateOf(false) }
    var ownerAppleLinkOpen by remember { mutableStateOf(false) }
    var ownerAppleLinkError by remember { mutableStateOf<String?>(null) }
    var emailAuthInProgress by remember { mutableStateOf(false) }
    var sessionRestoreChecked by remember { mutableStateOf(false) }
    var choosingAccount by remember { mutableStateOf(false) }
    var returnToSettings by remember { mutableStateOf(false) }
    var savedSessionAvailable by remember { mutableStateOf(false) }
    var showSavedAccountChoice by remember { mutableStateOf(false) }
    var pendingAccountSwitch by remember { mutableStateOf<AccountSwitchRequest?>(null) }
    var currentUser by remember { mutableStateOf<CurrentUser?>(null) }
    var rememberedUser by remember { mutableStateOf<CurrentUser?>(null) }
    val authSessionStore = rememberAuthSessionStore()
    val secureTokenStorage = rememberSecureTokenStorage()
    val biometricAuthenticator = rememberBiometricAuthenticator()
    val authDeviceId = rememberAuthDeviceId()
    val secureSessionCache = remember(secureTokenStorage, biometricAuthenticator) {
        SecureSessionCache(
            tokenStorage = secureTokenStorage,
            biometricAuthenticator = biometricAuthenticator,
        )
    }
    val authRepository = remember(authSessionStore, secureSessionCache, authDeviceId) {
        AuthRepository(
            authApiClient = AuthApiClient(deviceIdProvider = { authDeviceId }),
            sessionStore = authSessionStore,
            secureSessionCache = secureSessionCache,
        )
    }
    var localFixtureAccounts by remember { mutableStateOf<List<LocalFixtureAccount>>(emptyList()) }
    LaunchedEffect(authRepository) {
        try { localFixtureAccounts = authRepository.localFixtureAccounts() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { localFixtureAccounts = emptyList() }
    }
    val scope = rememberCoroutineScope()
    val biometricPromptTitle = appText(Res.string.biometric_prompt_title, language)
    val biometricPromptSubtitle = appText(Res.string.biometric_prompt_subtitle, language)
    val biometricPromptCancel = appText(Res.string.common_cancel, language)
    val biometricUnavailable = appText(Res.string.auth_error_biometric_unavailable, language)
    val biometricFailed = appText(Res.string.auth_error_biometric_failed, language)
    val signInAgain = appText(Res.string.auth_error_sign_in_again, language)
    val emailSignInFailed = appText(Res.string.auth_error_email_sign_in_failed, language)
    val accountCreationFailed = appText(Res.string.auth_error_account_creation_failed, language)
    val googleSignInFailed = appText(Res.string.auth_error_google_failed, language)
    val appleNotReady = appText(Res.string.auth_error_apple_not_ready, language)
    val facebookNotReady = appText(Res.string.auth_error_facebook_not_ready, language)
    val whatsappNotReady = appText(Res.string.auth_error_whatsapp_not_ready, language)
    val passkeyNotReady = appText(Res.string.auth_error_passkey_not_ready, language)
    val sequoLoginNotReady = appText(Res.string.auth_error_sequo_login_not_ready, language)

    DisposableEffect(authRepository) {
        onDispose { authRepository.close() }
    }

    fun closeOwnerAppleLink() {
        ownerAppleLinkOpen = false
        ownerAppleLinkError = null
    }

    suspend fun clearSuggestedAccountSession(revokeServer: Boolean = true) {
        currentUser = null
        rememberedUser = null
        isAuthenticated = false
        guestMode = false
        choosingAccount = false
        returnToSettings = false
        savedSessionAvailable = false
        showSavedAccountChoice = false
        pendingAccountSwitch = null
        authErrorMessage = null
        closeOwnerAppleLink()
        if (revokeServer) {
            runCatching { authRepository.logout() }
        } else {
            runCatching { authRepository.clearLocalSession() }
        }
        runCatching { onGoogleSignOut() }
    }

    fun closeSignedInSession(deletionRequested: Boolean = false, sessionRevoked: Boolean = false) {
        if (sessionClosing) return
        sessionClosing = true
        scope.launch {
            try {
                clearSuggestedAccountSession(revokeServer = !deletionRequested && !sessionRevoked)
                if (deletionRequested) deletionReceiptVisible = true
                if (sessionRevoked) authErrorMessage = signInAgain
            } finally {
                sessionClosing = false
            }
        }
    }

    suspend fun restoreAccountSession(): CurrentUser? = try {
        authRepository.restoreSavedSession()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: AuthApiException) {
        if (error.endsLocalSession) {
            clearSuggestedAccountSession(revokeServer = false)
            authErrorMessage = signInAgain
        }
        null
    } catch (_: Exception) {
        null
    }

    fun enterAccount(user: CurrentUser) {
        currentUser = user
        rememberedUser = user
        isAuthenticated = true
        guestMode = false
        choosingAccount = false
        savedSessionAvailable = true
        showSavedAccountChoice = false
        authErrorMessage = null
        closeOwnerAppleLink()
    }

    suspend fun finishSignIn() {
        // The new credentials are already stored. Never show the former profile with them.
        currentUser = null
        rememberedUser = null
        isAuthenticated = false
        choosingAccount = false
        returnToSettings = false
        savedSessionAvailable = true
        val user = checkNotNull(authRepository.currentUser())
        authRepository.rememberUser(user)
        enterAccount(user)
    }

    suspend fun signInWithDevice(
        fallback: String,
        authenticate: suspend (AuthSignInAttempt) -> Boolean,
    ) {
        val signedIn = try {
            authenticate(authRepository.prepareSignIn())
        } catch (error: AuthApiException) {
            if (!error.isDeviceSessionConflict) throw error
            pendingAccountSwitch = AccountSwitchRequest(fallback, authenticate)
            return
        }
        if (signedIn) finishSignIn()
    }

    fun confirmAccountSwitch(request: AccountSwitchRequest) {
        if (pendingAccountSwitch !== request) return
        pendingAccountSwitch = null
        emailAuthInProgress = true
        scope.launch {
            try {
                val attempt = authRepository.prepareSignIn(confirmedAccountSwitch = true)
                val signedIn = try {
                    request.authenticate(attempt)
                } catch (error: AuthApiException) {
                    if (!error.isDeviceSessionConflict || !attempt.usesPreviousSessionProof) throw error
                    request.authenticate(authRepository.prepareSignIn(
                        confirmedAccountSwitch = true,
                        forceFreshRegistration = true,
                    ))
                }
                if (signedIn) finishSignIn()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                authErrorMessage = userFacingAuthError(error, request.fallback, language)
            } finally {
                emailAuthInProgress = false
            }
        }
    }

    fun authInProgress(): Boolean = emailAuthInProgress || googleSignInInProgress || appleSignInInProgress

    fun continueSavedAccount() {
        if (authInProgress()) return
        emailAuthInProgress = true
        authErrorMessage = null
        scope.launch {
            try {
                val user = authRepository.restoreSavedSession()
                if (user != null) {
                    enterAccount(user)
                } else {
                    val unlocked = authRepository.unlockCachedSession(
                        BiometricPromptConfig(
                            title = biometricPromptTitle,
                            subtitle = biometricPromptSubtitle,
                            negativeButtonText = biometricPromptCancel,
                        ),
                    )
                    when (unlocked) {
                        is SecureSessionUnlockResult.Unlocked ->
                            enterAccount(authRepository.restoreUnlockedSession(unlocked.refreshToken))
                        SecureSessionUnlockResult.Cancelled -> Unit
                        SecureSessionUnlockResult.NoCachedSession -> {
                            savedSessionAvailable = false
                            rememberedUser = null
                            authErrorMessage = signInAgain
                        }
                        is SecureSessionUnlockResult.Unavailable -> authErrorMessage = biometricUnavailable
                        is SecureSessionUnlockResult.Failed -> authErrorMessage = biometricFailed
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is AuthApiException && error.endsLocalSession) {
                    clearSuggestedAccountSession(revokeServer = false)
                }
                authErrorMessage = userFacingAuthError(error, signInAgain, language)
            } finally {
                emailAuthInProgress = false
            }
        }
    }

    fun openGoogleSignIn() {
        if (authInProgress()) return
        googleSignInInProgress = true
        authErrorMessage = null
        scope.launch {
            try {
                when (val result = onGoogleSignIn()) {
                    is GoogleSignInResult.Success -> {
                        signInWithDevice(googleSignInFailed) { attempt ->
                            authRepository.loginWithGoogle(result.idToken, attempt = attempt)
                            true
                        }
                    }
                    GoogleSignInResult.Cancelled -> Unit
                    is GoogleSignInResult.Failure -> {
                        authErrorMessage = appText(result.reason.stringResource(), language)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                authErrorMessage = userFacingAuthError(error, googleSignInFailed, language)
            } finally {
                googleSignInInProgress = false
            }
        }
    }

    fun openOwnerAppleLink() {
        if (authInProgress()) return
        authErrorMessage = null
        ownerAppleLinkError = null
        ownerAppleLinkOpen = true
    }

    fun openAppleSignIn(linkToken: String? = null) {
        if (authInProgress()) return
        appleSignInInProgress = true
        authErrorMessage = null
        ownerAppleLinkError = null
        val fallback = appText(Res.string.auth_error_social_unavailable, language)
        fun showError(message: String) {
            if (linkToken != null && ownerAppleLinkOpen) ownerAppleLinkError = message
            else authErrorMessage = message
        }
        scope.launch {
            try {
                signInWithDevice(fallback) { attempt ->
                    val challenge = authRepository.appleSignInChallenge(attempt = attempt)
                    when (val result = onAppleSignIn(challenge.nonce)) {
                        is AppleSignInResult.Success -> {
                            if (linkToken == null) {
                                authRepository.loginWithApple(result.idToken, challenge.challengeId, attempt = attempt)
                            } else {
                                authRepository.linkAppleToOwner(linkToken, result.idToken, challenge.challengeId, attempt)
                                closeOwnerAppleLink()
                            }
                            true
                        }
                        AppleSignInResult.Cancelled -> false
                        AppleSignInResult.Unavailable -> {
                            showError(appleNotReady)
                            false
                        }
                        AppleSignInResult.Failed -> {
                            showError(appText(Res.string.auth_error_social_failed, language))
                            false
                        }
                    }
                }
                if (pendingAccountSwitch != null) closeOwnerAppleLink()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(userFacingAuthError(error, fallback, language))
            } finally {
                appleSignInInProgress = false
            }
        }
    }

    LaunchedEffect(authRepository) {
        try {
            rememberedUser = authRepository.getRememberedUser()

            if (authRepository.getSavedSession() != null && !authRepository.hasCachedRefreshToken()) {
                authRepository.migrateSavedSessionToSecureCache()
            }

            val restoredUser = restoreAccountSession()
            if (restoredUser != null) {
                enterAccount(restoredUser)
            } else {
                isAuthenticated = false
                savedSessionAvailable = authRepository.getSavedSession() != null || authRepository.hasCachedRefreshToken()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentUser = null
            isAuthenticated = false
            guestMode = false
            authErrorMessage = signInAgain
        } finally {
            sessionRestoreChecked = true
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val account = currentUser
        if (account != null && isAuthenticated && sessionRestoreChecked && !deletionInProgress &&
            !sessionClosing && !sessionRevalidationInProgress && !choosingAccount && !authInProgress()
        ) {
            sessionRevalidationInProgress = true
            scope.launch {
                try {
                    val restored = authRepository.restoreSavedSession()
                    if (currentUser === account &&
                        !deletionInProgress && !choosingAccount && !authInProgress()
                    ) {
                        if (restored == null || restored.id != account.id) {
                            closeSignedInSession(sessionRevoked = true)
                        } else {
                            currentUser = restored
                            rememberedUser = restored
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: AuthApiException) {
                    if (error.endsLocalSession && currentUser === account &&
                        !deletionInProgress && !choosingAccount && !authInProgress()
                    ) {
                        closeSignedInSession(sessionRevoked = true)
                    }
                } catch (_: Exception) {
                    // A temporary connection failure does not invalidate this session.
                } finally {
                    sessionRevalidationInProgress = false
                }
            }
        }
    }

    val adminApprovalAccount = currentUser?.takeIf { isAuthenticated && !guestMode && it.canApproveAdminLogin }
    val adminApproval = remember(adminApprovalAccount?.id, adminApprovalAccount?.email) {
        adminApprovalAccount?.let { ForegroundAdminApprovalState() }
    }
    val adminApprovalClient = remember(adminApproval, authRepository) {
        adminApprovalAccount?.let { account ->
            AdminLoginApprovalApiClient(accessTokenProvider = { authRepository.adminApprovalAccessToken(account, it) })
        }
    }
    var scanningAdminLoginQr by remember(adminApprovalClient) { mutableStateOf(false) }
    var adminLoginCodeRequestId by remember(adminApprovalClient) { mutableStateOf<String?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val canShowAdminApproval = !showSplash && sessionRestoreChecked && !sessionClosing && !deletionInProgress && !choosingAccount
    DisposableEffect(adminApprovalClient) { onDispose { adminApprovalClient?.close() } }
    LaunchedEffect(lifecycle, adminApproval, adminApprovalClient, canShowAdminApproval) {
        if (canShowAdminApproval && adminApproval != null && adminApprovalClient != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                adminApproval.pollWhileForeground(adminApprovalClient)
            }
        }
    }
    if (canShowAdminApproval && adminApproval != null && adminApprovalClient != null) {
        val approval by adminApproval.state.collectAsState()
        if (scanningAdminLoginQr) {
            key(adminApproval) {
                CompositionLocalProvider(LocalAppLanguage provides language) {
                    AdminLoginQrApprovalDialog(
                        client = adminApprovalClient,
                        onApproved = adminApproval::recordQrApproval,
                        onDismiss = { scanningAdminLoginQr = false },
                        onUseBrowserCode = approval.prompt?.let { request ->
                            {
                                adminLoginCodeRequestId = request.requestId
                                scanningAdminLoginQr = false
                            }
                        },
                    )
                }
            }
        } else approval.prompt?.let { request ->
            key(adminApproval, approval.promptPresentation) {
                CompositionLocalProvider(LocalAppLanguage provides language) {
                    AdminLoginApprovalDialog(
                        request = request,
                        submitting = approval.isSubmitting,
                        failure = approval.failure,
                        onConfirm = adminApproval::approve,
                        onScanQr = {
                            adminLoginCodeRequestId = null
                            scanningAdminLoginQr = true
                        },
                        onDismiss = adminApproval::dismissPrompt,
                        startInCodeEntry = adminLoginCodeRequestId == request.requestId,
                    )
                }
            }
        }
    }

    if (showSplash) {
        SplashScreen(onTimeout = { showSplash = false })
        return
    }

    if (!sessionRestoreChecked || sessionClosing) {
        SplashScreen()
        return
    }

    legalScreenTab?.let { tab ->
        PlatformBackHandler(enabled = true) { legalScreenTab = null }
        LegalScreen(
            initialTab = tab,
            onBack = { legalScreenTab = null },
        )
        return
    }

    if (choosingAccount || (!isAuthenticated && !guestMode)) {
        CompositionLocalProvider(LocalAppLanguage provides language) {
            AuthScreen(
                language = language,
                onLanguageChange = onLanguageChange,
                emailAuthInProgress = emailAuthInProgress,
                localFixtureAccounts = localFixtureAccounts,
                testAccountsAvailable = authRepository::testAccountsAvailable,
                onTestAccountLogin = { username, password ->
                    check(!authInProgress() && pendingAccountSwitch == null)
                    emailAuthInProgress = true
                    authErrorMessage = null
                    try {
                        signInWithDevice(emailSignInFailed) { attempt ->
                            authRepository.loginWithTestAccount(username, password, attempt = attempt)
                            true
                        }
                    } finally {
                        emailAuthInProgress = false
                    }
                },
                onDemoLogin = { code ->
                    if (authInProgress()) return@AuthScreen
                    emailAuthInProgress = true
                    authErrorMessage = null
                    scope.launch {
                        try {
                            authRepository.loginWithDemo(code)
                            finishSignIn()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            authErrorMessage = userFacingAuthError(error, emailSignInFailed, language)
                        } finally {
                            emailAuthInProgress = false
                        }
                    }
                },
                onLocalFixtureLogin = { account ->
                    if (authInProgress()) return@AuthScreen
                    emailAuthInProgress = true
                    authErrorMessage = null
                    scope.launch {
                        try {
                            authRepository.loginWithLocalFixture(account.key)
                            finishSignIn()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            authErrorMessage = userFacingAuthError(error, emailSignInFailed, language)
                        } finally {
                            emailAuthInProgress = false
                        }
                    }
                },
                rememberedUser = rememberedUser.takeIf { savedSessionAvailable },
                hasSavedSession = savedSessionAvailable,
                onContinueRememberedUser = ::continueSavedAccount,
                onCancel = if (choosingAccount) {
                    {
                        choosingAccount = false
                        showSavedAccountChoice = false
                        pendingAccountSwitch = null
                        authErrorMessage = null
                        closeOwnerAppleLink()
                    }
                } else null,
                onEmailLogin = { email, password ->
                    if (authInProgress()) return@AuthScreen
                    emailAuthInProgress = true
                    authErrorMessage = null
                    scope.launch {
                        try {
                            authRepository.loginWithEmail(email, password)
                            finishSignIn()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            authErrorMessage = userFacingAuthError(error, emailSignInFailed, language)
                        } finally {
                            emailAuthInProgress = false
                        }
                    }
                },
                onEmailSignUp = { email, password, name ->
                    if (authInProgress()) return@AuthScreen
                    emailAuthInProgress = true
                    authErrorMessage = null
                    scope.launch {
                        try {
                            authRepository.signUpWithEmail(email, password, name)
                            finishSignIn()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            authErrorMessage = userFacingAuthError(error, accountCreationFailed, language)
                        } finally {
                            emailAuthInProgress = false
                        }
                    }
                },
                googleSignInInProgress = googleSignInInProgress,
                appleSignInInProgress = appleSignInInProgress,
                onGoogleLogin = {
                    if (!authInProgress()) {
                        if (savedSessionAvailable) {
                            authErrorMessage = null
                            showSavedAccountChoice = true
                        } else {
                            openGoogleSignIn()
                        }
                    }
                },
                onAppleLogin = { openAppleSignIn() },
                onLinkApple = if (ownerAppleLinkAvailable) ::openOwnerAppleLink else null,
                onFacebookLogin = { authErrorMessage = facebookNotReady },
                onWhatsAppLogin = { authErrorMessage = whatsappNotReady },
                onPasskeyLogin = { authErrorMessage = passkeyNotReady },
                onSequoLogin = { authErrorMessage = sequoLoginNotReady },
                onSkipAuth = {
                    if (authInProgress()) return@AuthScreen
                    scope.launch {
                        clearSuggestedAccountSession()
                        guestMode = true
                    }
                },
                onPrivacyTermsClick = { legalScreenTab = LegalInitialTab.Privacy },
            )
            val switchRequest = pendingAccountSwitch
            val localAccount = currentUser ?: rememberedUser.takeIf { savedSessionAvailable }
            val localAccountName = localAccount?.backendDisplayName?.takeIf { it.isNotBlank() } ?: localAccount?.name
            if (switchRequest != null) {
                AccountSwitchConfirmationDialog(
                    currentAccountLabel = localAccountName,
                    onConfirm = { confirmAccountSwitch(switchRequest) },
                    onDismiss = { pendingAccountSwitch = null },
                )
            } else if (ownerAppleLinkOpen) {
                OwnerAppleLinkDialog(
                    submitting = appleSignInInProgress,
                    error = ownerAppleLinkError,
                    onConfirm = { openAppleSignIn(it) },
                    onDismiss = ::closeOwnerAppleLink,
                )
            } else if (showSavedAccountChoice && savedSessionAvailable) {
                SavedAccountBeforeGoogleDialog(
                    accountLabel = localAccountName,
                    onContinue = {
                        showSavedAccountChoice = false
                        continueSavedAccount()
                    },
                    onUseAnother = {
                        showSavedAccountChoice = false
                        openGoogleSignIn()
                    },
                    onDismiss = { showSavedAccountChoice = false },
                )
            } else if (deletionReceiptVisible) {
                AlertDialog(
                    onDismissRequest = { deletionReceiptVisible = false },
                    title = { Text(appText(Res.string.settings_delete_received)) },
                    text = { Text(appText(Res.string.settings_delete_received_detail)) },
                    confirmButton = {
                        TextButton(onClick = { deletionReceiptVisible = false }) {
                            Text(appText(Res.string.common_ok))
                        }
                    },
                )
            } else authErrorMessage?.let { message ->
                AlertDialog(
                    onDismissRequest = { authErrorMessage = null },
                    title = { Text(appText(Res.string.auth_dialog_title)) },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = { authErrorMessage = null }) {
                            Text(appText(Res.string.common_ok))
                        }
                    },
                )
            }
        }
        return
    }

    CompositionLocalProvider(LocalAppLanguage provides language) {
        key(currentUser?.id, guestMode) {
        SequoShell(
            currentUser = currentUser,
            adminLoginApproval = adminApproval,
            onScanAdminLoginQr = { scanningAdminLoginQr = true },
            initialDestination = if (returnToSettings) SequoSection.Settings else SequoSection.Home,
            cartAccessToken = { authRepository.getSavedSession()?.accessToken },
            loadSavedAddresses = authRepository::savedAddresses,
            isGuest = guestMode,
            language = language,
            onLanguageChange = onLanguageChange,
            themePreference = themePreference,
            onThemePreferenceChange = onThemePreferenceChange,
            onOpenLegal = { legalScreenTab = it },
            onHomeEntered = { onHomeEntered(language) },
            openNotificationsRequest = openNotificationsRequest,
            onSignInRequested = {
                guestMode = false
                isAuthenticated = false
                currentUser = null
            },
            onSwitchAccount = {
                choosingAccount = true
                returnToSettings = true
                authErrorMessage = null
            },
            onLogout = { closeSignedInSession() },
            onUpdateDisplayEmail = { email ->
                val account = currentUser ?: throw DisplayEmailUpdateException(DisplayEmailUpdateFailure.SessionUnavailable)
                val updated = authRepository.updateDisplayEmail(account, email)
                if (currentUser?.id == account.id && !sessionClosing && !choosingAccount) {
                    currentUser = updated
                    rememberedUser = updated
                }
            },
            onRequestAccountDeletion = {
                check(!deletionInProgress && !sessionClosing)
                deletionInProgress = true
                val client = AccountDataClient()
                try {
                    val token = checkNotNull(authRepository.getSavedSession()).accessToken
                    client.requestDeletion(token)
                    closeSignedInSession(deletionRequested = true)
                } finally {
                    client.close()
                    deletionInProgress = false
                }
            },
        )
        }
    }
}

private class AccountSwitchRequest(
    val fallback: String,
    val authenticate: suspend (AuthSignInAttempt) -> Boolean,
)

private fun userFacingAuthError(error: Throwable, fallback: String, language: AppLanguage): String =
    when (error) {
        is AuthApiException -> appText(error.userMessage.stringResource(), language)
        else -> fallback
    }

private fun GoogleSignInFailureReason.stringResource(): StringResource =
    when (this) {
        GoogleSignInFailureReason.Failed -> Res.string.auth_error_google_failed
        GoogleSignInFailureReason.Interrupted -> Res.string.auth_error_google_interrupted
        GoogleSignInFailureReason.InProgress -> Res.string.auth_error_google_in_progress
        GoogleSignInFailureReason.NotConfigured -> Res.string.auth_error_google_not_configured
        GoogleSignInFailureReason.Unavailable -> Res.string.auth_error_google_unavailable
    }

private fun AuthUserMessage.stringResource(): StringResource =
    when (this) {
        AuthUserMessage.EmailFormatInvalid -> Res.string.auth_error_email_format
        AuthUserMessage.EmailPasswordIncorrect -> Res.string.auth_error_email_password
        AuthUserMessage.AccountUsesAnotherMethod -> Res.string.auth_error_account_other_method
        AuthUserMessage.TooManyAttempts -> Res.string.auth_error_too_many_attempts
        AuthUserMessage.AuthenticationUnavailable -> Res.string.auth_error_unavailable
        AuthUserMessage.SocialSignInFailed -> Res.string.auth_error_social_failed
        AuthUserMessage.SocialSignInUnavailable -> Res.string.auth_error_social_unavailable
        AuthUserMessage.GoogleSignInUnavailable -> Res.string.auth_error_google_unavailable
        AuthUserMessage.GoogleSignInTemporarilyUnavailable -> Res.string.auth_error_google_not_configured
        AuthUserMessage.GoogleSignInExpired -> Res.string.auth_error_google_expired
        AuthUserMessage.GoogleMissingEmail -> Res.string.auth_error_google_missing_email
        AuthUserMessage.GoogleEmailUnverified -> Res.string.auth_error_google_unverified_email
        AuthUserMessage.GoogleSignInCouldNotVerify -> Res.string.auth_error_google_could_not_verify
        AuthUserMessage.OwnerAppleLinkExpired -> Res.string.auth_owner_apple_link_expired
        AuthUserMessage.OwnerAppleLinkDenied -> Res.string.auth_owner_apple_link_denied
        AuthUserMessage.OwnerAppleLinkEmailMismatch -> Res.string.auth_owner_apple_link_email_mismatch
        AuthUserMessage.OwnerAppleLinkAlreadyLinked -> Res.string.auth_owner_apple_link_already_linked
        AuthUserMessage.ProfileLoadFailed -> Res.string.auth_error_profile_load_failed
        AuthUserMessage.SessionRestoreFailed -> Res.string.auth_error_session_restore_failed
    }

internal expect val shouldShowInAppSplash: Boolean
