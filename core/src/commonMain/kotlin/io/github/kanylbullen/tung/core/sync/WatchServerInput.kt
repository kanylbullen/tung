package io.github.kanylbullen.tung.core.sync

/**
 * A server typed on a watch (Wear OS or Apple Watch). Typing is slow there, so a bare host means
 * https: `tung.example.org` is `https://tung.example.org`. Then the phone's
 * rule, [checkServerUrl] (http only to local addresses).
 */
fun checkWatchServerInput(text: String): ServerUrlCheck {
    val trimmed = text.trim()
    return checkServerUrl(if (trimmed.isNotEmpty() && "://" !in trimmed) "https://$trimmed" else trimmed)
}
