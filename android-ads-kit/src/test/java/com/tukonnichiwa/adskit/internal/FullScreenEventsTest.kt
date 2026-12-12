package com.tukonnichiwa.adskit.internal

import com.google.android.libraries.ads.mobile.sdk.common.AdValue
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.PrecisionType
import com.tukonnichiwa.adskit.AdFormat
import com.tukonnichiwa.adskit.AdLoadFailure
import com.tukonnichiwa.adskit.AdRevenueEvent
import com.tukonnichiwa.adskit.AdRevenuePrecision
import com.tukonnichiwa.adskit.FullScreenAdEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullScreenEventsTest {
    private val coordinator = FullScreenAdCoordinator { 0L }
    private val posted = ArrayList<() -> Unit>()
    private val events = ArrayList<FullScreenAdEvent>()
    private val paid = ArrayList<AdRevenueEvent>()
    private var finishedCount = 0

    private fun create(format: AdFormat = AdFormat.INTERSTITIAL) = FullScreenEvents(
        format,
        coordinator.acquire(format)!!,
        listener = { events += it },
        paidListener = { paid += it },
        postToMain = { posted += it },
        onFinished = { finishedCount++ }
    )

    private fun drainMainQueue() { posted.toList().also { posted.clear() }.forEach { it() } }

    @Test
    fun sdkCallbacksAreDeliveredOnlyAfterHoppingToMain() {
        val callback = create()

        callback.onAdShowedFullScreenContent()
        callback.onAdPaid(AdValue(PrecisionType.PRECISE, 900L, "USD"))
        assertTrue(events.isEmpty())
        assertTrue(paid.isEmpty())

        drainMainQueue()
        assertEquals(listOf(FullScreenAdEvent.Shown(AdFormat.INTERSTITIAL)), events)
        assertEquals(listOf(AdRevenueEvent(AdFormat.INTERSTITIAL, 900L, "USD", AdRevenuePrecision.PRECISE)), paid)
        assertTrue(coordinator.isVisible)
    }

    @Test
    fun dismissReleasesLeaseAndFinishesOnce() {
        val callback = create(AdFormat.APP_OPEN)

        callback.onAdDismissedFullScreenContent()
        callback.onAdDismissedFullScreenContent()
        drainMainQueue()
        callback.finish()

        assertEquals(1, finishedCount)
        assertFalse(coordinator.isActive)
        assertEquals(2, events.count { it == FullScreenAdEvent.Dismissed(AdFormat.APP_OPEN) })
    }

    @Test
    fun showFailureIsMappedAndReleasesLease() {
        val callback = create(AdFormat.REWARDED)

        callback.onAdFailedToShowFullScreenContent(
            FullScreenContentError(FullScreenContentError.ErrorCode.APP_NOT_FOREGROUND, "background", null)
        )
        drainMainQueue()

        val code = FullScreenContentError.ErrorCode.APP_NOT_FOREGROUND.value
        assertEquals(
            listOf(FullScreenAdEvent.Failed(AdFormat.REWARDED, AdLoadFailure(code, SDK_ERROR_DOMAIN, "background"))),
            events
        )
        assertEquals(1, finishedCount)
        assertFalse(coordinator.isActive)
    }

    @Test
    fun finishBeforeAnySdkCallbackReleasesLeaseForTheNextAd() {
        create().finish()

        assertEquals(1, finishedCount)
        assertTrue(coordinator.acquire(AdFormat.REWARDED) != null)
    }

    @Test
    fun clickAndImpressionAreForwarded() {
        val callback = create()
        callback.onAdClicked()
        callback.onAdImpression()
        drainMainQueue()

        assertEquals(
            listOf(FullScreenAdEvent.Clicked(AdFormat.INTERSTITIAL), FullScreenAdEvent.Impression(AdFormat.INTERSTITIAL)),
            events
        )
    }
}
