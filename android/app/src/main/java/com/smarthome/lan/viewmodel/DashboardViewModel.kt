package com.smarthome.lan.viewmodel

import android.graphics.Bitmap
import android.net.wifi.WifiManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smarthome.lan.cloud.CloudDevice
import com.smarthome.lan.cloud.CloudResult
import com.smarthome.lan.cloud.TuyaCloudClient
import com.smarthome.lan.cloud.XiaomiCloudClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.smarthome_ffi.DehumidifierMode
import uniffi.smarthome_ffi.DeviceCategory
import uniffi.smarthome_ffi.DeviceConfigInput
import uniffi.smarthome_ffi.DeviceSnapshotFfi
import uniffi.smarthome_ffi.DiscoveredDeviceFfi
import uniffi.smarthome_ffi.FfiException
import uniffi.smarthome_ffi.Protocol
import uniffi.smarthome_ffi.SmartHomeClient

/** Saved when the cloud gives no usable LAN IP; the core never dials it. */
private const val UNKNOWN_IP = "0.0.0.0"

private val IPV4 = Regex("""((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)""")

/** Returns [ip] only if it is a private IPv4 literal (clouds may report the public WAN IP). */
private fun lanIpOrUnknown(ip: String): String =
    if (IPV4.matches(ip) && java.net.InetAddress.getByName(ip).isSiteLocalAddress) ip else UNKNOWN_IP

/** How often the dashboard re-polls every configured device over the LAN. */
private const val REFRESH_INTERVAL_MS = 5000L

enum class LanStatus { ONLINE, OFFLINE_ONLY, CHECKING }

data class DashboardUiState(
    val devices: List<DeviceSnapshotFfi> = emptyList(),
    val lanStatus: LanStatus = LanStatus.CHECKING,
    val lastError: String? = null,
    val isScanning: Boolean = false,
    val hasScanned: Boolean = false,
    val discovered: List<DiscoveredDeviceFfi> = emptyList(),
    val defaultSubnets: List<String> = emptyList(),
    val isFetchingCloud: Boolean = false,
    val cloudMessage: String? = null,
    val cloudDevices: List<CloudDevice> = emptyList(),
    val qrBitmap: Bitmap? = null,
    val qrLoginUrl: String? = null,
    val isQrPolling: Boolean = false,
    val qrSavedSuccess: Boolean = false,
    val testLanStatus: String? = null,
    val deviceTestResult: String? = null,
    val snackMessage: String? = null,
)

class DashboardViewModel(
    private val client: SmartHomeClient,
    private val multicastLockProvider: () -> WifiManager.MulticastLock? = { null },
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    private var qrPollJob: Job? = null

    init {
        loadDefaultSubnets()
        startAutoRefresh()
    }

    fun clearSnack() {
        _state.update { it.copy(snackMessage = null) }
    }

    fun clearDeviceTestResult() {
        _state.update { it.copy(deviceTestResult = null) }
    }

    private fun loadDefaultSubnets() {
        viewModelScope.launch {
            val subnets = runCatching { withContext(Dispatchers.IO) { client.localSubnets() } }.getOrDefault(emptyList())
            _state.update { it.copy(defaultSubnets = subnets) }
        }
    }

    private fun startAutoRefresh() {
        viewModelScope.launch {
            while (true) {
                refreshOnce()
                kotlinx.coroutines.delay(REFRESH_INTERVAL_MS)
            }
        }
    }

    private suspend fun refreshOnce() {
        try {
            withContext(Dispatchers.IO) { client.refreshAll() }
            val snapshots = withContext(Dispatchers.IO) { client.snapshots() }
            _state.update {
                it.copy(
                    devices = snapshots,
                    lanStatus = if (snapshots.isEmpty() || snapshots.any { d -> d.online }) LanStatus.ONLINE else LanStatus.OFFLINE_ONLY,
                    lastError = null,
                )
            }
        } catch (e: FfiException) {
            _state.update { it.copy(lanStatus = LanStatus.OFFLINE_ONLY, lastError = e.message) }
        }
    }

    fun refreshNow() = viewModelScope.launch { refreshOnce() }

    fun scanSubnet(cidr: String) {
        viewModelScope.launch {
            _state.update { it.copy(isScanning = true, hasScanned = false, lastError = null) }
            val lock = multicastLockProvider()
            val result = try {
                runCatching { withContext(Dispatchers.IO) { client.discover(cidr) } }
            } finally {
                runCatching { lock?.release() }
            }
            _state.update {
                it.copy(
                    isScanning = false,
                    hasScanned = true,
                    discovered = result.getOrDefault(emptyList()),
                    lastError = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun startXiaomiQrLogin(region: String) {
        qrPollJob?.cancel()
        qrPollJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isFetchingCloud = true,
                    isQrPolling = false,
                    qrSavedSuccess = false,
                    qrBitmap = null,
                    qrLoginUrl = null,
                    cloudMessage = "Đang tạo mã QR từ Xiaomi…",
                )
            }
            val qrRes = withContext(Dispatchers.IO) { XiaomiCloudClient.startQrLogin() }
            when (qrRes) {
                is CloudResult.Error -> {
                    _state.update {
                        it.copy(
                            isFetchingCloud = false,
                            isQrPolling = false,
                            cloudMessage = qrRes.message,
                        )
                    }
                    return@launch
                }
                is CloudResult.Success -> {
                    val session = qrRes.data
                    _state.update {
                        it.copy(
                            isFetchingCloud = false,
                            isQrPolling = true,
                            qrBitmap = session.qrBitmap,
                            qrLoginUrl = session.loginUrl,
                            cloudMessage = "Quét mã QR bằng app Mi Home (hoặc nhấn Mở link đăng nhập) và xác nhận…",
                        )
                    }
                    when (val pollRes = withContext(Dispatchers.IO) { XiaomiCloudClient.pollQrLogin(session) }) {
                        is CloudResult.Error -> {
                            _state.update {
                                it.copy(
                                    isQrPolling = false,
                                    cloudMessage = pollRes.message,
                                )
                            }
                        }
                        is CloudResult.Success -> {
                            _state.update {
                                it.copy(
                                    isQrPolling = false,
                                    isFetchingCloud = true,
                                    cloudMessage = "Xác nhận thành công! Đang lấy danh sách thiết bị & token (region: $region)…",
                                )
                            }
                            when (val devRes = withContext(Dispatchers.IO) {
                                XiaomiCloudClient.fetchDevicesWithSession(pollRes.data, region)
                            }) {
                                is CloudResult.Error -> {
                                    _state.update {
                                        it.copy(
                                            isFetchingCloud = false,
                                            cloudMessage = devRes.message,
                                        )
                                    }
                                }
                                is CloudResult.Success -> {
                                    val fetched = devRes.data
                                    var savedCount = 0
                                    var missingIp = 0
                                    withContext(Dispatchers.IO) {
                                        fetched.forEach { d ->
                                            runCatching {
                                                val cfg = keepUserEdits(cloudDeviceToConfig(d))
                                                client.addOrUpdateDevice(cfg)
                                                cfg
                                            }.onSuccess {
                                                savedCount++
                                                if (it.ip == UNKNOWN_IP) missingIp++
                                            }
                                        }
                                    }
                                    refreshOnce()
                                    _state.update {
                                        it.copy(
                                            isFetchingCloud = false,
                                            cloudDevices = fetched,
                                            qrSavedSuccess = savedCount > 0,
                                            cloudMessage = if (fetched.isEmpty()) {
                                                "Đăng nhập thành công nhưng không có thiết bị nào ở region \"$region\"."
                                            } else {
                                                "Đã tự động lưu $savedCount/${fetched.size} thiết bị Xiaomi (kèm miIO token) để điều khiển LAN offline!" +
                                                    if (missingIp > 0) " $missingIp thiết bị chưa có IP LAN, hãy sửa để nhập." else ""
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun loginTuya(region: String, accessId: String, accessSecret: String, uidOrDeviceId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isFetchingCloud = true, cloudMessage = null) }
            when (val res = withContext(Dispatchers.IO) { TuyaCloudClient.fetchDevices(region, accessId, accessSecret, uidOrDeviceId) }) {
                is CloudResult.Success -> _state.update {
                    it.copy(
                        isFetchingCloud = false,
                        cloudDevices = res.data,
                        cloudMessage = if (res.data.isEmpty()) "Không tìm thấy thiết bị Tuya có local_key." else "Tìm thấy ${res.data.size} thiết bị Tuya!",
                    )
                }
                is CloudResult.Error -> _state.update {
                    it.copy(isFetchingCloud = false, cloudMessage = res.message)
                }
            }
        }
    }

    private fun cloudDeviceToConfig(device: CloudDevice): DeviceConfigInput {
        val m = device.modelOrCategory.lowercase()
        val n = device.name.lowercase()
        val category = when {
            m.contains(".derh.") || m.contains(".humidifier.") ||
                m.contains("dehumid") || m.contains("csj") ||
                n.contains("độ ẩm") || n.contains("hút ẩm") -> DeviceCategory.DEHUMIDIFIER
            m.contains(".sensor_ht.") || m.startsWith("miaomiaoce.") || m.startsWith("cgllc.") ->
                DeviceCategory.SENSOR_ONLY
            m.contains(".airpurifier.") -> DeviceCategory.AIR_PURIFIER
            m.contains(".fan.") -> DeviceCategory.FAN
            m.contains(".plug.") || m.contains(".switch.") -> DeviceCategory.PLUG
            m.contains(".light.") || m.startsWith("yeelink.") || m.startsWith("philips.") -> DeviceCategory.LIGHT
            m.startsWith("xiaomi.repeater.") || m.startsWith("xiaomi.router.") ||
                m.contains("repeater") || m.contains("router") -> DeviceCategory.WIFI_REPEATER
            m.startsWith("chuangmi.ir.") || m.contains(".ir.") -> DeviceCategory.IR_BLASTER
            else -> DeviceCategory.OTHER
        }
        return if (device.protocol == "xiaomi") {
            DeviceConfigInput(
                id = device.id,
                name = device.name,
                room = "Xiaomi",
                protocol = Protocol.XIAOMI_MIIO,
                ip = lanIpOrUnknown(device.ip),
                miioTokenHex = device.tokenOrKey,
                tuyaDeviceId = null,
                tuyaLocalKey = null,
                tuyaVersion = null,
                category = category,
            )
        } else {
            DeviceConfigInput(
                id = device.id,
                name = device.name,
                room = "Tuya",
                protocol = Protocol.TUYA_LOCAL,
                ip = lanIpOrUnknown(device.ip),
                miioTokenHex = null,
                tuyaDeviceId = device.id,
                tuyaLocalKey = device.tokenOrKey,
                tuyaVersion = device.tuyaVersion ?: "3.3",
                category = category,
            )
        }
    }

    /** Re-importing refreshes the token/key but keeps what the user has edited. Call on IO. */
    private fun keepUserEdits(fresh: DeviceConfigInput): DeviceConfigInput {
        val old = client.getDeviceConfig(fresh.id) ?: return fresh
        return fresh.copy(
            name = old.name,
            room = old.room,
            ip = if (old.ip == UNKNOWN_IP) fresh.ip else old.ip,
            category = if (old.category == DeviceCategory.OTHER) fresh.category else old.category,
            tuyaVersion = old.tuyaVersion ?: fresh.tuyaVersion,
        )
    }

    fun importCloudDevice(device: CloudDevice) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val cfg = keepUserEdits(cloudDeviceToConfig(device))
                    client.addOrUpdateDevice(cfg)
                    cfg
                }
            }
            val message = result.fold(
                onSuccess = {
                    if (it.ip == UNKNOWN_IP) "Đã thêm \"${it.name}\". Hãy sửa thiết bị để nhập IP LAN."
                    else "Đã thêm \"${it.name}\"!"
                },
                onFailure = { "Không thêm được: ${it.message}" },
            )
            _state.update { it.copy(cloudMessage = message) }
            refreshOnce()
        }
    }

    fun addDevice(config: DeviceConfigInput) {
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { client.addOrUpdateDevice(config) } }
            _state.update {
                it.copy(
                    lastError = result.exceptionOrNull()?.message,
                    snackMessage = result.exceptionOrNull()?.message,
                )
            }
            refreshOnce()
        }
    }

    suspend fun getDeviceConfig(deviceId: String): DeviceConfigInput? {
        return runCatching { withContext(Dispatchers.IO) { client.getDeviceConfig(deviceId) } }.getOrNull()
    }

    fun removeDevice(deviceId: String) {
        viewModelScope.launch {
            val res = runCatching { withContext(Dispatchers.IO) { client.removeDevice(deviceId) } }
            val updated = withContext(Dispatchers.IO) { client.snapshots() }
            _state.update { s ->
                s.copy(
                    devices = updated.filterNot { it.deviceId == deviceId },
                    cloudDevices = s.cloudDevices.filterNot { it.id == deviceId },
                    lastError = res.exceptionOrNull()?.message,
                    snackMessage = if (res.isSuccess) "Đã xóa thiết bị." else res.exceptionOrNull()?.message,
                )
            }
            refreshOnce()
        }
    }

    fun clearAllDevices() {
        viewModelScope.launch {
            val ids = (_state.value.devices.map { it.deviceId } + _state.value.cloudDevices.map { it.id }).distinct()
            withContext(Dispatchers.IO) {
                ids.forEach { id -> runCatching { client.removeDevice(id) } }
            }
            _state.update {
                it.copy(
                    devices = emptyList(),
                    cloudDevices = emptyList(),
                    cloudMessage = "Đã xóa toàn bộ thiết bị & token.",
                    testLanStatus = null,
                )
            }
            refreshOnce()
        }
    }

    fun testSingleDeviceLan(deviceId: String) {
        viewModelScope.launch {
            _state.update { it.copy(deviceTestResult = "Đang kiểm tra kết nối LAN…") }
            val res = runCatching { withContext(Dispatchers.IO) { client.testDeviceLan(deviceId) } }
            val msg = res.getOrElse { "Lỗi: ${it.message ?: it::class.java.simpleName}" }
            _state.update { it.copy(deviceTestResult = msg, snackMessage = msg) }
            refreshOnce()
        }
    }

    fun testLanConnections() {
        viewModelScope.launch {
            _state.update { it.copy(testLanStatus = "Đang kiểm tra kết nối LAN…") }
            refreshOnce()
            val snaps = _state.value.devices
            val online = snaps.count { it.online }
            _state.update {
                it.copy(
                    testLanStatus = if (snaps.isEmpty()) {
                        "Chưa có thiết bị nào để kiểm tra."
                    } else {
                        "Kết quả Test LAN: $online/${snaps.size} thiết bị Online."
                    },
                )
            }
        }
    }

    fun setDehumidifier(
        deviceId: String,
        powerOn: Boolean? = null,
        targetHumidity: UByte? = null,
        mode: DehumidifierMode? = null,
        plasmaOn: Boolean? = null,
        autoDryOn: Boolean? = null,
        turnOffDelayMin: UInt? = null,
    ) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    client.setDehumidifier(
                        deviceId,
                        powerOn,
                        targetHumidity,
                        mode,
                        plasmaOn,
                        autoDryOn,
                        turnOffDelayMin,
                    )
                }
            }
            val updated = withContext(Dispatchers.IO) { client.snapshots() }
            _state.update {
                it.copy(
                    devices = updated,
                    lastError = result.exceptionOrNull()?.message,
                    snackMessage = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun sendIrCommand(hubDeviceId: String, codeName: String) {
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { client.sendIrCommand(hubDeviceId, codeName) } }
            _state.update {
                it.copy(
                    lastError = result.exceptionOrNull()?.message,
                    snackMessage = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    suspend fun fetchTuyaLocalKey(
        accessId: String,
        accessSecret: String,
        region: String,
        deviceId: String,
    ): Result<String> {
        return runCatching {
            withContext(Dispatchers.IO) {
                client.fetchTuyaLocalKey(accessId, accessSecret, region, deviceId)
            }
        }
    }
}
