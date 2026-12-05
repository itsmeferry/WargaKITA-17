package id.kebonagung.rt17.wargakita

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewSecurityPolicyTest {
    @Test
    fun allowsOnlyPackagedHttpsAssetUrls() {
        assertTrue(WebViewSecurityPolicy.isAllowedAppAssetUrl(
            "https://appassets.androidplatform.net/assets/wargakita.html"
        ))
        assertTrue(WebViewSecurityPolicy.isAllowedAppAssetUrl(
            "https://APPASSETS.ANDROIDPLATFORM.NET:443/assets/vendor/app.js"
        ))
        assertTrue(WebViewSecurityPolicy.isAllowedAppAssetUrl(
            "https://appassets.androidplatform.net/assets/wargakita.html#section"
        ))
    }

    @Test
    fun rejectsUntrustedOrAmbiguousAssetUrls() {
        listOf(
            "http://appassets.androidplatform.net/assets/wargakita.html",
            "https://evil.example/assets/wargakita.html",
            "https://appassets.androidplatform.net.evil.example/assets/wargakita.html",
            "https://appassets.androidplatform.net:444/assets/wargakita.html",
            "https://user@appassets.androidplatform.net/assets/wargakita.html",
            "https://appassets.androidplatform.net/",
            "https://appassets.androidplatform.net/assets/../private.html",
            "https://appassets.androidplatform.net/assets/%2e%2e/private.html",
            "https://appassets.androidplatform.net/assets/%2fprivate.html",
            "https://appassets.androidplatform.net/assets/%252e%252e/private.html",
            "https://appassets.androidplatform.net/assets/%00payload",
            "not a url",
            ""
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
}
