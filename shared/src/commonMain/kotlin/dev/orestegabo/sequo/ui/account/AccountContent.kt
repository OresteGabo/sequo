package dev.orestegabo.sequo.ui.account

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.auth.CurrentUser
import dev.orestegabo.sequo.core.auth.DisplayEmailUpdateException
import dev.orestegabo.sequo.core.auth.DisplayEmailUpdateFailure
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.catalog.CustomerBenefits
import dev.orestegabo.sequo.core.catalog.CustomerReferralClaim
import dev.orestegabo.sequo.core.catalog.LoyaltyBalance
import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.core.platform.plainTextClipEntry
import dev.orestegabo.sequo.feature.settings.*
import dev.orestegabo.sequo.feature.legal.LegalInitialTab
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.ui.components.*
import dev.orestegabo.sequo.ui.orders.OrderHistoryTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

private enum class AccountDetail { Profile, Addresses, Benefits, Feedback, About, Data, Delete }
private const val MaxDisplayEmailLength = 254

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountContent(
    currentUser: CurrentUser?,
    loadSavedAddresses: suspend () -> List<SavedDeliveryAddress>,
    loadBenefits: suspend () -> CustomerBenefits,
    loadLoyalty: suspend () -> LoyaltyBalance?,
    loadReferralCode: suspend () -> String?,
    claimReferral: suspend (String) -> CustomerReferralClaim,
    isGuest: Boolean,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themePreference: AppThemePreference,
    onThemePreferenceChange: (AppThemePreference) -> Unit,
    onOpenLegal: (LegalInitialTab) -> Unit,
    onSignInRequested: () -> Unit,
    onSwitchAccount: () -> Unit,
    onLogout: () -> Unit,
    onRequestAccountDeletion: suspend () -> Unit,
    onUpdateDisplayEmail: suspend (String) -> Unit,
    accountAccessToken: suspend () -> String?,
    exportPreferences: Map<String, String>,
    pendingAdminLoginRequestCount: Int?,
    onAdminLoginRequestsClick: () -> Unit,
    onOpenOrderTab: (OrderHistoryTab) -> Unit,
) {
    var detail by remember(currentUser?.id, isGuest) { mutableStateOf<AccountDetail?>(null) }
    var deletionSubmitting by remember(currentUser?.id) { mutableStateOf(false) }
    var emailSubmitting by remember(currentUser?.id) { mutableStateOf(false) }
    var supportLinkFailed by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val reportSubject = appText(Res.string.settings_report_problem)
    fun openSupportLink(primary: String, fallback: String? = null) {
        supportLinkFailed = runCatching { uriHandler.openUri(primary) }.isFailure &&
            (fallback == null || runCatching { uriHandler.openUri(fallback) }.isFailure)
    }
    val sheetSubmitting = deletionSubmitting || emailSubmitting
    val name = currentUser?.displayName?.trim() ?: appText(Res.string.account_customer)
    val profileProvider = AccountProfileProvider.fromBackend(currentUser?.provider)
    if (isGuest) {
        SettingsGuestCard(onSignIn = onSignInRequested)
    } else {
        SettingsProfileCard(
            name = name,
            email = currentUser?.emailForDisplay,
            provider = profileProvider,
            onOpenProfile = { detail = AccountDetail.Profile },
        )
    }
    if (!isGuest && currentUser != null) SettingsGroup(appText(Res.string.settings_orders)) {
        SettingsRow(Icons.Filled.History, appText(Res.string.settings_order_history),
            onClick = { onOpenOrderTab(OrderHistoryTab.Past) })
        SettingsDivider()
        SettingsRow(Icons.Filled.LocalShipping, appText(Res.string.settings_active_orders),
            onClick = { onOpenOrderTab(OrderHistoryTab.Active) })
        SettingsDivider()
        SettingsRow(Icons.AutoMirrored.Filled.AssignmentReturn, appText(Res.string.settings_order_returns),
            onClick = { onOpenOrderTab(OrderHistoryTab.Returns) })
        SettingsDivider()
        SettingsRow(Icons.Filled.Star, appText(Res.string.settings_feedback),
            onClick = { detail = AccountDetail.Feedback })
    }
    SettingsGroup(appText(Res.string.settings_support)) {
        SettingsRow(Icons.AutoMirrored.Filled.HelpOutline, appText(Res.string.settings_faq),
            onClick = { openSupportLink(sequoHelpUrl(language)) })
        SettingsDivider()
        SettingsRow(Icons.Filled.SupportAgent, appText(Res.string.settings_contact_support),
            onClick = { openSupportLink(sequoContactUrl(language)) })
        SettingsDivider()
        SettingsRow(Icons.Filled.Flag, appText(Res.string.settings_report_problem),
            onClick = { openSupportLink(sequoReportDraftUrl(reportSubject), sequoContactUrl(language)) })
        if (supportLinkFailed) {
            Text(appText(Res.string.settings_support_link_failed),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
    AppPreferencesCard(language, onLanguageChange, themePreference, onThemePreferenceChange)
    if (!isGuest) SettingsGroup(appText(Res.string.settings_your_account)) {
        SettingsRow(Icons.Filled.LocationOn, appText(Res.string.account_saved_places),
            subtitle = appText(Res.string.settings_addresses_hint), onClick = { detail = AccountDetail.Addresses })
        SettingsDivider()
        SettingsRow(Icons.Filled.LocalOffer, appText(Res.string.benefits_title),
            subtitle = appText(Res.string.settings_benefits_hint), onClick = { detail = AccountDetail.Benefits })
        if (pendingAdminLoginRequestCount != null) {
            SettingsDivider()
            SettingsRow(Icons.Filled.Security, appText(Res.string.admin_login_title),
                value = pendingAdminLoginRequestCount.takeIf { it > 0 }?.toString(),
                onClick = onAdminLoginRequestsClick)
        }
    }
    if (!isGuest) SettingsGroup(appText(Res.string.settings_data_privacy)) {
        SettingsRow(Icons.Filled.Download, appText(Res.string.settings_download_data),
            subtitle = appText(Res.string.settings_download_hint), onClick = { detail = AccountDetail.Data })
        SettingsDivider()
        SettingsRow(Icons.Filled.PersonRemove, appText(Res.string.settings_delete_account),
            destructive = true, onClick = { detail = AccountDetail.Delete })
    }
    SettingsGroup(appText(Res.string.settings_legal)) {
        SettingsRow(Icons.Filled.Info, appText(Res.string.settings_about), onClick = { detail = AccountDetail.About })
        SettingsDivider()
        SettingsRow(Icons.Filled.PrivacyTip, appText(Res.string.settings_privacy),
            onClick = { onOpenLegal(LegalInitialTab.Privacy) })
        SettingsDivider()
        SettingsRow(Icons.Filled.Description, appText(Res.string.settings_terms),
            onClick = { onOpenLegal(LegalInitialTab.Terms) })
    }
    if (!isGuest) {
        SettingsGroup {
            if (currentUser != null) {
                SettingsRow(Icons.Filled.SwitchAccount, appText(Res.string.account_switch), onClick = onSwitchAccount)
                SettingsDivider()
            }
            SettingsRow(Icons.AutoMirrored.Filled.Logout, appText(Res.string.account_sign_out),
                destructive = true, onClick = onLogout)
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("SEQUO", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (NetworkConfig.Environment != "PRODUCTION") Text("${NetworkConfig.Environment} · ${NetworkConfig.ReleaseId}",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    detail?.let { page ->
        ModalBottomSheet(
            onDismissRequest = { if (!deletionSubmitting && !emailSubmitting) detail = null },
            sheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
                confirmValueChange = { it != SheetValue.Hidden || (!deletionSubmitting && !emailSubmitting) },
            ),
            sheetGesturesEnabled = !sheetSubmitting,
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = !sheetSubmitting,
                shouldDismissOnClickOutside = !sheetSubmitting,
            ),
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
                .padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(appText(when (page) {
                        AccountDetail.Profile -> Res.string.settings_profile
                        AccountDetail.Addresses -> Res.string.account_saved_places
                        AccountDetail.Benefits -> Res.string.benefits_title
                        AccountDetail.Feedback -> Res.string.settings_feedback
                        AccountDetail.About -> Res.string.settings_about
                        AccountDetail.Data -> Res.string.settings_download_data
                        AccountDetail.Delete -> Res.string.settings_delete_account
                    }), modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { if (!sheetSubmitting) detail = null }, enabled = !sheetSubmitting) {
                        Icon(Icons.Filled.Close, appText(Res.string.settings_close))
                    }
                }
                when (page) {
                    AccountDetail.Profile -> {
                        ProfileField(appText(Res.string.settings_name), name)
                        key(currentUser?.id) {
                            ProfileEmailField(
                                email = currentUser?.emailForDisplay,
                                canEdit = currentUser?.canEditDisplayEmail == true,
                                onSubmittingChange = { emailSubmitting = it },
                                onUpdate = onUpdateDisplayEmail,
                            )
                        }
                        ProfileField(
                            appText(Res.string.account_provider),
                            profileProvider?.displayLabel() ?: appText(Res.string.account_unknown),
                        )
                    }
                    AccountDetail.Addresses -> SavedAddressesCard(currentUser?.id, loadSavedAddresses)
                    AccountDetail.Benefits -> {
                        LoyaltyAndReferralCard(currentUser?.id, loadLoyalty, loadReferralCode, claimReferral)
                        DeliveryBenefitsCard(currentUser?.id, loadBenefits)
                    }
                    AccountDetail.Feedback -> key(currentUser?.id) {
                        CustomerFeedbackContent(accountAccessToken)
                    }
                    AccountDetail.About -> AboutSequoContent(onOpenLegal)
                    AccountDetail.Data, AccountDetail.Delete -> key(currentUser?.id, page) {
                        AccountDataContent(
                            accessToken = accountAccessToken,
                            preferences = exportPreferences,
                            deletion = page == AccountDetail.Delete,
                            onDeletionSubmitting = { deletionSubmitting = it },
                            onRequestAccountDeletion = onRequestAccountDeletion,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileEmailField(
    email: String?,
    canEdit: Boolean,
    onSubmittingChange: (Boolean) -> Unit,
    onUpdate: suspend (String) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<DisplayEmailUpdateFailure?>(null) }
    val scope = rememberCoroutineScope()
    val emailLabel = appText(Res.string.settings_email)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!editing || !canEdit) {
            ProfileField(emailLabel, email ?: appText(Res.string.account_no_email))
            if (canEdit) {
                TextButton(onClick = {
                    draft = email.orEmpty()
                    failure = null
                    editing = true
                }) {
                    Text(appText(Res.string.settings_edit_email_display))
                }
            }
        } else {
            val preference = draft.trim()
            val visibleFailure = if (preference.length > MaxDisplayEmailLength) DisplayEmailUpdateFailure.InvalidAddress else failure
            Text(appText(Res.string.settings_email_display_hint), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    failure = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(emailLabel) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                singleLine = true,
                enabled = !submitting,
                isError = visibleFailure == DisplayEmailUpdateFailure.InvalidAddress ||
                    visibleFailure == DisplayEmailUpdateFailure.DifferentMailbox,
            )
            visibleFailure?.let { reason ->
                val message = when (reason) {
                    DisplayEmailUpdateFailure.InvalidAddress -> Res.string.settings_email_display_invalid
                    DisplayEmailUpdateFailure.DifferentMailbox -> Res.string.settings_email_display_different_mailbox
                    DisplayEmailUpdateFailure.SessionUnavailable -> Res.string.settings_email_display_session_unavailable
                    DisplayEmailUpdateFailure.Unavailable -> Res.string.settings_email_display_unavailable
                }
                Text(
                    appText(message),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = { editing = false },
                    enabled = !submitting,
                ) { Text(appText(Res.string.common_cancel)) }
                Button(
                    enabled = !submitting && preference.length in 1..MaxDisplayEmailLength && preference != email,
                    onClick = {
                        if (!submitting) {
                            submitting = true
                            onSubmittingChange(true)
                            failure = null
                            scope.launch {
                                try {
                                    onUpdate(preference)
                                    editing = false
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: DisplayEmailUpdateException) {
                                    failure = error.reason
                                } catch (_: Exception) {
                                    failure = DisplayEmailUpdateFailure.Unavailable
                                } finally {
                                    submitting = false
                                    onSubmittingChange(false)
                                }
                            }
                        }
                    },
                ) {
                    Text(appText(if (submitting) Res.string.settings_email_display_saving else Res.string.settings_email_display_save))
                }
            }
        }
    }
}

@Composable
private fun ProfileField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LoyaltyAndReferralCard(
    userId: String?,
    loadLoyalty: suspend () -> LoyaltyBalance?,
    loadReferralCode: suspend () -> String?,
    claimReferral: suspend (String) -> CustomerReferralClaim,
) = key(userId) {
    var balance by remember { mutableStateOf<LoyaltyBalance?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var loadFailed by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var claimFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current

    LaunchedEffect(refresh) {
        loadFailed = false
        try {
            balance = loadLoyalty()
            code = if (balance?.enabled == true) loadReferralCode() else null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        }
    }
    if (loadFailed) {
        Text(appText(Res.string.benefits_program_error), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { refresh++ }) { Text(appText(Res.string.cart_refresh)) }
    }
    balance?.takeIf { it.enabled }?.let { actual ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(appText(Res.string.benefits_points_title), style = MaterialTheme.typography.titleMedium)
            ProfileField(appText(Res.string.benefits_points_available), actual.availablePoints.toString())
            if (actual.pendingPoints > 0) ProfileField(appText(Res.string.benefits_points_pending), actual.pendingPoints.toString())
            code?.let { referralCode ->
                HorizontalDivider()
                ProfileField(appText(Res.string.benefits_referral_code), referralCode)
                TextButton(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(plainTextClipEntry(referralCode))
                        copied = true
                    }
                }) {
                    Text(appText(if (copied) Res.string.benefits_code_copied else Res.string.benefits_copy_code))
                }
                if (submitted) {
                    Text(appText(Res.string.benefits_code_submitted), color = MaterialTheme.colorScheme.primary)
                } else {
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.take(24); claimFailed = false },
                        modifier = Modifier.fillMaxWidth(), enabled = !submitting, singleLine = true,
                        label = { Text(appText(Res.string.benefits_referral_input)) },
                    )
                    Text(appText(Res.string.benefits_referral_before_order), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = {
                        submitting = true
                        claimFailed = false
                        scope.launch {
                            try {
                                val result = claimReferral(codeInput.trim())
                                submitted = result.status in setOf("RESERVED", "AVAILABLE", "APPLIED")
                                claimFailed = !submitted
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                claimFailed = true
                            } finally {
                                submitting = false
                            }
                        }
                    }, enabled = codeInput.isNotBlank() && !submitting) {
                        Text(appText(Res.string.benefits_submit_code))
                    }
                    if (claimFailed) Text(appText(Res.string.benefits_code_failed), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun DeliveryBenefitsCard(userId: String?, load: suspend () -> CustomerBenefits) {
    var refresh by remember(userId) { mutableStateOf(0) }
    var benefits by remember(userId) { mutableStateOf<CustomerBenefits?>(null) }
    var loading by remember(userId) { mutableStateOf(true) }
    var failed by remember(userId) { mutableStateOf(false) }
    LaunchedEffect(userId, refresh) {
        benefits = null
        loading = true
        failed = false
        try { benefits = load() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
        finally { loading = false }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = { refresh++ }, enabled = !loading) { Text(appText(Res.string.cart_refresh)) }
        when {
            loading -> Text(appText(Res.string.benefits_loading))
            failed -> Text(appText(Res.string.benefits_error), color = MaterialTheme.colorScheme.error)
            else -> benefits?.let { actual ->
                val active = actual.subscriptionActive && actual.status == "ACTIVE"
                Text(appText(when (actual.status) {
                    "ACTIVE" -> if (active) Res.string.benefits_active else Res.string.benefits_unapproved
                    "PENDING_VERIFICATION" -> Res.string.benefits_pending_verification
                    "EXPIRED" -> Res.string.benefits_expired
                    else -> Res.string.benefits_unapproved
                }))
                if (active) {
                    actual.planName?.takeIf { it.isNotBlank() }?.let { Text(it) }
                    actual.monthlyPriceCfa?.let { Text(appText(Res.string.benefits_monthly_price) + " · " + formatCfa(it)) }
                    Text(appText(Res.string.benefits_subscription_discount) + " · ${actual.deliveryDiscountPercent}%")
                    if (actual.loyaltyEnabled) Text(appText(Res.string.benefits_loyalty_note))
                }
                Text(appText(Res.string.benefits_available_credit) + " · " + formatCfa(actual.availableReferralCreditCfa))
                Text(appText(Res.string.benefits_credit_note), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SavedAddressesCard(userId: String?, load: suspend () -> List<SavedDeliveryAddress>) {
    var reload by remember(userId) { mutableStateOf(0) }
    val state = remember(userId, reload) { mutableStateOf<Result<List<SavedDeliveryAddress>>?>(null) }
    LaunchedEffect(userId, reload) {
        try {
            state.value = Result.success(load())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            state.value = Result.failure(error)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val result = state.value
        when {
            result == null -> Text(appText(Res.string.account_addresses_loading))
            result.isFailure -> {
                Text(appText(Res.string.account_addresses_error))
                TextButton(onClick = { reload++ }) { Text(appText(Res.string.account_addresses_retry)) }
            }
            else -> {
                val addresses = result.getOrThrow()
                if (addresses.isEmpty()) SequoEmptyState(
                    visual = EmptyStateVisual.Addresses,
                    title = appText(Res.string.empty_addresses_title), detail = appText(Res.string.empty_addresses_detail),
                    compact = true,
                )
                addresses.forEach { address ->
                    AccountAddressRow(address.label, listOfNotNull(address.streetHint, address.area, address.city).joinToString(", "))
                }
            }
        }
    }
}
