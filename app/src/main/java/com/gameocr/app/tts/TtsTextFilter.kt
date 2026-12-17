package com.gameocr.app.tts

import java.util.Locale

/**
 * Removes only the blocked words from a phrase before TTS speaks it.
 * Words are comma separated ("," or "，"), trimmed, compared without case, and matched as whole
 * words for Latin/digit text. Other characters in the phrase stay intact.
 */
internal fun filterTtsBlockedWords(text: String, blockedWordsCsv: String): String {
    if (text.isBlank()) return ""
    val blocked = blockedWordsCsv
        .split(',', '，', ';', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .sortedByDescending { it.length }
    if (blocked.isEmpty()) return text.trim()
    var filtered = text
    blocked.forEach { word ->
        filtered = filtered.replace(blockedWordRegex(word), " ")
    }
    return filtered
        .replace(Regex("[\\t ]+"), " ")
        .replace(Regex(" *([,.!?;:]) *"), "$1 ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trimStart(',', '.', '!', '?', ';', ':')
        .trim()
}

private fun blockedWordRegex(word: String): Regex {
    val escaped = Regex.escape(word)
    val first = word.first()
    val last = word.last()
    val prefix = if (first.isLetterOrDigit() || first == '_') "(?<![\\p{L}\\p{N}_])" else ""
    val suffix = if (last.isLetterOrDigit() || last == '_') "(?![\\p{L}\\p{N}_])" else ""
    return Regex("(?i)$prefix$escaped$suffix")
}

/** Case-insensitive check used by automatic reading to ignore unchanged OCR frames. */
internal fun ttsTextSignature(texts: List<String>): String =
    texts.joinToString("\u0001") { it.trim().lowercase(Locale.ROOT) }
