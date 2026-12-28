package com.beeregg2001.komorebi.media

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import com.beeregg2001.komorebi.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

enum class SleepTimerMode {
    OFF,
    MINUTES,
    END_OF_PROGRAM;

    fun toRemoteValue(): String = when (this) {
        OFF -> "Off"
        MINUTES -> "Minutes"
        END_OF_PROGRAM -> "EndOfProgram"
    }

    companion object {
        fun fromRemoteValue(value: String?): SleepTimerMode? = when (value) {
            "Off" -> OFF
            "Minutes" -> MINUTES
            "EndOfProgram" -> END_OF_PROGRAM
            else -> null
        }
    }
}

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val remainingSeconds: Int = 0,
    val selectedMinutes: Int = 0,
) {
    val isActive: Boolean
        get() = mode != SleepTimerMode.OFF

    fun formatLabel(context: Context): String? = when (mode) {
        SleepTimerMode.OFF -> null
        SleepTimerMode.END_OF_PROGRAM -> context.getString(R.string.player_sleep_timer_end_of_program)
        SleepTimerMode.MINUTES -> {
            val mins = ((remainingSeconds + 59) / 60).coerceAtLeast(1)
            context.getString(R.string.player_sleep_timer_minutes, mins)
        }
    }
}

val LocalSleepTimerManager = staticCompositionLocalOf<SleepTimerManager?> { null }

@Singleton
class SleepTimerManager internal constructor(
    private val scope: CoroutineScope,
    private val tickIntervalMs: Long = 1_000L,
) {
    @Inject
    constructor() : this(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        tickIntervalMs = 1_000L,
    )

    private val lock = Any()
    private var countdownJob: Job? = null

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private val _expiredEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val expiredEvents: SharedFlow<Unit> = _expiredEvents.asSharedFlow()

    fun setMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 360)
        synchronized(lock) {
            countdownJob?.cancel()
            val totalSeconds = clamped * 60
            _state.value = SleepTimerState(
                mode = SleepTimerMode.MINUTES,
                remainingSeconds = totalSeconds,
                selectedMinutes = clamped,
            )
            countdownJob = scope.launch {
                var remaining = totalSeconds
                while (remaining > 0) {
                    delay(tickIntervalMs)
                    remaining -= 1
                    synchronized(lock) {
                        if (_state.value.mode != SleepTimerMode.MINUTES) return@launch
                        if (remaining <= 0) {
                            _state.value = SleepTimerState()
                            countdownJob = null
                            _expiredEvents.tryEmit(Unit)
                            return@launch
                        } else {
                            _state.value = _state.value.copy(remainingSeconds = remaining)
                        }
                    }
                }
            }
        }
    }

    fun setEndOfProgram() {
        synchronized(lock) {
            countdownJob?.cancel()
            countdownJob = null
            _state.value = SleepTimerState(
                mode = SleepTimerMode.END_OF_PROGRAM,
                remainingSeconds = 0,
                selectedMinutes = 0,
            )
        }
    }

    fun cancel() {
        synchronized(lock) {
            countdownJob?.cancel()
            countdownJob = null
            _state.value = SleepTimerState()
        }
    }

    /** Cycles through Off -> 15m -> 30m -> 60m -> 90m -> EndOfProgram -> Off. */
    fun cyclePreset(): SleepTimerState {
        val current = _state.value
        when (current.mode) {
            SleepTimerMode.OFF -> setMinutes(PRESET_MINUTES.first())
            SleepTimerMode.MINUTES -> {
                val next = PRESET_MINUTES.firstOrNull { it > current.selectedMinutes }
                if (next != null) setMinutes(next) else setEndOfProgram()
            }
            SleepTimerMode.END_OF_PROGRAM -> cancel()
        }
        return _state.value
    }

    /** Fires timer expiry immediately if armed in [SleepTimerMode.END_OF_PROGRAM]. */
    fun notifyContentEnded(): Boolean {
        synchronized(lock) {
            if (_state.value.mode != SleepTimerMode.END_OF_PROGRAM) return false
            countdownJob?.cancel()
            countdownJob = null
            _state.value = SleepTimerState()
            _expiredEvents.tryEmit(Unit)
            return true
        }
    }

    companion object {
        val PRESET_MINUTES = listOf(15, 30, 60, 90)
    }
}
