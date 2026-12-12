package com.tukonnichiwa.adskit.internal

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.android.libraries.ads.mobile.sdk.common.AdValue
import com.google.android.libraries.ads.mobile.sdk.common.PrecisionType
import com.tukonnichiwa.adskit.AdFormat
import com.tukonnichiwa.adskit.AdRevenueEvent
import com.tukonnichiwa.adskit.AdRevenuePrecision
import com.tukonnichiwa.adskit.PaidEventListener

private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

/** Next Gen SDK callbacks arrive on a background thread; the library's listeners promise main. */
internal fun runOnMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
}

internal fun Activity.isResumedForAd(): Boolean =
    !isFinishing && !isDestroyed && ((this as? LifecycleOwner)?.lifecycle?.currentState
        ?.isAtLeast(Lifecycle.State.RESUMED) ?: true)

internal fun AdValue.toRevenueEvent(format: AdFormat): AdRevenueEvent =
    AdRevenueEvent(format, valueMicros, currencyCode, when (precisionType) {
        PrecisionType.UNKNOWN -> AdRevenuePrecision.UNKNOWN
        PrecisionType.ESTIMATED -> AdRevenuePrecision.ESTIMATED
        PrecisionType.PUBLISHER_PROVIDED -> AdRevenuePrecision.PUBLISHER_PROVIDED
        PrecisionType.PRECISE -> AdRevenuePrecision.PRECISE
    })

internal fun PaidEventListener?.notifyPaid(format: AdFormat, value: AdValue) {
    val listener = this ?: return
    val event = value.toRevenueEvent(format)
    runOnMain { listener.onPaidEvent(event) }
}
