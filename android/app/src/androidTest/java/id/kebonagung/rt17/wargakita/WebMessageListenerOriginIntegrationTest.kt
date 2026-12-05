package id.kebonagung.rt17.wargakita

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebMessageListenerOriginIntegrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val origin = WebViewSecurityPolicy.APP_ORIGIN
    private val messages = LinkedBlockingQueue<ObservedMessage>()
    private lateinit var scenario: ActivityScenario<WebViewSecurityTestActivity>
    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader

    private data class ObservedMessage(
        val id: String,
        val data: String,
        val sourceOrigin: String,
        val isMainFrame: Boolean,
        val acceptedMethod: String?,
        val rejectedByProductionParser: Boolean
    )

    @Before
    fun setUp() {
        assertTrue(
            "Android System WebView must support WEB_MESSAGE_LISTENER",
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        )
        scenario = ActivityScenario.launch(WebViewSecurityTestActivity::class.java)
        scenario.onActivity { activity ->
            assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(activity))
                .build()
            webView = WebView(activity).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowContentAccess = false
                settings.allowFileAccess = false
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            }
            activity.container.addView(webView)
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
                        val raw = message.data ?: ""
                        val parsed = runCatching {
                            NativeMessageProtocol.parse(raw, sourceOrigin.toString(), isMainFrame)
                        }
                        val req = parsed.getOrNull()
                        messages.offer(
                            ObservedMessage(
                                req?.id ?: "",
                                raw,
                                sourceOrigin.toString(),
                                isMainFrame,
                                req?.method,
                                parsed.isFailure
                            )
                        )
                        if (req != null) {
                            replyProxy.postMessage(
                                JSONObject()
                                    .put("id", req.id)
                                    .put("ok", true)
                                    .put("result", 38)
                                    .toString()
                            )
                        } else {
                            val fallbackId = runCatching { JSONObject(raw).optString("id", "") }.getOrDefault("")
                            replyProxy.postMessage(
                                JSONObject()
                                    .put("id", fallbackId)
                                    .put("ok", false)
                                    .put("error", parsed.exceptionOrNull()?.message ?: "Rejected")
                                    .toString()
                            )
                        }
                    }
                }
            )
        }
    }

    @After
    fun tearDown() {
        if (::scenario.isInitialized) {
            scenario.onActivity {
                if (::webView.isInitialized) {
                    webView.stopLoading()
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    webView.destroy()
                }
            }
            scenario.close()
        }
    }

    @Test
    fun listenerIsBoundToAllowedOriginAndDistinguishesMainFrameFromSubframe() {
        loadPage(
            "$origin/assets/security-test.html",
            "<!doctype html><html><body>trusted</body></html>"
        )

        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                "window.WKNativeHost.postMessage(JSON.stringify({id:'wk-main',method:'getVersionCode',args:{}}))",
                null
            )
        }
        val mainMessage = messages.poll(15, TimeUnit.SECONDS)
        assertNotNull("Expected message from trusted main frame", mainMessage)
        assertEquals(origin, mainMessage!!.sourceOrigin)
        assertTrue("Trusted top-level document must be main frame", mainMessage.isMainFrame)
        assertEquals("getVersionCode", mainMessage.acceptedMethod)
        assertTrue("Production protocol parser should accept trusted main-frame envelope", !mainMessage.rejectedByProductionParser)

        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                """
                (function(){
                  var f = document.createElement('iframe');
                  f.srcdoc = '<script>window.WKNativeHost.postMessage(JSON.stringify({id:"wk-subframe",method:"getVersionCode",args:{}}))</' + 'script>';
                  document.body.appendChild(f);
                })();
                """.trimIndent(),
                null
            )
        }
        val subframeMessage = messages.poll(15, TimeUnit.SECONDS)
        assertNotNull("Expected message from same-origin subframe", subframeMessage)
        assertEquals(origin, subframeMessage!!.sourceOrigin)
        assertTrue("Subframe message must be identified as non-main-frame", !subframeMessage.isMainFrame)
        assertTrue("Production protocol parser must reject subframe messages", subframeMessage.rejectedByProductionParser)

        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                """window.WKNativeHost.postMessage('{"id":"wk-invalid","method":"unknownNativeMethod","args":{}}')""",
                null
            )
        }
        val unknownMethodMessage = messages.poll(15, TimeUnit.SECONDS)
        assertNotNull("Expected unknown-method message from trusted main frame", unknownMethodMessage)
        assertTrue("Production protocol parser must reject unknown native methods", unknownMethodMessage!!.rejectedByProductionParser)

        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                """window.WKNativeHost.postMessage('{broken')""",
                null
            )
        }
        val malformedMessage = messages.poll(15, TimeUnit.SECONDS)
        assertNotNull("Expected malformed-envelope message from trusted main frame", malformedMessage)
        assertTrue("Production protocol parser must reject malformed JSON", malformedMessage!!.rejectedByProductionParser)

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
            hostType.poll(15, TimeUnit.SECONDS)
        )
        assertTrue("Untrusted page must not reach the native listener", messages.isEmpty())
    }

    @Test
    fun assetLoaderServesPackagedAppAndBlocksUntrustedMainFrame() {
        val mainFrameBlocked = CountDownLatch(1)
        val packagedLoaded = CountDownLatch(1)
        val packagedLoadError = AtomicReference<String?>(null)

        instrumentation.runOnMainSync {
            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url.toString()
                    if (WebViewSecurityPolicy.shouldBlockMainFrameRequest(url, request.isForMainFrame)) {
                        mainFrameBlocked.countDown()
                        return WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            403,
                            "Blocked",
                            mapOf("X-Content-Type-Options" to "nosniff"),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    if (WebViewSecurityPolicy.isAllowedAppAssetUrl(url)) {
                        return assetLoader.shouldInterceptRequest(request.url)
                    }
                    // Keep emulator tests hermetic and deterministic without waiting on external fonts/APIs.
                    return WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        200,
                        "OK",
                        emptyMap(),
                        ByteArrayInputStream(ByteArray(0))
                    )
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (url != null && url.startsWith("$origin/assets/")) {
                        packagedLoaded.countDown()
                    }
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    val msg = "renderProcessGone:didCrash=${detail?.didCrash()}"
                    android.util.Log.e("WKNativeTest", "WebView renderer gone in assetLoader test: $msg")
                    packagedLoadError.compareAndSet(null, msg)
                    packagedLoaded.countDown()
                    return true
                }
            }
            webView.loadUrl("$origin/assets/wargakita.html")
        }

        assertTrue("Packaged app asset did not load within cold-start window", packagedLoaded.await(120, TimeUnit.SECONDS))
        assertNull("WebView failed while loading packaged app: ${packagedLoadError.get()}", packagedLoadError.get())

        val hasNativeHost = LinkedBlockingQueue<String>()
        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                "JSON.stringify({host: typeof window.WKNativeHost, bridge: typeof window.AndroidBridge, wkNative: !!(window.WKNative && window.WKNative.available)})",
                { value -> hasNativeHost.offer(value ?: "") }
            )
        }
        val rawState = JSONTokener(hasNativeHost.poll(15, TimeUnit.SECONDS)!!).nextValue() as String
        val bridgeState = JSONObject(rawState)
        assertEquals("object", bridgeState.getString("host"))
        assertEquals("undefined", bridgeState.getString("bridge"))
        assertTrue("WKNative JS adapter should report available inside WebView", bridgeState.getBoolean("wkNative"))

        instrumentation.runOnMainSync {
            webView.evaluateJavascript(
                "window.__wkPromiseTest = null; window.WKNative.invoke('getVersionCode', {}).then(function(v){ window.__wkPromiseTest = 'ok:' + v; }).catch(function(e){ window.__wkPromiseTest = 'err:' + e.message; });",
                null
            )
        }
        var roundTripResult: String? = null
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val q = LinkedBlockingQueue<String>()
            instrumentation.runOnMainSync {
                webView.evaluateJavascript("window.__wkPromiseTest || ''") { v -> q.offer(v ?: "") }
            }
            val raw = q.poll(5, TimeUnit.SECONDS) ?: ""
            if (raw.contains("ok:38")) {
                roundTripResult = raw
                break
            }
            Thread.sleep(100)
        }
        assertNotNull("Expected WKNative.invoke('getVersionCode') promise to resolve with 38", roundTripResult)

        instrumentation.runOnMainSync {
            webView.loadUrl("https://evil.example/remote.html")
        }
        assertTrue("Untrusted main frame navigation must be intercepted and blocked", mainFrameBlocked.await(15, TimeUnit.SECONDS))
    }

    private fun loadPage(baseUrl: String, html: String) {
        val loaded = CountDownLatch(1)
        val loadError = AtomicReference<String?>(null)
        instrumentation.runOnMainSync {
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    loaded.countDown()
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        loadError.compareAndSet(null, "${error?.errorCode}:${error?.description}")
                        loaded.countDown()
                    }
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    loadError.compareAndSet(null, "renderProcessGone:didCrash=${detail?.didCrash()}")
                    loaded.countDown()
                    return true
                }
            }
            webView.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
        }
        assertTrue("WebView page did not finish loading within 60s: $baseUrl", loaded.await(90, TimeUnit.SECONDS))
        assertNull("WebView failed to load $baseUrl: ${loadError.get()}", loadError.get())
    }
}
