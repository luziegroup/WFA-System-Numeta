package com.numeta.wfasystem

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import androidx.core.app.NotificationCompat
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WfaTrackingService : Service() {

    companion object {
        const val CHANNEL_ID = "wfa_tracking_channel"
        const val NOTIFICATION_ID = 4091
        const val ACTION_START = "com.numeta.wfasystem.action.START_TRACKING"
        const val ACTION_UPGRADE_PROJECTION = "com.numeta.wfasystem.action.UPGRADE_PROJECTION"
        const val ACTION_STOP = "com.numeta.wfasystem.action.STOP_TRACKING"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TEXT = "extra_text"

        @Volatile
        private var instance: WfaTrackingService? = null

        fun captureBase64Jpeg(maxWidth: Int, quality: Int, blur: Boolean): String? {
            val svc = instance ?: return null
            return svc.captureCurrentScreen(maxWidth, quality, blur)
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var lastFrameCopyMs: Long = 0L
    private val bitmapLock = Any()
    private var cachedBitmap: Bitmap? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
        captureThread = HandlerThread("WfaScreenCapture").apply { start() }
        captureHandler = Handler(captureThread!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                teardownProjection()
                WfaTrackingState.serviceRunning = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, ACTION_UPGRADE_PROJECTION, null -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "WFA Numeta • Tracking Aktif"
                val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Time tracking Hubstaff berjalan"
                val hasGrant = WfaTrackingState.hasMediaProjectionGrant()

                val notification = buildNotification(title, text)
                startForegroundCompat(notification, includeMediaProjection = hasGrant)
                WfaTrackingState.serviceRunning = true

                if (hasGrant && mediaProjection == null) {
                    initMediaProjection()
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat(notification: Notification, includeMediaProjection: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgType = if (includeMediaProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            startForeground(NOTIFICATION_ID, notification, fgType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun initMediaProjection() {
        val code = WfaTrackingState.mediaProjectionResultCode
        val data = WfaTrackingState.mediaProjectionData ?: return
        if (code != Activity.RESULT_OK) return

        try {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val proj = mgr.getMediaProjection(code, data) ?: return
            mediaProjection = proj

            // Android 14+ mewajibkan registerCallback sebelum createVirtualDisplay
            proj.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    Handler(Looper.getMainLooper()).post {
                        teardownProjection()
                        WfaTrackingState.clearMediaProjection()
                    }
                }
            }, captureHandler)

            val metrics = resources.displayMetrics
            val width = metrics.widthPixels.coerceAtLeast(360)
            val height = metrics.heightPixels.coerceAtLeast(640)
            val density = metrics.densityDpi

            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).apply {
                setOnImageAvailableListener({ reader ->
                    val img = try {
                        reader.acquireLatestImage()
                    } catch (_: Exception) {
                        null
                    } ?: return@setOnImageAvailableListener

                    try {
                        val now = System.currentTimeMillis()
                        if (now - lastFrameCopyMs >= 1500L || cachedBitmap == null) {
                            lastFrameCopyMs = now
                            val plane = img.planes[0]
                            val buffer = plane.buffer
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val rowPadding = rowStride - pixelStride * width
                            val padded = Bitmap.createBitmap(
                                width + rowPadding / pixelStride,
                                height,
                                Bitmap.Config.ARGB_8888
                            )
                            padded.copyPixelsFromBuffer(buffer)
                            val cropped = Bitmap.createBitmap(padded, 0, 0, width, height)
                            padded.recycle()
                            synchronized(bitmapLock) {
                                cachedBitmap?.recycle()
                                cachedBitmap = cropped
                            }
                        }
                    } catch (_: Exception) {
                        // Abaikan frame yang gagal disalin
                    } finally {
                        img.close()
                    }
                }, captureHandler)
            }

            virtualDisplay = proj.createVirtualDisplay(
                "WfaHubstaffCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                captureHandler
            )
        } catch (_: Exception) {
            teardownProjection()
        }
    }

    private fun captureCurrentScreen(maxWidth: Int, quality: Int, blur: Boolean): String? {
        if (mediaProjection == null && WfaTrackingState.hasMediaProjectionGrant()) {
            val latch = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                initMediaProjection()
                latch.countDown()
            }
            latch.await(2, TimeUnit.SECONDS)
        }

        // Ambil salinan bitmap terbaru yang aman
        var sourceCopy: Bitmap? = null
        synchronized(bitmapLock) {
            cachedBitmap?.let { bmp ->
                if (!bmp.isRecycled) {
                    sourceCopy = bmp.copy(Bitmap.Config.ARGB_8888, false)
                }
            }
        }
        val base = sourceCopy ?: return null

        return try {
            var working = if (maxWidth > 0 && base.width > maxWidth) {
                val targetHeight = ((base.height.toLong() * maxWidth.toLong()) / base.width.toLong()).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(base, maxWidth, targetHeight, true).also {
                    if (it != base) base.recycle()
                }
            } else {
                base
            }

            if (blur) {
                val blurred = fastBlur(working, 10)
                if (blurred != working) working.recycle()
                working = blurred
            }

            val out = ByteArrayOutputStream()
            val clampedQuality = quality.coerceIn(30, 90)
            working.compress(Bitmap.CompressFormat.JPEG, clampedQuality, out)
            working.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            if (!base.isRecycled) base.recycle()
            null
        }
    }

    /** Box-blur ringan untuk opsi privasi blur screenshot tanpa bergantung RenderScript. */
    private fun fastBlur(src: Bitmap, factor: Int): Bitmap {
        val smallW = (src.width / factor).coerceAtLeast(16)
        val smallH = (src.height / factor).coerceAtLeast(16)
        val down = Bitmap.createScaledBitmap(src, smallW, smallH, true)
        val up = Bitmap.createScaledBitmap(down, src.width, src.height, true)
        down.recycle()
        return up
    }

    private fun teardownProjection() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {}
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {}
        imageReader = null

        try {
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null

        synchronized(bitmapLock) {
            cachedBitmap?.recycle()
            cachedBitmap = null
        }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "WFA Time Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjaga timer Hubstaff dan tangkap layar tetap berjalan"
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        teardownProjection()
        WfaTrackingState.serviceRunning = false
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        instance = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
