package app.pistelab.android.data.sensor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import app.pistelab.android.domain.engine.EndurancePolicy
import app.pistelab.android.domain.engine.EnduranceStatus
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Monitors device battery charge, cold-weather battery temperature, OS power-saver mode, and
 * API 29+ thermal throttling (`PowerManager.OnThermalStatusChangedListener`), combining them with
 * the user's manual Endurance toggle into a live [StateFlow] of [EnduranceStatus].
 */
@Singleton
class EnduranceMonitor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    userPreferencesRepository: UserPreferencesRepository
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val powerManager: PowerManager? by lazy {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    private data class DevicePowerSnapshot(
        val batteryPercent: Int? = null,
        val isCharging: Boolean = false,
        val batteryTempCelsius: Float? = null,
        val isPowerSaveMode: Boolean = false,
        val thermalStatusLevel: Int = 0
    )

    private val devicePowerFlow: Flow<DevicePowerSnapshot> = callbackFlow {
        var current = readCurrentPowerSnapshot()
        trySend(current)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                current = when (intent.action) {
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else current.batteryPercent
                        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL
                        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                        val tempC = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0f else current.batteryTempCelsius
                        current.copy(
                            batteryPercent = pct,
                            isCharging = charging,
                            batteryTempCelsius = tempC
                        )
                    }
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                        current.copy(isPowerSaveMode = powerManager?.isPowerSaveMode == true)
                    }
                    else -> current
                }
                trySend(current)
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }

        var thermalListener: Any? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = powerManager
            if (pm != null) {
                val listener = PowerManager.OnThermalStatusChangedListener { thermalStatus ->
                    current = current.copy(thermalStatusLevel = thermalStatus)
                    trySend(current)
                }
                thermalListener = listener
                runCatching { pm.addThermalStatusListener(listener) }
            }
        }

        awaitClose {
            runCatching { context.unregisterReceiver(receiver) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener
                if (listener != null) {
                    runCatching { powerManager?.removeThermalStatusListener(listener) }
                }
            }
        }
    }.distinctUntilChanged()

    val status: StateFlow<EnduranceStatus> = combine(
        userPreferencesRepository.userPreferences.map { it.enduranceModeEnabled }.distinctUntilChanged(),
        devicePowerFlow
    ) { manualEnabled, power ->
        EndurancePolicy.evaluate(
            manualEnabled = manualEnabled,
            batteryPercent = power.batteryPercent,
            isCharging = power.isCharging,
            batteryTempCelsius = power.batteryTempCelsius,
            thermalStatusLevel = power.thermalStatusLevel,
            isSystemPowerSaveMode = power.isPowerSaveMode
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
        initialValue = EnduranceStatus()
    )

    private fun readCurrentPowerSnapshot(): DevicePowerSnapshot {
        val batteryIntent = runCatching {
            ContextCompat.registerReceiver(
                context,
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else null
        val chargeStatus = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = chargeStatus == BatteryManager.BATTERY_STATUS_CHARGING ||
            chargeStatus == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?: Int.MIN_VALUE
        val tempC = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0f else null
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        } else {
            0
        }

        return DevicePowerSnapshot(
            batteryPercent = pct,
            isCharging = charging,
            batteryTempCelsius = tempC,
            isPowerSaveMode = runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false),
            thermalStatusLevel = thermal
        )
    }
}
