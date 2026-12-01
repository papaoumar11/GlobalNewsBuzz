package com.example.logging

import android.util.Log
import com.example.BuildConfig
import com.example.security.SecurityUtils
import timber.log.Timber

object AppLogger {
    const val TAG_APP = "GlobalNewsApp"
    const val TAG_NETWORK = "Network"
    const val TAG_DATABASE = "Database"

    @Volatile
    private var isInitialized = false

    fun init(isDebug: Boolean = BuildConfig.DEBUG) {
        if (isInitialized && Timber.forest().isNotEmpty()) return
        synchronized(this) {
            if (isInitialized && Timber.forest().isNotEmpty()) return
            if (isDebug) {
                if (Timber.forest().none { it is SanitizedDebugTree }) {
                    Timber.plant(SanitizedDebugTree())
                }
            } else {
                if (Timber.forest().none { it is SanitizedReleaseTree }) {
                    Timber.plant(SanitizedReleaseTree())
                }
            }
            isInitialized = true
        }
    }

    fun logNetworkRequest(method: String, url: String) {
        val safeUrl = SecurityUtils.redactSensitiveText(url)
        Timber.tag(TAG_NETWORK).d("--> %s %s", method, safeUrl)
    }

    fun logNetworkResponse(
        method: String,
        url: String,
        statusCode: Int,
        durationMs: Long,
        contentLength: Long,
        preview: String? = null
    ) {
        val safeUrl = SecurityUtils.redactSensitiveText(url)
        val sizeLabel = if (contentLength >= 0L) "$contentLength bytes" else "unknown size"
        if (statusCode in 200..299) {
            if (!preview.isNullOrBlank()) {
                val safePreview = SecurityUtils.redactSensitiveText(preview)
                    .replace(Regex("\\s+"), " ")
                    .take(180)
                Timber.tag(TAG_NETWORK).d(
                    "<-- %d %s %s (%d ms, %s) | %s",
                    statusCode,
                    method,
                    safeUrl,
                    durationMs,
                    sizeLabel,
                    safePreview
                )
            } else {
                Timber.tag(TAG_NETWORK).d(
                    "<-- %d %s %s (%d ms, %s)",
                    statusCode,
                    method,
                    safeUrl,
                    durationMs,
                    sizeLabel
                )
            }
        } else {
            Timber.tag(TAG_NETWORK).w(
                "<-- %d %s %s (%d ms, %s)",
                statusCode,
                method,
                safeUrl,
                durationMs,
                sizeLabel
            )
        }
    }

    fun logNetworkError(method: String, url: String, durationMs: Long, error: Throwable) {
        val safeUrl = SecurityUtils.redactSensitiveText(url)
        val safeError = SecurityUtils.sanitizeErrorMessage(error)
        Timber.tag(TAG_NETWORK).e(
            "<-- FAILED %s %s (%d ms): %s",
            method,
            safeUrl,
            durationMs,
            safeError
        )
    }

    fun logDbQuery(sqlQuery: String, bindArgCount: Int) {
        val compactSql = sqlQuery.replace(Regex("\\s+"), " ").trim().take(240)
        Timber.tag(TAG_DATABASE).d("SQL [%d args]: %s", bindArgCount, compactSql)
    }

    fun logDbOperation(operation: String, details: String) {
        Timber.tag(TAG_DATABASE).i("%s: %s", operation, SecurityUtils.redactSensitiveText(details))
    }

    internal class SanitizedDebugTree : Timber.DebugTree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            val sanitizedMessage = SecurityUtils.redactSensitiveText(message)
            super.log(priority, tag, sanitizedMessage, t)
        }
    }

    internal class SanitizedReleaseTree : Timber.Tree() {
        public override fun isLoggable(tag: String?, priority: Int): Boolean {
            return priority >= Log.WARN
        }

        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (!isLoggable(tag, priority)) return
            val sanitizedMessage = SecurityUtils.redactSensitiveText(message)
            Log.println(priority, tag ?: TAG_APP, sanitizedMessage)
        }
    }
}
