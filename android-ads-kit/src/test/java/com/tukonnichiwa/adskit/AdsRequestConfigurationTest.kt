package com.tukonnichiwa.adskit

import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration.MaxAdContentRating
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration.TagForChildDirectedTreatment
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration.TagForUnderAgeOfConsent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdsRequestConfigurationTest {
    @Test
    fun defaultsStayUnspecified() {
        val sdk = AdsRequestConfiguration().toSdkConfiguration()

        assertEquals(MaxAdContentRating.MAX_AD_CONTENT_RATING_UNSPECIFIED, sdk.maxAdContentRating)
        assertEquals(TagForChildDirectedTreatment.TAG_FOR_CHILD_DIRECTED_TREATMENT_UNSPECIFIED, sdk.tagForChildDirectedTreatment)
        assertEquals(TagForUnderAgeOfConsent.TAG_FOR_UNDER_AGE_OF_CONSENT_UNSPECIFIED, sdk.tagForUnderAgeOfConsent)
    }

    @Test
    fun explicitValuesMapToSdkEnums() {
        val sdk = AdsRequestConfiguration(
            testDeviceIds = listOf("device-a"),
            maxAdContentRating = "T",
            childDirectedTreatment = true,
            underAgeOfConsent = false
        ).toSdkConfiguration()

        // The SDK appends its own emulator ID, so only require ours to be present.
        assertTrue("device-a" in sdk.testDeviceIds)
        assertEquals(MaxAdContentRating.MAX_AD_CONTENT_RATING_T, sdk.maxAdContentRating)
        assertEquals(TagForChildDirectedTreatment.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE, sdk.tagForChildDirectedTreatment)
        assertEquals(TagForUnderAgeOfConsent.TAG_FOR_UNDER_AGE_OF_CONSENT_FALSE, sdk.tagForUnderAgeOfConsent)
    }

    @Test
    fun everySupportedRatingMaps() {
        mapOf(
            "G" to MaxAdContentRating.MAX_AD_CONTENT_RATING_G,
            "PG" to MaxAdContentRating.MAX_AD_CONTENT_RATING_PG,
            "T" to MaxAdContentRating.MAX_AD_CONTENT_RATING_T,
            "MA" to MaxAdContentRating.MAX_AD_CONTENT_RATING_MA
        ).forEach { (rating, expected) ->
            assertEquals(expected, AdsRequestConfiguration(maxAdContentRating = rating).toSdkConfiguration().maxAdContentRating)
        }
    }
}
