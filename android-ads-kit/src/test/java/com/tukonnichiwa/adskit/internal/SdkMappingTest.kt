package com.tukonnichiwa.adskit.internal

import com.google.android.libraries.ads.mobile.sdk.common.AdValue
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.common.PrecisionType
import com.tukonnichiwa.adskit.AdFormat
import com.tukonnichiwa.adskit.AdLoadFailure
import com.tukonnichiwa.adskit.AdRevenueEvent
import com.tukonnichiwa.adskit.AdRevenuePrecision
import org.junit.Assert.assertEquals
import org.junit.Test

class SdkMappingTest {
    @Test
    fun loadErrorKeepsNumericCodeAndMessageUnderSdkDomain() {
        val error = LoadAdError(LoadAdError.ErrorCode.NO_FILL, "no fill", null)

        assertEquals(
            AdLoadFailure(LoadAdError.ErrorCode.NO_FILL.value, SDK_ERROR_DOMAIN, "no fill"),
            error.toAdLoadFailure()
        )
    }

    @Test
    fun fullScreenErrorKeepsNumericCodeAndMessageUnderSdkDomain() {
        val error = FullScreenContentError(FullScreenContentError.ErrorCode.AD_REUSED, "reused", null)

        assertEquals(
            AdLoadFailure(FullScreenContentError.ErrorCode.AD_REUSED.value, SDK_ERROR_DOMAIN, "reused"),
            error.toAdLoadFailure()
        )
    }

    @Test
    fun adValueMapsEveryPrecisionTypeAndKeepsAmount() {
        val expected = mapOf(
            PrecisionType.UNKNOWN to AdRevenuePrecision.UNKNOWN,
            PrecisionType.ESTIMATED to AdRevenuePrecision.ESTIMATED,
            PrecisionType.PUBLISHER_PROVIDED to AdRevenuePrecision.PUBLISHER_PROVIDED,
            PrecisionType.PRECISE to AdRevenuePrecision.PRECISE
        )
        assertEquals(PrecisionType.values().toSet(), expected.keys)
        expected.forEach { (sdk, library) ->
            assertEquals(
                AdRevenueEvent(AdFormat.BANNER, 1_250L, "USD", library),
                AdValue(sdk, 1_250L, "USD").toRevenueEvent(AdFormat.BANNER)
            )
        }
    }
}
