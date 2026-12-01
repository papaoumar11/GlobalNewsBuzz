package com.example.security

import android.net.Uri

object SecurityUtils {
    private const val MAX_TOPIC_LENGTH = 40
    private const val MAX_QUERY_LENGTH = 200
    private const val MAX_PROMPT_CONTENT_LENGTH = 4000

    private val ALLOWED_WEB_SCHEMES = setOf("https", "http")
    private val BLOCKED_HOSTS = setOf(
        "localhost",
        "127.0.0.1",
        "0.0.0.0",
        "::1",
        "169.254.169.254"
    )
    private val SUPPORTED_LANGUAGES = setOf(
        "Spanish",
        "French",
        "German",
        "Japanese",
        "Arabic"
    )
    private val SENSITIVE_QUERY_REGEX = Regex(
        pattern = "(?i)(apiKey|key|token|secret|password)=([^&\\s]+)"
    )
    private val BEARER_REGEX = Regex(
        pattern = "(?i)Bearer\\s+[A-Za-z0-9\\-._~+/]+=*"
    )

    fun sanitizeWebUrl(rawUrl: String?): Uri? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.any { it.isISOControl() }) return null

        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase() ?: return null
        if (scheme !in ALLOWED_WEB_SCHEMES) return null

        if (!parsed.userInfo.isNullOrEmpty()) return null

        val host = parsed.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        if (host in BLOCKED_HOSTS || isPrivateIpv4(host)) return null

        return parsed
    }

    fun sanitizeShareUrl(rawUrl: String?): String? =
        sanitizeWebUrl(rawUrl)?.toString()

    fun sanitizeTopic(rawTopic: String?): String? {
        val cleaned = rawTopic
            ?.replace(Regex("[\\p{Cntrl}]"), " ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(MAX_TOPIC_LENGTH)
        return cleaned?.takeIf { it.isNotEmpty() }
    }

    fun sanitizeSearchQuery(rawQuery: String?): String {
        return rawQuery
            ?.replace(Regex("[\\p{Cntrl}]"), " ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(MAX_QUERY_LENGTH)
            .orEmpty()
    }

    fun sanitizePromptText(rawText: String?, maxLength: Int = MAX_PROMPT_CONTENT_LENGTH): String {
        if (rawText.isNullOrBlank()) return ""
        val sb = StringBuilder(minOf(rawText.length, maxLength))
        for (ch in rawText) {
            if (sb.length >= maxLength) break
            if (!ch.isISOControl() || ch == '\n' || ch == '\t') {
                sb.append(ch)
            }
        }
        return sb.toString()
            .replace("</article_data>", "[/article_data]", ignoreCase = true)
            .replace("<article_data>", "[article_data]", ignoreCase = true)
            .trim()
    }

    fun redactSensitiveText(raw: String): String {
        return SENSITIVE_QUERY_REGEX.replace(raw) { match ->
            "${match.groupValues[1]}=REDACTED"
        }.let { redacted ->
            BEARER_REGEX.replace(redacted, "Bearer REDACTED")
        }
    }

    fun sanitizeErrorMessage(throwable: Throwable?): String {
        val raw = throwable?.message?.takeIf { it.isNotBlank() } ?: "Unexpected network error"
        return redactSensitiveText(raw).take(240)
    }

    fun isSupportedLanguage(language: String): Boolean =
        SUPPORTED_LANGUAGES.any { it.equals(language.trim(), ignoreCase = true) }

    private fun isPrivateIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val first = octets[0]
        val second = octets[1]
        return first == 10 ||
            first == 127 ||
            first == 0 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168) ||
            (first == 169 && second == 254)
    }
}
