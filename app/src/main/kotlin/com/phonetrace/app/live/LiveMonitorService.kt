package com.phonetrace.app.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.phonetrace.app.PhoneTraceApp
import com.phonetrace.app.R
import com.phonetrace.app.ui.MainActivity
import com.phonetrace.core.model.EventSource
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.Verification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Kullanıcının açıkça başlattığı canlı izleme. Her zaman görünür bildirim ve "Durdur"
 * eylemi içerir. Şarj bağlantısı olaylarını ve (isteğe bağlı) ivmeölçer hareketini kaydeder.
 * Wake lock kullanmaz; ekran kapalıyken sensör olayları donanım FIFO'suna bağlı olarak
 * gecikebilir veya kaybolabilir.
 */
class LiveMonitorService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sessionId: String? = null
    private var sensorManager: SensorManager? = null
    private var lastMotionAt = 0L
    private var gravity = SensorManager.GRAVITY_EARTH
    private var stoppedByUser = false

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val type = when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> EventType.POWER_CONNECTED
                Intent.ACTION_POWER_DISCONNECTED -> EventType.POWER_DISCONNECTED
                else -> return
            }
            record(type, EventSource.SYSTEM_BROADCAST, null)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stoppedByUser = true
            stopSelf()
            return START_NOT_STICKY
        }
        val firstStart = sessionId == null
        sessionId = intent?.getStringExtra(EXTRA_SESSION) ?: sessionId
        val motion = intent?.getBooleanExtra(EXTRA_MOTION, false) ?: false
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(motion),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        if (firstStart) {
            _running.value = true
            ContextCompat.registerReceiver(
                this, powerReceiver,
                IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            if (motion) startMotion()
            record(EventType.MONITORING_STARTED, EventSource.APP, if (motion) "Canlı izleme (şarj + hareket)" else "Canlı izleme (şarj)")
        }
        return START_NOT_STICKY
    }

    private fun startMotion() {
        val sm = getSystemService(SensorManager::class.java) ?: return
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sensorManager = sm
        // Normal örnekleme + 10 sn toplu teslim: işlemciyi sık uyandırmamak için.
        sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_NORMAL, 10_000_000)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val (x, y, z) = Triple(event.values[0], event.values[1], event.values[2])
        val magnitude = sqrt(x * x + y * y + z * z)
        gravity = 0.9f * gravity + 0.1f * magnitude
        val now = System.currentTimeMillis()
        if (abs(magnitude - gravity) > MOTION_THRESHOLD && now - lastMotionAt > MOTION_THROTTLE_MS) {
            lastMotionAt = now
            record(EventType.MOTION_DETECTED, EventSource.SENSOR, "İvme değişimi eşiği aşıldı (fiziksel dokunma kanıtı değildir)")
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun record(type: EventType, source: EventSource, detail: String?) {
        val c = (application as PhoneTraceApp).container
        val sid = sessionId
        scope.launch {
            c.repository.record(type, System.currentTimeMillis(), source, Verification.LIVE_OBSERVED, detail, sid)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(powerReceiver) }
        sensorManager?.unregisterListener(this)
        _running.value = false
        val c = (application as PhoneTraceApp).container
        val sid = sessionId
        val byUser = stoppedByUser
        // Uygulama süreci sonlanmadan önce kaydı tamamlamak için kısa bir iş.
        CoroutineScope(Dispatchers.IO).launch {
            c.repository.record(
                EventType.MONITORING_STOPPED, System.currentTimeMillis(), EventSource.APP, Verification.LIVE_OBSERVED,
                if (byUser) "Canlı izleme kullanıcı tarafından durduruldu" else "Canlı izleme durdu", sid,
            )
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(motion: Boolean): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Canlı izleme", NotificationManager.IMPORTANCE_LOW).apply {
                description = "PhoneTrace canlı izleme etkinken gösterilir."
            },
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, LiveMonitorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PhoneTrace canlı izleme açık")
            .setContentText(if (motion) "Şarj olayları ve hareket kaydediliyor" else "Şarj olayları kaydediliyor")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Durdur", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL = "live_monitoring"
        private const val NOTIFICATION_ID = 42
        private const val ACTION_STOP = "com.phonetrace.app.STOP_LIVE"
        private const val EXTRA_SESSION = "session"
        private const val EXTRA_MOTION = "motion"
        private const val MOTION_THRESHOLD = 1.5f
        private const val MOTION_THROTTLE_MS = 60_000L

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running

        fun start(context: Context, sessionId: String, motion: Boolean) {
            val i = Intent(context, LiveMonitorService::class.java).putExtra(EXTRA_SESSION, sessionId).putExtra(EXTRA_MOTION, motion)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LiveMonitorService::class.java).setAction(ACTION_STOP))
        }
    }
}
