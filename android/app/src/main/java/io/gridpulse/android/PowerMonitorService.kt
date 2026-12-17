package io.gridpulse.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps listening for charger and Wi-Fi changes. Since Android 8 an app can only receive charger
 * connect/disconnect broadcasts while it is running, so monitoring needs a foreground service with a
 * small permanent notification.
 */
class PowerMonitorService : Service() {

    private lateinit var prefs: Prefs
    private lateinit var detector: OutageDetector
    private val handler = Handler(Looper.getMainLooper())
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            detector.demoMode = prefs.demoMode
            when (intent.action) {
                Intent.ACTION_POWER_DISCONNECTED -> detector.onPowerDisconnected()
                Intent.ACTION_POWER_CONNECTED -> detector.onPowerConnected()
            }
        }
    }

    private val listener = object : OutageDetector.Listener {
        override fun onPowerLost(at: Long, confidence: OutageDetector.Confidence) {
            prefs.lossReported = true
            prefs.log("${EventReporter.time(at)}  Power cut detected (${confidence.name.lowercase()} confidence)")
            EventReporter.report(this@PowerMonitorService, EventReporter.TYPE_POWER_LOST, at, confidence.name)
            updateNotification()
        }

        override fun onPowerRestored(at: Long) {
            prefs.lossReported = false
            prefs.log("${EventReporter.time(at)}  Power is back")
            EventReporter.report(this@PowerMonitorService, EventReporter.TYPE_POWER_RESTORED, at)
            updateNotification()
        }

        override fun onUnplugIgnored(at: Long) {
            prefs.log("${EventReporter.time(at)}  Unplugged, but Wi-Fi stayed up. Not a power cut")
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        detector = OutageDetector(
            clock = System::currentTimeMillis,
            scheduler = { delayMs, action ->
                val runnable = Runnable(action)
                handler.postDelayed(runnable, delayMs)
                OutageDetector.Cancellable { handler.removeCallbacks(runnable) }
            },
            listener = listener,
            initiallyLossReported = prefs.lossReported,
        )
        detector.demoMode = prefs.demoMode
        createChannel(this)
        startInForeground()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        // System broadcasts, so the receiver does not need to be exported.
        ContextCompat.registerReceiver(this, powerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        watchWifi()

        // If the app restarted mid-outage and the phone is charging again, the power came back meanwhile.
        if (prefs.lossReported && isCharging()) {
            detector.onPowerConnected()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.monitoring = false
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterReceiver(powerReceiver)
        networkCallback?.let { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun watchWifi() {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = detector.onWifiAvailable()
            override fun onLost(network: Network) = detector.onWifiLost()
        }
        connectivity.registerNetworkCallback(request, callback)
        networkCallback = callback
    }

    private fun isCharging(): Boolean {
        val battery = getSystemService(BatteryManager::class.java)
        return battery.isCharging
    }

    private fun startInForeground() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (prefs.lossReported) getString(R.string.notification_outage) else getString(R.string.notification_watching)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pulse)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "monitoring"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "io.gridpulse.android.STOP"

        fun start(context: Context) {
            Prefs(context).monitoring = true
            ContextCompat.startForegroundService(context, Intent(context, PowerMonitorService::class.java))
            EventReporter.scheduleHeartbeats(context)
        }

        fun stop(context: Context) {
            Prefs(context).monitoring = false
            context.stopService(Intent(context, PowerMonitorService::class.java))
            EventReporter.cancelHeartbeats(context)
        }

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
