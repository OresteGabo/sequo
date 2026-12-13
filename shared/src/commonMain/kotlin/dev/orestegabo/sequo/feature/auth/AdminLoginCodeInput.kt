package dev.orestegabo.sequo.feature.auth

internal object AdminLoginCodeInput {
    const val Length = 6

    private const val AllowedKeys = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private const val LetterCount = 6
    private const val DigitCount = 7

    data class Keypad(val letters: List<Char>, val digits: List<Char>)

    fun keypad(raw: String?): Keypad? {
        if (raw == null || raw.length != LetterCount + DigitCount ||
            raw.any { it !in AllowedKeys } || raw.toSet().size != raw.length
        ) return null

        val letters = raw.filter { it in 'A'..'Z' }
        val digits = raw.filter { it in '2'..'9' }
        return if (letters.length == LetterCount && digits.length == DigitCount) {
            Keypad(letters.toList(), digits.toList())
        } else null
    }

    fun normalize(raw: String): String? = buildString(Length) {
        for (input in raw) {
            if (input == '-' || input.isWhitespace()) continue
            val key = if (input in 'a'..'z') input.uppercaseChar() else input
            if (key !in AllowedKeys || length == Length) return null
            append(key)
        }
    }
}
