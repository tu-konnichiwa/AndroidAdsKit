package com.tukonnichiwa.adskit.internal

import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.tukonnichiwa.adskit.AdLoadFailure
import com.tukonnichiwa.adskit.AdsRequestGate
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/** The ad slot calls this from its main-thread scope. SDK callbacks may arrive on a worker. */
internal suspend fun <T> awaitAdLoad(
    requestGate: AdsRequestGate,
    destroyLateResult: (T) -> Unit = {},
    startRequest: (complete: (AdUnitLoadResult<T>) -> Unit) -> Unit
): AdUnitLoadResult<T> {
    if (!requestGate.canRequestAds()) return AdUnitLoadResult.Blocked
    return suspendCancellableCoroutine { continuation ->
        val delivered = AtomicBoolean(false)
        continuation.invokeOnCancellation { delivered.set(true) }

        fun deliver(result: AdUnitLoadResult<T>) {
            if (!delivered.compareAndSet(false, true)) {
                if (result is AdUnitLoadResult.Loaded) destroyLateResult(result.ad)
                return
            }
            if (!continuation.isActive) {
                if (result is AdUnitLoadResult.Loaded) destroyLateResult(result.ad)
                return
            }
            if (!requestGate.canRequestAds()) {
                if (result is AdUnitLoadResult.Loaded) destroyLateResult(result.ad)
                continuation.resume(AdUnitLoadResult.Blocked)
                return
            }
            when (result) {
                is AdUnitLoadResult.Loaded -> continuation.resume(result) { _, _, _ ->
                    destroyLateResult(result.ad)
                }
                is AdUnitLoadResult.Failed -> continuation.resume(result)
                AdUnitLoadResult.Blocked -> continuation.resume(result)
            }
        }

        try {
            startRequest(::deliver)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            deliver(AdUnitLoadResult.Failed(AdLoadFailure(-1, "android-ads-kit", failure.message.orEmpty())))
        }
    }
}

/** Error domain reported for every Next Gen SDK failure; the SDK no longer exposes one. */
internal const val SDK_ERROR_DOMAIN = "com.google.android.libraries.ads.mobile.sdk"

internal fun LoadAdError.toAdLoadFailure(): AdLoadFailure = AdLoadFailure(code.value, SDK_ERROR_DOMAIN, message)

internal fun FullScreenContentError.toAdLoadFailure(): AdLoadFailure = AdLoadFailure(code.value, SDK_ERROR_DOMAIN, message)

