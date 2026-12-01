package com.phonetrace.app.system

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.sync.RawUsageEvent
import com.phonetrace.core.sync.UsageEventNormalizer
import java.util.concurrent.ConcurrentHashMap

/** Kullanım geçmişi kaynağı (test edilebilirlik için arayüz). */
interface UsageSource {
    fun isGranted(): Boolean
    fun query(range: TimeRange): List<RawUsageEvent>
}

interface DeviceClock {
    fun now(): Long
    fun elapsed(): Long
}

data class BatterySnapshot(val levelPercent: Int?, val charging: Boolean)

interface DeviceInfo {
    fun bootCount(): Int?
    fun battery(): BatterySnapshot?
}

object SystemClockImpl : DeviceClock {
    override fun now() = System.currentTimeMillis()
    override fun elapsed() = SystemClock.elapsedRealtime()
}

class AndroidUsageSource(private val context: Context) : UsageSource {
    override fun isGranted(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    override fun query(range: TimeRange): List<RawUsageEvent> {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val events = usm.queryEvents(range.start, range.end) ?: return emptyList()
        val out = ArrayList<RawUsageEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (UsageEventNormalizer.map(e.eventType) != null) {
                out += RawUsageEvent(e.timeStamp, e.eventType, e.packageName, e.className)
            }
        }
        return out
    }
}

class AndroidDeviceInfo(private val context: Context) : DeviceInfo {
    override fun bootCount(): Int? =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }

    override fun battery(): BatterySnapshot? {
        // Yapışkan yayın: alıcı kaydetmeden anlık pil durumunu okur.
        val i: Intent = ContextCompat.registerReceiver(
            context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        ) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else null
        return BatterySnapshot(pct, plugged != 0)
    }
}

/** Paket adlarını okunabilir uygulama adlarına çevirir (önbellekli). */
class AppLabels(private val context: Context) {
    private val cache = ConcurrentHashMap<String, String>()

    fun label(pkg: String): String = cache.getOrPut(pkg) {
        if (pkg == context.packageName) return@getOrPut "PhoneTrace"
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    fun launcherPackages(): Set<String> = runCatching {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())
}

object Capabilities {
    fun hasAccelerometer(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null

    fun usageAccessIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
}
