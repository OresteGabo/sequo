package dev.orestegabo.sequo.core.auth

import androidx.compose.runtime.Composable

interface AuthSessionStore {
    suspend fun save(session: AuthSession)
    suspend fun saveSignIn(session: AuthSession) = save(session)
    suspend fun get(): AuthSession?
    suspend fun getRegisteredDeviceId(): String? = null
    suspend fun saveRememberedUser(user: CurrentUser)
    suspend fun getRememberedUser(): CurrentUser?
    suspend fun clear()
}

@Composable
expect fun rememberAuthSessionStore(): AuthSessionStore
