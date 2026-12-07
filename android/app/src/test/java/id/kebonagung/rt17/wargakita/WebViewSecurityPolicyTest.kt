package id.kebonagung.rt17.wargakita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewSecurityPolicyTest {

    @Test
    fun allowsPackagedAppAssetsOnHttpsAppOriginOnly() {
        listOf(
            "https://appassets.androidplatform.net/assets/wargakita.html",
            "https://appassets.androidplatform.net/assets/vendor/chart.umd.min.js",
            "https://APPASSETS.ANDROIDPLATFORM.NET:443/assets/wargakita.html?v=1#tab"
        ).forEach { assertTrue("Expected allowed: $it", WebViewSecurityPolicy.isAllowedAppAssetUrl(it)) }
    }

    @Test
    fun rejectsRemoteDotSegmentAndEncodedAssetUrls() {
        listOf(
            "",
            "http://appassets.androidplatform.net/assets/wargakita.html",
            "https://appassets.androidplatform.net:8443/assets/wargakita.html",
            "https://user@appassets.androidplatform.net/assets/wargakita.html",
            "https://appassets.androidplatform.net/",
            "https://appassets.androidplatform.net/etc/passwd",
            "https://appassets.androidplatform.net/assets/../secret.txt",
            "https://appassets.androidplatform.net/assets/%2e%2e/secret.txt",
            "https://appassets.androidplatform.net/assets/foo\\bar.js",
            "https://evil.example/assets/wargakita.html",
            "file:///android_asset/wargakita.html",
            "javascript:alert(1)"
        ).forEach { assertFalse("Must reject: $it", WebViewSecurityPolicy.isAllowedAppAssetUrl(it)) }
    }

    @Test
    fun allowsNativeMessagesOnlyFromExactMainFrameOrigin() {
        assertTrue(WebViewSecurityPolicy.isAllowedNativeMessageOrigin(
            "https://appassets.androidplatform.net", true
        ))
        assertTrue(WebViewSecurityPolicy.isAllowedNativeMessageOrigin(
            "https://APPASSETS.ANDROIDPLATFORM.NET:443", true
        ))
    }

    @Test
    fun rejectsNativeMessagesFromSubframesAndUntrustedOrigins() {
        assertFalse(WebViewSecurityPolicy.isAllowedNativeMessageOrigin(
            "https://appassets.androidplatform.net", false
        ))
        listOf(
            "http://appassets.androidplatform.net",
            "https://evil.example",
            "https://appassets.androidplatform.net.evil.example",
            "https://appassets.androidplatform.net:444",
            "https://user@appassets.androidplatform.net",
            "https://appassets.androidplatform.net/path",
            "https://appassets.androidplatform.net?x=1",
            "malformed"
        ).forEach { assertFalse("Must reject: $it", WebViewSecurityPolicy.isAllowedNativeMessageOrigin(it, true)) }
    }

    @Test
    fun enforcesMainFrameBlockingAndNavigationDecisions() {
        assertFalse(
            WebViewSecurityPolicy.shouldBlockMainFrameRequest(
                "https://appassets.androidplatform.net/assets/wargakita.html",
                true
            )
        )
        assertTrue(
            WebViewSecurityPolicy.shouldBlockMainFrameRequest(
                "https://evil.example/phish.html",
                true
            )
        )
        assertFalse(
            WebViewSecurityPolicy.shouldBlockMainFrameRequest(
                "https://mcezxhdabiuckeztrftm.supabase.co/rest/v1/residents",
                false
            )
        )

        assertEquals(
            WebViewSecurityPolicy.NavigationDecision.ALLOW_IN_WEBVIEW,
            WebViewSecurityPolicy.evaluateNavigationAction(
                "https://appassets.androidplatform.net/assets/wargakita.html",
                isForMainFrame = true,
                hasGesture = false
            )
        )
        assertEquals(
            WebViewSecurityPolicy.NavigationDecision.BLOCK,
            WebViewSecurityPolicy.evaluateNavigationAction(
                "https://github.com/itsmeferry/WargaKITA-17/releases/download/v1.17.0/app.apk",
                isForMainFrame = true,
                hasGesture = false
            )
        )
        assertEquals(
            WebViewSecurityPolicy.NavigationDecision.HANDLE_APK_DOWNLOAD,
            WebViewSecurityPolicy.evaluateNavigationAction(
                "https://github.com/itsmeferry/WargaKITA-17/releases/download/v1.17.0/app.apk",
                isForMainFrame = true,
                hasGesture = true
            )
        )
        assertEquals(
            WebViewSecurityPolicy.NavigationDecision.OPEN_EXTERNAL_VIEW,
            WebViewSecurityPolicy.evaluateNavigationAction(
                "https://wa.me/6281234567890",
                isForMainFrame = true,
                hasGesture = true
            )
        )
        assertEquals(
            WebViewSecurityPolicy.NavigationDecision.OPEN_EXTERNAL_INTENT,
            WebViewSecurityPolicy.evaluateNavigationAction(
                "intent://send/628123#Intent;scheme=whatsapp;end",
                isForMainFrame = true,
                hasGesture = true
            )
        )
        assertEquals(
            WebViewSecurityPolicy.NavigationDecision.BLOCK,
            WebViewSecurityPolicy.evaluateNavigationAction(
                "javascript:alert(1)",
                isForMainFrame = true,
                hasGesture = true
            )
        )
    }

    @Test
    fun restrictsApkDownloadsAndGoogleDriveHosts() {
        assertTrue(WebViewSecurityPolicy.isAllowedApkDownloadUrl(
            "https://github.com/itsmeferry/WargaKITA-17/releases/download/v1.17.0/WargaKITA.apk"
        ))
        assertTrue(WebViewSecurityPolicy.isAllowedApkDownloadUrl(
            "https://api.github.com/repos/itsmeferry/WargaKITA-17/releases/latest"
        ))
        assertTrue(WebViewSecurityPolicy.isAllowedApkDownloadUrl(
            "https://objects.githubusercontent.com/github-production-release-asset-2e65be/app.apk"
        ))

        listOf(
            "http://github.com/itsmeferry/WargaKITA-17/releases/download/v1.17.0/app.apk",
            "https://github.com/otheruser/WargaKITA-17/releases/download/v1.17.0/app.apk",
            "https://api.github.com/repos/otheruser/evil/releases/latest",
            "https://user@github.com/itsmeferry/WargaKITA-17/releases/download/v1.17.0/app.apk",
            "https://github.com:8443/itsmeferry/WargaKITA-17/releases/download/v1.17.0/app.apk",
            "https://github.com/itsmeferry/WargaKITA-17/../evil/app.apk"
        ).forEach { assertFalse("Must reject APK URL: $it", WebViewSecurityPolicy.isAllowedApkDownloadUrl(it)) }

        assertTrue(WebViewSecurityPolicy.isAllowedDriveUrl("https://drive.google.com/file/d/abc123/view"))
        assertTrue(WebViewSecurityPolicy.isAllowedDriveUrl("https://docs.google.com/document/d/abc123/edit"))
        assertFalse(WebViewSecurityPolicy.isAllowedDriveUrl("http://drive.google.com/file/d/abc123/view"))
        assertFalse(WebViewSecurityPolicy.isAllowedDriveUrl("https://user@drive.google.com/file/d/abc123/view"))
        assertFalse(WebViewSecurityPolicy.isAllowedDriveUrl("https://drive.google.com:8443/file/d/abc123/view"))
        assertFalse(WebViewSecurityPolicy.isAllowedDriveUrl("https://evil.example/drive.google.com"))
    }
}
