package com.smarthome.lan.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smarthome.lan.ui.theme.HumidityBlue
import com.smarthome.lan.ui.theme.TempOrange
import com.smarthome.lan.ui.theme.ThemeMode
import com.smarthome.lan.viewmodel.DashboardViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uniffi.smarthome_ffi.DehumidifierMode
import uniffi.smarthome_ffi.DeviceCategory
import uniffi.smarthome_ffi.DeviceConfigInput
import uniffi.smarthome_ffi.DeviceSnapshotFfi
import uniffi.smarthome_ffi.Protocol

private enum class Tab { HOME, ROOMS, AUTOMATION, ACCOUNTS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartHomeDashboard(
    viewModel: DashboardViewModel,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var lang by remember {
        mutableStateOf(
            context.getSharedPreferences("smarthome_prefs", Context.MODE_PRIVATE)
                .getString("lang", "vi") ?: "vi",
        )
    }
    val strings = remember(lang) { appStrings(lang) }

    var tab by remember { mutableStateOf(Tab.HOME) }
    var selectedRoomFilter by remember { mutableStateOf<String?>(null) }
    var showDiscoverSheet by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    var editingDevice by remember { mutableStateOf<DeviceConfigInput?>(null) }
    var showAddModal by remember { mutableStateOf(false) }
    var selectedDeviceId by remember { mutableStateOf<String?>(null) }
    val selectedDevice = state.devices.firstOrNull { it.deviceId == selectedDeviceId }

    LaunchedEffect(state.snackMessage) {
        val msg = state.snackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnack()
        }
    }

    fun openDeviceSettings(deviceId: String) {
        scope.launch {
            viewModel.clearDeviceTestResult()
            editingDevice = viewModel.getDeviceConfig(deviceId)
            showAddModal = true
        }
    }

    val topTitle = when (tab) {
        Tab.HOME -> strings.appTitle
        Tab.ROOMS -> strings.roomsTitle
        Tab.AUTOMATION -> strings.automationTitle
        Tab.ACCOUNTS -> strings.tabAccounts
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            topTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        NetworkStatusBadge(
                            status = state.lanStatus,
                            strings = strings,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showDiscoverSheet = true }) {
                        Icon(Icons.Filled.Radar, contentDescription = strings.homeQuickScan)
                    }
                    IconButton(onClick = { viewModel.refreshNow() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = strings.refreshNow)
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = tab == Tab.HOME,
                    onClick = { tab = Tab.HOME },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text(strings.tabHome, maxLines = 1) },
                )
                NavigationBarItem(
                    selected = tab == Tab.ROOMS,
                    onClick = { tab = Tab.ROOMS },
                    icon = { Icon(Icons.Filled.MeetingRoom, contentDescription = null) },
                    label = { Text(strings.tabRooms, maxLines = 1) },
                )
                NavigationBarItem(
                    selected = tab == Tab.AUTOMATION,
                    onClick = { tab = Tab.AUTOMATION },
                    icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                    label = { Text(strings.tabAutomation, maxLines = 1) },
                )
                NavigationBarItem(
                    selected = tab == Tab.ACCOUNTS,
                    onClick = { tab = Tab.ACCOUNTS },
                    icon = { Icon(Icons.Filled.AccountCircle, contentDescription = null) },
                    label = { Text(strings.tabAccounts, maxLines = 1) },
                )
            }
        },
        floatingActionButton = {
            if (tab == Tab.HOME) {
                FloatingActionButton(
                    onClick = { editingDevice = null; viewModel.clearDeviceTestResult(); showAddModal = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = strings.addDevice)
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.HOME -> PullToRefreshBox(
                    isRefreshing = isPullRefreshing,
                    onRefresh = {
                        scope.launch {
                            isPullRefreshing = true
                            viewModel.refreshNow()
                            delay(600)
                            isPullRefreshing = false
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    HomeGridBody(
                        state = state,
                        strings = strings,
                        selectedRoom = selectedRoomFilter,
                        onSelectRoom = { selectedRoomFilter = it },
                        onOpenDiscover = { showDiscoverSheet = true },
                        onPower = { id, on -> viewModel.setDehumidifier(id, powerOn = on) },
                        onSelectDevice = { d ->
                            viewModel.clearDeviceTestResult()
                            selectedDeviceId = d.deviceId
                        },
                    )
                }
                Tab.ROOMS -> RoomsScreen(
                    devices = state.devices,
                    strings = strings,
                    onSelectRoom = { room ->
                        selectedRoomFilter = room
                        tab = Tab.HOME
                    },
                )
                Tab.AUTOMATION -> AutomationScreen(strings = strings)
                Tab.ACCOUNTS -> Column(Modifier.fillMaxSize()) {
                    ThemeSelectorBar(
                        strings = strings,
                        themeMode = themeMode,
                        onThemeModeChange = onThemeModeChange,
                    )
                    CloudLoginScreen(
                        strings = strings,
                        onLangChange = { lang = it },
                        isFetching = state.isFetchingCloud,
                        isQrPolling = state.isQrPolling,
                        qrBitmap = state.qrBitmap,
                        qrLoginUrl = state.qrLoginUrl,
                        message = state.cloudMessage,
                        cloudDevices = state.cloudDevices,
                        savedDevices = state.devices,
                        testLanStatus = state.testLanStatus,
                        onStartXiaomiQrLogin = { r -> viewModel.startXiaomiQrLogin(r) },
                        onLoginTuya = { r, id, sec, target -> viewModel.loginTuya(r, id, sec, target) },
                        onImportDevice = { d -> viewModel.importCloudDevice(d) },
                        onEditSavedDevice = { id -> openDeviceSettings(id) },
                        onRemoveDevice = { id -> viewModel.removeDevice(id) },
                        onClearAllDevices = { viewModel.clearAllDevices() },
                        onTestLan = { viewModel.testLanConnections() },
                    )
                }
            }
        }
    }

    if (showDiscoverSheet) {
        ModalBottomSheet(onDismissRequest = { showDiscoverSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                DiscoveryScreen(
                    strings = strings,
                    defaultSubnets = state.defaultSubnets,
                    isScanning = state.isScanning,
                    hasScanned = state.hasScanned,
                    lastError = state.lastError,
                    discovered = state.discovered,
                    onScan = { viewModel.scanSubnet(it) },
                    onConfigure = { device ->
                        showDiscoverSheet = false
                        editingDevice = DeviceConfigInput(
                            id = device.deviceId ?: java.util.UUID.randomUUID().toString().take(8),
                            name = "",
                            room = "",
                            protocol = if (device.kind.contains("Miio", ignoreCase = true)) Protocol.XIAOMI_MIIO else Protocol.TUYA_LOCAL,
                            ip = device.ip,
                            miioTokenHex = null,
                            tuyaDeviceId = device.deviceId,
                            tuyaLocalKey = null,
                            tuyaVersion = device.version ?: "3.3",
                            category = DeviceCategory.OTHER,
                        )
                        showAddModal = true
                    },
                )
            }
        }
    }

    if (showAddModal) {
        DeviceSettingsModal(
            existing = editingDevice,
            strings = strings,
            testResult = state.deviceTestResult,
            onTestLan = { id -> viewModel.testSingleDeviceLan(id) },
            onFetchTuyaKey = { accessId, accessSecret, region, deviceId ->
                viewModel.fetchTuyaLocalKey(accessId, accessSecret, region, deviceId)
            },
            onDelete = { id ->
                viewModel.removeDevice(id)
                if (selectedDeviceId == id) selectedDeviceId = null
            },
            onDismiss = { showAddModal = false },
            onSave = {
                viewModel.addDevice(it)
                showAddModal = false
            },
        )
    }

    if (selectedDevice != null) {
        ModalBottomSheet(onDismissRequest = { selectedDeviceId = null }) {
            if (selectedDevice.category == "dehumidifier" || selectedDevice.kind == "dehumidifier") {
                DehumidifierBottomSheetContent(
                    device = selectedDevice,
                    strings = strings,
                    lastError = state.lastError,
                    viewModel = viewModel,
                    onOpenSettings = { openDeviceSettings(selectedDevice.deviceId) },
                )
            } else {
                GenericBottomSheetContent(
                    device = selectedDevice,
                    strings = strings,
                    testResult = state.deviceTestResult,
                    onTestLan = { viewModel.testSingleDeviceLan(selectedDevice.deviceId) },
                    onOpenSettings = { openDeviceSettings(selectedDevice.deviceId) },
                    onDelete = {
                        viewModel.removeDevice(selectedDevice.deviceId)
                        selectedDeviceId = null
                    },
                )
            }
        }
    }
}

@Composable
private fun ThemeSelectorBar(
    strings: AppStrings,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = strings.themeLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 4.dp),
        )
        FilterChip(
            selected = themeMode == ThemeMode.SYSTEM,
            onClick = { onThemeModeChange(ThemeMode.SYSTEM) },
            label = { Text(strings.themeSystem, maxLines = 1) },
        )
        FilterChip(
            selected = themeMode == ThemeMode.LIGHT,
            onClick = { onThemeModeChange(ThemeMode.LIGHT) },
            label = { Text(strings.themeLight, maxLines = 1) },
        )
        FilterChip(
            selected = themeMode == ThemeMode.DARK,
            onClick = { onThemeModeChange(ThemeMode.DARK) },
            label = { Text(strings.themeDark, maxLines = 1) },
        )
    }
}

@Composable
private fun HomeGridBody(
    state: com.smarthome.lan.viewmodel.DashboardUiState,
    strings: AppStrings,
    selectedRoom: String?,
    onSelectRoom: (String?) -> Unit,
    onOpenDiscover: () -> Unit,
    onPower: (String, Boolean) -> Unit,
    onSelectDevice: (DeviceSnapshotFfi) -> Unit,
) {
    val rooms = remember(state.devices, strings.roomUnassigned) {
        groupByRoom(state.devices, strings.roomUnassigned).keys.toList()
    }
    val visibleDevices = remember(state.devices, selectedRoom, strings.roomUnassigned) {
        if (selectedRoom == null) state.devices
        else state.devices.filter { it.room.ifBlank { strings.roomUnassigned } == selectedRoom }
    }
    val onlineCount = state.devices.count { it.online }
    val avgTemp = state.devices
        .mapNotNull { it.dehumidifier?.currentTemperatureC?.takeIf { t -> t > -30f && t < 70f } }
        .takeIf { it.isNotEmpty() }?.average()?.toFloat()
    val avgHum = state.devices
        .mapNotNull { it.dehumidifier?.currentHumidityPct?.toInt() }
        .takeIf { it.isNotEmpty() }?.average()?.toInt()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Hero summary bar
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = strings.homeSummaryOnline(onlineCount, state.devices.size),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        if (avgTemp != null || avgHum != null) {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (avgTemp != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Thermostat,
                                            contentDescription = null,
                                            tint = TempOrange,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(strings.avgTempFmt(avgTemp), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                if (avgHum != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.WaterDrop,
                                            contentDescription = null,
                                            tint = HumidityBlue,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(strings.avgHumFmt(avgHum), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                    Surface(
                        onClick = onOpenDiscover,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Filled.Radar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                strings.homeQuickScan,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (!state.lastError.isNullOrBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "${strings.connectionErrorPrefix}${state.lastError}",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        if (state.devices.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        strings.emptyDashboard,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onOpenDiscover) {
                        Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.scanNow)
                    }
                }
            }
        } else {
            // Room filter chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedRoom == null,
                        onClick = { onSelectRoom(null) },
                        label = { Text(strings.allRooms, maxLines = 1) },
                    )
                    rooms.forEach { room ->
                        FilterChip(
                            selected = selectedRoom == room,
                            onClick = { onSelectRoom(room) },
                            label = { Text(room, maxLines = 1) },
                        )
                    }
                }
            }

            // 2-column device tile grid
            val rows = visibleDevices.chunked(2)
            rows.forEach { pair ->
                item(key = pair.joinToString("-") { it.deviceId }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { device ->
                            DeviceTileCard(
                                device = device,
                                strings = strings,
                                onClick = { onSelectDevice(device) },
                                onQuickPower = if (device.category == "dehumidifier" || device.kind == "dehumidifier") {
                                    { on -> onPower(device.deviceId, on) }
                                } else null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item {
            NoCloudFooterNote(
                strings = strings,
                modifier = Modifier.padding(top = 8.dp, bottom = 72.dp),
            )
        }
    }
}

@Composable
private fun DehumidifierBottomSheetContent(
    device: DeviceSnapshotFfi,
    strings: AppStrings,
    lastError: String?,
    viewModel: DashboardViewModel,
    onOpenSettings: () -> Unit,
) {
    val snap = device.dehumidifier
    var targetHum by remember(snap?.targetHumidityPct) {
        mutableFloatStateOf((snap?.targetHumidityPct ?: 50u).toFloat().coerceIn(40f, 80f))
    }
    var debugExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val fc = snap?.faultCode
        if (fc != null && fc > 0u) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    strings.faultMessage(fc),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (device.online) strings.onlineLan else strings.offlineLan,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (device.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = snap?.powerOn == true,
                    onCheckedChange = { on -> viewModel.setDehumidifier(device.deviceId, powerOn = on) },
                    enabled = device.online,
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = strings.deviceSettings)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(strings.temperature, style = MaterialTheme.typography.labelMedium)
                val temp = snap?.currentTemperatureC
                Text(
                    if (temp != null && temp > -30f && temp < 70f) "%.1f°C".format(temp) else "—",
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(strings.roomHumidity, style = MaterialTheme.typography.labelMedium)
                Text(
                    snap?.currentHumidityPct?.let { "$it%" } ?: "—",
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        }

        Text(strings.modeLabel, style = MaterialTheme.typography.titleSmall)
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = snap?.mode == DehumidifierMode.AUTO,
                    onClick = { viewModel.setDehumidifier(device.deviceId, mode = DehumidifierMode.AUTO) },
                    label = { Text(strings.modeAuto, maxLines = 1, softWrap = false) },
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = snap?.mode == DehumidifierMode.SLEEP,
                    onClick = { viewModel.setDehumidifier(device.deviceId, mode = DehumidifierMode.SLEEP) },
                    label = { Text(strings.modeSleep, maxLines = 1, softWrap = false) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = snap?.mode == DehumidifierMode.DRY_CLOTHES,
                    onClick = { viewModel.setDehumidifier(device.deviceId, mode = DehumidifierMode.DRY_CLOTHES) },
                    label = { Text(strings.modeDry, maxLines = 1, softWrap = false) },
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = snap?.mode == DehumidifierMode.CONTINUOUS,
                    onClick = { viewModel.setDehumidifier(device.deviceId, mode = DehumidifierMode.CONTINUOUS) },
                    label = { Text(strings.modeContinuous, maxLines = 1, softWrap = false) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Text(strings.targetHumidityFmt(targetHum.toInt()), style = MaterialTheme.typography.titleSmall)
        Slider(
            value = targetHum,
            onValueChange = { targetHum = it },
            valueRange = 40f..80f,
            enabled = device.online,
            onValueChangeFinished = {
                viewModel.setDehumidifier(
                    device.deviceId,
                    targetHumidity = targetHum.toInt().toUByte(),
                )
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(strings.plasmaIon, style = MaterialTheme.typography.bodyLarge)
                if (snap?.plasmaOn == null) {
                    Text(strings.notMapped, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(
                checked = snap?.plasmaOn == true,
                enabled = device.online && snap?.plasmaOn != null,
                onCheckedChange = { on -> viewModel.setDehumidifier(device.deviceId, plasmaOn = on) },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(strings.autoDry, style = MaterialTheme.typography.bodyLarge)
                if (snap?.autoDryOn == null) {
                    Text(strings.notMapped, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(
                checked = snap?.autoDryOn == true,
                enabled = device.online && snap?.autoDryOn != null,
                onCheckedChange = { on -> viewModel.setDehumidifier(device.deviceId, autoDryOn = on) },
            )
        }

        val delayMin = snap?.turnOffDelayMin
        if (delayMin != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(strings.turnOffDelay, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (delayMin > 0u) strings.delayMinutesFmt(delayMin.toInt()) else strings.delayOff,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (!lastError.isNullOrBlank()) {
            Text(
                "${strings.errorPrefix}$lastError",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Button(
            onClick = { viewModel.refreshNow() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(strings.refreshData)
        }

        TextButton(
            onClick = { debugExpanded = !debugExpanded },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(strings.debugSectionTitle)
            Icon(
                if (debugExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
            )
        }
        if (debugExpanded) {
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("IP: ${device.ip} · DID: ${device.deviceId}", style = MaterialTheme.typography.labelSmall)
                    Text("Model: ${device.model ?: "?"}", style = MaterialTheme.typography.labelSmall)
                    Text(
                        "Mappings: mode=${snap?.modeMapping ?: "—"} | plasma=${snap?.plasmaMapping ?: "—"}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    if (!device.rawDebugJson.isNullOrBlank()) {
                        Text(device.rawDebugJson!!, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun GenericBottomSheetContent(
    device: DeviceSnapshotFfi,
    strings: AppStrings,
    testResult: String?,
    onTestLan: () -> Unit,
    onOpenSettings: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${strings.categoryStrLabel(device.category)} · ${if (device.online) strings.onlineLan else strings.offlineLan}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (device.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = strings.deviceSettings)
            }
        }
        Text("IP: ${device.ip}\nDID: ${device.deviceId}\nModel: ${device.model ?: "?"}", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onTestLan, modifier = Modifier.fillMaxWidth()) {
            Text(strings.testFirmwareLan)
        }
        if (!testResult.isNullOrBlank()) {
            Text(testResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpenSettings, modifier = Modifier.weight(1f)) {
                Text(strings.editDevice, maxLines = 1, softWrap = false)
            }
            OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                Text(strings.delete, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
            }
        }
    }
}
