package dev.orestegabo.sequo

import dev.orestegabo.sequo.ui.account.AccountProfileProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AccountProfileProviderTest {
    @Test
    fun mapsKnownAccountProvidersFromTheBackend() {
        assertEquals(AccountProfileProvider.Google, AccountProfileProvider.fromBackend("GOOGLE"))
        assertEquals(AccountProfileProvider.Apple, AccountProfileProvider.fromBackend(" apple "))
        assertEquals(AccountProfileProvider.Facebook, AccountProfileProvider.fromBackend("FACEBOOK"))
        assertEquals(AccountProfileProvider.Passkey, AccountProfileProvider.fromBackend("PASSKEY"))
        assertEquals(AccountProfileProvider.Sequo, AccountProfileProvider.fromBackend("EMAIL"))
    }

    @Test
    fun doesNotInventAProviderForMissingOrUnrecognizedValues() {
        assertNull(AccountProfileProvider.fromBackend(null))
        assertNull(AccountProfileProvider.fromBackend(" "))
        assertNull(AccountProfileProvider.fromBackend("UNKNOWN"))
    }
}
