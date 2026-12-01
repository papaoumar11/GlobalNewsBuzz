package com.example.ads

/**
 * Dedicated configuration object holding Google AdMob identifiers and placement rules.
 *
 * Centralizes the AdMob App ID, Banner Ad Unit IDs, Interstitial Ad Unit ID, and feed
 * scroll threshold so UI components and ad managers avoid hardcoded ad unit strings.
 * Replace these Google-provided sample test IDs with your production IDs before release.
 */
object AdMobConfig {
    const val APP_ID: String = "ca-app-pub-3940256099942544~3347511713"
    const val BANNER_AD_UNIT_ID: String = "ca-app-pub-3940256099942544/6300978111"
    const val NEWS_FEED_BANNER_AD_UNIT_ID: String = BANNER_AD_UNIT_ID
    const val INTERSTITIAL_AD_UNIT_ID: String = "ca-app-pub-3940256099942544/1033173712"

    const val NEWS_FEED_INTERSTITIAL_ARTICLE_THRESHOLD: Int = 5
    const val INTERSTITIAL_COOLDOWN_MS: Long = 60_000L

    fun isConfigured(): Boolean =
        APP_ID.isNotBlank() &&
            NEWS_FEED_BANNER_AD_UNIT_ID.isNotBlank() &&
            INTERSTITIAL_AD_UNIT_ID.isNotBlank()

    fun isUsingTestIds(): Boolean =
        APP_ID.startsWith("ca-app-pub-3940256099942544") &&
            NEWS_FEED_BANNER_AD_UNIT_ID.startsWith("ca-app-pub-3940256099942544") &&
            INTERSTITIAL_AD_UNIT_ID.startsWith("ca-app-pub-3940256099942544")
}
