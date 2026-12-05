package id.kebonagung.rt17.wargakita

import android.net.Uri
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebMessageListenerOriginIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val origin = "https://appassets.androidplatform.net"
    private val messages = LinkedBlockingQueue<ObservedMessage>()
    private lateinit var webView: WebView

    private data class ObservedMessage(
        val data: String,
        val sourceOrigin: String,
        val isMainFrame: Boolean
    )

    @Before
    fun setUp() {
        assertTrue(
            "Android System WebView must support WEB_MESSAGE_LISTENER",
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        )
        instrumentation.runOnMainSync {
            webView = WebView(instrumentation.targetContext)
            webView.settings.javaScriptEnabled = true
            WebViewCompat.addWebMessageListener(
                webView,
                "WKNativeHost",
                setOf(origin),
                object : WebViewCompat.WebMessageListener {
                    override fun onPostMessage(
                        view: WebView,
                        message: WebMessageCompat,
                        sourceOrigin: Uri,
                        isMainFrame: Boolean,
                        replyProxy: JavaScriptReplyProxy
                    ) {
                        messages.offer(
                            ObservedMessage(
                                message.data ?: "",
                                sourceOrigin.toString(),
                                isMainFrame
                            )
                        )
                        replyProxy.postMessage("ack")
                    }
                }
            )
        }
    }

    @After
    fun tearDown() {
        if (::webView.isInitialized) {
            instrumentation.runOnMainSync {
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    @Test
    fun listenerIsBoundToAllowedOriginAndDistinguishesMainFrameFromSubframe() {
        loadPage(
            origin + "/assets/security-test.html",
            "<!doctype html><html><body>trusted</body></html>"
        )

        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                "window.WKNativeHost.postMessage('trusted-main')",
                null
            )
        }
        val mainMessage = messages.poll(10, TimeUnit.SECONDS)
        assertNotNull("Expected message from trusted main frame", mainMessage)
        assertEquals("trusted-main", mainMessage!!.data)
        assertEquals(origin, mainMessage.sourceOrigin)
        assertTrue("Trusted top-level document must be main frame", mainMessage.isMainFrame)

        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                "(function(){var f=document.createElement('iframe');" +
                    "f.srcdoc=\"<script>window.WKNativeHost.postMessage('trusted-subframe')<\\\\/script>\";" +
                    "document.body.appendChild(f);})();",
                null
            )
        }
        val subframeMessage = messages.poll(10, TimeUnit.SECONDS)
        assertNotNull("Expected message from same-origin subframe", subframeMessage)
        assertEquals("trusted-subframe", subframeMessage!!.data)
        assertEquals(origin, subframeMessage.sourceOrigin)
        assertTrue("Subframe message must be identified as non-main-frame", !subframeMessage.isMainFrame)

        loadPage(
            "https://untrusted.example/security-test.html",
            "<!doctype html><html><body>untrusted</body></html>"
        )
        val hostType = LinkedBlockingQueue<String>()
        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                "typeof window.WKNativeHost",
                { value -> hostType.offer(value ?: "null") }
            )
        }
        assertEquals(
            "The native object must not be injected into an untrusted origin",
            "\"undefined\"",
            hostType.poll(10, TimeUnit.SECONDS)
        )
        assertTrue("Untrusted page must not reach the native listener", messages.isEmpty())
    }

    private fun loadPage(baseUrl: String, html: String) {
        val loaded = java.util.concurrent.CountDownLatch(1)
        instrumentation.runOnMainSync {
            webView.webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    loaded.countDown()
                }
            }
            webView.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
        }
        assertTrue("WebView page did not finish loading: $baseUrl", loaded.await(10, TimeUnit.SECONDS))
    }
}
