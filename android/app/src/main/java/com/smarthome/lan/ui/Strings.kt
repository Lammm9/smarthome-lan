package com.smarthome.lan.ui

import uniffi.smarthome_ffi.DehumidifierMode
import uniffi.smarthome_ffi.DeviceCategory

/**
 * Centralized bilingual UI strings (VI / EN).
 * Every screen reads from `appStrings(lang)` so switching languages in the
 * Accounts tab updates the entire app immediately without restarting.
 */
data class AppStrings(
    val isVi: Boolean,
    val appTitle: String,
    val tabHome: String,
    val tabRooms: String,
    val tabAutomation: String,
    val tabDiscover: String,
    val tabAccounts: String,
    val allRooms: String,
    val homeSummaryOnline: (Int, Int) -> String,
    val homeQuickScan: String,
    val devicesCountFmt: (Int) -> String,
    val roomsTitle: String,
    val roomsEmpty: String,
    val avgTempFmt: (Float) -> String,
    val avgHumFmt: (Int) -> String,
    val automationTitle: String,
    val automationTapToRun: String,
    val automationRules: String,
    val automationComingSoon: String,
    val themeLabel: String,
    val themeSystem: String,
    val themeLight: String,
    val themeDark: String,
    val powerOnLabel: String,
    val powerOffLabel: String,
    val lanBadgeOnline: String,
    val lanBadgeOffline: String,
    val lanBadgeChecking: String,
    val onlineLan: String,
    val offlineLan: String,
    val unreachableLan: String,
    val emptyDashboard: String,
    val noCloudFooter: String,
    val roomUnassigned: String,
    val connectionErrorPrefix: String,
    val refreshNow: String,
    val refreshData: String,
    val temperature: String,
    val roomHumidity: String,
    val currentHumidityFmt: (Int) -> String,
    val currentHumidityEmpty: String,
    val targetHumidityShortFmt: (Int) -> String,
    val targetHumidityFmt: (Int) -> String,
    val modeLabel: String,
    val modeAuto: String,
    val modeSleep: String,
    val modeDry: String,
    val modeContinuous: String,
    val plasmaIon: String,
    val autoDry: String,
    val turnOffDelay: String,
    val delayMinutesFmt: (Int) -> String,
    val delayOff: String,
    val notMapped: String,
    val debugSectionTitle: String,
    val editDevice: String,
    val addDevice: String,
    val deviceSettings: String,
    val fieldName: String,
    val fieldRoom: String,
    val fieldIp: String,
    val fieldProtocol: String,
    val fieldType: String,
    val fieldToken: String,
    val tokenHint: String,
    val show: String,
    val hide: String,
    val copy: String,
    val copied: String,
    val tuyaDeviceId: String,
    val tuyaLocalKey: String,
    val tuyaVersion: String,
    val save: String,
    val cancel: String,
    val delete: String,
    val deleteConfirmTitle: String,
    val deleteConfirmBody: (String) -> String,
    val testFirmwareLan: String,
    val testLan: String,
    val testingLan: String,
    val clearAll: String,
    val discoverTitle: String,
    val discoverDesc: String,
    val subnetLabel: String,
    val useDetectedSubnet: String,
    val scanNow: String,
    val scanning: String,
    val noDevicesFound: (String) -> String,
    val configure: String,
    val accountsTitle: String,
    val regionLabel: (String) -> String,
    val qrCreateBtn: String,
    val qrRefreshBtn: String,
    val qrOpenLink: String,
    val qrWaiting: String,
    val processing: String,
    val tuyaTargetLabel: String,
    val tuyaFetchBtn: String,
    val tuyaSyncing: String,
    val savedSectionTitle: String,
    val noSavedDevices: String,
    val appVersionTitle: String,
    val checkUpdateBtn: String,
    val upToDateMsg: String,
    val errorPrefix: String,
    val faultMessage: (UInt) -> String,
    val categoryLabel: (DeviceCategory) -> String,
    val categoryStrLabel: (String) -> String,
    val modeName: (DehumidifierMode) -> String,
)

fun appStrings(lang: String): AppStrings {
    val vi = lang != "en"
    return if (vi) {
        AppStrings(
            isVi = true,
            appTitle = "Nhà Thông Minh của Lâm",
            tabHome = "Trang chủ",
            tabRooms = "Phòng",
            tabAutomation = "Tự động",
            tabDiscover = "Quét LAN",
            tabAccounts = "Tài khoản",
            allRooms = "Tất cả",
            homeSummaryOnline = { online, total -> "$online/$total thiết bị online LAN" },
            homeQuickScan = "Quét LAN",
            devicesCountFmt = { "$it thiết bị" },
            roomsTitle = "Phòng",
            roomsEmpty = "Chưa có phòng nào. Thêm thiết bị và gán phòng để quản lý theo khu vực.",
            avgTempFmt = { "%.1f°C".format(it) },
            avgHumFmt = { "$it%" },
            automationTitle = "Tự động hóa",
            automationTapToRun = "Chạm để chạy (Tap-to-Run)",
            automationRules = "Luật tự động cục bộ (LAN)",
            automationComingSoon = "Kịch bản tự động chạy thẳng qua LAN (vd: Độ ẩm > 65% → Bật máy hút ẩm, Hẹn giờ khung giờ) sẽ được kích hoạt ở Phase 4.",
            themeLabel = "Giao diện",
            themeSystem = "Hệ thống",
            themeLight = "Sáng",
            themeDark = "Tối",
            powerOnLabel = "Đang bật",
            powerOffLabel = "Đang tắt",
            lanBadgeOnline = "LAN",
            lanBadgeOffline = "Offline",
            lanBadgeChecking = "LAN…",
            onlineLan = "Trực tuyến (LAN)",
            offlineLan = "Ngoại tuyến / Không phản hồi",
            unreachableLan = "Không kết nối được qua LAN",
            emptyDashboard = "Chưa có thiết bị nào. Vào Quét LAN hoặc nhấn + để thêm thủ công.",
            noCloudFooter = "Không qua cloud — mọi thao tác đều chạy nội bộ qua Wi-Fi ngay cả khi mất mạng.",
            roomUnassigned = "Khác",
            connectionErrorPrefix = "Lỗi kết nối: ",
            refreshNow = "Làm mới",
            refreshData = "Làm mới dữ liệu",
            temperature = "Nhiệt độ",
            roomHumidity = "Độ ẩm phòng",
            currentHumidityFmt = { "Hiện tại $it%" },
            currentHumidityEmpty = "Hiện tại —",
            targetHumidityShortFmt = { "Mục tiêu $it%" },
            targetHumidityFmt = { "Độ ẩm mục tiêu: $it%" },
            modeLabel = "Chế độ",
            modeAuto = "Thông minh",
            modeSleep = "Ngủ",
            modeDry = "Hong khô",
            modeContinuous = "Liên tục",
            plasmaIon = "Plasma ion",
            autoDry = "Tự làm khô khi tắt",
            turnOffDelay = "Hẹn giờ tắt",
            delayMinutesFmt = { "$it phút" },
            delayOff = "Tắt",
            notMapped = "Chưa hỗ trợ / chưa dò được",
            debugSectionTitle = "Thông tin kỹ thuật / Debug",
            editDevice = "Chỉnh sửa thiết bị",
            addDevice = "Thêm thiết bị",
            deviceSettings = "Cài đặt thiết bị",
            fieldName = "Tên hiển thị",
            fieldRoom = "Phòng",
            fieldIp = "Địa chỉ IP nội bộ",
            fieldProtocol = "Giao thức",
            fieldType = "Loại thiết bị",
            fieldToken = "miIO token (32 ký tự hex)",
            tokenHint = "Lưu cục bộ trên thiết bị, không gửi lên cloud.",
            show = "Hiện",
            hide = "Ẩn",
            copy = "Sao chép",
            copied = "Đã sao chép token",
            tuyaDeviceId = "Tuya device id",
            tuyaLocalKey = "Tuya local_key (16 ký tự)",
            tuyaVersion = "Phiên bản (3.1 / 3.3 / 3.4)",
            save = "Lưu",
            cancel = "Hủy",
            delete = "Xóa",
            deleteConfirmTitle = "Xóa thiết bị?",
            deleteConfirmBody = { "Bạn có chắc muốn xóa \"$it\" khỏi ứng dụng?" },
            testFirmwareLan = "Kiểm tra Firmware & kết nối LAN",
            testLan = "Test LAN",
            testingLan = "Đang kiểm tra kết nối LAN…",
            clearAll = "Xóa hết",
            discoverTitle = "Quét thiết bị",
            discoverDesc = "Quét mạng Wi-Fi nội bộ tìm thiết bị Xiaomi (UDP 54321) và Tuya (TCP 6667/6668, UDP 6666/6667).",
            subnetLabel = "Dải mạng (CIDR)",
            useDetectedSubnet = "Dùng dải mạng tự nhận",
            scanNow = "Quét ngay",
            scanning = "Đang quét…",
            noDevicesFound = { "Không tìm thấy thiết bị nào trên $it. Hãy chắc chắn điện thoại cùng Wi-Fi với thiết bị." },
            configure = "Cấu hình",
            accountsTitle = "Tài khoản & Cài đặt",
            regionLabel = { "Khu vực ($it)" },
            qrCreateBtn = "Tạo mã QR đăng nhập Xiaomi",
            qrRefreshBtn = "Làm mới mã QR",
            qrOpenLink = "Mở link đăng nhập",
            qrWaiting = "Đang chờ bạn quét & xác nhận trên Mi Home…",
            processing = "Đang xử lý…",
            tuyaTargetLabel = "User UID hoặc Device ID",
            tuyaFetchBtn = "Lấy local_key từ Tuya",
            tuyaSyncing = "Đang đồng bộ…",
            savedSectionTitle = "Tài khoản & Token đã lưu",
            noSavedDevices = "Chưa có thiết bị nào được lưu.",
            appVersionTitle = "Phiên bản ứng dụng",
            checkUpdateBtn = "Kiểm tra cập nhật",
            upToDateMsg = "Bạn đang dùng bản mới nhất: v0.3.0 (build 5). Cài đè file APK mới để cập nhật.",
            errorPrefix = "Lỗi: ",
            faultMessage = { fc ->
                when (fc) {
                    1u -> "Bình nước đầy — hãy đổ nước"
                    2u -> "Lỗi cảm biến"
                    4u -> "Chưa đóng khay nước"
                    5u -> "Hãy làm sạch màng lọc!"
                    else -> "Cảnh báo thiết bị (mã lỗi: $fc)"
                }
            },
            categoryLabel = { c ->
                when (c) {
                    DeviceCategory.DEHUMIDIFIER -> "Máy hút ẩm"
                    DeviceCategory.WIFI_REPEATER -> "Bộ lặp Wi-Fi"
                    DeviceCategory.IR_BLASTER -> "Bộ phát hồng ngoại"
                    DeviceCategory.SENSOR_ONLY -> "Cảm biến"
                    DeviceCategory.AIR_PURIFIER -> "Máy lọc khí"
                    DeviceCategory.FAN -> "Quạt"
                    DeviceCategory.PLUG -> "Ổ cắm / Công tắc"
                    DeviceCategory.LIGHT -> "Đèn"
                    DeviceCategory.OTHER -> "Khác"
                }
            },
            categoryStrLabel = { s ->
                when (s.lowercase()) {
                    "dehumidifier" -> "MÁY HÚT ẨM"
                    "wifi_repeater" -> "WI-FI REPEATER"
                    "ir_blaster" -> "HỒNG NGOẠI (IR)"
                    "sensor" -> "CẢM BIẾN"
                    "air_purifier" -> "MÁY LỌC KHÍ"
                    "fan" -> "QUẠT"
                    "plug" -> "Ổ CẮM"
                    "light" -> "ĐÈN"
                    else -> "KHÁC"
                }
            },
            modeName = { m ->
                when (m) {
                    DehumidifierMode.AUTO -> "Thông minh"
                    DehumidifierMode.SLEEP -> "Ngủ"
                    DehumidifierMode.DRY_CLOTHES -> "Hong khô"
                    DehumidifierMode.CONTINUOUS -> "Liên tục"
                }
            },
        )
    } else {
        AppStrings(
            isVi = false,
            appTitle = "Nhà Thông Minh của Lâm",
            tabHome = "Home",
            tabRooms = "Rooms",
            tabAutomation = "Auto",
            tabDiscover = "Discover",
            tabAccounts = "Account",
            allRooms = "All",
            homeSummaryOnline = { online, total -> "$online/$total online on LAN" },
            homeQuickScan = "Scan LAN",
            devicesCountFmt = { "$it devices" },
            roomsTitle = "Rooms",
            roomsEmpty = "No rooms yet. Add a device and assign a room to organize by area.",
            avgTempFmt = { "%.1f°C".format(it) },
            avgHumFmt = { "$it%" },
            automationTitle = "Automation",
            automationTapToRun = "Tap-to-Run Scenes",
            automationRules = "Local LAN Rules",
            automationComingSoon = "Offline LAN automations (e.g. Humidity > 65% → Dehumidifier On, Scheduled timers) will be activated in Phase 4.",
            themeLabel = "Appearance",
            themeSystem = "System",
            themeLight = "Light",
            themeDark = "Dark",
            powerOnLabel = "On",
            powerOffLabel = "Off",
            lanBadgeOnline = "LAN",
            lanBadgeOffline = "Offline",
            lanBadgeChecking = "LAN…",
            onlineLan = "Online (LAN)",
            offlineLan = "Offline / No response",
            unreachableLan = "Unreachable on LAN",
            emptyDashboard = "No devices yet. Open Discover or tap + to add one manually.",
            noCloudFooter = "Zero cloud traffic — every control runs over local Wi-Fi even offline.",
            roomUnassigned = "Other",
            connectionErrorPrefix = "Connection error: ",
            refreshNow = "Refresh",
            refreshData = "Refresh data",
            temperature = "Temperature",
            roomHumidity = "Humidity",
            currentHumidityFmt = { "Now $it%" },
            currentHumidityEmpty = "Now —",
            targetHumidityShortFmt = { "Target $it%" },
            targetHumidityFmt = { "Target humidity: $it%" },
            modeLabel = "Mode",
            modeAuto = "Smart",
            modeSleep = "Sleep",
            modeDry = "Dry",
            modeContinuous = "Cont.",
            plasmaIon = "Plasma ion",
            autoDry = "Auto dry on off",
            turnOffDelay = "Off timer",
            delayMinutesFmt = { "$it min" },
            delayOff = "Off",
            notMapped = "Not supported / unmapped",
            debugSectionTitle = "Technical Info / Debug",
            editDevice = "Edit device",
            addDevice = "Add device",
            deviceSettings = "Device Settings",
            fieldName = "Display name",
            fieldRoom = "Room",
            fieldIp = "Local IP address",
            fieldProtocol = "Protocol",
            fieldType = "Device type",
            fieldToken = "miIO token (32 hex chars)",
            tokenHint = "Stored locally on device only.",
            show = "Show",
            hide = "Hide",
            copy = "Copy",
            copied = "Token copied",
            tuyaDeviceId = "Tuya device id",
            tuyaLocalKey = "Tuya local_key (16 chars)",
            tuyaVersion = "Version (3.1 / 3.3 / 3.4)",
            save = "Save",
            cancel = "Cancel",
            delete = "Delete",
            deleteConfirmTitle = "Delete device?",
            deleteConfirmBody = { "Are you sure you want to remove \"$it\"?" },
            testFirmwareLan = "Check Firmware & LAN",
            testLan = "Test LAN",
            testingLan = "Testing LAN connection…",
            clearAll = "Clear all",
            discoverTitle = "Discover devices",
            discoverDesc = "Scans your local Wi-Fi subnet for Xiaomi (UDP 54321) and Tuya (TCP 6667/6668, UDP 6666/6667) devices.",
            subnetLabel = "Subnet (CIDR)",
            useDetectedSubnet = "Use detected subnet",
            scanNow = "Scan now",
            scanning = "Scanning…",
            noDevicesFound = { "No devices found on $it. Make sure your phone is on the same Wi-Fi." },
            configure = "Configure",
            accountsTitle = "Accounts & Settings",
            regionLabel = { "Region ($it)" },
            qrCreateBtn = "Generate Xiaomi QR Login",
            qrRefreshBtn = "Refresh QR Code",
            qrOpenLink = "Open login link",
            qrWaiting = "Waiting for Mi Home QR confirmation…",
            processing = "Processing…",
            tuyaTargetLabel = "User UID or Device ID",
            tuyaFetchBtn = "Fetch Tuya local_key",
            tuyaSyncing = "Syncing…",
            savedSectionTitle = "Saved Accounts & Tokens",
            noSavedDevices = "No saved devices yet.",
            appVersionTitle = "App Version",
            checkUpdateBtn = "Check for updates",
            upToDateMsg = "You are on the latest version: v0.3.0 (build 5). Install a newer APK to update.",
            errorPrefix = "Error: ",
            faultMessage = { fc ->
                when (fc) {
                    1u -> "Water tank full"
                    2u -> "Sensor error"
                    4u -> "Water tank removed"
                    5u -> "Please clean the filter!"
                    else -> "Device warning (fault code: $fc)"
                }
            },
            categoryLabel = { c ->
                when (c) {
                    DeviceCategory.DEHUMIDIFIER -> "Dehumidifier"
                    DeviceCategory.WIFI_REPEATER -> "Wi-Fi Repeater"
                    DeviceCategory.IR_BLASTER -> "IR Blaster"
                    DeviceCategory.SENSOR_ONLY -> "Sensor"
                    DeviceCategory.AIR_PURIFIER -> "Air Purifier"
                    DeviceCategory.FAN -> "Fan"
                    DeviceCategory.PLUG -> "Plug / Switch"
                    DeviceCategory.LIGHT -> "Light"
                    DeviceCategory.OTHER -> "Other"
                }
            },
            categoryStrLabel = { s ->
                when (s.lowercase()) {
                    "dehumidifier" -> "DEHUMIDIFIER"
                    "wifi_repeater" -> "WI-FI REPEATER"
                    "ir_blaster" -> "IR BLASTER"
                    "sensor" -> "SENSOR"
                    "air_purifier" -> "AIR PURIFIER"
                    "fan" -> "FAN"
                    "plug" -> "PLUG"
                    "light" -> "LIGHT"
                    else -> "OTHER"
                }
            },
            modeName = { m ->
                when (m) {
                    DehumidifierMode.AUTO -> "Smart"
                    DehumidifierMode.SLEEP -> "Sleep"
                    DehumidifierMode.DRY_CLOTHES -> "Dry"
                    DehumidifierMode.CONTINUOUS -> "Cont."
                }
            },
        )
    }
}
