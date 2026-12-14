package dev.orestegabo.sequo.feature.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AdminLoginQrTokenTest {
    @Test
    fun acceptsOnlyTheSequoAdminQrFormat() {
        val token = "Ab_-0123456789".repeat(3) + "Z"
        assertEquals(43, token.length)
        assertEquals(token, adminLoginQrToken("SQ1.$token"))
        assertNull(adminLoginQrToken(token))
        assertNull(adminLoginQrToken("SQ2.$token"))
        assertNull(adminLoginQrToken("SQ1.$token="))
        assertNull(adminLoginQrToken("SQ1.${token.dropLast(1)}/"))
        assertNull(adminLoginQrToken("https://example.test/SQ1.$token"))
    }
}
