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

internal const val OFFLINE_MESSAGE = "Couldn’t reach Trendz. Check your internet and try again."

/** What a student sees for a failure: the server's own sentence when it wrote one, never network or code jargon. */
internal fun friendlyError(e: Throwable): String {
    val text = e.message.orEmpty().trim()
    val technical = text.isBlank() || e is java.net.SocketTimeoutException || e is java.net.UnknownHostException || e is java.net.ConnectException ||
        e is org.json.JSONException || Regex("""(?i)timeout|timed out|failed to connect|unable to resolve|connection|socket|127\.0\.0\.1|http \d{3}|request failed|unexpected end of stream|okhttp|connection reset|broken pipe|\bssl|handshake|cleartext|stream was reset|software caused|exception|\bnull\b|jwt|pgrst|function public\.""").containsMatchIn(text)
    return if (technical) OFFLINE_MESSAGE else text
}
