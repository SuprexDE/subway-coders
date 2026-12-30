package dev.suprex.subwaycoders.stats

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.Alarm
import com.intellij.util.messages.Topic
import java.time.LocalDate

fun interface WatchTimeListener {
    fun watchTimeChanged()

    companion object {
        @Topic.AppLevel
        val TOPIC = Topic(WatchTimeListener::class.java)
    }
}

@State(name = "SubwayCodersWatchTime", storages = [Storage("subwayCodersStats.xml", roamingType = RoamingType.DISABLED)])
@Service(Service.Level.APP)
class WatchTimeTracker : PersistentStateComponent<WatchTimeTracker.StatsState>, Disposable {

    class StatsState {
        var day: String = ""
        var todayMs: Long = 0
        var totalMs: Long = 0
    }

    private var state = StatsState()
    private val watching = HashSet<String>()
    private var since = 0L
    private val ticker = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)

    @Synchronized
    override fun getState(): StatsState {
        flush()
        return state
    }

    @Synchronized
    override fun loadState(loaded: StatsState) {
        state = loaded
    }

    override fun dispose() = Unit

    fun setWatching(key: String, active: Boolean) {
        if (!updateWatching(key, active)) return
        if (active) tick() else ticker.cancelAllRequests()
        notifyChanged()
    }

    /** Returns true when this starts or stops the clock. */
    @Synchronized
    private fun updateWatching(key: String, active: Boolean): Boolean {
        val wasActive = watching.isNotEmpty()
        flush()
        if (active) watching += key else watching -= key
        if (wasActive == watching.isNotEmpty()) return false
        if (active) since = System.currentTimeMillis()
        return true
    }

    @Synchronized
    fun todayMs(): Long = (if (state.day == today()) state.todayMs else 0) + runningMs()

    @Synchronized
    fun totalMs(): Long = state.totalMs + runningMs()

    // The ticker flushes every TICK_MS, so a much longer gap means the machine was asleep.
    private fun runningMs(): Long =
        if (watching.isEmpty()) 0 else (System.currentTimeMillis() - since).coerceIn(0, MAX_GAP_MS)

    @Synchronized
    private fun flush() {
        if (watching.isEmpty()) return
        val elapsed = runningMs()
        val today = today()
        if (state.day != today) {
            state.day = today
            state.todayMs = 0
        }
        state.todayMs += elapsed
        state.totalMs += elapsed
        since = System.currentTimeMillis()
    }

    // Also ticks while a dialog is open; otherwise that time would look like sleep.
    private fun tick() {
        ticker.addRequest({
            flush()
            notifyChanged()
            tick()
        }, TICK_MS, ModalityState.any())
    }

    private fun notifyChanged() =
        ApplicationManager.getApplication().messageBus.syncPublisher(WatchTimeListener.TOPIC).watchTimeChanged()

    private fun today() = LocalDate.now().toString()

    companion object {
        private const val TICK_MS = 30_000
        private const val MAX_GAP_MS = 2L * TICK_MS

        val instance: WatchTimeTracker get() = service()

        fun format(ms: Long): String {
            val minutes = ms / 60_000
            return if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"
        }
    }
}
