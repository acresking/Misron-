package com.smshive.app.smart

import com.smshive.app.data.db.SpamRuleEntity

data class SpamVerdict(
    val isSpam: Boolean,
    val score: Int,
    val reason: String? = null
)

/**
 * Multi-signal Hebrew & English SMS spam and phishing detector.
 */
object SpamDetector {

    private val suspiciousShorteners = listOf(
        "bit.ly/", "tinyurl.com/", "cutt.ly/", "rb.gy/", "is.gd/",
        "t.ly/", "shorturl.at/", "tiny.cc/", "ow.ly/", "goo.gl/", "s.id/"
    )

    private val suspiciousTlds = listOf(
        ".xyz", ".top", ".click", ".loan", ".win", ".gq", ".tk",
        ".ml", ".cf", ".vip", ".icu", ".buzz", ".shop/", ".cfd"
    )

    private val phishingKeywords = listOf(
        // Hebrew banking / postal / gov / toll scams
        "החשבון שלך נחסם", "חבילה ממתינה", "חבילתך מעוכבת", "לתשלום מכס",
        "עצור! כרטיס האשראי", "כרטיסך נחסם", "לחץ כאן לאימות", "עדכן פרטי אשראי",
        "עדכון כתובת למשלוח", "למניעת חסימה", "החבילה שלך לא נמסרה", "דמי משלוח",
        "זכית ב", "זכיתם ב", "התראת אבטחה חמורה", "אמת את זהותך",
        // English phishing
        "account suspended", "verify your bank", "claim your prize", "urgent action required",
        "customs fee", "click here to unlock", "crypto airdrop", "update your billing",
        "your package is on hold", "unusual sign-in"
    )

    private val spamPromoKeywords = listOf(
        // Israeli loans / gambling / bulk marketing spam
        "הלוואה מיידית", "הלוואה לכל מטרה", "אשראי מיידי", "אישור מיידי",
        "קזינו", "הימורים", "בטים", "777", "משיכה מיידית", "בונוס הפקדה",
        "להסרה השב", "השב הסר", "להסרה לחץ", "להסרה שלח", "הודעה שיווקית",
        "מבצע בזק", "הנחה מטורפת", "רק היום!", "לפרטים לחץ", "סליקה מיידית",
        "בדיקת זכאות", "החזר מס", "הוצאה לפועל", "ללא ערבים",
        // English marketing spam
        "reply stop to unsubscribe", "text stop to opt out", "limited time offer",
        "100% free", "guaranteed approval", "instant loan"
    )

    private val urlRegex = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)
    private val ipUrlRegex = Regex("https?://\\d{1,3}(?:\\.\\d{1,3}){3}", RegexOption.IGNORE_CASE)

    fun evaluate(
        address: String,
        body: String,
        customRules: List<SpamRuleEntity>
    ): SpamVerdict {
        if (body.isBlank()) return SpamVerdict(false, 0)

        // 1. User-defined custom rules (always authoritative)
        for (rule in customRules) {
            val target = if (rule.isSenderRule) address else body
            val matched = if (rule.isRegex) {
                runCatching { Regex(rule.pattern, RegexOption.IGNORE_CASE).containsMatchIn(target) }
                    .getOrDefault(false)
            } else {
                target.contains(rule.pattern, ignoreCase = true)
            }
            if (matched) {
                return SpamVerdict(isSpam = true, score = 100, reason = rule.reason)
            }
        }

        var score = 0
        val reasons = mutableListOf<String>()
        val lower = body.lowercase()
        val hasUrl = urlRegex.containsMatchIn(body)

        // 2. IP-based or Punycode URLs
        if (ipUrlRegex.containsMatchIn(body) || lower.contains("xn--")) {
            score += 70
            reasons += "קישור חשוד (כתובת IP או דומיין מתחזה)"
        }

        // 3. Suspicious shortened URLs
        if (suspiciousShorteners.any { lower.contains(it) }) {
            score += 45
            reasons += "קישור מקוצר חשוד"
        }

        // 4. Suspicious TLDs
        if (hasUrl && suspiciousTlds.any { lower.contains(it) }) {
            score += 45
            reasons += "דומיין עם סיומת חשודה"
        }

        // 5. High-confidence phishing phrases
        val phishingHits = phishingKeywords.count { lower.contains(it) }
        if (phishingHits > 0) {
            score += phishingHits * 45
            reasons += "תוכן פישינג / התחזות מוכר"
        }

        // 6. Bulk marketing / loan / gambling spam phrases
        val promoHits = spamPromoKeywords.count { lower.contains(it) }
        if (promoHits > 0) {
            score += promoHits * 35
            reasons += "ספאם שיווקי / הלוואות / הימורים"
        }

        // 7. Unsolicited URL + urgency/payment combo
        if (hasUrl && (lower.contains("דחוף") || lower.contains("urgent") || lower.contains("תשלום") || lower.contains("אשראי") || lower.contains("חבילה"))) {
            score += 30
            reasons += "קישור עם דחיפות חשודה"
        }

        // 8. Non-numeric alphanumeric sender + URL (common for bulk spam, but NOT for OTPs without links)
        val isAlphanumericSender = address.any { it.isLetter() }
        if (isAlphanumericSender && hasUrl && score >= 30) {
            score += 20
        }

        return SpamVerdict(
            isSpam = score >= 55,
            score = score.coerceAtMost(100),
            reason = reasons.firstOrNull()
        )
    }
}
