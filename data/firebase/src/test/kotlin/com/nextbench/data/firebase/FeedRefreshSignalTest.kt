package com.nextbench.data.firebase

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FeedRefreshSignalTest {
    @Test
    fun `approved post id is delivered to the feed`() = runTest(UnconfinedTestDispatcher()) {
        val signal = FeedRefreshSignal()
        val event = async { signal.events.first() }

        signal.notifyContentPublished(approvedPostId = "post-1")

        assertEquals("post-1", event.await().approvedPostId)
    }

    @Test
    fun `pending or blank publishes only request a reload`() = runTest(UnconfinedTestDispatcher()) {
        val signal = FeedRefreshSignal()
        val pending = async { signal.events.first() }
        signal.notifyContentPublished()
        assertNull(pending.await().approvedPostId)

        val blank = async { signal.events.first() }
        signal.notifyContentPublished(approvedPostId = " ")
        assertNull(blank.await().approvedPostId)
    }
}
