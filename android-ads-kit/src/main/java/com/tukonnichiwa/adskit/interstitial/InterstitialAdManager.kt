package com.tukonnichiwa.adskit.interstitial

import android.app.Activity
import android.os.Looper
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd
import com.tukonnichiwa.adskit.AdFormat
import com.tukonnichiwa.adskit.AdLoadState
import com.tukonnichiwa.adskit.AdLoadFailure
import com.tukonnichiwa.adskit.AdsRequestGate
import com.tukonnichiwa.adskit.FullScreenAdEvent
import com.tukonnichiwa.adskit.FullScreenAdEventListener
import com.tukonnichiwa.adskit.FullScreenShowResult
import com.tukonnichiwa.adskit.PaidEventListener
import com.tukonnichiwa.adskit.internal.AdUnitLoadResult
import com.tukonnichiwa.adskit.internal.FallbackAdSlot
import com.tukonnichiwa.adskit.internal.FullScreenAdCoordinator
import com.tukonnichiwa.adskit.internal.FullScreenEvents
import com.tukonnichiwa.adskit.internal.awaitAdLoad
import com.tukonnichiwa.adskit.internal.isResumedForAd
import com.tukonnichiwa.adskit.internal.toAdLoadFailure
import com.tukonnichiwa.adskit.fullscreen.AdLoadingDialog
import java.io.Closeable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Loads and presents interstitial ads for one placement. */
public class InterstitialAdManager internal constructor(
    private val config: InterstitialAdConfig,
    private val gate: AdsRequestGate,
    private val coordinator: FullScreenAdCoordinator,
    private val paidListener: PaidEventListener?
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val slot = FallbackAdSlot(
        config.highFloorAdUnitId ?: config.adUnitId,
        if (config.highFloorAdUnitId != null) config.adUnitId else config.fallbackAdUnitId,
        gate, scope, ::loadOne, InterstitialAd::destroy, cacheLifetimeMillis = config.cacheLifetimeMillis,
        loadTimeoutMillis = config.loadTimeoutMillis
    )
    private var skips = config.initialSkippedShowRequests
    public val state: StateFlow<AdLoadState> get() = slot.state

    public fun preload() { slot.preload() }
    public fun clear() { slot.clear() }

    public fun show(
        activity: Activity,
        listener: FullScreenAdEventListener? = null,
        excluded: Boolean = false,
        bypassInterval: Boolean = false
    ): FullScreenShowResult {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Interstitial show must run on main thread" }
        if (!gate.canRequestAds()) return FullScreenShowResult.RequestBlocked
        if (!activity.isResumedForAd()) return FullScreenShowResult.ActivityNotResumed
        if (excluded) return FullScreenShowResult.SkippedByPolicy
        if (skips > 0) { skips--; slot.preload(); return FullScreenShowResult.SkippedByPolicy }
        if (!bypassInterval && coordinator.isWithinInterval(AdFormat.INTERSTITIAL, config.minimumIntervalMillis)) return FullScreenShowResult.CooldownActive
        val lease = coordinator.acquire(AdFormat.INTERSTITIAL) ?: return FullScreenShowResult.AnotherAdIsActive
        val ad = slot.take() ?: run { lease.close(); slot.preload(); return FullScreenShowResult.AdNotReady }
        val dialog = config.loadingDialogStyle?.let { AdLoadingDialog(activity, it) }
        if (config.preShowDelayMillis > 0L) {
            dialog?.show()
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                var handedToSdk = false
                try {
                    delay(config.preShowDelayMillis)
                    dialog?.dismiss()
                    if (!activity.isResumedForAd() || !gate.canRequestAds()) {
                        if (config.reloadAfterDismissOrFailure) slot.preload()
                        return@launch
                    }
                    present(ad, activity, listener, lease)
                    handedToSdk = true
                } finally {
                    dialog?.dismiss()
                    if (!handedToSdk) {
                        lease.close()
                        ad.destroy()
                    }
                }
            }
        } else present(ad, activity, listener, lease)
        return FullScreenShowResult.Started
    }

    override fun close() { slot.close(); scope.cancel() }

    private fun present(ad: InterstitialAd, activity: Activity, listener: FullScreenAdEventListener?, lease: FullScreenAdCoordinator.Lease) {
        if (config.immersiveMode) ad.setImmersiveMode(true)
        val events = FullScreenEvents(AdFormat.INTERSTITIAL, lease, listener, paidListener) {
            ad.adEventCallback = null; ad.destroy()
            if (config.reloadAfterDismissOrFailure) slot.preload()
        }
        ad.adEventCallback = events
        try { ad.show(activity) } catch (error: Exception) { events.finish(); listener?.onEvent(FullScreenAdEvent.Failed(AdFormat.INTERSTITIAL, AdLoadFailure(-1, "android-ads-kit", error.message.orEmpty()))) }
    }

    private suspend fun loadOne(id: String): AdUnitLoadResult<InterstitialAd> = awaitAdLoad(gate, InterstitialAd::destroy) { complete ->
        InterstitialAd.load(AdRequest.Builder(id).build(), object : AdLoadCallback<InterstitialAd> {
            override fun onAdLoaded(ad: InterstitialAd) = complete(AdUnitLoadResult.Loaded(ad))
            override fun onAdFailedToLoad(adError: LoadAdError) = complete(AdUnitLoadResult.Failed(adError.toAdLoadFailure()))
        })
    }
}
