package com.smshive.app.smart

import com.smshive.app.data.db.SpamRuleEntity

data class SpamVerdict(
    val isSpam: Boolean,
    val score: Int,
    val reason: String? = null
)

/**
 * High-precision Hebrew & English SMS spam and phishing detector.
 * Uses contact-awareness, official Israeli domain verification, OTP context,
 * and multi-signal heuristics to minimize both false positives and false negatives.
 */
object SpamDetector {

    private val trustedDomains = listOf(
        "gov.il", "israelpost.co.il", "kvish6.co.il", "bankhapoalim.co.il",
        "leumi.co.il", "discountbank.co.il", "mizrahi-tefahot.co.il",
        "fibi.co.il", "max.co.il", "isracard.co.il", "cal-online.co.il",
        "clalit.co.il", "maccabi4u.co.il", "meuhedet.co.il", "leumit.co.il",
        "bezeq.co.il", "partner.co.il", "cellcom.co.il", "hot.net.il",
        "wolt.com", "aliexpress.com", "amazon.com", "google.com", "apple.com"
    )

    private val impersonatedEntities = mapOf(
        "דואר ישראל" to "israelpost.co.il",
        "כביש 6" to "kvish6.co.il",
        "ביטוח לאומי" to "gov.il",
        "משטרת ישראל" to "gov.il",
        "מס הכנסה" to "gov.il",
        "בנק הפועלים" to "bankhapoalim.co.il",
        "בנק לאומי" to "leumi.co.il",
        "דיסקונט" to "discountbank.co.il"
    )

    private val suspiciousShorteners = listOf(
        "bit.ly/", "tinyurl.com/", "cutt.ly/", "rb.gy/", "is.gd/",
        "t.ly/", "shorturl.at/", "tiny.cc/", "ow.ly/", "goo.gl/", "s.id/",
        "linktr.ee/", "forms.gle/"
    )

    private val suspiciousTlds = listOf(
        ".xyz", ".top", ".click", ".loan", ".win", ".gq", ".tk",
        ".ml", ".cf", ".vip", ".icu", ".buzz", ".cfd", ".cyou", ".quest"
    )

    private val highConfidencePhishing = listOf(
        "החשבון שלך נחסם", "כרטיסך נחסם", "עצור! כרטיס האשראי",
        "לחץ כאן לאימות", "עדכן פרטי אשראי", "למניעת חסימה",
        "התראת אבטחה חמורה", "לתשלום מכס", "חבילתך מעוכבת במכס",
        "account suspended", "verify your bank", "claim your prize",
        "urgent action required", "click here to unlock", "crypto airdrop",
        "update your billing"
    )

    private val strongSpamKeywords = listOf(
        // Loans, gambling, illegal substances, aggressive Israeli SMS spam
        "הלוואה מיידית", "הלוואה ברגע", "הלוואה לכל מטרה", "אשראי מיידי",
        "מימון ישיר ללא", "מחיקת חובות", "ללא ערבים", "בדיקת זכאות להלוואה",
        "קזינו", "הימורים", "בטים", "777", "משיכה מיידית", "בונוס הפקדה",
        "טלגראס", "קנאביס", "גראס", "וויד", "כסף מהיר", "הכנסה נוספת",
        "עבודה מהבית", "זכית בפרס", "זכיתם בהגרלה",
        "reply stop to unsubscribe", "guaranteed approval", "instant loan"
    )

    private val marketingSignals = listOf(
        "להסרה השב", "השב הסר", "להסרה לחץ", "להסרה שלח", "הסר",
        "הודעה פרסומית", "פרסומת", "מבצע בזק", "הנחה מטורפת",
        "מבצע מטורף", "קוד קופון", "אל תפספס", "לפרטים לחץ", "למעבר >>",
        "chat.whatsapp.com/", "wa.me/", "t.me/"
    )

    private val urlRegex = Regex("https?://([^\\s/]+)(/[^\\s]*)?", RegexOption.IGNORE_CASE)
    private val ipUrlRegex = Regex("https?://\\d{1,3}(?:\\.\\d{1,3}){3}", RegexOption.IGNORE_CASE)

    fun evaluate(
        address: String,
        body: String,
        customRules: List<SpamRuleEntity>,
        isKnownContact: Boolean = false
    ): SpamVerdict {
        if (body.isBlank()) return SpamVerdict(false, 0)

        // 1. User-defined custom rules always apply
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

        // 2. Saved contacts are trusted unless a custom rule matched
        if (isKnownContact) {
            return SpamVerdict(false, 0)
        }

        val lower = body.lowercase()
        val urls = urlRegex.findAll(body).toList()
        val domains = urls.map { it.groupValues[1].lowercase().removePrefix("www.") }
        val hasUrl = urls.isNotEmpty()

        // If every URL in the message belongs to an official trusted domain, reduce suspicion strongly
        val allUrlsTrusted = hasUrl && domains.all { d ->
            trustedDomains.any { td -> d == td || d.endsWith(".$td") }
        }

        var score = 0
        val reasons = mutableListOf<String>()

        // 3. Domain impersonation check (e.g. mentions "דואר ישראל" or "בנק" with a non-official link!)
        if (hasUrl && !allUrlsTrusted) {
            for ((entityName, officialDomain) in impersonatedEntities) {
                if (lower.contains(entityName) && domains.none { it == officialDomain || it.endsWith(".$officialDomain") }) {
                    score += 80
                    reasons += "התחזות לגוף רשמי ($entityName)"
                    break
                }
            }
        }

        // 4. IP-based or Punycode URLs
        if (ipUrlRegex.containsMatchIn(body) || lower.contains("xn--")) {
            score += 75
            reasons += "קישור חשוד (IP או דומיין מתחזה)"
        }

        // 5. Suspicious TLDs
        if (hasUrl && domains.any { d -> suspiciousTlds.any { d.endsWith(it) } }) {
            score += 55
            reasons += "דומיין עם סיומת חשודה"
        }

        // 6. High-confidence phishing phrases
        val phishingHits = highConfidencePhishing.count { lower.contains(it) }
        if (phishingHits > 0 && !allUrlsTrusted) {
            score += phishingHits * 50
            reasons += "תוכן פישינג / הונאה"
        }

        // 7. Strong spam keywords (loans, gambling, illegal, etc.)
        val strongSpamHits = strongSpamKeywords.count { lower.contains(it) }
        if (strongSpamHits > 0) {
            score += strongSpamHits * 45
            reasons += "ספאם (הלוואות / הימורים / הונאה)"
        }

        // 8. Bulk marketing signals (need 2+ signals or 1 signal + shortener/link to avoid flagging normal alerts)
        val marketingHits = marketingSignals.count { lower.contains(it) }
        val hasShortener = suspiciousShorteners.any { lower.contains(it) }
        if (marketingHits >= 2) {
            score += 60
            reasons += "הודעת פרסומת / שיווק המוני"
        } else if (marketingHits == 1 && (hasShortener || (hasUrl && !allUrlsTrusted))) {
            score += 55
            reasons += "פרסומת עם קישור חיצוני"
        }

        // 9. Shortened URL + urgency/payment (without being an OTP)
        val hasOtp = OtpDetector.extractOtp(body) != null
        if (hasShortener && !hasOtp && (lower.contains("דחוף") || lower.contains("חבילה") || lower.contains("תשלום") || lower.contains("מכס"))) {
            score += 45
            reasons += "קישור מקוצר חשוד"
        }

        // OTP messages without suspicious links are almost never spam
        if (hasOtp && !hasShortener && score < 70) {
            score = (score - 35).coerceAtLeast(0)
        }

        return SpamVerdict(
            isSpam = score >= 55,
            score = score.coerceAtMost(100),
            reason = reasons.firstOrNull()
        )
    }
}
