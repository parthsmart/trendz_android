package com.example.staging

import com.example.BuildConfig

/** Public page. Google Play needs this link in the app and on the store listing: keep both the same. */
internal const val PRIVACY_URL = "https://trendz-tracker.vercel.app/privacy.html"

/** Which website and Supabase project this build talks to (set per build type in Gradle). */
internal object Backend {
    val api: String = BuildConfig.API_BASE.trimEnd('/')
    val project: String = BuildConfig.SUPABASE_URL.trimEnd('/')
    /** Shown next to the title on test builds; blank on the live app. */
    val label: String = BuildConfig.ENV_LABEL
    val isLive: Boolean get() = label.isBlank()
    /** supabase-js keeps the session under sb-<project ref>-auth-token. */
    val storageKey: String = authStorageKey(project)
}

internal fun authStorageKey(project: String): String =
    "sb-" + project.substringAfter("://").substringBefore('.') + "-auth-token"

/** True when [url] is on the same scheme and host:port as [base]. */
internal fun sameOrigin(scheme: String?, authority: String?, base: String): Boolean {
    val baseScheme = base.substringBefore("://")
    val baseAuthority = base.substringAfter("://").substringBefore('/')
    return scheme == baseScheme && authority.equals(baseAuthority, ignoreCase = true)
}
