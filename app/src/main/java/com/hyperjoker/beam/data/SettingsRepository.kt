package com.hyperjoker.beam.data

import android.content.Context
import android.os.Build
import com.hyperjoker.beam.server.BeamHttpServer

enum class StorageLocation(val key: String) {
    /** Pictures/Beam, Movies/Beam and Download/Beam. Uses MediaStore on Android 10+. */
    PUBLIC("public"),

    /** App-only folder. It needs no storage permission on any Android version. */
    APP("app");

    companion object {
        fun fromKey(key: String?): StorageLocation? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Small settings store: server port, save location, optional send PIN,
 * pinned photo frame, last server error and the remembered Wi-Fi name.
 */
class SettingsRepository(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var port: Int
        get() = prefs.getInt(KEY_PORT, BeamHttpServer.DEFAULT_PORT).coerceIn(MIN_PORT, MAX_PORT)
        set(value) {
            prefs.edit().putInt(KEY_PORT, value.coerceIn(MIN_PORT, MAX_PORT)).apply()
        }

    var storageLocation: StorageLocation
        get() = StorageLocation.fromKey(prefs.getString(KEY_STORAGE, null)) ?: defaultLocation()
        set(value) {
            prefs.edit().putString(KEY_STORAGE, value.key).apply()
        }

    /** True when the phone must enter the 4-digit PIN before sending. Default off. */
    var pinEnabled: Boolean
        get() = prefs.getBoolean(KEY_PIN_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_PIN_ENABLED, value).apply()
        }

    /** The 4-digit PIN text. Only used when [pinEnabled] is true and length is 4. */
    var pin: String
        get() = prefs.getString(KEY_PIN, "").orEmpty()
        set(value) {
            val clean = value.filter { it.isDigit() }.take(4)
            prefs.edit().putString(KEY_PIN, clean).apply()
        }

    /** The file id shown in the pinned photo frame, or null. */
    var pinnedFrameId: String?
        get() = prefs.getString(KEY_PINNED_FRAME, null)
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_PINNED_FRAME).apply()
            } else {
                prefs.edit().putString(KEY_PINNED_FRAME, value).apply()
            }
        }

    /** Last server error, shown in Settings so the owner can report it. */
    var lastError: String?
        get() = prefs.getString(KEY_LAST_ERROR, null)
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_LAST_ERROR).apply()
            } else {
                prefs.edit().putString(KEY_LAST_ERROR, value).apply()
            }
        }

    /** SSID of the network the owner joined once. Joined again in receive mode. */
    var rememberedSsid: String?
        get() = prefs.getString(KEY_REMEMBERED_SSID, null)
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_REMEMBERED_SSID).apply()
            } else {
                prefs.edit().putString(KEY_REMEMBERED_SSID, value).apply()
            }
        }

    /** True after the one-time "allow" warning before the first Wi-Fi join was shown. */
    var joinNoticeShown: Boolean
        get() = prefs.getBoolean(KEY_JOIN_NOTICE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_JOIN_NOTICE, value).apply()
        }

    /** The screen should open in receive mode after the owner used it once. */
    var receiveModeOnLaunch: Boolean
        get() = prefs.getBoolean(KEY_RECEIVE_ON_LAUNCH, false)
        set(value) {
            prefs.edit().putBoolean(KEY_RECEIVE_ON_LAUNCH, value).apply()
        }

    private fun defaultLocation(): StorageLocation =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) StorageLocation.PUBLIC else StorageLocation.APP

    companion object {
        private const val PREFS_NAME = "beam_settings"
        private const val KEY_PORT = "port"
        private const val KEY_STORAGE = "storage_location"
        private const val KEY_PIN_ENABLED = "pin_enabled"
        private const val KEY_PIN = "pin_value"
        private const val KEY_PINNED_FRAME = "pinned_frame_id"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_REMEMBERED_SSID = "remembered_ssid"
        private const val KEY_RECEIVE_ON_LAUNCH = "receive_on_launch"
        private const val KEY_JOIN_NOTICE = "join_notice_shown"
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535
    }
}
