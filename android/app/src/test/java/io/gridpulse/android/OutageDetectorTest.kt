package io.gridpulse.android

import io.gridpulse.android.OutageDetector.Confidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OutageDetectorTest {

    private var now = 1_000_000L
    private val scheduled = mutableListOf<Pair<Long, () -> Unit>>()
    private val events = mutableListOf<String>()

    private val listener = object : OutageDetector.Listener {
        override fun onPowerLost(at: Long, confidence: Confidence) {
            events += "lost:$confidence@$at"
        }

        override fun onPowerRestored(at: Long) {
            events += "restored@$at"
        }

        override fun onUnplugIgnored(at: Long) {
            events += "ignored@$at"
        }
    }

    private lateinit var detector: OutageDetector

    @Before
    fun setUp() {
        detector = newDetector()
    }

    private fun newDetector(lossReported: Boolean = false) = OutageDetector(
        clock = { now },
        scheduler = { delay, action ->
            val entry = (now + delay) to action
            scheduled += entry
            OutageDetector.Cancellable { scheduled.remove(entry) }
        },
        listener = listener,
        initiallyLossReported = lossReported,
    )

    private fun advance(ms: Long) {
        now += ms
        val due = scheduled.filter { it.first <= now }
        scheduled.removeAll(due)
        due.forEach { it.second() }
    }

    @Test
    fun unplugFollowedByWifiLossIsHighConfidenceOutage() {
        detector.onWifiAvailable()
        detector.onPowerDisconnected()
        advance(4_000)
        detector.onWifiLost()

        assertEquals(listOf("lost:HIGH@1000000"), events)
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun unplugWithWifiStillUpIsIgnored() {
        detector.onWifiAvailable()
        detector.onPowerDisconnected()
        advance(46_000)

        assertEquals(listOf("ignored@1000000"), events)
        assertEquals(false, detector.isLossReported)
    }

    @Test
    fun wifiLossAfterTheWindowDoesNotCount() {
        detector.onWifiAvailable()
        detector.onPowerDisconnected()
        advance(46_000)
        detector.onWifiLost()

        assertEquals(listOf("ignored@1000000"), events)
    }

    @Test
    fun replugInsideTheWindowCancelsEverything() {
        detector.onWifiAvailable()
        detector.onPowerDisconnected()
        advance(10_000)
        detector.onPowerConnected()
        advance(60_000)

        assertTrue(events.isEmpty())
    }

    @Test
    fun wifiDroppingJustBeforeTheUnplugEventStillCounts() {
        detector.onWifiAvailable()
        detector.onWifiLost()
        advance(3_000)
        detector.onPowerDisconnected()

        assertEquals(listOf("lost:HIGH@1003000"), events)
    }

    @Test
    fun unplugWithoutWifiIsLowConfidence() {
        detector.onPowerDisconnected()

        assertEquals(listOf("lost:LOW@1000000"), events)
    }

    @Test
    fun demoModeReportsImmediately() {
        detector.demoMode = true
        detector.onWifiAvailable()
        detector.onPowerDisconnected()

        assertEquals(listOf("lost:HIGH@1000000"), events)
    }

    @Test
    fun restoreIsSentOnlyAfterAReportedLoss() {
        detector.onPowerConnected()
        assertTrue(events.isEmpty())

        detector.onPowerDisconnected()
        advance(60_000)
        detector.onPowerConnected()

        assertEquals(listOf("lost:LOW@1000000", "restored@1060000"), events)
    }

    @Test
    fun secondUnplugDuringAnOutageIsNotReportedTwice() {
        detector.onPowerDisconnected()
        detector.onPowerDisconnected()

        assertEquals(1, events.size)
    }

    @Test
    fun rememberedLossIsRestoredAfterAppRestart() {
        val restarted = newDetector(lossReported = true)
        restarted.onPowerConnected()

        assertEquals(listOf("restored@1000000"), events)
    }

    @Test
    fun losingOneOfTwoWifiNetworksIsNotAPowerCut() {
        detector.onWifiAvailable()
        detector.onWifiAvailable()
        detector.onPowerDisconnected()
        detector.onWifiLost()
        advance(46_000)

        assertEquals(listOf("ignored@1000000"), events)
    }
}
