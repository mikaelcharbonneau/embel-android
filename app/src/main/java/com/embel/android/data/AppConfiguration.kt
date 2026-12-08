package com.embel.android.data

import com.embel.android.BuildConfig

/**
 * Where the app finds Embel's Supabase project and web app. The values come from
 * `embel.properties` (see the README); they are the public address and publishable key, never a
 * secret key.
 */
data class AppConfiguration(
    /** For example `https://abcdefghijklmnop.supabase.co`. */
    val supabaseUrl: String,
    val publishableKey: String,
    /** The web app whose API the app calls (creating a brand, AI steps), such as `https://www.embel.xyz`. */
    val webUrl: String,
) {
    companion object {
        /** `null` when the build has no Supabase address or key, so the app can say so on screen. */
        fun load(): AppConfiguration? {
            val host = BuildConfig.SUPABASE_HOST.trim()
            val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()
            val web = BuildConfig.EMBEL_WEB_HOST.trim()
            if (host.isEmpty() || key.isEmpty() || web.isEmpty()) return null
            if (host.contains("/") || web.contains("/") || host.startsWith("your-project-ref")) return null
            if (host.contains(" ") || web.contains(" ")) return null
            return AppConfiguration(
                supabaseUrl = "https://$host",
                publishableKey = key,
                webUrl = "https://$web",
            )
        }
    }
}
