package id.kebonagung.rt17.wargakita

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import java.io.FileOutputStream
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import org.json.JSONObject
import java.util.Locale
import android.provider.CalendarContract
import android.util.Base64
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebResourceRequest
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File
import java.util.TimeZone

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var lastInsetsCss = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0)
    private var pendingContactTargetKey: String = ""

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (!::webView.isInitialized) {
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                return
            }
            webView.evaluateJavascript("(window.wkHandleBack ? window.wkHandleBack() : false)") { res ->
                if (res == "false" || res == "null") {
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        }
    }

    private fun normalizeIndonesianPhone(raw: String?): String {
        val cleaned = (raw ?: "").replace(Regex("[^0-9+]"), "").trim()
        if (cleaned.isEmpty()) return ""
        return when {
            cleaned.startsWith("+62") -> "0" + cleaned.substring(3)
            cleaned.startsWith("628") -> "0" + cleaned.substring(2)
            cleaned.startsWith("62") && cleaned.length >= 10 -> "0" + cleaned.substring(2)
            else -> cleaned
        }
    }

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val targetKey = pendingContactTargetKey
        pendingContactTargetKey = ""
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        Thread {
            var name = ""
            var phone = ""
            try {
                if (Build.VERSION.SDK_INT >= 37) {
                    val proj = arrayOf(
                        ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.Data.DATA1
                    )
                    contentResolver.query(uri, proj, null, null, null)?.use { c ->
                        while (c.moveToNext()) {
                            val dn = c.getString(0) ?: ""
                            if (name.isEmpty() && dn.isNotEmpty()) name = dn
                            val mt = c.getString(1) ?: ""
                            val d1 = c.getString(2) ?: ""
                            if (phone.isEmpty() && d1.isNotEmpty() && (mt == ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE || mt.contains("phone"))) {
                                phone = normalizeIndonesianPhone(d1)
                            }
                        }
                    }
                }
                if (phone.isEmpty()) {
                    val fallbackProj = arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    )
                    contentResolver.query(uri, fallbackProj, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            if (name.isEmpty()) name = c.getString(0) ?: ""
                            phone = normalizeIndonesianPhone(c.getString(1))
                        }
                    }
                }
            } catch (_: Exception) {}
            if (phone.isNotEmpty() || name.isNotEmpty()) {
                val qt = JSONObject.quote(targetKey)
                val qn = JSONObject.quote(name.trim())
                val qp = JSONObject.quote(phone.trim())
                evalJsSafe("window.wkOnContactPicked && window.wkOnContactPicked($qt, $qn, $qp);")
            } else {
                evalJsSafe("window.showToast && window.showToast('Nomor telepon tidak ditemukan pada kontak yang dipilih.', 'warning');")
            }
        }.start()
    }

    private fun pushInsetsToJs() {
        val t = lastInsetsCss[0]
        val b = lastInsetsCss[1]
        val l = lastInsetsCss[2]
        val r = lastInsetsCss[3]
        val ime = lastInsetsCss[4]
        evalJsSafe("window.wkSetSafeInsets && window.wkSetSafeInsets($t, $b, $l, $r, $ime);")
    }

    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startInlineSpeechRecognizer()
        } else {
            evalJsSafe("window.onNawakVoiceError && window.onNawakVoiceError('permission_denied');")
        }
    }

    private fun startInlineSpeechRecognizer() {
        runOnUiThread {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
                speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0.15f, 1.0f)
                        evalJsSafe("window.onNawakVoiceRms && window.onNawakVoiceRms($norm);")
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        evalJsSafe("window.onNawakVoiceError && window.onNawakVoiceError('err_$error');")
                    }
                    override fun onResults(results: Bundle?) {
                        val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spoken = list?.firstOrNull()?.trim() ?: ""
                        val quoted = JSONObject.quote(spoken)
                        evalJsSafe("window.onNawakVoiceResult && window.onNawakVoiceResult($quoted);")
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = list?.firstOrNull()?.trim() ?: ""
                        if (partial.isNotEmpty()) {
                            val quoted = JSONObject.quote(partial)
                            evalJsSafe("window.onNawakVoicePartial && window.onNawakVoicePartial($quoted);")
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speechRecognizer?.startListening(intent)
            } catch (_: Exception) {
                evalJsSafe("window.onNawakVoiceError && window.onNawakVoiceError('init_failed');")
            }
        }
    }

    private fun evalJsSafe(js: String) {
        runOnUiThread {
            try {
                if (::webView.isInitialized) {
                    webView.evaluateJavascript(js, null)
                }
            } catch (_: Exception) {}
        }
    }

    private var pendingApkDownloadUrl: String? = null
    private var pendingApkVersion: String? = null

    private val installUnknownAppsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val url = pendingApkDownloadUrl
        val ver = pendingApkVersion ?: "v1.17.0"
        if (!url.isNullOrBlank()) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()) {
                pendingApkDownloadUrl = null
                pendingApkVersion = null
                startInAppApkDownload(url, ver)
            } else {
                emitApkProgress("permission", 0, 0L, 0L, "Izin pasang APK belum aktif. Aktifkan 'Izinkan dari sumber ini' lalu ketuk lagi.")
            }
        }
    }

    private fun emitApkProgress(status: String, pct: Int, downloaded: Long, total: Long, message: String) {
        val qs = JSONObject.quote(status)
        val qm = JSONObject.quote(message)
        evalJsSafe("window.wkOnApkDownloadProgress && window.wkOnApkDownloadProgress($qs, $pct, $downloaded, $total, $qm);")
    }

    private fun isAllowedApkUrl(rawUrl: String): Boolean {
        return try {
            val u = URL(rawUrl.trim())
            if (!u.protocol.equals("https", ignoreCase = true)) return false
            val host = (u.host ?: "").lowercase(Locale.ROOT)
            val path = u.path ?: ""
            when (host) {
                "github.com" -> path.startsWith("/itsmeferry/WargaKITA-17/")
                "objects.githubusercontent.com",
                "release-assets.githubusercontent.com",
                "github-releases.githubusercontent.com",
                "api.github.com" -> true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun isAllowedDriveUrl(rawUrl: String): Boolean {
        return try {
            val u = URL(rawUrl.trim())
            if (!u.protocol.equals("https", ignoreCase = true)) return false
            val host = (u.host ?: "").lowercase(Locale.ROOT)
            host in setOf(
                "drive.google.com",
                "docs.google.com",
                "drive.usercontent.google.com",
                "lh3.googleusercontent.com"
            )
        } catch (_: Exception) {
            false
        }
    }

    private fun startInAppApkDownload(apkUrl: String, versionLabel: String) {
        Thread {
            var conn: HttpURLConnection? = null
            try {
                if (!isAllowedApkUrl(apkUrl)) {
                    throw Exception("Sumber unduhan APK tidak diizinkan.")
                }
                emitApkProgress("downloading", 2, 0L, 0L, "Menghubungkan ke server unduhan...")
                var currentUrl = apkUrl
                var redirects = 0
                while (redirects < 6) {
                    if (!isAllowedApkUrl(currentUrl)) {
                        throw Exception("Tujuan redirect unduhan APK tidak diizinkan.")
                    }
                    val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15000
                        readTimeout = 60000
                        setRequestProperty("User-Agent", "WargaKITA-Android")
                        setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                    }
                    val code = c.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val loc = c.getHeaderField("Location")
                        c.disconnect()
                        if (loc.isNullOrBlank()) throw Exception("Redirect unduhan tidak valid.")
                        val resolved = URL(URL(currentUrl), loc).toString()
                        if (!isAllowedApkUrl(resolved)) {
                            throw Exception("Tujuan redirect unduhan APK tidak diizinkan.")
                        }
                        currentUrl = resolved
                        redirects++
                    } else {
                        conn = c
                        break
                    }
                }
                val activeConn = conn ?: throw Exception("Terlalu banyak pengalihan saat mengunduh APK.")
                val code = activeConn.responseCode
                if (code !in 200..299) {
                    throw Exception("Gagal mengunduh APK (HTTP $code).")
                }
                val totalBytes = activeConn.getHeaderField("Content-Length")?.toLongOrNull()
                    ?: activeConn.contentLength.toLong().let { if (it > 0) it else 0L }
                val outFile = File(cacheDir, "WargaKITA-update.apk")
                if (outFile.exists()) outFile.delete()

                var downloaded = 0L
                var lastPct = -1
                var lastEmitTime = 0L
                activeConn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16384)
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            val pct = if (totalBytes > 0L) {
                                ((downloaded * 99L) / totalBytes).toInt().coerceIn(3, 99)
                            } else {
                                minOf(95, 5 + (downloaded / (300L * 1024L)).toInt() * 3)
                            }
                            if (pct != lastPct && (now - lastEmitTime >= 110L || pct - lastPct >= 2)) {
                                lastPct = pct
                                lastEmitTime = now
                                emitApkProgress("downloading", pct, downloaded, totalBytes, "")
                            }
                        }
                        output.flush()
                    }
                }
                activeConn.disconnect()
                conn = null

                if (!outFile.exists() || outFile.length() < 100_000L) {
                    throw Exception("Berkas APK tidak lengkap atau bukan paket APK yang valid.")
                }

                emitApkProgress("installing", 100, downloaded, if (totalBytes > 0L) totalBytes else downloaded, "Unduhan selesai! Membuka pemasang APK...")
                runOnUiThread {
                    try {
                        val apkUri = FileProvider.getUriForFile(this@MainActivity, "${BuildConfig.APPLICATION_ID}.fileprovider", outFile)
                        val installIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(apkUri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(installIntent)
                    } catch (e: Exception) {
                        emitApkProgress("error", 0, downloaded, totalBytes, e.message ?: "Gagal membuka pemasang APK Android.")
                    }
                }
            } catch (e: Exception) {
                emitApkProgress("error", 0, 0L, 0L, e.message ?: "Gagal mengunduh pembaruan APK.")
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }.start()
    }

    private var askedCalPermOnce = false
    private val calSyncLock = Any()
    private val multiPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val calOk = (perms[Manifest.permission.WRITE_CALENDAR] == true) ||
            (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED)
        if (calOk) {
            evalJsSafe("window.cleanupExpiredEventsAndSyncCalendar && window.cleanupExpiredEventsAndSyncCalendar();")
        }
    }

    private var nativeCameraForNawak: Boolean = false

    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchDirectCamera() else {
            if (nativeCameraForNawak) {
                nativeCameraForNawak = false
                runOnUiThread {
                    webView.evaluateJavascript("window.onNawakNativePhotoError && window.onNawakNativePhotoError('Izin kamera ditolak.');", null)
                }
            } else {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = null
            }
        }
    }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (nativeCameraForNawak) {
            nativeCameraForNawak = false
            val uri = cameraPhotoUri
            if (success && uri != null) {
                Thread {
                    try {
                        val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (rawBytes != null && rawBytes.isNotEmpty()) {
                            val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                            val outBytes = if (bmp != null) {
                                val maxSide = 1280
                                val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
                                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
                                val bos = ByteArrayOutputStream()
                                scaled.compress(Bitmap.CompressFormat.JPEG, 82, bos)
                                if (scaled !== bmp) scaled.recycle()
                                bmp.recycle()
                                bos.toByteArray()
                            } else rawBytes
                            val b64 = Base64.encodeToString(outBytes, Base64.NO_WRAP)
                            val dataUrl = "data:image/jpeg;base64,$b64"
                            val fname = "Kamera_${System.currentTimeMillis()}.jpg"
                            val qUrl = JSONObject.quote(dataUrl)
                            val qName = JSONObject.quote(fname)
                            runOnUiThread {
                                webView.evaluateJavascript("window.onNawakNativePhoto && window.onNawakNativePhoto($qUrl, $qName);", null)
                            }
                        }
                    } catch (_: Exception) {
                        runOnUiThread {
                            webView.evaluateJavascript("window.onNawakNativePhotoError && window.onNawakNativePhotoError('Gagal membaca hasil foto.');", null)
                        }
                    }
                }.start()
            }
            return@registerForActivityResult
        }
        val res = if (success && cameraPhotoUri != null) arrayOf(cameraPhotoUri!!) else null
        filePathCallback?.onReceiveValue(res)
        filePathCallback = null
    }

    private val drivePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data ?: return@registerForActivityResult
            Thread {
                try {
                    val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                    var fname = "File_GoogleDrive"
                    contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) fname = c.getString(0) ?: fname
                    }
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                    if (bytes.size > 6 * 1024 * 1024) {
                        runOnUiThread {
                            webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(false, '', '', 'Ukuran file melebihi batas 6 MB.');", null)
                        }
                        return@Thread
                    }
                    val isText = mime.startsWith("text/") || fname.endsWith(".txt", true) || fname.endsWith(".csv", true) || fname.endsWith(".md", true) || fname.endsWith(".json", true)
                    val payload = if (isText) String(bytes, Charsets.UTF_8) else Base64.encodeToString(bytes, Base64.NO_WRAP)
                    val qName = JSONObject.quote(fname)
                    val qMime = JSONObject.quote(mime)
                    val qPayload = JSONObject.quote(payload)
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNawakDriveFile && window.onNawakDriveFile($qName, $qMime, $qPayload, ${!isText});", null)
                    }
                } catch (e: Exception) {
                    val qErr = JSONObject.quote(e.message ?: "Gagal membaca file dari Drive.")
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(false, '', '', $qErr);", null)
                    }
                }
            }.start()
        }
    }


    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        } else null
        filePathCallback?.onReceiveValue(uris)
        filePathCallback = null
    }

    private fun launchDirectCamera() {
        val photoFile = File(cacheDir, "bukti_${System.currentTimeMillis()}.jpg")
        val photoUri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", photoFile)
        cameraPhotoUri = photoUri
        cameraLauncher.launch(photoUri)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("wargakita_channel", "Notifikasi WargaKITA", NotificationManager.IMPORTANCE_HIGH)
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(ch)
        }
        EventReminderReceiver.ensureChannel(this)
    }

    private fun requestInitialPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_CALENDAR)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.WRITE_CALENDAR)
        }
        if (needed.isNotEmpty()) {
            multiPermLauncher.launch(needed.toTypedArray())
        }
    }

    private inner class AndroidBridge {
        fun getBuildEpochMs(): Long = BuildConfig.BUILD_EPOCH_MS

        fun getVersionCode(): Int = BuildConfig.VERSION_CODE

        fun downloadAndInstallApk(apkUrl: String, versionLabel: String): Boolean {
            if (apkUrl.isBlank() || !isAllowedApkUrl(apkUrl)) {
                emitApkProgress("error", 0, 0L, 0L, "URL unduhan APK tidak diizinkan.")
                return false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                pendingApkDownloadUrl = apkUrl
                pendingApkVersion = versionLabel
                emitApkProgress("permission", 0, 0L, 0L, "Mohon aktifkan izin 'Izinkan dari sumber ini' untuk WargaKITA.")
                runOnUiThread {
                    try {
                        val permIntent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")
                        )
                        installUnknownAppsLauncher.launch(permIntent)
                    } catch (_: Exception) {
                        emitApkProgress("error", 0, 0L, 0L, "Aktifkan izin pasang aplikasi tidak dikenal di Pengaturan Android.")
                    }
                }
                return true
            }
            startInAppApkDownload(apkUrl, versionLabel)
            return true
        }

        fun openDirectCamera(): Boolean {
            return try {
                nativeCameraForNawak = true
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    runOnUiThread { launchDirectCamera() }
                } else {
                    runOnUiThread { cameraPermLauncher.launch(Manifest.permission.CAMERA) }
                }
                true
            } catch (_: Exception) {
                nativeCameraForNawak = false
                false
            }
        }

        fun openGoogleDrivePicker(): Boolean {
            return try {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                }
                runOnUiThread { drivePickerLauncher.launch(intent) }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun fetchGoogleDriveLink(rawUrl: String): Boolean {
            Thread {
                var activeConn: HttpURLConnection? = null
                try {
                    if (!isAllowedDriveUrl(rawUrl)) {
                        val qErr = JSONObject.quote("Link tidak valid atau bukan domain resmi Google Drive.")
                        runOnUiThread { webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(false, '', '', $qErr);", null) }
                        return@Thread
                    }
                    var currentUrl = rawUrl.trim()
                    var redirects = 0
                    while (redirects <= 5) {
                        if (!isAllowedDriveUrl(currentUrl)) {
                            val qErr = JSONObject.quote("Pengalihan link di luar domain resmi Google Drive diblokir.")
                            runOnUiThread { webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(false, '', '', $qErr);", null) }
                            return@Thread
                        }
                        val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = false
                            connectTimeout = 12000
                            readTimeout = 15000
                            setRequestProperty("User-Agent", "Mozilla/5.0 WargaKITA/1.17")
                        }
                        val code = c.responseCode
                        if (code in listOf(301, 302, 303, 307, 308)) {
                            val loc = c.getHeaderField("Location")
                            c.disconnect()
                            if (loc.isNullOrBlank()) throw Exception("Redirect Google Drive tidak valid.")
                            currentUrl = URL(URL(currentUrl), loc).toString()
                            redirects++
                        } else {
                            activeConn = c
                            break
                        }
                    }
                    val conn = activeConn ?: throw Exception("Terlalu banyak pengalihan dari link Google Drive.")
                    val code = conn.responseCode
                    val ct = (conn.contentType ?: "").lowercase()
                    val bytes = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
                    conn.disconnect()
                    activeConn = null
                    if (code !in 200..299) {
                        val qErr = JSONObject.quote("Gagal membuka link (HTTP $code). Pastikan akses file diatur ke 'Siapa saja yang memiliki link'.")
                        runOnUiThread { webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(false, '', '', $qErr);", null) }
                        return@Thread
                    }
                    val txt = String(bytes, Charsets.UTF_8)
                    if (ct.contains("text/html") && (txt.contains("accounts.google.com") || txt.contains("ServiceLogin"))) {
                        val qErr = JSONObject.quote("File Google Drive masih terkunci (Privat). Ubah akses ke 'Siapa saja yang memiliki link' atau pilih lewat Aplikasi Drive HP.")
                        runOnUiThread { webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(false, '', '', $qErr);", null) }
                        return@Thread
                    }
                    val trimmed = if (txt.length > 25000) txt.substring(0, 25000) + "\n...[dipotong]" else txt
                    val qTxt = JSONObject.quote(trimmed)
                    val qTitle = JSONObject.quote("Dokumen_Google_Drive.txt")
                    runOnUiThread { webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(true, $qTitle, $qTxt, '');", null) }
                } catch (e: Exception) {
                    val qErr = JSONObject.quote(e.message ?: "Gagal mengunduh dari link Google Drive.")
                    runOnUiThread { webView.evaluateJavascript("window.onNawakDriveLinkResult && window.onNawakDriveLinkResult(false, '', '', $qErr);", null) }
                } finally {
                    try { activeConn?.disconnect() } catch (_: Exception) {}
                }
            }.start()
            return true
        }

        fun startVoiceInput(): Boolean {
            return try {
                if (!SpeechRecognizer.isRecognitionAvailable(this@MainActivity)) return false
                val hasAudio = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (!hasAudio) {
                    runOnUiThread { audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                } else {
                    startInlineSpeechRecognizer()
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stopVoiceInput() {
            runOnUiThread {
                try {
                    speechRecognizer?.stopListening()
                    speechRecognizer?.cancel()
                } catch (_: Exception) {}
            }
        }

        fun speakJavanese(text: String) {
            if (!ttsReady || tts == null || text.isBlank()) return
            runOnUiThread {
                try {
                    tts?.setPitch(1.12f)
                    tts?.setSpeechRate(1.02f)
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nawak_${System.currentTimeMillis()}")
                } catch (_: Exception) {}
            }
        }

        fun stopSpeak() {
            runOnUiThread {
                try { tts?.stop() } catch (_: Exception) {}
            }
        }

        fun getDevicePaletteJson(): String {
            return try {
                if (Build.VERSION.SDK_INT >= 31) {
                    val isDark = isDeviceDarkMode()
                    fun c(res: Int) = ContextCompat.getColor(this@MainActivity, res)
                    fun hex(col: Int) = String.format("#%06X", 0xFFFFFF and col)

                    val primary = c(if (isDark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
                    val onPrimary = c(if (isDark) android.R.color.system_accent1_900 else android.R.color.white)
                    val primaryContainer = c(if (isDark) android.R.color.system_accent1_900 else android.R.color.system_accent1_100)
                    val onPrimaryContainer = c(if (isDark) android.R.color.system_accent1_100 else android.R.color.system_accent1_800)

                    val secondary = c(if (isDark) android.R.color.system_accent2_200 else android.R.color.system_accent2_600)
                    val secondaryContainer = c(if (isDark) android.R.color.system_accent2_800 else android.R.color.system_accent2_100)
                    val tertiary = c(if (isDark) android.R.color.system_accent3_200 else android.R.color.system_accent3_600)
                    val tertiaryContainer = c(if (isDark) android.R.color.system_accent3_800 else android.R.color.system_accent3_100)

                    val bgApp = c(if (isDark) android.R.color.system_neutral1_900 else android.R.color.system_neutral2_50)
                    val surfaceLowest = c(if (isDark) android.R.color.system_neutral1_900 else android.R.color.white)
                    val surfaceLow = c(if (isDark) android.R.color.system_neutral2_900 else android.R.color.system_neutral2_50)
                    val surfaceContainer = c(if (isDark) android.R.color.system_neutral2_800 else android.R.color.system_neutral2_100)
                    val surfaceHigh = c(if (isDark) android.R.color.system_neutral1_800 else android.R.color.system_neutral2_200)
                    val surfaceHighest = c(if (isDark) android.R.color.system_neutral2_700 else android.R.color.system_neutral2_300)

                    val onSurface = c(if (isDark) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900)
                    val onSurfaceVariant = c(if (isDark) android.R.color.system_neutral2_200 else android.R.color.system_neutral2_600)
                    val outline = c(if (isDark) android.R.color.system_neutral2_500 else android.R.color.system_neutral2_400)
                    val outlineVariant = c(if (isDark) android.R.color.system_neutral2_700 else android.R.color.system_neutral2_200)

                    JSONObject().apply {
                        put("supported", true)
                        put("isDark", isDark)
                        put("accent", hex(primary))
                        put("onPrimary", hex(onPrimary))
                        put("accentText", hex(primary))
                        put("accentSoft", hex(primaryContainer))
                        put("accentSoftText", hex(onPrimaryContainer))
                        put("secondary", hex(secondary))
                        put("secondaryContainer", hex(secondaryContainer))
                        put("tertiary", hex(tertiary))
                        put("tertiaryContainer", hex(tertiaryContainer))
                        put("bgApp", hex(bgApp))
                        put("bgCard", hex(surfaceLow))
                        put("bgSurface", hex(surfaceContainer))
                        put("surfaceLowest", hex(surfaceLowest))
                        put("surfaceLow", hex(surfaceLow))
                        put("surfaceContainer", hex(surfaceContainer))
                        put("surfaceHigh", hex(surfaceHigh))
                        put("surfaceHighest", hex(surfaceHighest))
                        put("onSurface", hex(onSurface))
                        put("border", hex(outlineVariant))
                        put("outline", hex(outline))
                        put("muted", hex(onSurfaceVariant))
                    }.toString()
                } else "{}"
            } catch (_: Exception) { "{}" }
        }

        fun setSystemBarAppearance(isDark: Boolean) {
            runOnUiThread {
                try {
                    if (::webView.isInitialized) {
                        val controller = WindowInsetsControllerCompat(window, webView)
                        controller.isAppearanceLightStatusBars = !isDark
                        controller.isAppearanceLightNavigationBars = !isDark
                    }
                } catch (_: Exception) {}
            }
        }

        fun setCanHandleBack(canHandle: Boolean) {
            runOnUiThread {
                backCallback.isEnabled = canHandle
            }
        }

        fun pickContact(targetKey: String): Boolean {
            return try {
                pendingContactTargetKey = targetKey
                runOnUiThread {
                    try {
                        val intent17 = if (Build.VERSION.SDK_INT >= 37) {
                            Intent("android.provider.action.PICK_CONTACTS").apply {
                                putStringArrayListExtra(
                                    "android.provider.extra.PICK_CONTACTS_REQUESTED_DATA_FIELDS",
                                    arrayListOf(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                                )
                            }
                        } else null
                        val chosen = if (intent17 != null && intent17.resolveActivity(packageManager) != null) {
                            intent17
                        } else {
                            Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                        }
                        contactPickerLauncher.launch(chosen)
                    } catch (_: Exception) {
                        pendingContactTargetKey = ""
                        evalJsSafe("window.showToast && window.showToast('Pemilih kontak tidak tersedia pada perangkat ini.', 'warning');")
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun showLiveUpdateNotification(key: String, title: String, subtitle: String, progress: Int, badgeText: String) {
            runOnUiThread {
                try {
                    RondaReminderReceiver.showPromotedLiveNotification(
                        this@MainActivity,
                        key,
                        title,
                        subtitle,
                        progress,
                        badgeText
                    )
                } catch (_: Exception) {}
            }
        }

        fun setMaxScreenBrightness(enable: Boolean) {
            runOnUiThread {
                try {
                    val lp = window.attributes
                    lp.screenBrightness = if (enable) 1.0f else android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                } catch (_: Exception) {}
            }
        }

        fun isDeviceDarkMode(): Boolean {
            return (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }

        fun showNotification(title: String, body: String) {
            runOnUiThread {
                val intent = Intent(this@MainActivity, MainActivity::class.java)
                val pi = PendingIntent.getActivity(this@MainActivity, 0, intent, PendingIntent.FLAG_IMMUTABLE)
                val notif = NotificationCompat.Builder(this@MainActivity, "wargakita_channel")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                nm.notify((System.currentTimeMillis() % 10000).toInt(), notif)
            }
        }

        private fun normalizeCalTitle(raw: String?): String {
            return (raw ?: "")
                .replace('\u2014', '-')
                .replace('\u2013', '-')
                .replace('\u2212', '-')
                .replace(Regex("\\s+"), " ")
                .trim()
                .lowercase(Locale.ROOT)
        }

        private fun wibDateOf(ms: Long): String {
            if (ms <= 0L) return ""
            return try {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("Asia/Jakarta")
                sdf.format(java.util.Date(ms))
            } catch (_: Exception) {
                ""
            }
        }

        private fun findWritablePrimaryCalendarId(): Long {
            var writableId = -1L
            var fallbackId = -1L
            val proj = arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.IS_PRIMARY,
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
            )
            contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                proj,
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                null
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    val isPrimary = if (!cur.isNull(1)) cur.getInt(1) == 1 else false
                    val access = if (!cur.isNull(2)) cur.getInt(2) else CalendarContract.Calendars.CAL_ACCESS_OWNER
                    if (fallbackId == -1L || isPrimary) fallbackId = id
                    if (access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) {
                        if (writableId == -1L || isPrimary) writableId = id
                    }
                }
            }
            return if (writableId != -1L) writableId else fallbackId
        }

        fun addCalendarEvent(title: String, location: String, description: String, startMillis: Long, endMillis: Long): Boolean {
            val hasWrite = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            val hasRead = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            if (hasWrite && hasRead) {
                synchronized(calSyncLock) {
                    try {
                        val calId = findWritablePrimaryCalendarId()
                        if (calId != -1L) {
                            val normTarget = normalizeCalTitle(title)
                            contentResolver.query(
                                CalendarContract.Events.CONTENT_URI,
                                arrayOf(CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART),
                                "(${CalendarContract.Events.DELETED} = 0 OR ${CalendarContract.Events.DELETED} IS NULL) AND ${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
                                arrayOf((startMillis - 900_000L).toString(), (startMillis + 900_000L).toString()),
                                null
                            )?.use { cur ->
                                while (cur.moveToNext()) {
                                    val evId = cur.getLong(0)
                                    val exTitle = normalizeCalTitle(cur.getString(1))
                                    if (exTitle.isNotEmpty() && exTitle == normTarget) {
                                        contentResolver.delete(
                                            CalendarContract.Events.CONTENT_URI,
                                            "${CalendarContract.Events._ID} = ?",
                                            arrayOf(evId.toString())
                                        )
                                    }
                                }
                            }
                            val evValues = ContentValues().apply {
                                put(CalendarContract.Events.DTSTART, startMillis)
                                put(CalendarContract.Events.DTEND, endMillis)
                                put(CalendarContract.Events.TITLE, title)
                                put(CalendarContract.Events.EVENT_LOCATION, location)
                                put(CalendarContract.Events.DESCRIPTION, description)
                                put(CalendarContract.Events.CALENDAR_ID, calId)
                                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                                put(CalendarContract.Events.HAS_ALARM, 1)
                            }
                            val inserted = contentResolver.insert(CalendarContract.Events.CONTENT_URI, evValues)
                            val eventId = inserted?.lastPathSegment?.toLongOrNull()
                            if (eventId != null) {
                                val remValues = ContentValues().apply {
                                    put(CalendarContract.Reminders.MINUTES, 60)
                                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                                }
                                contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, remValues)
                                showNotification("Tersimpan ke Kalender HP", "$title ($location) dengan pengingat 60 menit sebelum acara.")
                                return true
                            }
                        }
                    } catch (_: Exception) {}
                }
            } else {
                runOnUiThread {
                    multiPermLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                }
            }
            runOnUiThread {
                val calIntent = Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, title)
                    putExtra(CalendarContract.Events.EVENT_LOCATION, location)
                    putExtra(CalendarContract.Events.DESCRIPTION, description)
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
                }
                startActivity(calIntent)
            }
            return true
        }

        private fun saveBytesToDeviceStorage(bytes: ByteArray, fileName: String, mimeType: String): String {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val isImg = mimeType.startsWith("image/")
                    val collection = if (isImg) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    val relDir = (if (isImg) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS) + "/WargaKITA"
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                    }
                    val itemUri = contentResolver.insert(collection, values)
                    if (itemUri != null) {
                        contentResolver.openOutputStream(itemUri)?.use { it.write(bytes) }
                        return relDir
                    }
                } else {
                    val dlDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "WargaKITA")
                    if (!dlDir.exists()) dlDir.mkdirs()
                    File(dlDir, fileName).writeBytes(bytes)
                    return "Download/WargaKITA"
                }
                ""
            } catch (_: Exception) {
                ""
            }
        }


        fun syncWargaKITAEvents(eventsJson: String) {
            val hasWrite = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            val hasRead = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            if (!hasWrite || !hasRead) {
                Thread {
                    synchronized(calSyncLock) {
                        EventReminderReceiver.saveAndSchedule(this@MainActivity, eventsJson)
                    }
                }.start()
                if (!askedCalPermOnce) {
                    askedCalPermOnce = true
                    runOnUiThread {
                        multiPermLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                    }
                }
                return
            }
            Thread {
                synchronized(calSyncLock) {
                    try {
                        val nowMs = System.currentTimeMillis()
                        val arr = org.json.JSONArray(eventsJson)
                        val activeKeys = HashSet<String>()
                        val desiredByKey = HashMap<String, org.json.JSONObject>()
                        val desiredSigKeys = HashSet<String>()
                        val desiredStartByNormTitle = HashMap<String, MutableList<Long>>()
                        val desiredRondaDates = HashSet<String>()
                        val desired = ArrayList<org.json.JSONObject>()
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val key = obj.optString("key", "").trim()
                            val startMs = obj.optLong("startMs", 0L)
                            val endMs = obj.optLong("endMs", startMs + 3600_000L)
                            val normTitle = normalizeCalTitle(obj.optString("title", ""))
                            val isRonda = key.startsWith("ev_ronda_") || normTitle.startsWith("ronda malam")
                            val rondaDateKey = if (isRonda) "ronda|${wibDateOf(startMs)}" else ""
                            val sigKey = if (rondaDateKey.isNotEmpty()) rondaDateKey else "$normTitle|$startMs"
                            if (key.isNotEmpty() && startMs > 0L && endMs > nowMs && activeKeys.add(key)) {
                                if (normTitle.isNotEmpty() && !desiredSigKeys.add(sigKey)) {
                                    activeKeys.remove(key)
                                    continue
                                }
                                desiredByKey[key] = obj
                                desired.add(obj)
                                if (normTitle.isNotEmpty()) {
                                    desiredStartByNormTitle.getOrPut(normTitle) { mutableListOf() }.add(startMs)
                                }
                                if (isRonda) {
                                    val wd = wibDateOf(startMs)
                                    if (wd.isNotEmpty()) desiredRondaDates.add(wd)
                                }
                            }
                        }
                        desired.sortWith(
                            compareBy<org.json.JSONObject>(
                                { it.optLong("startMs", 0L) },
                                { it.optString("title", "") }
                            )
                        )

                        // 1. Find primary writable visible calendar
                        val calId = findWritablePrimaryCalendarId()
                        if (calId == -1L) {
                            EventReminderReceiver.saveAndSchedule(this@MainActivity, eventsJson)
                            return@synchronized
                        }

                        // 2. Scan ALL calendars for WargaKITA/RT 17 events: clean up expired, secondary-cal duplicates, untagged duplicates, or modified
                        val existingKeys = HashSet<String>()
                        val seenKeysInCal = HashSet<String>()
                        val seenSigsInCal = HashSet<String>()
                        val evCursor = contentResolver.query(
                            CalendarContract.Events.CONTENT_URI,
                            arrayOf(
                                CalendarContract.Events._ID,
                                CalendarContract.Events.CALENDAR_ID,
                                CalendarContract.Events.DESCRIPTION,
                                CalendarContract.Events.DTSTART,
                                CalendarContract.Events.DTEND,
                                CalendarContract.Events.TITLE,
                                CalendarContract.Events.EVENT_LOCATION
                            ),
                            "(${CalendarContract.Events.DELETED} = 0 OR ${CalendarContract.Events.DELETED} IS NULL) AND (${CalendarContract.Events.DESCRIPTION} LIKE ? OR ${CalendarContract.Events.DESCRIPTION} LIKE ? OR ${CalendarContract.Events.DESCRIPTION} LIKE ? OR ${CalendarContract.Events.EVENT_LOCATION} LIKE ? OR ${CalendarContract.Events.TITLE} LIKE ?)",
                            arrayOf("%[WK_SYNC:%", "%WargaKITA%", "%RT 17%", "%RT 17%", "%Ronda Malam%"),
                            "${CalendarContract.Events._ID} ASC"
                        )
                        evCursor?.use {
                            val rx = Regex("\\[WK_SYNC:([^\\]]+)\\]")
                            while (it.moveToNext()) {
                                val evId = it.getLong(0)
                                val evCalId = it.getLong(1)
                                val desc = it.getString(2) ?: ""
                                val dtStart = it.getLong(3)
                                val dtEnd = it.getLong(4)
                                val existingTitle = it.getString(5) ?: ""
                                val existingLoc = it.getString(6) ?: ""
                                val normExistingTitle = normalizeCalTitle(existingTitle)
                                val effectiveEnd = if (dtEnd > 0L) dtEnd else (dtStart + 3600_000L)
                                val expired = dtStart > 0L && effectiveEnd <= nowMs
                                val isWkMeta = desc.contains("WargaKITA", ignoreCase = true) ||
                                    desc.contains("RT 17", ignoreCase = true) ||
                                    desc.contains("Agenda Resmi", ignoreCase = true) ||
                                    desc.contains("Jadwal Ronda", ignoreCase = true) ||
                                    existingLoc.contains("RT 17", ignoreCase = true) ||
                                    existingLoc.contains("Kebonagung", ignoreCase = true)
                                val m = rx.find(desc)
                                if (m == null) {
                                    val matchesDesiredTime = desiredStartByNormTitle[normExistingTitle]?.any { ds ->
                                        kotlin.math.abs(ds - dtStart) <= 900_000L
                                    } == true
                                    val isRondaTitle = normExistingTitle.startsWith("ronda malam") || normExistingTitle.startsWith("jadwal ronda")
                                    val wibD = wibDateOf(dtStart)
                                    val matchesRondaDate = isRondaTitle && (desiredRondaDates.contains(wibD) || wibD.startsWith("2026-12-"))
                                    val isWkExpired = expired && isWkMeta
                                    val isLegacyDup = isWkMeta && (matchesDesiredTime || matchesRondaDate)
                                    if (isWkExpired || isLegacyDup) {
                                        contentResolver.delete(
                                            CalendarContract.Events.CONTENT_URI,
                                            "${CalendarContract.Events._ID} = ?",
                                            arrayOf(evId.toString())
                                        )
                                    }
                                    continue
                                }
                                val k = m.groupValues.getOrNull(1)?.trim() ?: ""
                                val isPrimaryCal = (evCalId == calId)
                                val desiredObj = desiredByKey[k]
                                if (!isPrimaryCal || expired || k.isEmpty() || !activeKeys.contains(k) || desiredObj == null) {
                                    contentResolver.delete(
                                        CalendarContract.Events.CONTENT_URI,
                                        "${CalendarContract.Events._ID} = ?",
                                        arrayOf(evId.toString())
                                    )
                                    continue
                                }
                                val isDupKey = !seenKeysInCal.add(k)
                                val isRondaKey = k.startsWith("ev_ronda_") || normExistingTitle.startsWith("ronda malam") || normExistingTitle.startsWith("jadwal ronda")
                                val evSigKey = if (isRondaKey) "ronda|${wibDateOf(dtStart)}" else "$normExistingTitle|$dtStart"
                                val isDupSig = normExistingTitle.isNotEmpty() && !seenSigsInCal.add(evSigKey)
                                if (isDupKey || isDupSig) {
                                    contentResolver.delete(
                                        CalendarContract.Events.CONTENT_URI,
                                        "${CalendarContract.Events._ID} = ?",
                                        arrayOf(evId.toString())
                                    )
                                    continue
                                }
                                val wantRem = desiredObj.optInt("reminderMinutes", 60)
                                val remList = ArrayList<Int>()
                                contentResolver.query(
                                    CalendarContract.Reminders.CONTENT_URI,
                                    arrayOf(CalendarContract.Reminders.MINUTES),
                                    "${CalendarContract.Reminders.EVENT_ID} = ?",
                                    arrayOf(evId.toString()),
                                    null
                                )?.use { rc ->
                                    while (rc.moveToNext()) {
                                        remList.add(rc.getInt(0))
                                    }
                                }
                                val reminderMatches = (remList.size == 1 && remList[0] == wantRem)
                                val desiredDesc = (desiredObj.optString("description", "") + "\n[WK_SYNC:$k]").trim()
                                val desiredEnd = desiredObj.optLong("endMs", desiredObj.optLong("startMs", 0L) + 3600_000L)
                                val changed = (
                                    desiredObj.optLong("startMs", 0L) != dtStart ||
                                    desiredEnd != dtEnd ||
                                    desiredObj.optString("title", "") != existingTitle ||
                                    desiredObj.optString("location", "") != existingLoc ||
                                    desiredDesc != desc.trim() ||
                                    !reminderMatches
                                )
                                if (changed) {
                                    contentResolver.delete(
                                        CalendarContract.Events.CONTENT_URI,
                                        "${CalendarContract.Events._ID} = ?",
                                        arrayOf(evId.toString())
                                    )
                                    seenSigsInCal.remove(evSigKey)
                                    seenKeysInCal.remove(k)
                                } else {
                                    existingKeys.add(k)
                                }
                            }
                        }

                        // 3. Insert missing or updated active events chronologically with exact single reminder
                        for (obj in desired) {
                            val key = obj.optString("key", "").trim()
                            if (existingKeys.contains(key)) continue
                            val title = obj.optString("title", "Agenda WargaKITA")
                            val loc = obj.optString("location", "RT 17 Kebonagung")
                            val desc = (obj.optString("description", "") + "\n[WK_SYNC:$key]").trim()
                            val startMs = obj.optLong("startMs", 0L)
                            val endMs = obj.optLong("endMs", startMs + 3600_000L)
                            val evValues = ContentValues().apply {
                                put(CalendarContract.Events.DTSTART, startMs)
                                put(CalendarContract.Events.DTEND, endMs)
                                put(CalendarContract.Events.TITLE, title)
                                put(CalendarContract.Events.EVENT_LOCATION, loc)
                                put(CalendarContract.Events.DESCRIPTION, desc)
                                put(CalendarContract.Events.CALENDAR_ID, calId)
                                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                                put(CalendarContract.Events.HAS_ALARM, 1)
                            }
                            val inserted = contentResolver.insert(CalendarContract.Events.CONTENT_URI, evValues)
                            val eventId = inserted?.lastPathSegment?.toLongOrNull()
                            if (eventId != null) {
                                val remValues = ContentValues().apply {
                                    put(CalendarContract.Reminders.MINUTES, obj.optInt("reminderMinutes", 60))
                                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                                }
                                contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, remValues)
                            }
                        }
                        // Native CalendarContract handles 60-min alerts cleanly; clear fallback alarms to avoid dual notifications
                        EventReminderReceiver.cancelAll(this@MainActivity)
                    } catch (_: Exception) {}
                }
            }.start()
        }

        fun scheduleRondaReminders(rondaJson: String) {
            Thread {
                RondaReminderReceiver.saveAndSchedule(this@MainActivity, rondaJson)
            }.start()
        }

        fun saveAndShareBase64(base64Data: String, fileName: String, mimeType: String) {
            runOnUiThread {
                try {
                    val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                    val savedDir = saveBytesToDeviceStorage(bytes, fileName, mimeType)
                    val outFile = File(cacheDir, fileName)
                    outFile.writeBytes(bytes)
                    val uri = FileProvider.getUriForFile(this@MainActivity, "${BuildConfig.APPLICATION_ID}.fileprovider", outFile)
                    if (savedDir.isNotEmpty()) {
                        Toast.makeText(this@MainActivity, "Tersimpan di $savedDir/$fileName", Toast.LENGTH_SHORT).show()
                    }
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Bagikan $fileName"))
                } catch (_: Exception) {}
            }
        }

        fun saveAndShareMultipleBase64(filesJson: String, mimeType: String) {
            runOnUiThread {
                try {
                    val arr = org.json.JSONArray(filesJson)
                    val uris = ArrayList<android.net.Uri>()
                    var lastDir = ""
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val name = obj.optString("name", "Laporan_${i + 1}.png")
                        val b64 = obj.optString("base64", "")
                        if (b64.isNotEmpty()) {
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            val d = saveBytesToDeviceStorage(bytes, name, mimeType)
                            if (d.isNotEmpty()) lastDir = d
                            val outFile = File(cacheDir, name)
                            outFile.writeBytes(bytes)
                            uris.add(FileProvider.getUriForFile(this@MainActivity, "${BuildConfig.APPLICATION_ID}.fileprovider", outFile))
                        }
                    }
                    if (lastDir.isNotEmpty() && uris.isNotEmpty()) {
                        Toast.makeText(this@MainActivity, "${uris.size} file tersimpan di $lastDir", Toast.LENGTH_SHORT).show()
                    }
                    if (uris.size == 1) {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = mimeType
                            putExtra(Intent.EXTRA_STREAM, uris[0])
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(shareIntent, "Bagikan Laporan WargaKITA"))
                    } else if (uris.size > 1) {
                        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = mimeType
                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(shareIntent, "Bagikan ${uris.size} Halaman Laporan"))
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private val notifHandler = Handler(Looper.getMainLooper())
    private val notifRunnable = object : Runnable {
        override fun run() {
            if (::webView.isInitialized) {
                webView.evaluateJavascript("window.wkCheckPeriodicNotifications && window.wkCheckPeriodicNotifications()", null)
            }
            notifHandler.postDelayed(this, 1800000L)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_update", false)) {
            intent.removeExtra("open_update")
            evalJsSafe("setTimeout(function(){ window.wkCheckUpdateNow && window.wkCheckUpdateNow(); }, 400);")
        }
        if (intent.getBooleanExtra("open_calendar", false)) {
            intent.removeExtra("open_calendar")
            evalJsSafe("setTimeout(function(){ window.wkOpenCalendarSection && window.wkOpenCalendarSection(); }, 400);")
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.evaluateJavascript("window.wkCheckPeriodicNotifications && window.wkCheckPeriodicNotifications()", null)
        }
    }

    override fun onDestroy() {
        notifHandler.removeCallbacks(notifRunnable)
        try { speechRecognizer?.stopListening(); speechRecognizer?.cancel(); speechRecognizer?.destroy(); speechRecognizer = null } catch (_: Exception) {}
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }

    private var lastNightModeMask: Int = -1

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val curNight = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (lastNightModeMask != -1 && curNight != lastNightModeMask && ::webView.isInitialized) {
            webView.evaluateJavascript("window.wkOnDeviceThemeChange && window.wkOnDeviceThemeChange()", null)
        }
        lastNightModeMask = curNight
        if (::webView.isInitialized) {
            ViewCompat.requestApplyInsets(webView)
        }
    }


    /**
     * Installs the origin-restricted message endpoint used by the future WKNative JS adapter.
     * This stage intentionally coexists with AndroidBridge until all HTML call sites migrate.
     */
    private fun installNativeMessageBridge(target: WebView): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            return false
        }
        WebViewCompat.addWebMessageListener(
            target,
            "WKNativeHost",
            setOf("https://appassets.androidplatform.net"),
            object : WebViewCompat.WebMessageListener {
                override fun onPostMessage(
                    view: WebView,
                    message: WebMessageCompat,
                    sourceOrigin: Uri,
                    isMainFrame: Boolean,
                    replyProxy: JavaScriptReplyProxy
                ) {
                    val requestId = try {
                        val raw = message.data ?: throw IllegalArgumentException("Empty message")
                        if (raw.length > 20 * 1024 * 1024) {
                            throw IllegalArgumentException("Message exceeds the 20 MiB limit")
                        }
                        val request = JSONObject(raw)
                        val envelopeKeys = request.keys().asSequence().toSet()
                        if (envelopeKeys != setOf("id", "method", "args")) {
                            throw IllegalArgumentException("Invalid native message envelope")
                        }
                        val id = request.opt("id")
                        if (id !is String || id.isBlank() || id.length > 128) {
                            throw IllegalArgumentException("Invalid request id")
                        }
                        if (!isMainFrame ||
                            sourceOrigin.scheme != "https" ||
                            sourceOrigin.host != "appassets.androidplatform.net" ||
                            (sourceOrigin.port != -1 && sourceOrigin.port != 443)
                        ) {
                            throw SecurityException("Native messages are only accepted from the app main frame")
                        }
                        val method = request.opt("method")
                        if (method !is String || method.length > 80) {
                            throw IllegalArgumentException("Invalid native method")
                        }
                        val args = request.opt("args")
                        if (args !is JSONObject) {
                            throw IllegalArgumentException("Native args must be an object")
                        }
                        val result = dispatchNativeMessage(method, args)
                        JSONObject()
                            .put("id", id)
                            .put("ok", true)
                            .put("result", result ?: JSONObject.NULL)
                            .toString()
                    } catch (error: Exception) {
                        val safeMessage = (error.message ?: "Native request rejected").take(240)
                        val fallbackId = try {
                            val raw = message.data ?: ""
                            val parsedId = JSONObject(raw).opt("id")
                            if (parsedId is String && parsedId.length <= 128) parsedId else ""
                        } catch (_: Exception) { "" }
                        JSONObject()
                            .put("id", fallbackId)
                            .put("ok", false)
                            .put("error", safeMessage)
                            .toString()
                    }
                    replyProxy.postMessage(requestId)
                }
            }
        )
        return true
    }

    private fun dispatchNativeMessage(method: String, args: JSONObject): Any? {
        fun requireKeys(vararg expected: String) {
            val actual = args.keys().asSequence().toSet()
            if (actual != expected.toSet()) {
                throw IllegalArgumentException("Invalid arguments for $method")
            }
        }
        fun string(key: String, maxLength: Int = 4096): String {
            val value = args.opt(key)
            if (value !is String || value.length > maxLength) {
                throw IllegalArgumentException("Invalid $key")
            }
            return value
        }
        fun boolean(key: String): Boolean {
            val value = args.opt(key)
            if (value !is Boolean) throw IllegalArgumentException("Invalid $key")
            return value
        }
        fun long(key: String): Long {
            val value = args.opt(key)
            if (value !is Number || !value.toDouble().isFinite() || value.toDouble() != value.toLong().toDouble()) {
                throw IllegalArgumentException("Invalid $key")
            }
            return value.toLong()
        }
        fun integer(key: String): Int {
            val value = long(key)
            if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) throw IllegalArgumentException("Invalid $key")
            return value.toInt()
        }

        val native = AndroidBridge()
        return when (method) {
            "getBuildEpochMs" -> { requireKeys(); native.getBuildEpochMs() }
            "getVersionCode" -> { requireKeys(); native.getVersionCode() }
            "downloadAndInstallApk" -> {
                requireKeys("apkUrl", "versionLabel")
                native.downloadAndInstallApk(string("apkUrl", 2048), string("versionLabel", 80))
            }
            "openDirectCamera" -> { requireKeys(); native.openDirectCamera() }
            "openGoogleDrivePicker" -> { requireKeys(); native.openGoogleDrivePicker() }
            "fetchGoogleDriveLink" -> {
                requireKeys("rawUrl")
                native.fetchGoogleDriveLink(string("rawUrl", 2048))
            }
            "startVoiceInput" -> { requireKeys(); native.startVoiceInput() }
            "stopVoiceInput" -> { requireKeys(); native.stopVoiceInput(); null }
            "speakJavanese" -> { requireKeys("text"); native.speakJavanese(string("text", 12000)); null }
            "stopSpeak" -> { requireKeys(); native.stopSpeak(); null }
            "getDevicePaletteJson" -> { requireKeys(); native.getDevicePaletteJson() }
            "setSystemBarAppearance" -> {
                requireKeys("isDark"); native.setSystemBarAppearance(boolean("isDark")); null
            }
            "setCanHandleBack" -> {
                requireKeys("canHandle"); native.setCanHandleBack(boolean("canHandle")); null
            }
            "pickContact" -> {
                requireKeys("targetKey"); native.pickContact(string("targetKey", 120))
            }
            "showLiveUpdateNotification" -> {
                requireKeys("key", "title", "subtitle", "progress", "badgeText")
                native.showLiveUpdateNotification(
                    string("key", 120), string("title", 180), string("subtitle", 300),
                    integer("progress").coerceIn(0, 100), string("badgeText", 40)
                )
                null
            }
            "setMaxScreenBrightness" -> {
                requireKeys("enable"); native.setMaxScreenBrightness(boolean("enable")); null
            }
            "isDeviceDarkMode" -> { requireKeys(); native.isDeviceDarkMode() }
            "showNotification" -> {
                requireKeys("title", "body")
                native.showNotification(string("title", 180), string("body", 1000)); null
            }
            "addCalendarEvent" -> {
                requireKeys("title", "location", "description", "startMillis", "endMillis")
                native.addCalendarEvent(
                    string("title", 180), string("location", 300), string("description", 2000),
                    long("startMillis"), long("endMillis")
                )
            }
            "syncWargaKITAEvents" -> {
                requireKeys("eventsJson"); native.syncWargaKITAEvents(string("eventsJson", 2 * 1024 * 1024)); null
            }
            "scheduleRondaReminders" -> {
                requireKeys("rondaJson"); native.scheduleRondaReminders(string("rondaJson", 1024 * 1024)); null
            }
            "saveAndShareBase64" -> {
                requireKeys("base64Data", "fileName", "mimeType")
                native.saveAndShareBase64(
                    string("base64Data", 16 * 1024 * 1024),
                    string("fileName", 180), string("mimeType", 120)
                )
                null
            }
            "saveAndShareMultipleBase64" -> {
                requireKeys("filesJson", "mimeType")
                native.saveAndShareMultipleBase64(
                    string("filesJson", 16 * 1024 * 1024), string("mimeType", 120)
                )
                null
            }
            else -> throw SecurityException("Native method is not allowlisted")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        lastNightModeMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        try { createNotificationChannel() } catch (_: Exception) {}
        try { RondaReminderReceiver.ensureLiveChannel(this) } catch (_: Exception) {}
        try {
            tts = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val res = tts?.setLanguage(Locale("id", "ID"))
                    ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                }
            }
        } catch (_: Exception) {}
        try { UpdateCheckReceiver.schedulePeriodicCheck(this) } catch (_: Exception) {}

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowContentAccess = false
            settings.allowFileAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = false
            settings.databaseEnabled = false
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest
                ): android.webkit.WebResourceResponse? {
                    val uri = request.url
                    val isPackagedAppOrigin =
                        uri.scheme.equals("https", ignoreCase = true) &&
                        uri.host.equals("appassets.androidplatform.net", ignoreCase = true) &&
                        (uri.port == -1 || uri.port == 443) &&
                        uri.encodedUserInfo == null &&
                        (uri.path ?: "").startsWith("/assets/")
                    // shouldOverrideUrlLoading is not guaranteed for POST navigations.
                    if (request.isForMainFrame && !isPackagedAppOrigin) {
                        return android.webkit.WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            403,
                            "Blocked",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    return assetLoader.shouldInterceptRequest(uri)
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return true
                    val url = uri.toString()
                    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: ""
                    val isPackagedAppOrigin =
                        scheme == "https" &&
                        uri.host.equals("appassets.androidplatform.net", ignoreCase = true) &&
                        (uri.port == -1 || uri.port == 443) &&
                        uri.encodedUserInfo == null &&
                        (uri.path ?: "").startsWith("/assets/")

                    // Only packaged app assets may navigate inside this WebView. Block remote frames.
                    if (isPackagedAppOrigin) return false
                    if (request.isForMainFrame.not()) return true

                    if (request.hasGesture() && url.lowercase(Locale.ROOT).contains(".apk") && isAllowedApkUrl(url)) {
                        AndroidBridge().downloadAndInstallApk(url, "")
                        return true
                    }

                    if (scheme == "intent") {
                        if (!request.hasGesture()) return true
                        return try {
                            val parsedIntent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                            parsedIntent.component = null
                            parsedIntent.selector = null
                            parsedIntent.addCategory(Intent.CATEGORY_BROWSABLE)
                            val dataScheme = parsedIntent.data?.scheme?.lowercase(Locale.ROOT) ?: ""
                            if (dataScheme !in setOf("http", "https", "tel", "mailto", "whatsapp", "sms")) {
                                return true
                            }
                            startActivity(parsedIntent)
                            true
                        } catch (_: Exception) {
                            true
                        }
                    }

                    if (scheme in setOf("tel", "whatsapp", "mailto", "sms")) {
                        if (!request.hasGesture()) return true
                        return try {
                            startActivity(Intent(if (scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, uri))
                            true
                        } catch (_: Exception) {
                            true
                        }
                    }

                    if (scheme == "https") {
                        if (!request.hasGesture()) return true
                        return try {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                            true
                        } catch (_: Exception) {
                            true
                        }
                    }

                    // Unknown schemes and malformed destinations are denied by default.
                    return true
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pushInsetsToJs()
                    evalJsSafe("window.wkSyncBackState && window.wkSyncBackState();")
                    if (intent?.getBooleanExtra("open_update", false) == true) {
                        intent?.removeExtra("open_update")
                        evalJsSafe("setTimeout(function(){ window.wkCheckUpdateNow && window.wkCheckUpdateNow(); }, 950);")
                    }
                    if (intent?.getBooleanExtra("open_calendar", false) == true) {
                        intent?.removeExtra("open_calendar")
                        evalJsSafe("setTimeout(function(){ window.wkOpenCalendarSection && window.wkOpenCalendarSection(); }, 950);")
                    }
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    runOnUiThread {
                        try {
                            if (request == null) return@runOnUiThread
                            val origin = request.origin?.toString() ?: ""
                            val allowedResources = request.resources.filter {
                                it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                                it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
                            }
                            if (origin == "https://appassets.androidplatform.net" &&
                                allowedResources.isNotEmpty() &&
                                allowedResources.size == request.resources.size
                            ) {
                                request.grant(allowedResources.toTypedArray())
                            } else {
                                request.deny()
                            }
                        } catch (_: Exception) {}
                    }
                }
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = filePathCallback
                    if (fileChooserParams?.isCaptureEnabled == true) {
                        if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            launchDirectCamera()
                        } else {
                            cameraPermLauncher.launch(Manifest.permission.CAMERA)
                        }
                        return true
                    }
                    val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                    }
                    return try {
                        galleryLauncher.launch(intent)
                        true
                    } catch (e: Exception) {
                        this@MainActivity.filePathCallback = null
                        false
                    }
                }
            }
        }
        setContentView(webView)
        if (!installNativeMessageBridge(webView)) {
            Toast.makeText(this, "Komponen WebView Android belum mendukung kanal komunikasi aman. Perbarui Android System WebView lalu coba lagi.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        ViewCompat.setOnApplyWindowInsetsListener(webView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val density = resources.displayMetrics.density.coerceAtLeast(1f)
            lastInsetsCss[0] = kotlin.math.round((bars.top / density) * 100.0) / 100.0
            lastInsetsCss[1] = kotlin.math.round((bars.bottom / density) * 100.0) / 100.0
            lastInsetsCss[2] = kotlin.math.round((bars.left / density) * 100.0) / 100.0
            lastInsetsCss[3] = kotlin.math.round((bars.right / density) * 100.0) / 100.0
            lastInsetsCss[4] = kotlin.math.round((maxOf(0, ime.bottom - bars.bottom) / density) * 100.0) / 100.0
            pushInsetsToJs()
            insets
        }
        ViewCompat.requestApplyInsets(webView)

        webView.loadUrl("https://appassets.androidplatform.net/assets/wargakita.html")
        try { requestInitialPermissions() } catch (_: Exception) {}
        notifHandler.postDelayed(notifRunnable, 15000L)
        onBackPressedDispatcher.addCallback(this, backCallback)
    }
}
