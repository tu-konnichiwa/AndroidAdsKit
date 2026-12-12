package com.tukonnichiwa.adskit.appopen

import android.app.Activity
import android.os.SystemClock
import com.google.android.libraries.ads.mobile.sdk.appopen.AppOpenAd
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.tukonnichiwa.adskit.AdFormat
import com.tukonnichiwa.adskit.AdLoadState
import com.tukonnichiwa.adskit.AdsRequestGate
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
import java.io.Closeable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow

/** Caches and presents app-open ads. The host app decides when app foreground events trigger [show]. */
public class AppOpenAdManager internal constructor(
    private val config: AppOpenAdConfig,
    private val gate: AdsRequestGate,
    private val coordinator: FullScreenAdCoordinator,
    private val paidListener: PaidEventListener?
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val slot = FallbackAdSlot(
        config.highFloorAdUnitId ?: config.adUnitId,
        if (config.highFloorAdUnitId != null) config.adUnitId else config.fallbackAdUnitId,
        gate, scope, ::loadOne, AppOpenAd::destroy, cacheLifetimeMillis = config.maximumCacheAgeMillis,
        loadTimeoutMillis = config.loadTimeoutMillis
    )
    @Volatile private var loadedAt = 0L
    public fun preload() { slot.preload() }
    public fun clear() { slot.clear(); loadedAt = 0L }
    public val state: StateFlow<AdLoadState> get() = slot.state

    public fun show(
        activity: Activity,
        listener: FullScreenAdEventListener? = null,
        excluded: Boolean = false,
        bypassInterval: Boolean = false
    ): FullScreenShowResult {
        if (!gate.canRequestAds()) return FullScreenShowResult.RequestBlocked
        if (!activity.isResumedForAd()) return FullScreenShowResult.ActivityNotResumed
        if (excluded) return FullScreenShowResult.SkippedByPolicy
        if (!bypassInterval && coordinator.isWithinInterval(AdFormat.APP_OPEN, config.minimumIntervalMillis)) return FullScreenShowResult.CooldownActive
        val backgroundAge = coordinator.backgroundAgeMillis()
        if (backgroundAge == null && !config.allowsColdStart) return FullScreenShowResult.ColdStartDisabled
        if (backgroundAge != null && backgroundAge < config.minimumBackgroundDurationMillis) return FullScreenShowResult.BackgroundTooShort
        if (loadedAt > 0L && SystemClock.elapsedRealtime() - loadedAt >= config.maximumCacheAgeMillis) {
            slot.take()?.destroy(); loadedAt = 0L; slot.preload(); return FullScreenShowResult.AdNotReady
        }
        val lease = coordinator.acquire(AdFormat.APP_OPEN) ?: return FullScreenShowResult.AnotherAdIsActive
        val ad = slot.take() ?: run { lease.close(); slot.preload(); return FullScreenShowResult.AdNotReady }
        loadedAt = 0L
        if (config.immersiveMode) ad.setImmersiveMode(true)
        var showing = false
        val events = FullScreenEvents(AdFormat.APP_OPEN, lease, listener, paidListener) {
            ad.adEventCallback = null; ad.destroy()
            if (showing) coordinator.clearBackground()
            if (config.reloadAfterDismissOrFailure) slot.preload()
        }
        ad.adEventCallback = events
        try { ad.show(activity); showing = true } catch (error: Exception) { events.finish(); return FullScreenShowResult.AdNotReady }
        return FullScreenShowResult.Started
    }

    override fun close() { slot.close(); scope.cancel() }

    private suspend fun loadOne(id: String): AdUnitLoadResult<AppOpenAd> = awaitAdLoad(gate, AppOpenAd::destroy) { complete ->
        AppOpenAd.load(AdRequest.Builder(id).build(), object : AdLoadCallback<AppOpenAd> {
            override fun onAdLoaded(ad: AppOpenAd) { loadedAt = SystemClock.elapsedRealtime(); complete(AdUnitLoadResult.Loaded(ad)) }
            override fun onAdFailedToLoad(adError: LoadAdError) = complete(AdUnitLoadResult.Failed(adError.toAdLoadFailure()))
        })
    }
}
