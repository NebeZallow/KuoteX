package com.example.data

import com.example.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Keep Firebase endpoints until a public Railway HTTPS origin is configured. */
internal fun apiBaseUrl(project: String, configured: String = BuildConfig.KUOTEX_API_BASE_URL): String {
    val origin = configured.trim().ifEmpty { "https://europe-west1-$project.cloudfunctions.net" }.toHttpUrl()
    require(origin.isHttps && origin.username.isEmpty() && origin.password.isEmpty() &&
        origin.encodedPath == "/" && origin.query == null && origin.fragment == null) {
        "KUOTEX_API_BASE_URL must be an HTTPS origin"
    }
    return origin.toString().removeSuffix("/")
}
