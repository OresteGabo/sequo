package dev.orestegabo.sequo.feature.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AdminLoginCodeInputTest {
    @Test
    fun keypadPreservesTheSuppliedOrderWithinEachGroup() {
        assertEquals(6, AdminLoginCodeInput.Length)
        val keypad = requireNotNull(AdminLoginCodeInput.keypad("Q7Z2K9G35P8M4"))
        assertEquals("QZKGPM".toList(), keypad.letters)
        assertEquals("7293584".toList(), keypad.digits)
    }

    @Test
    fun missingOrMalformedKeypadMetadataUsesTheClassicKeyboard() {
        listOf(null, "", "Q7Z2K9G35P8M", "Q7Z2K9G35P8M46", "Q7Z2K9G35P8M7", "Q7Z2K9G35P8I4",
            "Q7Z2K9G35P8MN", "Q7Z2K9G35P864", "q7z2k9g35p8m4", "Q7Z2K9G35P8M0").forEach { metadata ->
            assertNull(AdminLoginCodeInput.keypad(metadata), "Unexpected keypad for $metadata")
        }
    }

    @Test
    fun acceptsEmptyPartialAndFormattedBrowserCodes() {
        assertEquals("", AdminLoginCodeInput.normalize(""))
        assertEquals("", AdminLoginCodeInput.normalize(" - \n"))
        assertEquals("A2Z", AdminLoginCodeInput.normalize(" a-2 z "))
        assertEquals("ABC234", AdminLoginCodeInput.normalize(" abc-234\n"))
    }

    @Test
    fun rejectsUnsupportedAndOversizedInputInsteadOfDiscardingCharacters() {
        listOf("I", "l", "O", "0", "1", "ß", "ſ", "Ａ", "ABC_234", "ABC–234", "ABC-2345").forEach { input ->
            assertNull(AdminLoginCodeInput.normalize(input), "Unexpected normalized value for $input")
        }
    }
}
