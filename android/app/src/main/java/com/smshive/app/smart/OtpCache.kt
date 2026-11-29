package com.smshive.app.smart

/**
 * Holds the most recently received OTP code in memory for AutofillService (apps & websites).
 */
object OtpCache {
    @Volatile
    private var latestCode: String? = null

    @Volatile
    private var latestSender: String = ""

    @Volatile
    private var detectedAt: Long = 0L

    private const val TTL_MILLIS = 10 * 60 * 1000L // 10 minutes

    fun update(code: String, sender: String) {
        if (code.isBlank()) return
        latestCode = code
        latestSender = sender
        detectedAt = System.currentTimeMillis()
    }

    fun getValidOtp(): Pair<String, String>? {
        val code = latestCode ?: return null
        if (System.currentTimeMillis() - detectedAt > TTL_MILLIS) {
            latestCode = null
            return null
        }
        return code to latestSender
    }
}
