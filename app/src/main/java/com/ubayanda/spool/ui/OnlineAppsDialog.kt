package com.ubayanda.spool.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ubayanda.spool.boost.Firewall
import com.ubayanda.spool.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun OnlineAppsDialog(store: Store, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var online by remember { mutableStateOf(store.onlineApps) }
    val apps by produceState<List<Pair<String, String>>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            Firewall.blockable(context)
                .map { it.pkg to pm.getApplicationLabel(pm.getApplicationInfo(it.pkg, 0)).toString() }
                .sortedBy { it.second.lowercase() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Card,
        title = { Label("Keep online", size = 20.sp, bold = true) },
        confirmButton = { TextButton(onClick = onDismiss) { Label("Done", color = Orange) } },
        text = {
            Column {
                Label(
                    "Apps switched on keep their internet while you play. Changes apply from the next boost.",
                    size = 12.sp, color = Muted,
                )
                if (apps == null) Label("Loading…", Modifier.padding(vertical = 12.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(apps.orEmpty(), key = { it.first }) { (pkg, label) ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Label(label, Modifier.weight(1f).padding(end = 10.dp))
                            Switch(
                                pkg in online,
                                {
                                    online = if (it) online + pkg else online - pkg
                                    store.onlineApps = online
                                },
                                colors = switchColors(),
                            )
                        }
                    }
                }
            }
        },
    )
}
