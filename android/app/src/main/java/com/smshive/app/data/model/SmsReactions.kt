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
    private val supportedEmoji = choices.map { it.first }.toSet()
    private val fallbackPattern = Regex(
        """^(.+?)\s+[“"]([\s\S]+)[”"]$"""
    )

    data class Timeline(
        val messages: List<ChatMessage>,
        val byTarget: Map<ChatMessage, List<String>>
    )

    fun encode(emoji: String, body: String): String = "$emoji “${body.trim()}”"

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
                val removed = appleRemovals[prefix]
                val emoji = removed ?: appleReactions[prefix] ?: prefix.takeIf { it in supportedEmoji }
                val key = Triple(message.threadId, !message.isIncoming, quote.trim())
                val target = candidates[key]
                if (emoji != null && key !in ambiguous && target != null && target.timestamp <= message.timestamp) {
                    val badges = reactions.getOrPut(target) { mutableListOf() }
                    if (removed != null) badges.remove(emoji) else if (emoji !in badges) badges.add(emoji)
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
