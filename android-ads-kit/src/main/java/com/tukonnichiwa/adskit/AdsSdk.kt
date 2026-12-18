package com.tukonnichiwa.adskit

import android.content.Context
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration
import com.google.android.libraries.ads.mobile.sdk.initialization.AdapterStatus
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Process-wide initializer for the Google Mobile Ads (Next Gen) SDK. */
public object AdsSdk {
    private val lock = Any()
    private val initializationScope = CoroutineScope(Dispatchers.IO)
    private var initialization: CompletableDeferred<Map<String, AdapterStatus>>? = null
    private var initializationKey: Pair<String, AdsRequestConfiguration>? = null

    /**
     * Applies request configuration and initializes the SDK once per process.
     * Concurrent calls await the same SDK initialization. Later calls must provide the same
     * [applicationId] and configuration; a different value throws [IllegalArgumentException].
     *
     * @param applicationId AdMob app ID (contains `~`). Apps that use UMP must also put the
     * same ID in their manifest.
     */
    public suspend fun initialize(
        context: Context,
        applicationId: String,
        configuration: AdsRequestConfiguration = AdsRequestConfiguration()
    ): Map<String, AdapterStatus> {
        require(applicationId.isNotBlank()) { "applicationId must not be blank" }
        val appContext = context.applicationContext
        val key = applicationId to configuration
        var start = false
        val deferred = synchronized(lock) {
            initialization?.let { pending ->
                require(initializationKey == key) {
                    "Google Mobile Ads was already initialized with a different app ID or request configuration"
                }
                pending
            } ?: CompletableDeferred<Map<String, AdapterStatus>>().also { pending ->
                initialization = pending
                initializationKey = key
                start = true
            }
        }
        if (start) {
            // SDK initialization outlives the coroutine that first requested it.
            initializationScope.launch {
                try {
                    val config = InitializationConfig.Builder(applicationId)
                        .setRequestConfiguration(configuration.toSdkConfiguration())
                        .build()
                    MobileAds.initialize(appContext, config) { status ->
                        deferred.complete(status.adapterStatusMap)
                    }
                } catch (error: Exception) {
                    synchronized(lock) {
                        initialization = null
                        initializationKey = null
                    }
                    deferred.completeExceptionally(error)
                }
            }
        }
        return deferred.await()
    }
}

/** Maps the library's SDK-neutral configuration; null treatment flags and rating stay unspecified. */
internal fun AdsRequestConfiguration.toSdkConfiguration(): RequestConfiguration =
        RequestConfiguration.Builder()
            .setTestDeviceIds(testDeviceIds)
            .setMaxAdContentRating(
                when (maxAdContentRating) {
                    "G" -> RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_G
                    "PG" -> RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_PG
                    "T" -> RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_T
                    "MA" -> RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_MA
                    else -> RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_UNSPECIFIED
                }
            )
            .setTagForChildDirectedTreatment(
                when (childDirectedTreatment) {
                    true -> RequestConfiguration.TagForChildDirectedTreatment.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE
                    false -> RequestConfiguration.TagForChildDirectedTreatment.TAG_FOR_CHILD_DIRECTED_TREATMENT_FALSE
                    null -> RequestConfiguration.TagForChildDirectedTreatment.TAG_FOR_CHILD_DIRECTED_TREATMENT_UNSPECIFIED
                }
            )
            .setTagForUnderAgeOfConsent(
                when (underAgeOfConsent) {
                    true -> RequestConfiguration.TagForUnderAgeOfConsent.TAG_FOR_UNDER_AGE_OF_CONSENT_TRUE
                    false -> RequestConfiguration.TagForUnderAgeOfConsent.TAG_FOR_UNDER_AGE_OF_CONSENT_FALSE
                    null -> RequestConfiguration.TagForUnderAgeOfConsent.TAG_FOR_UNDER_AGE_OF_CONSENT_UNSPECIFIED
                }
            )
            .build()
