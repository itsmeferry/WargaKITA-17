package id.kebonagung.rt17.wargakita

import java.net.URI
import java.util.Locale

/**
 * Pure URL/origin/navigation policy shared by the WebView navigation,
 * download/Drive URL checks, and native-message boundary.
 *
 * Keep this class free of Android APIs so the policy can be regression-tested on the JVM.
 */
internal object WebViewSecurityPolicy {
    const val APP_HOST = "appassets.androidplatform.net"
    const val APP_ORIGIN = "https://appassets.androidplatform.net"
    private const val REPO_PATH_PREFIX = "/itsmeferry/WargaKITA-17/"
    private const val API_REPO_PATH_PREFIX = "/repos/itsmeferry/WargaKITA-17/"

    enum class NavigationDecision {
        ALLOW_IN_WEBVIEW,
        HANDLE_APK_DOWNLOAD,
        OPEN_EXTERNAL_INTENT,
        OPEN_EXTERNAL_VIEW,
        BLOCK
    }

    private val externalViewSchemes = setOf("tel", "whatsapp", "mailto", "sms", "https")
    private val apkAssetHosts = setOf(
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com"
    )
    private val driveHosts = setOf(
        "drive.google.com",
        "docs.google.com",
        "drive.usercontent.google.com",
        "lh3.googleusercontent.com"
    )

    fun isAllowedAppAssetUrl(rawUrl: String): Boolean {
        val uri = parse(rawUrl) ?: return false
        if (!isHttpsAuthority(uri, APP_HOST)) return false
        val path = uri.rawPath ?: return false
        if (!path.startsWith("/assets/")) return false
        // Reject path normalization and encoded separators/dot segments at the trust boundary.
        if (uri.normalize().rawPath != path) return false
        // Asset filenames are plain ASCII; reject all percent-encoding to avoid
        // double-decoding and alternate-separator ambiguities in downstream handlers.
        if ('%' in path || '\\' in path || hasControlChars(path)) return false
        return true
    }

    fun isAllowedNativeMessageOrigin(rawOrigin: String, isMainFrame: Boolean): Boolean {
        if (!isMainFrame) return false
        val uri = parse(rawOrigin) ?: return false
        if (!isHttpsAuthority(uri, APP_HOST)) return false
        return (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") &&
            uri.rawQuery == null &&
            uri.rawFragment == null
    }

    fun shouldBlockMainFrameRequest(rawUrl: String, isForMainFrame: Boolean): Boolean {
        return isForMainFrame && !isAllowedAppAssetUrl(rawUrl)
    }

    fun evaluateNavigationAction(
        rawUrl: String,
        isForMainFrame: Boolean,
        hasGesture: Boolean
    ): NavigationDecision {
        if (isAllowedAppAssetUrl(rawUrl)) {
            return NavigationDecision.ALLOW_IN_WEBVIEW
        }
        if (!isForMainFrame || !hasGesture) {
            return NavigationDecision.BLOCK
        }
        val uri = parse(rawUrl)
        val scheme = uri?.scheme?.lowercase(Locale.ROOT)
            ?: rawUrl.substringBefore(':', "").trim().lowercase(Locale.ROOT)

        if (scheme == "https" && rawUrl.lowercase(Locale.ROOT).contains(".apk") && isAllowedApkDownloadUrl(rawUrl)) {
            return NavigationDecision.HANDLE_APK_DOWNLOAD
        }
        if (scheme == "intent") {
            return NavigationDecision.OPEN_EXTERNAL_INTENT
        }
        if (scheme in externalViewSchemes) {
            if (scheme == "https") {
                val parsed = uri ?: return NavigationDecision.BLOCK
                if (parsed.host.isNullOrBlank() || parsed.rawUserInfo != null) {
                    return NavigationDecision.BLOCK
                }
            }
            return NavigationDecision.OPEN_EXTERNAL_VIEW
        }
        return NavigationDecision.BLOCK
    }

    fun isAllowedApkDownloadUrl(rawUrl: String): Boolean {
        val uri = parse(rawUrl.trim()) ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.rawUserInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        val path = uri.rawPath ?: return false
        if (path.isEmpty() || uri.normalize().rawPath != path || hasControlChars(path) || '\\' in path) {
            return false
        }
        return when (host) {
            "github.com" -> path.startsWith(REPO_PATH_PREFIX)
            "api.github.com" -> path.startsWith(API_REPO_PATH_PREFIX)
            in apkAssetHosts -> path.startsWith("/")
            else -> false
        }
    }

    fun isAllowedDriveUrl(rawUrl: String): Boolean {
        val uri = parse(rawUrl.trim()) ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.rawUserInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return host in driveHosts
    }

    private fun isHttpsAuthority(uri: URI, expectedHost: String): Boolean {
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.equals(expectedHost, ignoreCase = true) == true &&
            (uri.port == -1 || uri.port == 443) &&
            uri.rawUserInfo == null
    }

    private fun hasControlChars(value: String): Boolean {
        return value.any { it.code < 0x20 || it.code == 0x7F }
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
