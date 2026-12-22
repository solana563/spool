package com.ubayanda.spool.ui

import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.*
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ubayanda.spool.boost.ShizukuShell
import com.ubayanda.spool.data.Game
import com.ubayanda.spool.data.Option
import com.ubayanda.spool.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.time.DayOfWeek
import java.time.LocalDate

/** Round-trip time of a TCP connect, in ms. */
private suspend fun ping(): Long? = withContext(Dispatchers.IO) {
    try {
        Socket().use {
            val start = System.nanoTime()
            it.connect(InetSocketAddress("1.1.1.1", 443), 1500)
            (System.nanoTime() - start) / 1_000_000
        }
    } catch (e: Exception) {
        null
    }
}

@Composable
fun HomeScreen(
    store: Store,
    library: List<Game>,
    featured: Game?,
    tick: Int,
    onPlay: (Game) -> Unit,
    onOptions: (Game) -> Unit,
    onAdd: () -> Unit,
    onEndSession: () -> Unit,
    onTab: (Tab) -> Unit,
) {
    val context = LocalContext.current
    var latency by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            latency = ping()
            delay(5000)
        }
    }
    val saver = remember(tick) { (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode }
    val dnd = remember(tick) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    }
    val shizuku = remember(tick) { ShizukuShell.state() }
    val active = remember(tick) { store.sessionActive }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Label("SPOOL", Modifier.fillMaxWidth().wrapContentWidth(), size = 30.sp, bold = true)
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Orb(if (saver) "ON" else "OFF", "saver", if (saver) Orange else Lime)
                Orb(if (dnd) "ON" else "OFF", "quiet", Pink)
                Orb(latency?.toString() ?: "--", "ms ping", Card)
            }
        }
        if (active) item {
            GlassBox(Modifier.fillMaxWidth(), color = Orange, onClick = onEndSession) {
                Label("Boost is on. Tap to end and restore", Modifier.padding(14.dp), color = Ink, bold = true)
            }
        }
        item { Featured(featured, onPlay, onOptions, onAdd) }
        item { WeekCard(store, tick, onAdd) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Half(
                    "Shizuku", when (shizuku) {
                        ShizukuShell.State.READY -> "deep boost ready"
                        ShizukuShell.State.NEEDS_PERMISSION -> "needs permission"
                        ShizukuShell.State.NOT_RUNNING -> "not running"
                    }, Lime, Modifier.weight(1f)
                ) { onTab(Tab.SETUP) }
                Half(
                    "Calls",
                    remember(tick) {
                        when {
                            store.enabled(Option.REJECT_CALLS) -> "rejected in game"
                            store.enabled(Option.DND) -> "silenced in game"
                            else -> "allowed"
                        }
                    },
                    Pink, Modifier.weight(1f),
                ) { onTab(Tab.BOOST) }
            }
        }
        item { Label("Library  ${library.size}", Modifier.padding(top = 8.dp), size = 20.sp, bold = true) }
        items(library.chunked(3)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { game -> Tile(game, Modifier.weight(1f), onPlay, onOptions) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Orb(value: String, caption: String, color: Color) {
    val fg = if (color == Card) Color.White else Ink
    Column(
        Modifier.size(96.dp).clip(CircleShape).background(color),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 24.sp, color = fg, bold = true)
        Label(caption, size = 11.sp, color = fg)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Featured(game: Game?, onPlay: (Game) -> Unit, onOptions: (Game) -> Unit, onAdd: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    // Tint the card with the colour from the middle-top of the game's icon.
    val tint = remember(game?.pkg) {
        game?.let { Color(it.icon.getPixel(it.icon.width / 2, it.icon.height / 4)).copy(alpha = 1f) } ?: Card2
    }
    Box(
        Modifier.fillMaxWidth().height(250.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(tint, Ink)))
            .combinedClickable(
                onClick = { if (game != null) onPlay(game) else onAdd() },
                onLongClick = { game?.let(onOptions) },
            )
    ) {
        if (game != null) {
            Image(
                game.icon.asImageBitmap(), null,
                Modifier.align(Alignment.TopEnd).padding(20.dp).size(140.dp).clip(RoundedCornerShape(32.dp)),
            )
            GlassBox(Modifier.align(Alignment.TopStart).padding(16.dp), onClick = { onOptions(game) }) {
                Label("TUNE", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Orange, bold = true)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            GlassBox {
                Label(
                    if (game == null) "No games found" else "Tap to boost and play",
                    Modifier.padding(horizontal = 12.dp, vertical = 5.dp), size = 12.sp,
                )
            }
            Spacer(Modifier.height(6.dp))
            Label(game?.label ?: "Add one", size = 32.sp, bold = true, maxLines = 1)
        }
    }
}

@Composable
private fun WeekCard(store: Store, tick: Int, onAdd: () -> Unit) {
    val played = remember(tick) { store.playDays }
    val today = LocalDate.now()
    val monday = today.with(DayOfWeek.MONDAY)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Card).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Play week", size = 17.sp, bold = true)
                Label("orange is today, green is played", size = 12.sp, color = Muted)
            }
            GlassBox(Modifier.size(44.dp), color = Lime, onClick = onAdd) {
                Icon(Icons.Filled.Add, "Add game", tint = Ink)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (0L..6L).forEach { i ->
                val day = monday.plusDays(i)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(day.dayOfWeek.name.take(1), size = 12.sp, color = Muted)
                    Spacer(Modifier.height(4.dp))
                    val color = when {
                        day == today -> Orange
                        day.toString() in played -> Lime
                        else -> Ink
                    }
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(color)
                            .border(1.dp, GlassEdge, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Label("${day.dayOfMonth}", color = if (color == Ink) Color.White else Ink) }
                }
            }
        }
    }
}

@Composable
private fun Half(title: String, status: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    GlassBox(modifier.height(78.dp), shape = RoundedCornerShape(24.dp), color = color, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Label(title, size = 17.sp, color = Ink, bold = true)
            Label(status, size = 12.sp, color = Ink, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(game: Game, modifier: Modifier, onPlay: (Game) -> Unit, onOptions: (Game) -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(Card)
            .combinedClickable(onClick = { onPlay(game) }, onLongClick = { onOptions(game) })
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(game.icon.asImageBitmap(), null, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
        Spacer(Modifier.height(8.dp))
        Label(
            game.label, Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally),
            size = 12.sp, maxLines = 1,
        )
    }
}
