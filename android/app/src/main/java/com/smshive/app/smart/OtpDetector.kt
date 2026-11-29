package com.smshive.app.smart

/**
 * Smart OTP / verification code extractor supporting Hebrew & English patterns.
 */
object OtpDetector {

    private val keywordRegex = Regex(
        pattern = "(קוד|אימות|סיסמה|חד[- ]פעמי|התחברות|otp|code|pin|verification|passcode|token|auth|confirm)",
        option = RegexOption.IGNORE_CASE
    )

    private val explicitPatterns = listOf(
        // e.g. G-123456 or #123456
        Regex("\\bG-(\\d{4,8})\\b"),
        // e.g. "קוד אימות: 123456" / "code is 123456" / "OTP 1234"
        Regex("(?:קוד(?:\\s+ה?אימות)?|אימות|סיסמה|code|otp|pin|passcode)\\s*(?:הוא|שלך|is|:|-|=)?\\s*[:\\-]?\\s*(\\d{4,8})\\b", RegexOption.IGNORE_CASE),
        // e.g. "123456 הוא קוד האימות"
        Regex("\\b(\\d{4,8})\\s+(?:הוא\\s+)?(?:קוד|הקוד|is your|verification)", RegexOption.IGNORE_CASE)
    )

    private val standaloneDigits = Regex("(?<!\\d)(\\d{4,8})(?!\\d)")

    fun extractOtp(body: String): String? {
        if (body.isBlank() || body.length > 500) return null

        for (pattern in explicitPatterns) {
            val match = pattern.find(body)
            if (match != null) {
                return match.groupValues[1]
            }
        }

        if (keywordRegex.containsMatchIn(body)) {
            val candidates = standaloneDigits.findAll(body)
                .map { it.groupValues[1] }
                .filterNot { isLikelyYearOrPhone(it, body) }
                .toList()
            if (candidates.isNotEmpty()) {
                return candidates.first()
            }
        }
        return null
    }

    private fun isLikelyYearOrPhone(code: String, fullBody: String): Boolean {
        if (code.length == 4 && (code.startsWith("19") || code.startsWith("20"))) {
            // Avoid matching years like 2025/2026 unless explicitly tagged
            return true
        }
        // Avoid matching partial phone numbers like 0501234567
        if (code.startsWith("05") && code.length >= 7) return true
        if (fullBody.contains("-$code") || fullBody.contains("$code-")) {
            return !fullBody.contains("G-$code")
        }
        return false
    }
}
