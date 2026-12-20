package com.rchdliang.copymanga_neo.multiplatform.app

import io.ktor.http.Url
import io.ktor.http.decodeURLPart

sealed interface ExternalLink {
    val kind: String
    val path: String

    data class Comic(override val path: String) : ExternalLink {
        override val kind: String get() = "comic"
    }

    data class Novel(override val path: String) : ExternalLink {
        override val kind: String get() = "novel"
    }

    companion object {
        const val SCHEME = "copymanganeo"

        fun of(kind: String?, path: String?): ExternalLink? {
            val validPath = path?.takeIf { VALID_PATH.matches(it) } ?: return null
            return when (kind) {
                "comic" -> Comic(validPath)
                "novel" -> Novel(validPath)
                else -> null
            }
        }
    }
}

private val URL_CANDIDATE = Regex("""(?i)(?:https?|copymanganeo)://[^\s<>"'，。！？、）)\]]+""")
private val COPY_HOST = Regex("(copy|manga)", RegexOption.IGNORE_CASE)
private val VALID_PATH = Regex("^[A-Za-z0-9_-]{1,128}$")

fun parseExternalLink(raw: String): ExternalLink? {
    val match = URL_CANDIDATE.find(raw) ?: return null
    val candidate = match.value.trimEnd('.', ',', ';', '!', '?')
    val url = runCatching { Url(candidate) }.getOrNull() ?: return null
    val scheme = url.protocol.name.lowercase()
    val rawSegments = url.encodedPath
        .split('/')
        .filter { it.isNotEmpty() }
        .map { runCatching { it.decodeURLPart() }.getOrElse { return null } }
    val segments = when (scheme) {
        ExternalLink.SCHEME -> listOf(url.host.lowercase()) + rawSegments
        "http", "https" -> {
            if (!COPY_HOST.containsMatchIn(url.host)) return null
            rawSegments
        }
        else -> return null
    }
    return when {
        segments.size >= 2 && segments[0] == "comic" -> ExternalLink.of("comic", segments[1])
        segments.size >= 2 && segments[0] == "book" -> ExternalLink.of("novel", segments[1])
        segments.size >= 4 && segments[0] == "h5" && segments[1] == "details" && segments[2] == "comic" ->
            ExternalLink.of("comic", segments[3])
        segments.size >= 4 && segments[0] == "h5" && segments[1] == "details" && segments[2] == "book" ->
            ExternalLink.of("novel", segments[3])
        segments.size >= 3 && segments[0] == "h5" && segments[1] == "comicContent" ->
            ExternalLink.of("comic", segments[2])
        else -> null
    }
}
