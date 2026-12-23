package com.ubayanda.spool.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ubayanda.spool.R
import com.ubayanda.spool.data.Game
import com.ubayanda.spool.data.Games
import com.ubayanda.spool.data.Store

enum class Tab { GAMES, NETWORK, BOOST, SETUP }

@Composable
fun SpoolApp(
    store: Store,
    apps: List<Game>,
    tick: Int,
    launching: String?,
    onPlay: (Game) -> Unit,
    onEndSession: () -> Unit,
    onChanged: () -> Unit,
) {
    var tab by remember { mutableStateOf(Tab.GAMES) }
    var selected by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val library = remember(apps, tick) { Games.library(apps, store) }
    val featured = library.firstOrNull { it.pkg == store.lastPlayed } ?: library.firstOrNull()

    BackHandler(enabled = tab != Tab.GAMES) { tab = Tab.GAMES }

    MaterialTheme(colorScheme = darkColorScheme(primary = Orange, surface = Card, background = Ink)) {
        Box(Modifier.fillMaxSize().background(Ink).systemBarsPadding()) {
            when (tab) {
                Tab.GAMES -> HomeScreen(
                    store, library, featured, tick, onPlay,
                    onOptions = { selected = it.pkg },
                    onAdd = { picking = true },
                    onEndSession = onEndSession,
                    onTab = { tab = it },
                )
                Tab.NETWORK -> NetworkScreen(store)
                Tab.BOOST -> BoostScreen(store, tick, onChanged)
                Tab.SETUP -> SetupScreen(tick, onChanged)
            }

            // Floating tab bar with a separate "play" orb
            Row(
                Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassBox(shape = CircleShape, color = Color(0xEE222222)) {
                    Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            Tab.GAMES to rememberVectorPainter(Icons.Filled.Home),
                            Tab.NETWORK to painterResource(R.drawable.ic_network),
                            Tab.BOOST to rememberVectorPainter(Icons.Filled.Star),
                            Tab.SETUP to rememberVectorPainter(Icons.Filled.Settings),
                        ).forEach { (item, icon) ->
                            GlassBox(
                                Modifier.size(width = 58.dp, height = 48.dp),
                                color = if (tab == item) Glass else Color.Transparent,
                                onClick = { tab = item },
                            ) { Icon(icon, item.name, tint = if (tab == item) Orange else Color.White) }
                        }
                    }
                }
                Box(
                    Modifier.size(62.dp).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Orange, Pink))),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassBox(Modifier.fillMaxSize(), color = Color.Transparent, onClick = { featured?.let(onPlay) }) {
                        Icon(Icons.Filled.PlayArrow, "Boost and play last game", tint = Ink, modifier = Modifier.size(32.dp))
                    }
                }
            }

            library.firstOrNull { it.pkg == selected }?.let { game ->
                GameSheet(store, game, onPlay = { selected = null; onPlay(game) }, onChanged = onChanged) {
                    selected = null
                }
            }
            if (picking) AddGameDialog(store, apps, library, onChanged) { picking = false }

            if (launching != null) {
                Box(Modifier.fillMaxSize().background(Color(0xE6000000)), contentAlignment = Alignment.Center) {
                    GlassBox(shape = RoundedCornerShape(28.dp)) {
                        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Label("BOOSTING", size = 26.sp, color = Orange, bold = true)
                            Label(launching, color = Muted)
                        }
                    }
                }
            }
        }
    }
}
