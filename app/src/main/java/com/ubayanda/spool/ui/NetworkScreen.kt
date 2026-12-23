package com.ubayanda.spool.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ubayanda.spool.data.Store
import com.ubayanda.spool.net.Band
import com.ubayanda.spool.net.DnsBenchmark
import com.ubayanda.spool.net.DnsChoice
import com.ubayanda.spool.net.DnsProviders
import com.ubayanda.spool.net.DnsResult
import kotlinx.coroutines.launch
import com.ubayanda.spool.net.Health
import com.ubayanda.spool.net.LinkStats
import com.ubayanda.spool.net.NetworkMonitor
import com.ubayanda.spool.net.Transport

@Composable
fun NetworkScreen(store: Store) {
    val state by NetworkMonitor.state.collectAsState()
    val tone = when (state.verdict.health) {
        Health.GOOD -> Lime
        Health.FAIR -> Orange
        Health.BAD -> Pink
        Health.MEASURING -> Card2
    }
    val onTone = if (state.verdict.health == Health.MEASURING) Color.White else Ink

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label("Network", size = 30.sp, bold = true)

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(tone).padding(18.dp)) {
            Label(state.verdict.title, size = 22.sp, color = onTone, bold = true)
            Label(state.verdict.advice, size = 13.sp, color = onTone)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Ping", state.internet.lastMs?.toString() ?: "--", "ms", Modifier.weight(1f))
            Stat("Jitter", state.internet.jitterMs?.toString() ?: "--", "ms", Modifier.weight(1f))
            Stat("Loss", if (state.internet.sent == 0) "--" else "${state.internet.lossPercent}", "%", Modifier.weight(1f))
        }

        NetCard {
            Label("Last 60 seconds", size = 16.sp, bold = true)
            Label("Pink marks are lost replies", size = 11.sp, color = Muted)
            Spacer(Modifier.height(10.dp))
            PingGraph(state.history, Modifier.fillMaxWidth().height(90.dp))
            state.internet.averageMs?.let {
                Label("Average $it ms" + if (state.usingTcp) " (TCP, ping is blocked here)" else "", size = 12.sp, color = Muted)
            }
        }

        NetCard {
            Label("Where the delay is", size = 16.sp, bold = true)
            Hop("Phone to router", state.router, if (state.transport == Transport.WIFI) "Router doesn't answer" else "Wi-Fi only")
            Hop("Phone to internet", state.internet, "No reply")
        }

        DnsCard(store)

        NetCard {
            val wifi = state.wifi
            Label(
                when (state.transport) {
                    Transport.WIFI -> "Wi-Fi"
                    Transport.MOBILE -> "Mobile data"
                    Transport.OTHER -> "Connected"
                    Transport.NONE -> "Offline"
                },
                size = 16.sp, bold = true,
            )
            if (wifi != null) {
                Label("${wifi.band.label}  ·  ${wifi.strength} (${wifi.rssiDbm} dBm)")
                if (wifi.band == Band.GHZ_24) {
                    Label(
                        "2.4 GHz is crowded and shares airtime with Bluetooth. Use 5 GHz if your router has it.",
                        size = 12.sp, color = Orange,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DnsCard(store: Store) {
    var choice by remember { mutableStateOf(store.dnsChoice) }
    var custom by remember { mutableStateOf(store.customDns) }
    var results by remember { mutableStateOf(emptyList<DnsResult>()) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    NetCard {
        Label("Gaming DNS", size = 16.sp, bold = true)
        Label(
            "Switched on while you play (needs Shizuku). Helps games connect faster; it won't lower in-match ping.",
            size = 12.sp, color = Muted,
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DnsChoice.entries.forEach { option ->
                Chip(option.title, choice == option) {
                    choice = option
                    store.dnsChoice = option
                }
            }
        }
        if (choice == DnsChoice.CUSTOM || custom.isNotEmpty()) {
            OutlinedTextField(
                custom,
                {
                    custom = it.trim()
                    store.customDns = custom
                },
                Modifier.fillMaxWidth().padding(top = 8.dp),
                singleLine = true,
                label = { Label("Private DNS hostname, not an IP", size = 12.sp, color = Muted) },
                isError = custom.isNotEmpty() && !DnsProviders.isValidHost(custom),
            )
        }
        if (choice == DnsChoice.ADGUARD) {
            Label(
                "AdGuard also blocks ads and trackers, so reward-video ads in games may not load.",
                Modifier.padding(top = 8.dp), size = 12.sp, color = Orange,
            )
        } else if (choice == DnsChoice.FASTEST) {
            Label("Fastest skips AdGuard, so nothing is blocked unless you pick it.", Modifier.padding(top = 8.dp), size = 12.sp, color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        GlassBox(color = Orange, onClick = {
            if (!testing) scope.launch {
                testing = true
                results = DnsBenchmark.run(DnsProviders.all(custom))
                testing = false
            }
        }) {
            Label(
                if (testing) "Testing…" else "Test speed",
                Modifier.padding(horizontal = 22.dp, vertical = 10.dp), color = Ink, bold = true,
            )
        }
        results.forEachIndexed { index, result ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Label(result.provider.name, Modifier.weight(1f))
                Label(
                    result.millis?.let { "$it ms" } ?: "No answer",
                    color = if (index == 0 && result.millis != null) Lime else Muted,
                )
            }
        }
    }
}

@Composable
private fun NetCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(16.dp),
        content = content,
    )
}

@Composable
private fun Stat(title: String, value: String, unit: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(Card).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Label(title, size = 12.sp, color = Muted)
        Label(value, size = 30.sp, bold = true)
        Label(unit, size = 11.sp, color = Muted)
    }
}

@Composable
private fun Hop(title: String, stats: LinkStats?, missing: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Label(title, Modifier.weight(1f))
        Label(
            stats?.averageMs?.let { "$it ms  ·  ${stats.lossPercent}% lost" } ?: missing,
            color = Muted,
        )
    }
}

@Composable
private fun PingGraph(history: List<Double?>, modifier: Modifier) {
    Canvas(modifier) {
        val slot = size.width / 60
        val top = maxOf(100.0, history.filterNotNull().maxOrNull() ?: 0.0)
        history.forEachIndexed { i, ms ->
            val height = if (ms == null) size.height
            else (size.height * (ms / top).toFloat()).coerceAtLeast(3f)
            drawRoundRect(
                color = when {
                    ms == null -> Pink
                    ms >= 150 -> Orange
                    else -> Lime
                },
                topLeft = Offset(i * slot, size.height - height),
                size = Size(slot * 0.7f, height),
                cornerRadius = CornerRadius(slot / 3),
            )
        }
    }
}
