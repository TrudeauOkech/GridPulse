package io.gridpulse.android

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/** Small settings store. Everything here stays on the phone except the anonymous device id and cell. */
class Prefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("gridpulse", Context.MODE_PRIVATE)

    /** Random id created once per install. Not linked to the phone number, IMEI or account. */
    val deviceId: String
        get() = prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE_ID, it).apply()
        }

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, null) ?: BuildConfig.DEFAULT_SERVER_URL
        set(value) = prefs.edit().putString(KEY_SERVER_URL, value.trim().trimEnd('/')).apply()

    var cell: String?
        get() = prefs.getString(KEY_CELL, null)
        set(value) = prefs.edit().putString(KEY_CELL, value).apply()

    var monitoring: Boolean
        get() = prefs.getBoolean(KEY_MONITORING, false)
        set(value) = prefs.edit().putBoolean(KEY_MONITORING, value).apply()

    /** In demo mode an unplug counts as an outage straight away, because the venue Wi-Fi will not go down. */
    var demoMode: Boolean
        get() = prefs.getBoolean(KEY_DEMO, false)
        set(value) = prefs.edit().putBoolean(KEY_DEMO, value).apply()

    /** True while we have told the server this phone has no power and not yet sent the restore. */
    var lossReported: Boolean
        get() = prefs.getBoolean(KEY_LOSS_REPORTED, false)
        set(value) = prefs.edit().putBoolean(KEY_LOSS_REPORTED, value).apply()

    val activity: List<String>
        get() = prefs.getString(KEY_ACTIVITY, "")!!.split('\n').filter { it.isNotBlank() }

    fun log(line: String) {
        val updated = (listOf(line) + activity).take(MAX_ACTIVITY)
        prefs.edit().putString(KEY_ACTIVITY, updated.joinToString("\n")).apply()
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_SERVER_URL = "server_url"
        const val KEY_CELL = "cell"
        const val KEY_MONITORING = "monitoring"
        const val KEY_DEMO = "demo_mode"
        const val KEY_LOSS_REPORTED = "loss_reported"
        const val KEY_ACTIVITY = "activity"
        const val MAX_ACTIVITY = 15
    }
}
