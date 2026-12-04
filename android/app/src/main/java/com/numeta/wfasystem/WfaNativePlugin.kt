package com.numeta.wfasystem

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.result.ActivityResult
import androidx.core.content.ContextCompat
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import java.util.concurrent.Executors

@CapacitorPlugin(
    name = "WfaNative",
    permissions = [
        Permission(
            alias = "notifications",
            strings = [Manifest.permission.POST_NOTIFICATIONS]
        )
    ]
)
class WfaNativePlugin : Plugin() {

    private val bgExecutor = Executors.newSingleThreadExecutor()

    @PluginMethod
    fun getPermissionsStatus(call: PluginCall) {
        val ret = JSObject().apply {
            put("screenCaptureGranted", WfaTrackingState.hasMediaProjectionGrant())
            put("usageStatsGranted", hasUsageStatsPermission())
            put("notificationsGranted", hasNotificationPermission())
            put("serviceRunning", WfaTrackingState.serviceRunning)
        }
        call.resolve(ret)
    }

    @PluginMethod
    fun requestNotificationPermission(call: PluginCall) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasNotificationPermission()) {
            call.resolve(JSObject().put("granted", true))
            return
        }
        requestPermissionForAlias("notifications", call, "notificationPermissionCallback")
    }

    @PermissionCallback
    private fun notificationPermissionCallback(call: PluginCall) {
        val granted = getPermissionState("notifications") == PermissionState.GRANTED || hasNotificationPermission()
        call.resolve(JSObject().put("granted", granted))
    }

    @PluginMethod
    fun requestScreenCapturePermission(call: PluginCall) {
        if (WfaTrackingState.hasMediaProjectionGrant()) {
            call.resolve(JSObject().put("granted", true))
            return
        }
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val captureIntent = mgr.createScreenCaptureIntent()
        startActivityForResult(call, captureIntent, "onScreenCaptureResult")
    }

    @ActivityCallback
    private fun onScreenCaptureResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            WfaTrackingState.mediaProjectionResultCode = result.resultCode
            WfaTrackingState.mediaProjectionData = data
            if (WfaTrackingState.serviceRunning) {
                val upgradeIntent = Intent(context, WfaTrackingService::class.java).apply {
                    action = WfaTrackingService.ACTION_UPGRADE_PROJECTION
                }
                ContextCompat.startForegroundService(context, upgradeIntent)
            }
            call.resolve(JSObject().put("granted", true))
        } else {
            call.resolve(JSObject().put("granted", false))
        }
    }

    @PluginMethod
    fun openUsageAccessSettings(call: PluginCall) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        call.resolve()
    }

    @PluginMethod
    fun startTrackingService(call: PluginCall) {
        val title = call.getString("title") ?: "WFA Numeta • Tracking Aktif"
        val text = call.getString("text") ?: "Time tracking Hubstaff sedang berjalan"
        val intent = Intent(context, WfaTrackingService::class.java).apply {
            action = WfaTrackingService.ACTION_START
            putExtra(WfaTrackingService.EXTRA_TITLE, title)
            putExtra(WfaTrackingService.EXTRA_TEXT, text)
        }
        ContextCompat.startForegroundService(context, intent)
        call.resolve(JSObject().put("started", true))
    }

    @PluginMethod
    fun stopTrackingService(call: PluginCall) {
        val intent = Intent(context, WfaTrackingService::class.java).apply {
            action = WfaTrackingService.ACTION_STOP
        }
        context.startService(intent)
        call.resolve()
    }

    @PluginMethod
    fun captureScreenshot(call: PluginCall) {
        if (!WfaTrackingState.hasMediaProjectionGrant()) {
            call.reject("Izin tangkap layar belum diberikan.")
            return
        }
        val maxWidth = call.getInt("maxWidth") ?: 1280
        val quality = call.getInt("quality") ?: 60
        val blur = call.getBoolean("blur") ?: false

        bgExecutor.execute {
            val base64 = WfaTrackingService.captureBase64Jpeg(maxWidth, quality, blur)
            if (base64.isNullOrEmpty()) {
                call.reject("Belum ada frame layar tersedia.")
            } else {
                call.resolve(JSObject().put("image", base64))
            }
        }
    }

    @PluginMethod
    fun getSystemIdleSeconds(call: PluginCall) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val screenInteractive = pm.isInteractive && !km.isKeyguardLocked
        val now = System.currentTimeMillis()

        if (!screenInteractive) {
            if (WfaTrackingState.lastScreenOffAtMs == 0L) {
                WfaTrackingState.lastScreenOffAtMs = now
            }
            val offSecs = ((now - WfaTrackingState.lastScreenOffAtMs) / 1000L).coerceAtLeast(0L)
            call.resolve(JSObject().put("seconds", offSecs))
            return
        }

        WfaTrackingState.lastScreenOffAtMs = 0L

        // Bila aplikasi sedang berada di luar WFA (mis. Canva/WhatsApp/Chrome) dan UsageStats diizinkan,
        // cek kapan terakhir ada perpindahan/event aplikasi.
        var latestActivityMs = WfaTrackingState.getLastInteractionMs()
        if (hasUsageStatsPermission()) {
            val lastForegroundEventMs = queryLatestUsageEventTime(now)
            if (lastForegroundEventMs > latestActivityMs) {
                latestActivityMs = lastForegroundEventMs
            }
        }
        val idleSecs = ((now - latestActivityMs) / 1000L).coerceAtLeast(0L)
        call.resolve(JSObject().put("seconds", idleSecs))
    }

    @PluginMethod
    fun getActiveWindowInfo(call: PluginCall) {
        if (!hasUsageStatsPermission()) {
            call.resolve(JSObject().apply {
                put("appName", "WFA Numeta")
                put("title", context.packageName)
            })
            return
        }

        val now = System.currentTimeMillis()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(now - 60_000L * 15L, now)
        val event = UsageEvents.Event()
        var latestPkg = ""
        var latestTs = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val isForegroundEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            if (isForegroundEvent && event.timeStamp >= latestTs) {
                latestTs = event.timeStamp
                latestPkg = event.packageName ?: ""
            }
        }

        val appLabel = if (latestPkg.isNotEmpty()) resolveAppLabel(latestPkg) else "WFA Numeta"
        call.resolve(JSObject().apply {
            put("appName", appLabel)
            put("title", latestPkg)
        })
    }

    @PluginMethod
    fun takeInputCounts(call: PluginCall) {
        val (kb, touch) = WfaTrackingState.takeCounts()
        call.resolve(JSObject().apply {
            put("keyboard", kb)
            put("mouse", touch)
        })
    }

    @PluginMethod
    fun openWorkBrowser(call: PluginCall) {
        val intent = Intent(context, WfaUrlBrowserActivity::class.java).apply {
            putExtra(WfaUrlBrowserActivity.EXTRA_URL, call.getString("url") ?: "https://www.google.com")
            putExtra(WfaUrlBrowserActivity.EXTRA_DATABASE_URL, call.getString("databaseUrl") ?: "")
            putExtra(WfaUrlBrowserActivity.EXTRA_DB_ROOT, call.getString("dbRoot") ?: "luzie-react")
            putExtra(WfaUrlBrowserActivity.EXTRA_USER_ID, call.getString("userId") ?: "")
            putExtra(WfaUrlBrowserActivity.EXTRA_TOKEN, call.getString("token") ?: "")
            putExtra(WfaUrlBrowserActivity.EXTRA_DATE, call.getString("date") ?: "")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        call.resolve()
    }

    private fun queryLatestUsageEventTime(now: Long): Long {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val events = usm.queryEvents(now - 60_000L * 5L, now)
            val event = UsageEvents.Event()
            var latest = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.timeStamp > latest) {
                    latest = event.timeStamp
                }
            }
            latest
        } catch (_: Exception) {
            0L
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}
