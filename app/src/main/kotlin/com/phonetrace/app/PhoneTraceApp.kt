package com.phonetrace.app

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.phonetrace.app.data.AppDatabase
import com.phonetrace.app.data.EventRepository
import com.phonetrace.app.data.SettingsStore
import com.phonetrace.app.system.AndroidDeviceInfo
import com.phonetrace.app.system.AndroidUsageSource
import com.phonetrace.app.system.AppLabels
import com.phonetrace.app.system.SystemClockImpl
import com.phonetrace.app.sync.SyncEngine
import com.phonetrace.app.sync.WorkScheduler
import com.phonetrace.app.sync.SessionController
import com.phonetrace.core.analysis.ActivityAnalyzer
import com.phonetrace.core.analysis.AnalysisContext
import com.phonetrace.core.analysis.AnalysisInput
import com.phonetrace.core.analysis.Report
import com.phonetrace.core.model.TimeRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import com.phonetrace.core.analysis.RuleBasedAnalyzer

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Elle bağımlılık enjeksiyonu. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    val database = AppDatabase.create(app)
    val repository = EventRepository(database)
    val settings = SettingsStore(app.dataStore)
    val usageSource = AndroidUsageSource(app)
    val labels = AppLabels(app)
    val workScheduler = WorkScheduler(app)
    val syncEngine = SyncEngine(repository, settings, usageSource, AndroidDeviceInfo(app), SystemClockImpl)
    val analyzer: ActivityAnalyzer = RuleBasedAnalyzer()
    val sessions = SessionController(app, this)

    /** Aralık için çevrimdışı rapor; aralıktan 6 saat önceki olaylar yalnızca bağlam içindir. */
    suspend fun buildReport(range: TimeRange): Report = withContext(Dispatchers.Default) {
        val events = repository.eventsBetween(range.start - 6 * 3_600_000L, range.end)
        val coverage = repository.coverage(range)
        val launchers = labels.launcherPackages()
        analyzer.analyze(
            AnalysisInput(
                range = range,
                events = events,
                coverage = coverage,
                context = AnalysisContext(
                    zone = ZoneId.systemDefault(),
                    appLabel = { pkg -> if (pkg in launchers) "Ana ekran" else labels.label(pkg) },
                ),
            ),
        )
    }

    fun appLabel(pkg: String): String = labels.label(pkg)

    /** Periyodik iş yalnızca günlük mod veya aktif oturum varken çalışır. */
    suspend fun refreshSchedule() {
        val s = settings.current()
        workScheduler.setPeriodic(s.onboardingDone && (s.dailyMode || repository.activeSession() != null))
    }
}

class PhoneTraceApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
