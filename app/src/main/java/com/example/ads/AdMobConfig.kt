package com.example.ads

/**
 * Dedicated configuration object holding Google AdMob identifiers for the app.
 *
 * Centralizes the AdMob App ID and placement-specific Ad Unit IDs so UI components
 * and initialization logic avoid hardcoded ad unit strings. Replace these Google-provided
 * sample test IDs with your production AdMob App ID and Ad Unit IDs before release.
 */
object AdMobConfig {
    const val APP_ID: String = "ca-app-pub-3940256099942544~3347511713"
    const val BANNER_AD_UNIT_ID: String = "ca-app-pub-3940256099942544/6300978111"
    const val NEWS_FEED_BANNER_AD_UNIT_ID: String = BANNER_AD_UNIT_ID

    fun isConfigured(): Boolean =
        APP_ID.isNotBlank() && NEWS_FEED_BANNER_AD_UNIT_ID.isNotBlank()

    fun isUsingTestIds(): Boolean =
        APP_ID.startsWith("ca-app-pub-3940256099942544") &&
            NEWS_FEED_BANNER_AD_UNIT_ID.startsWith("ca-app-pub-3940256099942544")
}
