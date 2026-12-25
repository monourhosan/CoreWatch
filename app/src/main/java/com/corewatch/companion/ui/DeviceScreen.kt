package com.corewatch.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.ble.GattUuids
import com.corewatch.companion.ble.hexToBytesOrNull

@Composable
fun DeviceScreen(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    withBluetooth: (() -> Unit) -> Unit,
    showTitle: Boolean = true,
) {
    val state by vm.ble.state.collectAsStateWithLifecycle()
    val address by vm.watchAddress.collectAsStateWithLifecycle()
    val found by vm.ble.found.collectAsStateWithLifecycle()
    val chars by vm.ble.characteristics.collectAsStateWithLifecycle()
    val info by vm.ble.deviceInfo.collectAsStateWithLifecycle()
    val log by vm.ble.logLines.collectAsStateWithLifecycle()

    var addressField by remember(address) { mutableStateOf(address) }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showTitle) Text("Device", style = MaterialTheme.typography.headlineMedium)

        SectionCard {
            Text("Watch", style = MaterialTheme.typography.titleMedium)
            Text("XINJI-C1 / CORE C1 · firmware V0.05 4150 · UI 4150-01", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = addressField,
                onValueChange = { addressField = it },
                label = { Text("Bluetooth MAC address") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Status: ${state.label}", color = if (state == ConnState.CONNECTED) ink(LinkGreen) else MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state == ConnState.CONNECTED || state == ConnState.CONNECTING || state == ConnState.WAITING) {
                    OutlinedButton(onClick = vm::disconnectWatch) { Text(if (state == ConnState.WAITING) "Stop waiting" else "Disconnect") }
                } else {
                    Button(onClick = {
                        vm.setWatchAddress(addressField)
                        withBluetooth { vm.connectWatch() }
                    }) { Text("Connect") }
                }
                OutlinedButton(
                    onClick = { withBluetooth { vm.ble.startScan() } },
                    enabled = state != ConnState.SCANNING && state != ConnState.CONNECTED,
                ) { Text("Scan nearby") }
            }
            Text(
                "Tip: Bluetooth watches usually talk to one app at a time. If the watch can't be found, disconnect it " +
                    "in OnWear Pro (or force-stop that app) first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (found.isNotEmpty() && state != ConnState.CONNECTED) {
            SectionCard {
                Text("Nearby devices (tap to use)", style = MaterialTheme.typography.titleMedium)
                found.take(20).forEach { d ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                addressField = d.address
                                vm.setWatchAddress(d.address)
                                withBluetooth { vm.connectWatch() }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name ?: "(no name)")
                            Text(d.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("${d.rssi} dBm", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (info.isNotEmpty()) {
            SectionCard {
                Text("Device information", style = MaterialTheme.typography.titleMedium)
                info.forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodyMedium) }
            }
        }

        if (chars.isNotEmpty()) {
            SectionCard {
                Text("Bluetooth services", style = MaterialTheme.typography.titleMedium)
                chars.groupBy { it.serviceUuid }.forEach { (service, list) ->
                    Text("Service ${GattUuids.shortName(service)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    list.forEach {
                        Text("  ${GattUuids.shortName(it.uuid)}  [${it.propsLabel}]", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
            RawWriteCard(vm)
        }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Packet log", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = vm.ble::clearLog) { Text("Clear") }
            }
            Text(
                "◀ = from watch, ▶ = to watch. Packets from the watch's private channels show here so they can be decoded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Column(
                Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()),
            ) {
                if (log.isEmpty()) Text("Nothing yet.", fontSize = 12.sp)
                log.asReversed().forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, softWrap = false) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RawWriteCard(vm: AppViewModel) {
    val chars by vm.ble.characteristics.collectAsStateWithLifecycle()
    val writable = chars.filter { it.writable }
    if (writable.isEmpty()) return
    var selected by remember(writable) { mutableStateOf(writable.first()) }
    var hex by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }

    SectionCard {
        Text("Send raw bytes (advanced)", style = MaterialTheme.typography.titleMedium)
        Text(
            "For exploring the watch's private protocol. Sending unknown commands can change watch settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column {
            OutlinedButton(onClick = { menu = true }) { Text("To: ${GattUuids.shortName(selected.uuid)}", fontSize = 12.sp) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                writable.forEach { c ->
                    DropdownMenuItem(
                        text = { Text("${GattUuids.shortName(c.uuid)} [${c.propsLabel}]", fontSize = 12.sp) },
                        onClick = { selected = c; menu = false },
                    )
                }
            }
        }
        OutlinedTextField(
            value = hex,
            onValueChange = { hex = it },
            label = { Text("Hex bytes, e.g. AB 00 04 FF") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val bytes = hex.hexToBytesOrNull()
        Button(onClick = { bytes?.let { vm.ble.write(selected.uuid, it) } }, enabled = bytes != null) { Text("Send") }
    }
}
