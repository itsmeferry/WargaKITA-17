package id.kebonagung.rt17.wargakita

import java.net.URI

/**
 * Pure URL/origin policy shared by the WebView navigation and native-message boundary.
 *
 * Keep this class free of Android APIs so the policy can be regression-tested on the JVM.
 */
internal object WebViewSecurityPolicy {
    const val APP_HOST = "appassets.androidplatform.net"
    const val APP_ORIGIN = "https://appassets.androidplatform.net"

    fun isAllowedAppAssetUrl(rawUrl: String): Boolean {
        val uri = parse(rawUrl) ?: return false
        if (!isAllowedHttpsAuthority(uri)) return false
        val path = uri.rawPath ?: return false
        if (!path.startsWith("/assets/")) return false
        // Reject path normalization and encoded separators/dot segments at the trust boundary.
        if (uri.normalize().rawPath != path) return false
        // Asset filenames are plain ASCII; reject all percent-encoding to avoid
        // double-decoding and alternate-separator ambiguities in downstream handlers.
        if ('%' in path || '\\' in path) return false
        return true
    }

    fun isAllowedNativeMessageOrigin(rawOrigin: String, isMainFrame: Boolean): Boolean {
        if (!isMainFrame) return false
        val uri = parse(rawOrigin) ?: return false
        if (!isAllowedHttpsAuthority(uri)) return false
        return (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") &&
            uri.rawQuery == null &&
            uri.rawFragment == null
    }

    private fun isAllowedHttpsAuthority(uri: URI): Boolean {
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.equals(APP_HOST, ignoreCase = true) == true &&
            (uri.port == -1 || uri.port == 443) &&
            uri.rawUserInfo == null
    }

    private fun parse(value: String): URI? {
        if (value.isBlank() || value.length > 4096) return null
        return try {
            URI(value)
        } catch (_: Exception) {
            null
        }
    }
}
