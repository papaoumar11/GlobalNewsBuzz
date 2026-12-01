package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks article scroll progress in the news feed so interstitial ads only display
 * after the user scrolls through [thresholdArticles] items and respect [cooldownMs].
 */
class FeedInterstitialPolicy(
    private val thresholdArticles: Int = AdMobConfig.NEWS_FEED_INTERSTITIAL_ARTICLE_THRESHOLD,
    private val cooldownMs: Long = AdMobConfig.INTERSTITIAL_COOLDOWN_MS
) {
    private var nextTriggerAtArticleCount: Int = thresholdArticles.coerceAtLeast(1)
    private var lastTriggeredAtMs: Long = 0L

    fun shouldTrigger(
        articlesViewedCount: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (articlesViewedCount < nextTriggerAtArticleCount) return false
        return lastTriggeredAtMs == 0L || (nowMs - lastTriggeredAtMs) >= cooldownMs
    }

    fun recordTriggered(
        articlesViewedCount: Int,
        nowMs: Long = System.currentTimeMillis()
    ) {
        lastTriggeredAtMs = nowMs
        nextTriggerAtArticleCount = articlesViewedCount + thresholdArticles.coerceAtLeast(1)
    }

    fun reset() {
        nextTriggerAtArticleCount = thresholdArticles.coerceAtLeast(1)
        lastTriggeredAtMs = 0L
    }
}

class InterstitialAdManager(
    private val adUnitId: String = AdMobConfig.INTERSTITIAL_AD_UNIT_ID,
    private val customShowHandler: ((Activity, () -> Unit) -> Boolean)? = null
) {
    private var interstitialAd: InterstitialAd? = null
    private var isLoading: Boolean = false

    private val _isAdLoaded = MutableStateFlow(false)
    val isAdLoaded: StateFlow<Boolean> = _isAdLoaded.asStateFlow()

    fun loadAd(context: Context) {
        if (customShowHandler != null) {
            _isAdLoaded.value = true
            return
        }
        if (isLoading || interstitialAd != null || adUnitId.isBlank()) return
        isLoading = true

        val appContext = context.applicationContext ?: context
        val loadAttempt = runCatching {
            InterstitialAd.load(
                appContext,
                adUnitId,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                        isLoading = false
                        _isAdLoaded.value = true
                    }

                    override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                        interstitialAd = null
                        isLoading = false
                        _isAdLoaded.value = false
                    }
                }
            )
        }
        if (loadAttempt.isFailure) {
            isLoading = false
            _isAdLoaded.value = false
        }
    }

    fun showIfReady(
        activity: Activity,
        onAdShown: () -> Unit = {},
        onAdDismissed: () -> Unit = {}
    ): Boolean {
        customShowHandler?.let { handler ->
            val shown = handler(activity, onAdDismissed)
            if (shown) {
                onAdShown()
            }
            return shown
        }

        val ad = interstitialAd ?: run {
            loadAd(activity)
            return false
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                _isAdLoaded.value = false
                onAdDismissed()
                loadAd(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
                _isAdLoaded.value = false
                loadAd(activity)
            }
        }

        return runCatching {
            ad.show(activity)
            interstitialAd = null
            _isAdLoaded.value = false
            onAdShown()
            true
        }.getOrElse {
            interstitialAd = null
            _isAdLoaded.value = false
            false
        }
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
