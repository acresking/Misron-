package com.smshive.app.data.model

/** SMS text conventions for reactions in one-to-one conversations. */
object SmsReactions {
    val choices = listOf(
        "❤️" to "לב",
        "👍" to "אהבתי",
        "👎" to "לא אהבתי",
        "😂" to "מצחיק",
        "‼️" to "הדגשה",
        "❓" to "שאלה"
    )

    private val appleReactions = mapOf(
        "Loved" to "❤️",
        "Liked" to "👍",
        "Disliked" to "👎",
        "Laughed at" to "😂",
        "Emphasized" to "‼️",
        "Questioned" to "❓",
        "הביע/ה אהבה ל" to "❤️",
        "אהב/ה את" to "👍",
        "לא אהב/ה את" to "👎"
    )
    private val appleRemovals = mapOf(
        "Removed a heart from" to "❤️",
        "Removed a like from" to "👍",
        "Removed a dislike from" to "👎",
        "Removed a laugh from" to "😂",
        "Removed an exclamation from" to "‼️",
        "Removed a question mark from" to "❓"
    )
    private val hebrewEmoji = mapOf(
        "לב" to "❤️",
        "אהבתי" to "👍",
        "לייק" to "👍",
        "לא אהבתי" to "👎",
        "צחוק" to "😂",
        "הדגשה" to "‼️",
        "סימן קריאה" to "‼️",
        "שאלה" to "❓",
        "סימן שאלה" to "❓"
    )
    private val hebrewFallback = Regex("""^(הוסיף(?:/ה)?|הסיר(?:/ה)?)\s+(.+?)\s+(להודעה|מההודעה)$""")
    private data class Fallback(val emoji: String, val removed: Boolean)

    private fun parsePrefix(prefix: String): Fallback? {
        appleRemovals[prefix]?.let { return Fallback(it, true) }
        (appleReactions[prefix] ?: prefix.takeIf { it in supportedEmoji })?.let { return Fallback(it, false) }
        val (action, label, preposition) = hebrewFallback.matchEntire(prefix)?.destructured ?: return null
        val removed = action.startsWith("הסיר")
        if (removed != (preposition == "מההודעה")) return null
        val emoji = hebrewEmoji[label] ?: return null
        return Fallback(emoji, removed)
    }

    private val supportedEmoji = choices.map { it.first }.toSet()
    private val fallbackPattern = Regex(
        """^(.+?)\s+[“"״]([\s\S]+)[”"״]$"""
    )

    data class Timeline(
        val messages: List<ChatMessage>,
        val byTarget: Map<ChatMessage, List<String>>
    )

    fun encode(emoji: String, body: String): String = "$emoji “${body.trim()}”"

    fun preview(body: String): String {
        val prefix = fallbackPattern.matchEntire(body.trim())?.groupValues?.get(1) ?: return body
        val fallback = parsePrefix(prefix) ?: return body
        return if (fallback.removed) "הוסרה תגובה ${fallback.emoji}" else "תגובה ${fallback.emoji}"
    }

    fun resolve(messages: List<ChatMessage>): Timeline {
        val visible = mutableListOf<ChatMessage>()
        val candidates = mutableMapOf<Triple<Long, Boolean, String>, ChatMessage>()
        val ambiguous = mutableSetOf<Triple<Long, Boolean, String>>()
        val reactions = mutableMapOf<ChatMessage, MutableList<String>>()
        for (message in messages) {
            val body = message.body.trim()
            val match = fallbackPattern.matchEntire(body)
            if (match != null && !message.isMms && !message.isSpam &&
                message.status in setOf(MessageStatus.RECEIVED, MessageStatus.SENT, MessageStatus.DELIVERED)
            ) {
                val (prefix, quote) = match.destructured
                val fallback = parsePrefix(prefix)
                val key = Triple(message.threadId, !message.isIncoming, quote.trim())
                val target = candidates[key]
                if (fallback != null && key !in ambiguous && target != null && target.timestamp <= message.timestamp) {
                    val badges = reactions.getOrPut(target) { mutableListOf() }
                    if (fallback.removed) badges.remove(fallback.emoji)
                    else if (fallback.emoji !in badges) badges.add(fallback.emoji)
                    continue
                }
            }

            visible.add(message)
            if (body.isNotEmpty() && !message.isSpam) {
                val key = Triple(message.threadId, message.isIncoming, body)
                if (candidates.putIfAbsent(key, message) != null) ambiguous.add(key)
            }
        }
        return Timeline(visible, reactions)
    }
}
