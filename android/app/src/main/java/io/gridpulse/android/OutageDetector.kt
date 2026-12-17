package io.gridpulse.android

/**
 * Decides, on the phone, whether a charger being unplugged means the power went out.
 *
 * A home router has no battery. When mains power fails, the phone stops charging and its Wi-Fi network
 * disappears within seconds. When someone just pulls the cable, Wi-Fi stays up. So:
 *
 *  - unplugged, then Wi-Fi lost within [confirmWindowMs]: power cut, high confidence
 *  - unplugged, Wi-Fi stays up: ignored, someone unplugged it
 *  - unplugged while not on Wi-Fi: reported with low confidence, there is no second signal
 *  - plugged back in after a reported loss: power restored
 *
 * This class is plain Kotlin with an injected clock and scheduler so it can be unit tested off-device.
 * Callers may invoke it from different threads, so every entry point is synchronized.
 */
class OutageDetector(
    private val clock: () -> Long,
    private val scheduler: Scheduler,
    private val listener: Listener,
    initiallyLossReported: Boolean = false,
    private val confirmWindowMs: Long = 45_000,
    private val lookbackMs: Long = 10_000,
) {

    enum class Confidence { HIGH, LOW }

    interface Listener {
        fun onPowerLost(at: Long, confidence: Confidence)
        fun onPowerRestored(at: Long)
        fun onUnplugIgnored(at: Long) {}
    }

    fun interface Cancellable {
        fun cancel()
    }

    fun interface Scheduler {
        fun schedule(delayMs: Long, action: () -> Unit): Cancellable
    }

    private class Pending(val unpluggedAt: Long, val timeout: Cancellable)

    @get:Synchronized
    @set:Synchronized
    var demoMode: Boolean = false

    private var wifiNetworks = 0
    private var lastWifiLostAt: Long? = null
    private var pending: Pending? = null
    private var lossReported = initiallyLossReported

    @get:Synchronized
    val isLossReported: Boolean
        get() = lossReported

    @Synchronized
    fun onWifiAvailable() {
        wifiNetworks++
    }

    @Synchronized
    fun onWifiLost() {
        val now = clock()
        wifiNetworks = (wifiNetworks - 1).coerceAtLeast(0)
        if (wifiNetworks > 0) return
        lastWifiLostAt = now
        val waiting = pending ?: return
        waiting.timeout.cancel()
        pending = null
        reportLoss(waiting.unpluggedAt, Confidence.HIGH)
    }

    @Synchronized
    fun onPowerDisconnected() {
        val now = clock()
        if (lossReported || pending != null) return
        val wifiJustDropped = lastWifiLostAt?.let { now - it <= lookbackMs } == true
        when {
            demoMode -> reportLoss(now, Confidence.HIGH)
            wifiJustDropped -> reportLoss(now, Confidence.HIGH)
            wifiNetworks > 0 -> {
                val timeout = scheduler.schedule(confirmWindowMs) { onConfirmWindowExpired() }
                pending = Pending(now, timeout)
            }
            else -> reportLoss(now, Confidence.LOW)
        }
    }

    @Synchronized
    fun onPowerConnected() {
        val now = clock()
        pending?.timeout?.cancel()
        pending = null
        if (lossReported) {
            lossReported = false
            listener.onPowerRestored(now)
        }
    }

    @Synchronized
    private fun onConfirmWindowExpired() {
        val waiting = pending ?: return
        pending = null
        listener.onUnplugIgnored(waiting.unpluggedAt)
    }

    private fun reportLoss(at: Long, confidence: Confidence) {
        lossReported = true
        listener.onPowerLost(at, confidence)
    }
}
