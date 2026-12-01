package com.example.api

import org.json.JSONArray
import org.json.JSONObject

enum class ArticleSentiment {
    POSITIVE,
    NEGATIVE,
    NEUTRAL
}

object SentimentResponseParser {

    fun parseSentimentLabel(raw: String?): ArticleSentiment? {
        val cleaned = raw?.trim()?.lowercase() ?: return null
        return when {
            cleaned.contains("positive") -> ArticleSentiment.POSITIVE
            cleaned.contains("negative") -> ArticleSentiment.NEGATIVE
            cleaned.contains("neutral") -> ArticleSentiment.NEUTRAL
            else -> null
        }
    }

    fun parseBatchResponse(
        responseText: String?,
        articles: List<Article>
    ): Map<String, ArticleSentiment> {
        val raw = responseText?.trim()
        if (raw.isNullOrBlank() || articles.isEmpty()) return emptyMap()

        val jsonCandidate = extractJsonArray(raw)
        if (jsonCandidate != null) {
            val parsedMap = mutableMapOf<String, ArticleSentiment>()
            runCatching {
                val array = JSONArray(jsonCandidate)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val idx = obj.optInt("index", -1)
                    val sentiment = parseSentimentLabel(obj.optString("sentiment", ""))
                    if (idx in articles.indices && sentiment != null) {
                        val url = articles[idx].url
                        if (url.isNotBlank()) {
                            parsedMap[url] = sentiment
                        }
                    }
                }
            }
            if (parsedMap.isNotEmpty()) return parsedMap
        }

        // Fallback if single object returned for single article
        if (articles.size == 1 && articles[0].url.isNotBlank()) {
            val singleObject = runCatching {
                val cleaned = stripCodeFences(raw)
                if (cleaned.startsWith("{")) {
                    parseSentimentLabel(JSONObject(cleaned).optString("sentiment", ""))
                } else {
                    parseSentimentLabel(cleaned)
                }
            }.getOrNull()
            if (singleObject != null) {
                return mapOf(articles[0].url to singleObject)
            }
        }

        return emptyMap()
    }

    private fun extractJsonArray(text: String): String? {
        val stripped = stripCodeFences(text)
        val start = stripped.indexOf('[')
        val end = stripped.lastIndexOf(']')
        if (start in 0 until end) {
            return stripped.substring(start, end + 1)
        }
        return null
    }

    private fun stripCodeFences(text: String): String {
        return text
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }
}
