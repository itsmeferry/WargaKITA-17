package id.kebonagung.rt17.wargakita

import org.json.JSONObject

/**
 * Validates the untrusted JavaScript-to-native message envelope before dispatch.
 * The allowlist is deliberately duplicated at the protocol boundary and dispatcher.
 */
internal object NativeMessageProtocol {
    const val MAX_MESSAGE_CHARS = 20 * 1024 * 1024

    private val allowedMethods = setOf(
        "getBuildEpochMs",
        "getVersionCode",
        "downloadAndInstallApk",
        "openDirectCamera",
        "openGoogleDrivePicker",
        "fetchGoogleDriveLink",
        "startVoiceInput",
        "stopVoiceInput",
        "speakJavanese",
        "stopSpeak",
        "getDevicePaletteJson",
        "setSystemBarAppearance",
        "setCanHandleBack",
        "pickContact",
        "showLiveUpdateNotification",
        "setMaxScreenBrightness",
        "isDeviceDarkMode",
        "showNotification",
        "addCalendarEvent",
        "syncWargaKITAEvents",
        "scheduleRondaReminders",
        "saveAndShareBase64",
        "saveAndShareMultipleBase64"
    )

    data class Request(
        val id: String,
        val method: String,
        val args: JSONObject
    )

    fun parse(raw: String, sourceOrigin: String, isMainFrame: Boolean): Request {
        if (raw.length > MAX_MESSAGE_CHARS) {
            throw IllegalArgumentException("Message exceeds the 20 MiB limit")
        }
        if (!WebViewSecurityPolicy.isAllowedNativeMessageOrigin(sourceOrigin, isMainFrame)) {
            throw SecurityException("Native messages are only accepted from the app main frame")
        }

        val request = try {
            JSONObject(raw)
        } catch (_: Exception) {
            throw IllegalArgumentException("Malformed native message envelope")
        }
        val keys = request.keys().asSequence().toSet()
        if (keys != setOf("id", "method", "args")) {
            throw IllegalArgumentException("Invalid native message envelope")
        }

        val id = request.opt("id")
        if (id !is String || id.isBlank() || id.length > 128) {
            throw IllegalArgumentException("Invalid request id")
        }

        val method = request.opt("method")
        if (method !is String || method.isBlank() || method.length > 80 || method !in allowedMethods) {
            throw SecurityException("Native method is not allowlisted")
        }

        val args = request.opt("args")
        if (args !is JSONObject) {
            throw IllegalArgumentException("Native args must be an object")
        }

        return Request(id, method, args)
    }
}
