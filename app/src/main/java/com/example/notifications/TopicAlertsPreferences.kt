package com.example.notifications

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.security.SecurityUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.topicAlertsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "topic_alerts_prefs"
)

data class TopicAlertsSettings(
    val alertsEnabled: Boolean = true,
    val followedTopics: Set<String> = DEFAULT_FOLLOWED_TOPICS,
    val baselines: Map<String, TopicBaseline> = emptyMap()
)

val DEFAULT_FOLLOWED_TOPICS = setOf("AI", "Technology", "Politics")
val SUGGESTED_TOPICS = listOf("AI", "Technology", "Politics", "Space", "Economy", "Sports", "Climate", "Health")

class TopicAlertsPreferences(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(context.applicationContext.topicAlertsDataStore)

    private object Keys {
        val ALERTS_ENABLED = booleanPreferencesKey("alerts_enabled")
        val FOLLOWED_TOPICS = stringSetPreferencesKey("followed_topics")
        val BASELINES_JSON = stringPreferencesKey("topic_baselines_json")
    }

    val settingsFlow: Flow<TopicAlertsSettings> = dataStore.data.map { prefs ->
        TopicAlertsSettings(
            alertsEnabled = prefs[Keys.ALERTS_ENABLED] ?: true,
            followedTopics = prefs[Keys.FOLLOWED_TOPICS] ?: DEFAULT_FOLLOWED_TOPICS,
            baselines = decodeBaselines(prefs[Keys.BASELINES_JSON])
        )
    }

    suspend fun getSnapshot(): TopicAlertsSettings = settingsFlow.first()

    suspend fun setAlertsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ALERTS_ENABLED] = enabled
        }
    }

    suspend fun toggleTopic(topic: String) {
        val cleaned = SecurityUtils.sanitizeTopic(topic) ?: return
        dataStore.edit { prefs ->
            val current = (prefs[Keys.FOLLOWED_TOPICS] ?: DEFAULT_FOLLOWED_TOPICS).toMutableSet()
            val existing = current.firstOrNull { it.equals(cleaned, ignoreCase = true) }
            if (existing != null) {
                current.remove(existing)
                prefs[Keys.FOLLOWED_TOPICS] = current
            } else if (current.size < MAX_FOLLOWED_TOPICS) {
                current.add(cleaned)
                prefs[Keys.FOLLOWED_TOPICS] = current
            }
        }
    }

    suspend fun followTopic(topic: String) {
        val cleaned = SecurityUtils.sanitizeTopic(topic) ?: return
        dataStore.edit { prefs ->
            val current = (prefs[Keys.FOLLOWED_TOPICS] ?: DEFAULT_FOLLOWED_TOPICS).toMutableSet()
            if (current.none { it.equals(cleaned, ignoreCase = true) } && current.size < MAX_FOLLOWED_TOPICS) {
                current.add(cleaned)
                prefs[Keys.FOLLOWED_TOPICS] = current
            }
        }
    }

    suspend fun updateBaselines(
        counts: Map<String, Int>,
        alertedTopics: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (counts.isEmpty()) return
        dataStore.edit { prefs ->
            val current = decodeBaselines(prefs[Keys.BASELINES_JSON]).toMutableMap()
            val alertedKeys = alertedTopics.map { it.lowercase() }.toSet()
            var modified = false

            for ((topic, count) in counts) {
                val safeTopic = SecurityUtils.sanitizeTopic(topic) ?: continue
                val key = safeTopic.lowercase()
                val prev = current[key]
                val nextLastAlerted = if (key in alertedKeys) nowMs else (prev?.lastAlertedAtMs ?: 0L)
                val updated = TopicBaseline(
                    topic = safeTopic,
                    lastCount = count,
                    lastAlertedAtMs = nextLastAlerted
                )
                if (prev != updated) {
                    current[key] = updated
                    modified = true
                }
            }
            if (modified) {
                prefs[Keys.BASELINES_JSON] = encodeBaselines(current)
            }
        }
    }

    companion object {
        const val MAX_FOLLOWED_TOPICS = 20
    }

    private fun decodeBaselines(raw: String?): Map<String, TopicBaseline> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = mutableMapOf<String, TopicBaseline>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                result[key] = TopicBaseline(
                    topic = obj.optString("topic", key),
                    lastCount = obj.optInt("lastCount", 0),
                    lastAlertedAtMs = obj.optLong("lastAlertedAtMs", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeBaselines(baselines: Map<String, TopicBaseline>): String {
        val root = JSONObject()
        for ((key, value) in baselines) {
            val obj = JSONObject().apply {
                put("topic", value.topic)
                put("lastCount", value.lastCount)
                put("lastAlertedAtMs", value.lastAlertedAtMs)
            }
            root.put(key, obj)
        }
        return root.toString()
    }
}
