package com.tukonnichiwa.adskit.internal

import com.tukonnichiwa.adskit.AdsRequestGate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdLoadAwaiterTest {
    @Test
    fun destroysAdWhenCancelledAfterCallbackBeforeResultIsDelivered() = runBlocking {
        val destroyed = mutableListOf<String>()
        var received: AdUnitLoadResult<String>? = null
        lateinit var complete: (AdUnitLoadResult<String>) -> Unit
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            received = awaitAdLoad(AdsRequestGate.allowAll, destroyed::add) { complete = it }
        }

        complete(AdUnitLoadResult.Loaded("ad"))
        request.cancelAndJoin()

        assertNull(received)
        assertEquals(listOf("ad"), destroyed)
    }
}
