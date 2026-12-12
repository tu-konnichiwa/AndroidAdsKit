package com.tukonnichiwa.adskit.internal

import com.google.android.libraries.ads.mobile.sdk.appopen.AppOpenAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdValue
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAdEventCallback
import com.tukonnichiwa.adskit.AdFormat
import com.tukonnichiwa.adskit.FullScreenAdEvent
import com.tukonnichiwa.adskit.FullScreenAdEventListener
import com.tukonnichiwa.adskit.PaidEventListener

/**
 * One SDK event callback shared by interstitial, rewarded and app-open ads. Hops every SDK event
 * (delivered on a background thread) to main, then translates it into [FullScreenAdEvent].
 * [onFinished] runs once on main after dismissal or a show failure. [postToMain] is injectable for tests.
 */
internal class FullScreenEvents(
    private val format: AdFormat,
    private val lease: FullScreenAdCoordinator.Lease,
    private val listener: FullScreenAdEventListener?,
    private val paidListener: PaidEventListener?,
    private val postToMain: (() -> Unit) -> Unit = ::runOnMain,
    private val onFinished: () -> Unit
) : InterstitialAdEventCallback, RewardedAdEventCallback, AppOpenAdEventCallback {
    private var finished = false

    override fun onAdShowedFullScreenContent() = postToMain {
        lease.markVisible(); listener?.onEvent(FullScreenAdEvent.Shown(format))
    }

    override fun onAdDismissedFullScreenContent() = postToMain {
        listener?.onEvent(FullScreenAdEvent.Dismissed(format)); finish()
    }

    override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) = postToMain {
        listener?.onEvent(FullScreenAdEvent.Failed(format, fullScreenContentError.toAdLoadFailure())); finish()
    }

    override fun onAdClicked() = postToMain { listener?.onEvent(FullScreenAdEvent.Clicked(format)) }

    override fun onAdImpression() = postToMain { listener?.onEvent(FullScreenAdEvent.Impression(format)) }

    override fun onAdPaid(value: AdValue) {
        val listener = paidListener ?: return
        val event = value.toRevenueEvent(format)
        postToMain { listener.onPaidEvent(event) }
    }

    /** Main thread only. Releases the lease for a show that never reached the SDK callbacks. */
    fun finish() {
        if (finished) return
        finished = true
        lease.close()
        onFinished()
    }
}
