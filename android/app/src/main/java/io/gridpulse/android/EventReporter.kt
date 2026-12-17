package io.gridpulse.android

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Queues events for upload. During a power cut the home Wi-Fi is gone, so every event goes through
 * WorkManager with a network constraint: it is sent as soon as mobile data (or Wi-Fi) is available, and
 * retried with backoff if the server is unreachable. The event id is fixed when the event is created, so
 * retries never create duplicates on the server.
 */
object EventReporter {

    const val TYPE_HEARTBEAT = "HEARTBEAT"
    const val TYPE_POWER_LOST = "POWER_LOST"
    const val TYPE_POWER_RESTORED = "POWER_RESTORED"

    private const val HEARTBEAT_WORK = "gridpulse-heartbeat"

    fun report(context: Context, type: String, occurredAt: Long, confidence: String? = null) {
        val prefs = Prefs(context)
        val cell = prefs.cell
        if (cell == null) {
            prefs.log("${time(occurredAt)}  Not sent: open the app once to set your area")
            return
        }
        val event = JSONObject()
            .put("eventId", UUID.randomUUID().toString())
            .put("deviceId", prefs.deviceId)
            .put("type", type)
            .put("cell", cell)
            .put("confidence", confidence ?: JSONObject.NULL)
            .put("occurredAt", Instant.ofEpochMilli(occurredAt).toString())

        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_EVENT to event.toString()))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag("gridpulse-upload")
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    fun scheduleHeartbeats(context: Context) {
        val request = PeriodicWorkRequestBuilder<HeartbeatWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(HEARTBEAT_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancelHeartbeats(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(HEARTBEAT_WORK)
    }

    fun time(millis: Long): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))

    class UploadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

        override fun doWork(): Result {
            val event = inputData.getString(KEY_EVENT) ?: return Result.failure()
            val prefs = Prefs(applicationContext)
            val type = JSONObject(event).optString("type")
            return try {
                val status = post(prefs.serverUrl, event)
                when {
                    status in 200..299 -> {
                        if (type != TYPE_HEARTBEAT) prefs.log("${time(System.currentTimeMillis())}  Sent ${label(type)}")
                        Result.success()
                    }
                    // Rate limited: the event is fine, the server just wants it later. Keep it queued.
                    status == 429 -> Result.retry()
                    status in 400..499 -> {
                        prefs.log("${time(System.currentTimeMillis())}  Server rejected ${label(type)} ($status)")
                        Result.failure()
                    }
                    else -> Result.retry()
                }
            } catch (e: IOException) {
                if (runAttemptCount == 0 && type != TYPE_HEARTBEAT) {
                    prefs.log("${time(System.currentTimeMillis())}  Server unreachable, will retry")
                }
                Result.retry()
            }
        }

        private fun post(serverUrl: String, event: String): Int {
            val body = JSONObject().put("events", JSONArray().put(JSONObject(event))).toString()
            val connection = URL("$serverUrl/v1/events").openConnection() as HttpURLConnection
            return try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
                connection.responseCode
            } finally {
                connection.disconnect()
            }
        }

        private fun label(type: String) = when (type) {
            TYPE_POWER_LOST -> "power cut report"
            TYPE_POWER_RESTORED -> "power back report"
            else -> "check-in"
        }

        companion object {
            const val KEY_EVENT = "event"
        }
    }

    class HeartbeatWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result {
            val prefs = Prefs(applicationContext)
            if (prefs.monitoring && prefs.cell != null) {
                report(applicationContext, TYPE_HEARTBEAT, System.currentTimeMillis())
            }
            return Result.success()
        }
    }
}
