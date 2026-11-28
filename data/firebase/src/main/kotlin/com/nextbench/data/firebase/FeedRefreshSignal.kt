package com.nextbench.data.firebase

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Process-wide "new content was published" signal.
 *
 * The feed is served by the `getDiscoveryFeed` callable, not a Firestore listener, and the create
 * screen is a separate destination whose composer view model cannot reach the feed view model.
 * Without a shared signal the feed kept showing the page it loaded before the post existed, so a
 * freshly published post only appeared after an app restart or a manual refresh.
 *
 * The signal says "reload the first page". When the server approved the new post outright it also
 * carries that post id, because the ranked first page may not include a brand-new post; the feed
 * then pins it for its author. Pending (moderation-queued) posts never carry an id, so the client
 * cannot make unreviewed content look live.
 * Emission never suspends the publish path (extra buffer of one, oldest dropped), because a post
 * that was written successfully must not fail just because no feed is listening.
 */
@Singleton
class FeedRefreshSignal @Inject constructor() {
    private val _events = MutableSharedFlow<FeedRefresh>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val events: SharedFlow<FeedRefresh> = _events.asSharedFlow()

    fun notifyContentPublished(approvedPostId: String? = null) {
        _events.tryEmit(FeedRefresh(approvedPostId?.takeIf(String::isNotBlank)))
    }
}

data class FeedRefresh(val approvedPostId: String? = null)
