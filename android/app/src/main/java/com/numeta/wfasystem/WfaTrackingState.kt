package com.numeta.wfasystem

import android.content.Intent
import android.graphics.Bitmap
import java.util.concurrent.atomic.AtomicLong

/**
 * State bersama antara MainActivity, WfaTrackingService, WfaNativePlugin, dan WfaUrlBrowserActivity.
 */
object WfaTrackingState {
    @Volatile
    var mediaProjectionResultCode: Int = 0

    @Volatile
    var mediaProjectionData: Intent? = null

    @Volatile
    var latestScreenshotBitmap: Bitmap? = null

    @Volatile
    var serviceRunning: Boolean = false

    @Volatile
    var lastScreenOffAtMs: Long = 0L

    private val lastInteractionMs = AtomicLong(System.currentTimeMillis())
    private val touchCount = AtomicLong(0L)
    private val keyCount = AtomicLong(0L)

    fun hasMediaProjectionGrant(): Boolean {
        return mediaProjectionResultCode != 0 && mediaProjectionData != null
    }

    fun recordAppInteraction(isKey: Boolean) {
        lastInteractionMs.set(System.currentTimeMillis())
        if (isKey) {
            keyCount.incrementAndGet()
        } else {
            touchCount.incrementAndGet()
        }
    }

    fun getLastInteractionMs(): Long = lastInteractionMs.get()

    fun takeCounts(): Pair<Long, Long> {
        val kb = keyCount.getAndSet(0L)
        val touch = touchCount.getAndSet(0L)
        return Pair(kb, touch)
    }

    fun clearMediaProjection() {
        mediaProjectionResultCode = 0
        mediaProjectionData = null
        latestScreenshotBitmap?.recycle()
        latestScreenshotBitmap = null
    }
}
