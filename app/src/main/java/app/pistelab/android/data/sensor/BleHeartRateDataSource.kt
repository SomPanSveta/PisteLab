package app.pistelab.android.data.sensor

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import app.pistelab.android.domain.engine.BleHeartRateParser
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoveredHrDevice(
    val address: String,
    val name: String,
    val rssi: Int
)

enum class BleHrConnectionStatus {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    CONNECTED
}

data class BleHeartRateState(
    val status: BleHrConnectionStatus = BleHrConnectionStatus.DISCONNECTED,
    val connectedAddress: String? = null,
    val connectedName: String? = null,
    val currentBpm: Int? = null,
    val discoveredDevices: List<DiscoveredHrDevice> = emptyList()
)

/**
 * Native Android BLE GATT client for standard Bluetooth SIG Heart Rate Service (`0x180D`,
 * Measurement Characteristic `0x2A37`).
 *
 * Gracefully no-ops when Bluetooth is unavailable, powered off, or runtime permissions
 * (`BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT` on Android 12+, `ACCESS_FINE_LOCATION` on API 26–30)
 * have not been granted.
 */
@Singleton
class BleHeartRateDataSource @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val bluetoothManager: BluetoothManager? by lazy {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    }

    private val bluetoothAdapter: BluetoothAdapter?
        get() = runCatching { bluetoothManager?.adapter }.getOrNull()

    private val _state = MutableStateFlow(BleHeartRateState())
    val state: StateFlow<BleHeartRateState> = _state.asStateFlow()

    private var activeGatt: BluetoothGatt? = null
    private var activeScanCallback: ScanCallback? = null
    private var scanTimeoutJob: Job? = null
    private var reconnectJob: Job? = null

    @Volatile
    private var desiredDeviceAddress: String? = null

    @Volatile
    private var desiredDeviceName: String? = null

    val isBleSupported: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    val isBluetoothEnabled: Boolean
        get() = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

    fun hasScanPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }

    fun hasConnectPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    @SuppressLint("MissingPermission")
    fun startScan(durationMs: Long = DEFAULT_SCAN_DURATION_MS): Boolean {
        if (!isBleSupported || !isBluetoothEnabled || !hasScanPermission()) return false
        val scanner = runCatching { bluetoothAdapter?.bluetoothLeScanner }.getOrNull() ?: return false

        stopScan()

        val foundMap = LinkedHashMap<String, DiscoveredHrDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val address = device.address ?: return
                val name = runCatching {
                    result.scanRecord?.deviceName
                        ?: if (hasConnectPermission()) device.name else null
                }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: "HR Sensor (${address.takeLast(5)})"

                foundMap[address] = DiscoveredHrDevice(
                    address = address,
                    name = name,
                    rssi = result.rssi
                )
                _state.update {
                    it.copy(
                        discoveredDevices = foundMap.values.sortedByDescending { d -> d.rssi }
                    )
                }
            }

            override fun onScanFailed(errorCode: Int) {
                stopScan()
            }
        }

        val filters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(HEART_RATE_SERVICE_UUID))
                .build()
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        activeScanCallback = callback
        _state.update {
            it.copy(
                status = if (it.status == BleHrConnectionStatus.CONNECTED) {
                    BleHrConnectionStatus.CONNECTED
                } else {
                    BleHrConnectionStatus.SCANNING
                },
                discoveredDevices = emptyList()
            )
        }

        return try {
            scanner.startScan(filters, settings, callback)
            scanTimeoutJob = scope.launch {
                delay(durationMs)
                stopScan()
            }
            true
        } catch (_: SecurityException) {
            activeScanCallback = null
            _state.update {
                it.copy(
                    status = if (activeGatt != null) BleHrConnectionStatus.CONNECTED else BleHrConnectionStatus.DISCONNECTED
                )
            }
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        val cb = activeScanCallback ?: return
        activeScanCallback = null
        if (hasScanPermission()) {
            runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(cb) }
        }
        _state.update { current ->
            if (current.status == BleHrConnectionStatus.SCANNING) {
                current.copy(status = BleHrConnectionStatus.DISCONNECTED)
            } else {
                current
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(address: String, displayName: String? = null) {
        if (!isBleSupported || !isBluetoothEnabled || !hasConnectPermission()) return
        val cleanAddress = address.trim()
        if (cleanAddress.isEmpty()) return

        stopScan()
        reconnectJob?.cancel()
        desiredDeviceAddress = cleanAddress
        desiredDeviceName = displayName

        if (activeGatt != null && _state.value.connectedAddress == cleanAddress &&
            _state.value.status == BleHrConnectionStatus.CONNECTED
        ) {
            return
        }

        closeGattInternal()

        val device = runCatching { bluetoothAdapter?.getRemoteDevice(cleanAddress) }.getOrNull()
            ?: return
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "HR Sensor"

        _state.update {
            it.copy(
                status = BleHrConnectionStatus.CONNECTING,
                connectedAddress = cleanAddress,
                connectedName = resolvedName,
                currentBpm = null
            )
        }

        try {
            activeGatt = device.connectGatt(
                context,
                false,
                buildGattCallback(cleanAddress, resolvedName),
                BluetoothDevice.TRANSPORT_LE
            )
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    status = BleHrConnectionStatus.DISCONNECTED,
                    currentBpm = null
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        desiredDeviceAddress = null
        desiredDeviceName = null
        reconnectJob?.cancel()
        reconnectJob = null
        stopScan()
        closeGattInternal()
        _state.update {
            it.copy(
                status = BleHrConnectionStatus.DISCONNECTED,
                connectedAddress = null,
                connectedName = null,
                currentBpm = null
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGattInternal() {
        val gatt = activeGatt
        activeGatt = null
        if (gatt != null && hasConnectPermission()) {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun buildGattCallback(address: String, deviceName: String): BluetoothGattCallback =
        object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    _state.update {
                        it.copy(
                            status = BleHrConnectionStatus.CONNECTED,
                            connectedAddress = address,
                            connectedName = deviceName
                        )
                    }
                    if (hasConnectPermission()) {
                        runCatching { gatt.discoverServices() }
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    closeGattInternal()
                    _state.update {
                        it.copy(
                            status = BleHrConnectionStatus.DISCONNECTED,
                            currentBpm = null
                        )
                    }
                    scheduleReconnectIfDesired()
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS || !hasConnectPermission()) return
                val hrService = gatt.getService(HEART_RATE_SERVICE_UUID) ?: return
                val hrChar = hrService.getCharacteristic(HEART_RATE_MEASUREMENT_UUID) ?: return
                runCatching {
                    gatt.setCharacteristicNotification(hrChar, true)
                    val cccd = hrChar.getDescriptor(CCCD_UUID) ?: return@runCatching
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                }
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                if (characteristic.uuid == HEART_RATE_MEASUREMENT_UUID) {
                    handleMeasurementBytes(value)
                }
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                    characteristic.uuid == HEART_RATE_MEASUREMENT_UUID
                ) {
                    @Suppress("DEPRECATION")
                    val raw = characteristic.value ?: return
                    handleMeasurementBytes(raw)
                }
            }
        }

    private fun handleMeasurementBytes(payload: ByteArray) {
        val bpm = BleHeartRateParser.parseBpmOrNull(payload) ?: return
        _state.update {
            it.copy(
                status = BleHrConnectionStatus.CONNECTED,
                currentBpm = bpm
            )
        }
    }

    private fun scheduleReconnectIfDesired() {
        val targetAddress = desiredDeviceAddress ?: return
        val targetName = desiredDeviceName
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(RECONNECT_DELAY_MS)
            if (desiredDeviceAddress == targetAddress && isBluetoothEnabled && hasConnectPermission()) {
                connectToDevice(targetAddress, targetName)
            }
        }
    }

    companion object {
        val HEART_RATE_SERVICE_UUID: UUID =
            UUID.fromString("0000180D-0000-1000-8000-00805F9B34FB")
        val HEART_RATE_MEASUREMENT_UUID: UUID =
            UUID.fromString("00002A37-0000-1000-8000-00805F9B34FB")
        val CCCD_UUID: UUID =
            UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
        private const val DEFAULT_SCAN_DURATION_MS = 10_000L
        private const val RECONNECT_DELAY_MS = 5_000L
    }
}
