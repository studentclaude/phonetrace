package com.phonetrace.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.phonetrace.app.PhoneTraceApp
import com.phonetrace.core.model.EventSource
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.Verification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.TimeZone

/** Manifest'te alınabilen (örtük yayın kısıtlamasından muaf) sistem olayları. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = (context.applicationContext as PhoneTraceApp).container
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (!c.settings.current().onboardingDone) return@launch
                when (intent.action) {
                    Intent.ACTION_TIME_CHANGED -> c.syncEngine.onTimeSet()
                    Intent.ACTION_TIMEZONE_CHANGED -> c.repository.record(
                        EventType.TIMEZONE_CHANGED, System.currentTimeMillis(), EventSource.SYSTEM_BROADCAST,
                        Verification.LIVE_OBSERVED, "Yeni saat dilimi: ${TimeZone.getDefault().id}", c.repository.activeSession()?.id,
                    )
                    Intent.ACTION_BOOT_COMPLETED -> {
                        val active = c.repository.activeSession()
                        if (active != null && active.liveMonitoring) {
                            c.repository.record(
                                EventType.MONITORING_INTERRUPTED, System.currentTimeMillis(), EventSource.APP, Verification.DERIVED,
                                "Cihaz yeniden başlatıldığı için canlı izleme durdu. Uygulamadan yeniden başlatılabilir.", active.id,
                            )
                        }
                    }
                }
                c.refreshSchedule()
                c.workScheduler.syncSoon()
            } finally {
                pending.finish()
            }
        }
    }
}
