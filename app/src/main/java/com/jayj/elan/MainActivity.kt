@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.jayj.elan

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Pine = Color(0xFF1F4D3A)
val Berry = Color(0xFFD6455D)
val Ice = Color(0xFF3B7DD8)
val Sage = Color(0xFF5F8A68)
val Ember = Color(0xFFE07A2F)
val Snow = Color(0xFFF3F6F2)

fun catColor(c: Cat): Color = when (c) {
    Cat.ORC -> Berry
    Cat.BOSS -> Ice
    Cat.RESET -> Sage
    Cat.GD -> Ember
}

@Composable
fun ElanTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val cs = if (dark) {
        darkColorScheme(
            primary = Color(0xFF8FD1B0),
            onPrimary = Color(0xFF0D1712),
            primaryContainer = Color(0xFF1F4D3A),
            onPrimaryContainer = Snow,
            secondary = Berry,
            background = Color(0xFF0D1712),
            surface = Color(0xFF14231B),
            surfaceVariant = Color(0xFF1C2F24),
        )
    } else {
        lightColorScheme(
            primary = Pine,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD7E8DE),
            onPrimaryContainer = Color(0xFF0F2A1F),
            secondary = Berry,
            background = Snow,
            surface = Color.White,
            surfaceVariant = Color(0xFFE6EEE8),
        )
    }
    MaterialTheme(colorScheme = cs, content = content)
}

class MainActivity : ComponentActivity() {
    private val tabReq = mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        Alarms.ensureChannel(this)
        Alarms.scheduleNext(this)
        tabReq.intValue = intent?.getIntExtra("tab", -1) ?: -1
        setContent { ElanTheme { App(tabReq) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tabReq.intValue = intent.getIntExtra("tab", -1)
    }

    override fun onResume() {
        super.onResume()
        Alarms.scheduleNext(this)
    }
}

private data class TabDef(val label: String, val icon: ImageVector)

private val TABS = listOf(
    TabDef("오늘", Icons.Filled.DateRange),
    TabDef("소식", Icons.Filled.Notifications),
    TabDef("습격", Icons.Filled.Star),
    TabDef("길드던전", Icons.Filled.Person),
    TabDef("설정", Icons.Filled.Settings),
)

@Composable
fun App(tabReq: MutableIntState) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(tabReq.intValue) {
        if (tabReq.intValue >= 0) {
            tab = tabReq.intValue
            tabReq.intValue = -1
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Alarms.hasNotifPermission(ctx)) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Feed.refresh()
        Sync.syncAll()
        Feed.checkUpdate()
    }
    val unseen = Repo.unseenCount()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                TABS.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = {
                            if (i == 1 && unseen > 0) {
                                BadgedBox(badge = { Badge { Text(unseen.toString()) } }) { Icon(t.icon, contentDescription = t.label) }
                            } else {
                                Icon(t.icon, contentDescription = t.label)
                            }
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> TodayScreen()
                1 -> NewsScreen()
                2 -> RaidScreen()
                3 -> GuildScreen()
                else -> SettingsScreen()
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(top = 12.dp, bottom = 4.dp),
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
fun Chip(text: String, color: Color) {
    Box(
        Modifier
            .background(color, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
}

@Composable
fun ElanCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun ConfirmDelete(text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text("삭제", color = Berry) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
        title = { Text("삭제할까요?") },
        text = { Text(text) },
    )
}

@Composable
fun RowSpaced(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        content = content,
    )
}
