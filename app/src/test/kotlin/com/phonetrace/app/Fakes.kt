package com.phonetrace.app

import com.phonetrace.app.system.BatterySnapshot
import com.phonetrace.app.system.DeviceClock
import com.phonetrace.app.system.DeviceInfo
import com.phonetrace.app.system.UsageSource
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.sync.RawUsageEvent

/** Yalnızca test: sistem kullanım geçmişini taklit eder. */
class FakeUsageSource : UsageSource {
    var granted = true
    val events = mutableListOf<RawUsageEvent>()
    val queries = mutableListOf<TimeRange>()
    override fun isGranted() = granted
    override fun query(range: TimeRange): List<RawUsageEvent> {
        queries += range
        return events.filter { it.timestamp in range.start..range.end }.sortedBy { it.timestamp }
    }
}

class FakeClock(var now: Long, var elapsed: Long = 1_000_000L) : DeviceClock {
    override fun now() = now
    override fun elapsed() = elapsed
    fun advance(ms: Long) { now += ms; elapsed += ms }
}

class FakeDevice(var boot: Int? = 5, var battery: BatterySnapshot? = BatterySnapshot(80, false)) : DeviceInfo {
    override fun bootCount() = boot
    override fun battery() = battery
}
