package com.example.blescanner

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.blescanner.ui.theme.BLEScannerTheme
import java.security.MessageDigest
import java.util.Locale

private val Navy = Color(0xFF12366B)
private val Blue = Color(0xFF1769E0)
private val Pale = Color(0xFFF3F7FD)
private val Green = Color(0xFF087F55)

private data class Observation(
    val session: String, val mode: String, val distance: Int, val trial: Int,
    val testId: String, val elapsedMs: Long, val rssi: Int, val pseudonym: String,
    val deviceKey: String
)

private data class DeviceView(
    val key: String, val testId: String, val rssi: Int, val firstMs: Long,
    val lastMs: Long, val count: Int, val addresses: Set<String>
) {
    // Distinct address hashes seen for this identity, minus the first one.
    val addressChanges: Int get() = (addresses.size - 1).coerceAtLeast(0)
}

private data class SessionSummary(
    val id: String, val mode: String, val distance: Int, val trial: Int,
    val elapsedMs: Long, val completed: Boolean, val total: Int,
    val knownCount: Int, val firstMs: Long?, val meanRssi: Double?,
    val timestamp: Long
)

private const val UNKNOWN_ID = "UNKNOWN"
private const val KNOWN_PREFIX = "TEST"
private fun Observation.isKnown() = testId != UNKNOWN_ID

class MainActivity : ComponentActivity() {
    private val manager by lazy { getSystemService(BLUETOOTH_SERVICE) as BluetoothManager }
    private val adapter get() = manager.adapter
    private val handler = Handler(Looper.getMainLooper())
    private var callback: ScanCallback? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private val observations = mutableStateListOf<Observation>()
    private val devices = mutableStateMapOf<String, DeviceView>()
    private val history = mutableStateListOf<SessionSummary>()
    private var scanning by mutableStateOf(false)
    private var advertising by mutableStateOf(false)
    private var screen by mutableIntStateOf(0) // 0 setup, 1 scan, 2 results, 3 history, 4 advertiser
    private var operationMode by mutableIntStateOf(0) // 0 scanner, 1 advertiser
    private var pendingBluetoothAction by mutableIntStateOf(0) // 0 none, 1 scan, 2 advertise
    private var status by mutableStateOf("Ready for experiment")
    private var mode by mutableIntStateOf(ScanSettings.SCAN_MODE_LOW_LATENCY)
    private var advertiserIdentifier by mutableStateOf("TEST01")
    private var advertiserPayload by mutableStateOf("BLE Research")
    private var advertisingMode by mutableIntStateOf(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
    private var transmissionPower by mutableIntStateOf(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
    private var distance by mutableIntStateOf(1)
    private var trial by mutableIntStateOf(1)
    private var session = ""
    private var startNanos = 0L
    private var elapsedMs by mutableLongStateOf(0L)
    private var completed by mutableStateOf(false)
    private val durationMs = 60_000L

    private val stopTask = Runnable { if (scanning) stopScan(true) }
    private val tickTask = object : Runnable {
        override fun run() {
            if (scanning) {
                elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000L)
                    .coerceIn(0L, durationMs)
                handler.postDelayed(this, 100L)
            }
        }
    }

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use {
                    it.write(buildCsv().toByteArray(Charsets.UTF_8))
                } ?: error("Could not open selected file")
                status = "CSV saved successfully"
            } catch (e: Exception) {
                status = "Export failed: ${e.message}"
            }
        }
    }

    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val action = pendingBluetoothAction
        pendingBluetoothAction = 0
        if (result.resultCode == RESULT_OK && adapter?.isEnabled == true) {
            when (action) {
                1 -> {
                    status = "Bluetooth enabled. Starting scan…"
                    startScan()
                }
                2 -> {
                    status = "Bluetooth enabled. Starting advertiser…"
                    startAdvertising()
                }
            }
        } else {
            status = "Bluetooth must be enabled to use BLE"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadHistory()
        setContent { BLEScannerTheme { Dashboard() } }
    }

    private fun permissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun hasPermissions() = permissions().all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun advertisingCapabilityDetails(): List<Pair<String, String>> {
        val supportsBle = packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        if (!supportsBle) return listOf("Bluetooth Low Energy" to "Not supported")

        val canInspectAdapter = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        if (!canInspectAdapter) {
            return listOf(
                "Bluetooth Low Energy" to "Supported",
                "Nearby devices access" to "Grant permission to inspect hardware"
            )
        }

        return try {
            val bt = adapter
            if (bt == null) {
                listOf("Bluetooth Low Energy" to "Not supported")
            } else {
                buildList {
                    add("Bluetooth Low Energy" to "Supported")
                    add("Bluetooth radio" to if (bt.isEnabled) "On" else "Off")
                    add("BLE advertiser" to if (bt.bluetoothLeAdvertiser != null) "Available" else "Unavailable")
                    add("Concurrent advertisements" to if (bt.isMultipleAdvertisementSupported) "Supported" else "Not supported")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        add("Controller advertising data" to "${bt.leMaximumAdvertisingDataLength} bytes")
                    }
                }
            }
        } catch (_: SecurityException) {
            listOf("Hardware check" to "Bluetooth permission is required")
        }
    }

    @Composable
    private fun Dashboard() {
        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->
            status = if (result.values.all { it }) "Permissions granted. Tap Start Scan again."
            else "Bluetooth and location permissions are required"
        }
        Column(Modifier.fillMaxSize().background(Pale)) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Navy).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.logo),
                    contentDescription = "BLE app logo",
                    modifier = Modifier.size(52.dp)
                )
                Column {
                    Text("◈  BLE RESEARCH", color = Color.White,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Scanner & Advertiser Laboratory", color = Color(0xFFDCE9FF),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            when (screen) {
                0 -> SetupScreen(
                    onStartScanner = {
                        if (!hasPermissions()) permissionLauncher.launch(permissions()) else startScan()
                    },
                    onStartAdvertiser = {
                        if (!hasPermissions()) permissionLauncher.launch(permissions()) else startAdvertising()
                    }
                )
                1 -> LiveScreen { stopScan(false) }
                2 -> ResultsScreen(
                    onExport = { exportLauncher.launch("BLE_${session}_${modeLabel()}_${distance}m_T${trial}.csv") },
                    onNew = { screen = 0 },
                    onHistory = { screen = 3 }
                )
                3 -> HistoryScreen(onBack = { screen = 0 })
                else -> AdvertiserScreen(onStop = ::stopAdvertising)
            }
        }
    }

    @Composable
    private fun SetupScreen(onStartScanner: () -> Unit, onStartAdvertiser: () -> Unit) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("BLE Laboratory", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, color = Navy)
                Text("Choose whether this phone scans or broadcasts BLE data", color = Color.DarkGray)
            }
            item {
                Panel("Select operating mode") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChoiceCard("Scanner", "Discover signals", operationMode == 0, Modifier.weight(1f)) {
                            operationMode = 0
                        }
                        ChoiceCard("Advertiser", "Broadcast data", operationMode == 1, Modifier.weight(1f)) {
                            operationMode = 1
                        }
                    }
                }
            }
            if (operationMode == 0) {
                item {
                    Panel("01  Scan mode") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ChoiceCard("Low Power", "Energy efficient",
                                mode == ScanSettings.SCAN_MODE_LOW_POWER, Modifier.weight(1f)) {
                                mode = ScanSettings.SCAN_MODE_LOW_POWER
                            }
                            ChoiceCard("Low Latency", "Higher duty cycle",
                                mode == ScanSettings.SCAN_MODE_LOW_LATENCY, Modifier.weight(1f)) {
                                mode = ScanSettings.SCAN_MODE_LOW_LATENCY
                            }
                        }
                    }
                }
                item {
                    Panel("02  Distance between phones") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(1, 5, 10).forEach { d ->
                                ChoiceCard("$d m", "", distance == d, Modifier.weight(1f)) { distance = d }
                            }
                        }
                    }
                }
                item {
                    Panel("03  Trial number") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            (1..3).forEach { t ->
                                ChoiceCard("Trial $t", "", trial == t, Modifier.weight(1f)) { trial = t }
                            }
                        }
                    }
                }
                item {
                    Panel("Scanner details") {
                        Detail("Known advertisers", "Identifier starts with TEST")
                        Detail("Scan duration", "60 seconds")
                        Detail("Output", "CSV observations + session metadata")
                    }
                }
                item {
                    Button(onClick = onStartScanner, modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Blue)) {
                        Text("▶  Start 60-second scan")
                    }
                    OutlinedButton(onClick = { screen = 3 },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("View experiment history (${history.size})")
                    }
                }
            } else {
                item {
                    Panel("01  Advertiser identity") {
                        Text("This identifier is placed at the start of the manufacturer payload.",
                            style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
                        OutlinedTextField(
                            value = advertiserIdentifier,
                            onValueChange = { advertiserIdentifier = it.take(12) },
                            label = { Text("Advertiser identifier") },
                            supportingText = { Text("Default TEST01 keeps the scanner's known-advertiser analysis.") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                item {
                    Panel("02  Advertising payload") {
                        OutlinedTextField(
                            value = advertiserPayload,
                            onValueChange = { advertiserPayload = it.take(10) },
                            label = { Text("Payload text") },
                            supportingText = { Text("Sent as identifier|payload (legacy advertisement limit: 24 bytes).") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                item {
                    Panel("03  Advertising mode") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceCard("Low", "Battery", advertisingMode == AdvertiseSettings.ADVERTISE_MODE_LOW_POWER,
                                Modifier.weight(1f)) { advertisingMode = AdvertiseSettings.ADVERTISE_MODE_LOW_POWER }
                            ChoiceCard("Balanced", "Default", advertisingMode == AdvertiseSettings.ADVERTISE_MODE_BALANCED,
                                Modifier.weight(1f)) { advertisingMode = AdvertiseSettings.ADVERTISE_MODE_BALANCED }
                            ChoiceCard("Fast", "Frequent", advertisingMode == AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY,
                                Modifier.weight(1f)) { advertisingMode = AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY }
                        }
                    }
                }
                item {
                    Panel("04  Transmission power") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                AdvertiseSettings.ADVERTISE_TX_POWER_ULTRA_LOW to "Ultra low",
                                AdvertiseSettings.ADVERTISE_TX_POWER_LOW to "Low",
                                AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM to "Medium",
                                AdvertiseSettings.ADVERTISE_TX_POWER_HIGH to "High"
                            ).forEach { (power, label) ->
                                ChoiceCard(label, "", transmissionPower == power, Modifier.weight(1f)) {
                                    transmissionPower = power
                                }
                            }
                        }
                    }
                }
                item {
                    Panel("Broadcast preview") {
                        Detail("Identifier", advertiserIdentifier.ifBlank { "Required" })
                        Detail("Payload", advertiserPayload.ifBlank { "Empty" })
                        Detail("Mode", advertisingModeLabel())
                        Detail("TX power", transmissionPowerLabel())
                    }
                }
                item { AdvertisingHardwarePanel() }
                item {
                    Button(onClick = onStartAdvertiser, modifier = Modifier.fillMaxWidth().height(54.dp),
                        enabled = advertiserIdentifier.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Green)) {
                        Text("◉  Start advertising")
                    }
                }
            }
            item {
                Text(status, style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
            }
        }
    }

    @Composable
    private fun AdvertiserScreen(onStop: () -> Unit) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("BLE Advertising", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, color = Navy)
                Text(if (advertising) "Broadcasting to nearby BLE scanners" else "Starting advertiser…",
                    color = Color.DarkGray)
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE7F7F0)),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("●", color = Green, style = MaterialTheme.typography.headlineMedium)
                        Column {
                            Text(if (advertising) "ADVERTISING" else "PREPARING",
                                color = Green, fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge)
                            Text("Your BLE payload is available to nearby scanners.",
                                style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
                        }
                    }
                }
            }
            item {
                Panel("Advertising status dashboard") {
                    val dataSize = "${advertiserIdentifier.trim()}|${advertiserPayload.trim()}"
                        .toByteArray(Charsets.UTF_8).size
                    Detail("Current state", if (advertising) "Active" else "Starting")
                    Detail("Identifier", advertiserIdentifier)
                    Detail("Payload", advertiserPayload.ifBlank { "Empty" })
                    Detail("Payload size", "$dataSize / 24 bytes")
                    Detail("Advertising mode", advertisingModeLabel())
                    Detail("Transmission power", transmissionPowerLabel())
                    Detail("Connectable", "No · beacon-style broadcast")
                }
            }
            item { AdvertisingHardwarePanel() }
            item {
                Button(onClick = onStop, modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E))) {
                    Text("■  Stop advertising")
                }
                Text(status, modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
            }
        }
    }

    @Composable
    private fun AdvertisingHardwarePanel() {
        val capabilities = advertisingCapabilityDetails()
        Panel("Advertising hardware capability") {
            capabilities.forEachIndexed { index, (label, value) ->
                Detail(label, value)
                if (index < capabilities.lastIndex) HorizontalDivider()
            }
        }
    }

    @Composable
    private fun LiveScreen(onStop: () -> Unit) {
        val testRecords = observations.filter { it.isKnown() }
        val validTestRecords = testRecords.filter { it.rssi in -127..-1 }
        val first = testRecords.minOfOrNull { it.elapsedMs }
        LazyColumn(modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Text("Scanning in Progress", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, color = Navy)
                Text("Listening for BLE advertisements…", color = Color.DarkGray)
            }
            item {
                Panel("Session timer") {
                    Text(String.format(Locale.US, "%02d:%02d / 01:00",
                        elapsedMs / 60_000L, (elapsedMs / 1_000L) % 60L),
                        style = MaterialTheme.typography.displayMedium,
                        color = Navy, fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = { elapsedMs.toFloat() / durationMs },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        color = Blue)
                    Detail("Scan mode", modeLabel())
                    Detail("Distance / trial", "${distance} m  /  $trial")
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("Advertisements", "${observations.size}", Modifier.weight(1f))
                    Metric("Known advertisers", "${testRecords.size}", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("Unique (identity)", "${devices.size}", Modifier.weight(1f))
                    Metric("First known", first?.let { "$it ms" } ?: "Not yet", Modifier.weight(1f))
                }
            }
            item {
                Panel("Device identity") {
                    Detail("Unique by address", "${observations.map { it.pseudonym }.distinct().size}")
                    Detail("Unique by identity", "${devices.size}")
                    val rotated = devices.values.filter { it.testId != UNKNOWN_ID && it.addressChanges > 0 }
                    if (rotated.isEmpty()) Text("No address changes detected for known advertisers.",
                        style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
                    rotated.forEach {
                        Text("${it.testId}: address changed ${it.addressChanges} time(s)",
                            style = MaterialTheme.typography.bodySmall, color = Color(0xFF9A6500))
                    }
                }
            }
            item {
                Panel("Live RSSI · known advertisers") {
                    if (validTestRecords.isEmpty()) {
                        Text("Waiting for valid RSSI readings from known advertisers…", color = Color.DarkGray)
                    } else {
                        val latest = validTestRecords.takeLast(40)
                        Detail("Latest reading", "${latest.last().rssi} dBm")
                        Detail("Showing", "Last ${latest.size} valid reading(s)")
                        RssiChart(latest.map { it.rssi })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Stronger  −20 dBm", style = MaterialTheme.typography.labelSmall,
                                color = Color.Gray)
                            Text("Weaker  −100 dBm", style = MaterialTheme.typography.labelSmall,
                                color = Color.Gray)
                        }
                    }
                }
            }
            item {
                Panel("Detected devices") {
                    if (devices.isEmpty()) Text("Waiting for advertisements…")
                    devices.values.sortedBy { it.testId == UNKNOWN_ID }.forEach { device ->
                        Detail(device.testId, "${device.rssi} dBm · ${device.count} received")
                        Text(if (device.testId == UNKNOWN_ID) "ID: ${device.key}"
                        else "Identity: ${device.key} · ${device.addresses.size} address(es)",
                            style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    }
                }
            }
            item {
                OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                    Text("■  Stop scan early")
                }
            }
        }
    }

    @Composable
    private fun ResultsScreen(onExport: () -> Unit, onNew: () -> Unit,
                              onHistory: () -> Unit) {
        val known = observations.filter { it.isKnown() }
        val validRssi = known.map { it.rssi }.filter { it in -127..-1 }
        val sortedRssi = validRssi.sorted()
        val meanValue = validRssi.takeIf { it.isNotEmpty() }?.average()
        val medianValue = percentile(sortedRssi, 0.5)
        val p10Value = percentile(sortedRssi, 0.1)
        val p90Value = percentile(sortedRssi, 0.9)
        val standardDeviation = meanValue?.let { mean ->
            kotlin.math.sqrt(validRssi.map { (it - mean) * (it - mean) }.average())
        }
        val mean = meanValue?.let { String.format(Locale.US, "%.1f dBm", it) } ?: "N/A"
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),

            contentPadding = PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = 24.dp
            ),

            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(if (completed) "✓ Scan Completed" else "Scan Stopped",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, color = if (completed) Green else Navy)
                Text(status, color = Color.DarkGray)
            }
            item {
                Panel("Experiment summary") {
                    Detail("Session ID", session)
                    Detail("Scan mode", modeLabel())
                    Detail("Distance", "$distance m")
                    Detail("Trial", "$trial")
                    Detail("Elapsed", String.format(Locale.US, "%.1f s", elapsedMs / 1000.0))
                    Detail("Known advertisers", knownLabels())
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("All advertisements", "${observations.size}", Modifier.weight(1f))
                    Metric("Known observations", "${known.size}", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("First known", known.minOfOrNull { it.elapsedMs }?.let { "$it ms" }
                        ?: "Not detected", Modifier.weight(1f))
                    Metric("Mean valid RSSI", mean, Modifier.weight(1f))
                }
            }
            item {
                Panel("Device identity") {
                    val byAddress = observations.map { it.pseudonym }.distinct().size
                    Detail("Unique by address (naive)", "$byAddress")
                    Detail("Unique by identity (corrected)", "${devices.size}")
                    Detail("Inflation from address changes", "${byAddress - devices.size}")
                    val rotated = devices.values.filter { it.testId != UNKNOWN_ID && it.addressChanges > 0 }
                    if (rotated.isEmpty()) Text("No address changes detected for known advertisers.",
                        style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
                    rotated.forEach {
                        Text("${it.testId}: address changed ${it.addressChanges} time(s)",
                            style = MaterialTheme.typography.bodySmall, color = Color(0xFF9A6500))
                    }
                    Text("Unknown devices have no identifier, so their count stays address-based " +
                            "and is an upper bound.",
                        style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                }
            }
            item {
                Panel("Advanced RSSI statistics · known advertisers") {
                    if (validRssi.isEmpty()) {
                        Text("No valid RSSI readings were collected.", color = Color.DarkGray)
                    } else {
                        Detail("Minimum / maximum", "${sortedRssi.first()} / ${sortedRssi.last()} dBm")
                        Detail("Median", String.format(Locale.US, "%.1f dBm", medianValue))
                        Detail("Standard deviation", String.format(Locale.US, "%.1f dB", standardDeviation))
                        Detail("10th–90th percentile", String.format(
                            Locale.US, "%.1f – %.1f dBm", p10Value, p90Value
                        ))
                        Detail("RSSI range", "${sortedRssi.last() - sortedRssi.first()} dB")
                        Detail("Valid samples", "${validRssi.size} of ${known.size}")
                    }
                }
            }
            item {
                Panel("Observation windows") {
                    listOf(5, 10, 30, 60).forEach { seconds ->
                        val count = known.count { it.elapsedMs <= seconds * 1000L }
                        Detail("Within $seconds seconds", "$count observations")
                    }
                    if (validRssi.size != known.size)
                        Text("${known.size - validRssi.size} invalid RSSI reading(s) excluded from average.",
                            color = Color(0xFF9A6500), style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Button(onClick = onExport, modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue)) {
                    Text("↓  Export CSV results")
                }
                OutlinedButton(onClick = onNew,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("↻  New experiment")
                }
                OutlinedButton(onClick = onHistory,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("View experiment history (${history.size})")
                }
            }
        }
    }

    @Composable
    private fun HistoryScreen(onBack: () -> Unit) {
        var showClearHistoryDialog by remember { mutableStateOf(false) }

        if (showClearHistoryDialog) {
            AlertDialog(
                onDismissRequest = { showClearHistoryDialog = false },
                title = { Text("Clear experiment history?") },
                text = {
                    Text("This removes ${history.size} saved session summary(s) from this phone. " +
                            "Previously exported CSV files will not be deleted.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        clearHistory()
                        showClearHistoryDialog = false
                    }) {
                        Text("Clear history", color = Color(0xFFB3261E))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
                }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp,
                end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Experiment History", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, color = Navy)
                Text("Saved session summaries on this phone", color = Color.DarkGray)
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                    Text("← Back to experiment setup")
                }
                if (history.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showClearHistoryDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFB3261E))
                    ) {
                        Text("Clear saved history (${history.size})")
                    }
                }
            }
            if (history.isEmpty()) {
                item {
                    Panel("No saved experiments") {
                        Text("Complete a scan to save its summary here. Export CSV " +
                                "separately to retain individual advertisement readings.")
                    }
                }
            } else {
                items(history.size) { index ->
                    val h = history[index]
                    Panel("${h.mode} · ${h.distance} m · Trial ${h.trial}") {
                        Detail("Session ID", h.id)
                        Detail("Status", if (h.completed) "Completed" else "Stopped early")
                        Detail("Duration", String.format(Locale.US, "%.1f s", h.elapsedMs / 1000.0))
                        Detail("All advertisements", "${h.total}")
                        Detail("Known observations", "${h.knownCount}")
                        Detail("First known", h.firstMs?.let { "$it ms" } ?: "Not detected")
                        Detail("Mean valid RSSI", h.meanRssi?.let {
                            String.format(Locale.US, "%.1f dBm", it)
                        } ?: "N/A")
                        Text("Summary only · Raw readings require CSV export",
                            style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    }
                }
            }
        }
    }

    @Composable
    private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
        Card(colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = Navy, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                content()
            }
        }
    }

    @Composable
    private fun ChoiceCard(title: String, subtitle: String, selected: Boolean,
                           modifier: Modifier = Modifier, onClick: () -> Unit) {
        Surface(modifier = modifier.clickable(onClick = onClick),
            shape = RoundedCornerShape(12.dp),
            color = if (selected) Color(0xFFE7F0FF) else Color.White,
            border = BorderStroke(if (selected) 2.dp else 1.dp,
                if (selected) Blue else Color(0xFFD8E1EF))) {
            Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, color = Navy, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) Text(subtitle,
                    style = MaterialTheme.typography.labelSmall, color = Color.Gray)
            }
        }
    }

    @Composable
    private fun Detail(label: String, value: String) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Color.DarkGray,
                modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold, color = Navy)
        }
    }

    @Composable
    private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
        Card(modifier = modifier, shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = Color.Gray)
                Text(value, style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = Navy)
            }
        }
    }

    @Composable
    private fun RssiChart(readings: List<Int>) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(148.dp)
                .background(Color(0xFFF7FAFF), RoundedCornerShape(12.dp))
        ) {
            val strongest = -20f
            val weakest = -100f
            fun yFor(rssi: Int): Float =
                ((strongest - rssi.coerceIn(weakest.toInt(), strongest.toInt())) /
                        (strongest - weakest)) * size.height

            listOf(-40, -60, -80).forEach { gridRssi ->
                val y = yFor(gridRssi)
                drawLine(Color(0xFFD8E1EF), Offset(0f, y), Offset(size.width, y), 1f)
            }
            if (readings.size == 1) {
                drawCircle(Blue, radius = 6f, center = Offset(size.width / 2f, yFor(readings.first())))
            } else {
                readings.indices.drop(1).forEach { index ->
                    val previousX = size.width * (index - 1) / (readings.size - 1)
                    val currentX = size.width * index / (readings.size - 1)
                    drawLine(
                        color = Blue,
                        start = Offset(previousX, yFor(readings[index - 1])),
                        end = Offset(currentX, yFor(readings[index])),
                        strokeWidth = 4f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }

    private fun percentile(sortedValues: List<Int>, fraction: Double): Double? {
        if (sortedValues.isEmpty()) return null
        val position = fraction.coerceIn(0.0, 1.0) * sortedValues.lastIndex
        val lowerIndex = position.toInt()
        val upperIndex = (lowerIndex + 1).coerceAtMost(sortedValues.lastIndex)
        val weight = position - lowerIndex
        return sortedValues[lowerIndex] + (sortedValues[upperIndex] - sortedValues[lowerIndex]) * weight
    }

    private fun knownLabels(): String =
        observations.filter { it.isKnown() }.map { it.testId }.distinct().sorted()
            .joinToString(", ").ifEmpty { "None detected" }

    private fun modeLabel() = if (mode == ScanSettings.SCAN_MODE_LOW_LATENCY)
        "LOW_LATENCY" else "LOW_POWER"

    private fun advertisingModeLabel() = when (advertisingMode) {
        AdvertiseSettings.ADVERTISE_MODE_LOW_POWER -> "LOW_POWER"
        AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY -> "LOW_LATENCY"
        else -> "BALANCED"
    }

    private fun transmissionPowerLabel() = when (transmissionPower) {
        AdvertiseSettings.ADVERTISE_TX_POWER_ULTRA_LOW -> "ULTRA_LOW"
        AdvertiseSettings.ADVERTISE_TX_POWER_LOW -> "LOW"
        AdvertiseSettings.ADVERTISE_TX_POWER_HIGH -> "HIGH"
        else -> "MEDIUM"
    }

    private fun pseudonym(address: String): String {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest("$session:$address".toByteArray(Charsets.UTF_8))
        return hash.take(8).joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    @SuppressLint("MissingPermission")
    private fun startScan() {
        if (scanning) return
        if (!hasPermissions()) { status = "Permissions missing"; return }
        val bt = adapter
        if (bt == null) { status = "Bluetooth unsupported"; return }
        if (!bt.isEnabled) {
            pendingBluetoothAction = 1
            status = "Requesting Bluetooth activation…"
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        val scanner = bt.bluetoothLeScanner
        if (scanner == null) { status = "BLE scanner unavailable"; return }

        observations.clear()
        devices.clear()
        elapsedMs = 0L
        completed = false
        session = "S${System.currentTimeMillis()}"
        startNanos = SystemClock.elapsedRealtimeNanos()
        val settings = ScanSettings.Builder().setScanMode(mode).build()
        val newCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handler.post { if (callback === this) record(result) }
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                handler.post { if (callback === this) results.forEach { record(it) } }
            }
            override fun onScanFailed(errorCode: Int) {
                handler.post {
                    if (callback === this) {
                        stopScan(false)
                        status = "BLE scan failed: $errorCode"
                    }
                }
            }
        }
        try {
            callback = newCallback
            scanner.startScan(null, settings, newCallback)
            scanning = true
            screen = 1
            status = "Scanning"
            handler.removeCallbacks(stopTask)
            handler.removeCallbacks(tickTask)
            handler.postDelayed(stopTask, durationMs)
            handler.post(tickTask)
        } catch (e: Exception) {
            callback = null
            scanning = false
            status = "Scan error: ${e.message}"
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        if (advertising) return
        if (!hasPermissions()) { status = "Permissions missing"; return }
        val bt = adapter
        if (bt == null) { status = "Bluetooth unsupported"; return }
        if (!bt.isEnabled) {
            pendingBluetoothAction = 2
            status = "Requesting Bluetooth activation…"
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        if (!bt.isMultipleAdvertisementSupported) {
            status = "BLE advertising is not supported on this device"
            return
        }
        val advertiser = bt.bluetoothLeAdvertiser
        if (advertiser == null) { status = "BLE advertiser unavailable"; return }

        val broadcastData = "${advertiserIdentifier.trim()}|${advertiserPayload.trim()}"
            .toByteArray(Charsets.UTF_8)
        if (broadcastData.size > 24) {
            status = "Identifier and payload must fit in 24 bytes"
            return
        }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(advertisingMode)
            .setTxPowerLevel(transmissionPower)
            .setConnectable(false)
            .build()
        val data = AdvertiseData.Builder()
            .addManufacturerData(0xFFFF, broadcastData)
            .setIncludeDeviceName(false)
            .build()
        val newCallback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                status = "Advertising as ${advertiserIdentifier.trim()}"
            }

            override fun onStartFailure(errorCode: Int) {
                advertiseCallback = null
                advertising = false
                status = "Advertising failed: $errorCode"
                screen = 0
            }
        }
        try {
            advertiseCallback = newCallback
            advertising = true
            screen = 4
            status = "Starting BLE advertiser…"
            advertiser.startAdvertising(settings, data, newCallback)
        } catch (e: Exception) {
            advertiseCallback = null
            advertising = false
            screen = 0
            status = "Advertising error: ${e.message}"
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        val oldCallback = advertiseCallback
        advertiseCallback = null
        advertising = false
        try { if (oldCallback != null) adapter?.bluetoothLeAdvertiser?.stopAdvertising(oldCallback) }
        catch (_: Exception) { /* The advertiser may already be stopped by the system. */ }
        status = "Advertising stopped"
        screen = 0
    }

    @SuppressLint("MissingPermission")
    private fun record(result: ScanResult) {
        if (!scanning) return
        val timestamp = (result.timestampNanos - startNanos) / 1_000_000L
        if (timestamp < 0 || timestamp > durationMs) return
        val address = result.device.address ?: return
        val data = result.scanRecord?.getManufacturerSpecificData(0xFFFF)
        val advertisedIdentifier = data?.toString(Charsets.UTF_8)?.substringBefore("|")
        val isKnown = advertisedIdentifier != null && advertisedIdentifier.startsWith(KNOWN_PREFIX)
        val testId = if (isKnown) advertisedIdentifier!! else UNKNOWN_ID
        val id = pseudonym(address)
        // Known advertisers are keyed by payload identifier, so a changed Bluetooth address
        // does not create a new device. Unknown devices fall back to the address hash.
        val key = if (isKnown) testId else id
        observations.add(Observation(session, modeLabel(), distance, trial,
            testId, timestamp, result.rssi, id, key))
        val prior = devices[key]
        devices[key] = DeviceView(key, testId, result.rssi,
            prior?.firstMs ?: timestamp, timestamp, (prior?.count ?: 0) + 1,
            (prior?.addresses ?: emptySet()) + id)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan(natural: Boolean) {
        handler.removeCallbacks(stopTask)
        handler.removeCallbacks(tickTask)
        if (!scanning) return
        elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000L)
            .coerceIn(0L, durationMs)
        val old = callback
        callback = null
        scanning = false
        try { if (old != null) adapter?.bluetoothLeScanner?.stopScan(old) }
        catch (_: Exception) { /* Preserve collected observations */ }
        completed = natural
        status = if (natural) "60-second session completed" else "Session stopped early"
        saveSessionSummary()
        screen = 2
    }

    private fun saveSessionSummary() {
        if (session.isBlank() || history.any { it.id == session }) return
        val known = observations.filter { it.isKnown() }
        val valid = known.map { it.rssi }.filter { it in -127..-1 }
        history.add(0, SessionSummary(
            id = session, mode = modeLabel(), distance = distance, trial = trial,
            elapsedMs = elapsedMs, completed = completed, total = observations.size,
            knownCount = known.size, firstMs = known.minOfOrNull { it.elapsedMs },
            meanRssi = valid.takeIf { it.isNotEmpty() }?.average(),
            timestamp = System.currentTimeMillis()
        ))
        persistHistory()
    }

    private fun persistHistory() {
        val array = JSONArray()
        history.forEach { h ->
            array.put(JSONObject().apply {
                put("id", h.id); put("mode", h.mode)
                put("distance", h.distance); put("trial", h.trial)
                put("elapsedMs", h.elapsedMs); put("completed", h.completed)
                put("total", h.total); put("knownCount", h.knownCount)
                put("firstMs", h.firstMs ?: JSONObject.NULL)
                put("meanRssi", h.meanRssi ?: JSONObject.NULL)
                put("timestamp", h.timestamp)
            })
        }
        getSharedPreferences("ble_research_history", MODE_PRIVATE).edit()
            .putString("sessions", array.toString()).apply()
    }

    private fun clearHistory() {
        history.clear()
        getSharedPreferences("ble_research_history", MODE_PRIVATE).edit()
            .remove("sessions")
            .apply()
        status = "Saved experiment history cleared"
    }

    private fun loadHistory() {
        history.clear()
        val raw = getSharedPreferences("ble_research_history", MODE_PRIVATE)
            .getString("sessions", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val h = array.getJSONObject(i)
                history.add(SessionSummary(
                    id = h.getString("id"), mode = h.getString("mode"),
                    distance = h.getInt("distance"), trial = h.getInt("trial"),
                    elapsedMs = h.getLong("elapsedMs"), completed = h.getBoolean("completed"),
                    total = h.getInt("total"), knownCount = h.getInt("knownCount"),
                    firstMs = if (h.isNull("firstMs")) null else h.getLong("firstMs"),
                    meanRssi = if (h.isNull("meanRssi")) null else h.getDouble("meanRssi"),
                    timestamp = h.optLong("timestamp", 0L)
                ))
            }
        } catch (_: Exception) {
            history.clear()
            status = "Could not load saved experiment history"
        }
    }

    private fun buildCsv(): String {
        // A SESSION row preserves zero-detection trials; event rows contain observations.
        val lines = mutableListOf(
            "record_type,session_id,scan_mode,distance_m,trial,planned_duration_ms,actual_duration_ms,completed,test_id,timestamp_ms,rssi_dbm,device_id,device_key",
            "SESSION,$session,${modeLabel()},$distance,$trial,$durationMs,$elapsedMs,$completed,TEST01,,,,"
        )
        observations.forEach { r ->
            lines.add("ADVERTISEMENT,${r.session},${r.mode},${r.distance},${r.trial},$durationMs,$elapsedMs,$completed,${r.testId},${r.elapsedMs},${r.rssi},${r.pseudonym},${r.deviceKey}")
        }
        return lines.joinToString("\n") + "\n"
    }

    override fun onDestroy() {
        stopScan(false)
        stopAdvertising()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}