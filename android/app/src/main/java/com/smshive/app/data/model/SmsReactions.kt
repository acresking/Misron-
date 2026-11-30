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
        "לב אדום" to "❤️",
        "❤️" to "❤️",
        "❤" to "❤️",
        "אהבתי" to "👍",
        "לייק" to "👍",
        "לא אהבתי" to "👎",
        "צחוק" to "😂",
        "הדגשה" to "‼️",
        "סימן קריאה" to "‼️",
        "שאלה" to "❓",
        "סימן שאלה" to "❓"
    )
    private val hebrewFallback = Regex("""^(הוסיף(?:/ה)?|הוסיפה|הסיר(?:/ה)?|הסירה)\s+(.+?)\s+(להודעה|מההודעה|מהודעה)$""")
    private val emojiLabel = Regex("""(?=.*[\p{So}⃣])[\p{So}\p{Sk}\p{Mn}\p{Cf}#*0-9]+""")
    private data class Fallback(val emoji: String, val removed: Boolean)

    private fun parsePrefix(prefix: String): Fallback? {
        appleRemovals[prefix]?.let { return Fallback(it, true) }
        (appleReactions[prefix] ?: prefix.takeIf { it in supportedEmoji })?.let { return Fallback(it, false) }
        val (action, label, preposition) = hebrewFallback.matchEntire(prefix)?.destructured ?: return null
        val removed = action.startsWith("הסיר")
        if (removed != preposition.startsWith("מ")) return null
        val emoji = hebrewEmoji[label] ?: label.takeIf(emojiLabel::matches) ?: return null
        return Fallback(emoji, removed)
    }

    private val supportedEmoji = choices.map { it.first }.toSet()
    private val fallbackPattern = Regex(
        """^(.+?)\s*[:：]?\s*[“”"״„«]([\s\S]+)[“”"״»]\s*[.!…]?$"""
    )

    data class Timeline(
        val messages: List<ChatMessage>,
        val byTarget: Map<ChatMessage, List<String>>
    )

    fun encode(emoji: String, body: String): String = "$emoji “${body.trim()}”"

    private val displayControls = Regex("[\u200B\u200E\u200F\u202A-\u202E\u2066-\u2069\uFEFF]")
    private val spaces = Regex("""[\s\p{Zs}]+""")
    private fun clean(text: String): String = spaces.replace(displayControls.replace(text, ""), " ").trim()

    private data class ParsedReaction(val fallback: Fallback, val quote: String)

    private fun parse(body: String): ParsedReaction? {
        val (prefix, quote) = fallbackPattern.matchEntire(clean(body))?.destructured ?: return null
        val fallback = parsePrefix(prefix.trimEnd(' ', ':', '：')) ?: return null
        return ParsedReaction(fallback, quote.trim())
    }

    fun preview(body: String): String {
        val fallback = parse(body)?.fallback ?: return body
        return if (fallback.removed) "הוסרה תגובה ${fallback.emoji}" else "תגובה ${fallback.emoji}"
    }

    fun resolve(messages: List<ChatMessage>): Timeline {
        val pending = mutableListOf<Pair<ChatMessage, ParsedReaction>>()
        val candidates = mutableMapOf<Triple<Long, Boolean, String>, MutableList<ChatMessage>>()
        val reactions = mutableMapOf<ChatMessage, MutableList<String>>()
        val attached = mutableSetOf<ChatMessage>()
        for (message in messages) {
            val parsed = if (message.mediaUri == null && message.status != MessageStatus.FAILED) parse(message.body) else null
            if (parsed != null) {
                pending.add(message to parsed)
            } else if (!message.isSpam) {
                val text = clean(message.body)
                if (text.isNotEmpty()) {
                    candidates.getOrPut(Triple(message.threadId, message.isIncoming, text)) { mutableListOf() }.add(message)
                }
            }
        }

        // Carrier timestamps can come from the sender. Positive SMS row IDs reflect local insertion.
        val ordered = if (pending.all { (message, _) -> !message.isMms && message.id > 0 }) {
            pending.sortedBy { it.first.id }
        } else pending
        for ((message, parsed) in ordered) {
            val matches = candidates[Triple(message.threadId, !message.isIncoming, parsed.quote)].orEmpty()
            val byInsertion = if (!message.isMms && message.id > 0) {
                matches.filter { !it.isMms && it.id in 1 until message.id }.maxByOrNull { it.id }
            } else null
            val target = byInsertion ?: matches.filter { it.timestamp <= message.timestamp }
                .let { previous ->
                    val newest = previous.maxOfOrNull { it.timestamp }
                    previous.singleOrNull { it.timestamp == newest }
                } ?: matches.singleOrNull()?.takeIf {
                    !it.isMms && !message.isMms && message.id > 0 && it.id > 0 &&
                        kotlin.math.abs(it.timestamp - message.timestamp) <= 120_000
                } ?: continue
            val badges = reactions.getOrPut(target) { mutableListOf() }
            if (parsed.fallback.removed) badges.remove(parsed.fallback.emoji)
            else if (parsed.fallback.emoji !in badges) badges.add(parsed.fallback.emoji)
            attached.add(message)
        }
        return Timeline(messages.filterNot { it in attached }, reactions)
    }
}
