@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.jayj.elan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDateTime

private fun fmtLeft(d: Duration): String {
    val s = d.seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, sec) else String.format("%d:%02d", m, sec)
}

@Composable
fun TodayScreen() {
    val s = Repo.settings
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = LocalDateTime.now()
        }
    }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    val gday = Sched.gameDay(now)
    val start = gday.atTime(5, 0)
    val evs = remember(s, gday) { Sched.between(start, start.plusDays(1), s) }
    val minuteKey = now.withSecond(0).withNano(0)
    val upcoming = remember(s, minuteKey) { Sched.between(minuteKey, minuteKey.plusHours(24), s) }
    val next = upcoming.firstOrNull { it.cat != Cat.ORC && it.time.isAfter(now) } ?: upcoming.firstOrNull { it.time.isAfter(now) }
    val nextOrc = upcoming.firstOrNull { it.cat == Cat.ORC && it.time.isAfter(now) }
    val dayKey = gday.toString()
    val weekKey = "w-" + Sched.monday(now).toString()
    val done = Repo.checks[dayKey] ?: emptySet()
    val wdone = Repo.checks[weekKey] ?: emptySet()
    val shown = evs.filter { filter == "ALL" || it.cat.name == filter }
    val firstUp = shown.firstOrNull { !it.time.isBefore(now) }
    val daily = DAILY + s.extraDaily.mapIndexed { i, t -> "x$i" to t }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { Hero(next, nextOrc, now) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "전체", "BOSS" to "보스", "ORC" to "오크", "GD" to "길드 던전", "RESET" to "초기화").forEach { (k, l) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(l) })
                }
            }
        }
        if (shown.isEmpty()) {
            item { Muted("표시할 일정이 없어요. 설정에서 알림 항목을 켜 주세요.") }
        }
        items(shown, key = { it.id }) { e ->
            EventRow(
                e = e,
                done = e.id in done,
                past = e.time.isBefore(now) && e != firstUp,
                highlight = e == firstUp,
                onToggle = { Repo.toggleCheck(dayKey, e.id) },
            )
        }
        item { SectionTitle("일일 숙제") }
        item {
            ElanCard {
                daily.forEach { (k, t) ->
                    CheckLine(t, "d-$k" in done) { Repo.toggleCheck(dayKey, "d-$k") }
                }
            }
        }
        item { SectionTitle("주간 숙제") }
        item {
            ElanCard {
                WEEKLY.forEach { (k, t) ->
                    CheckLine(t, k in wdone) { Repo.toggleCheck(weekKey, k) }
                }
                Muted("월요일 05:00 초기화")
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Hero(next: Ev?, nextOrc: Ev?, now: LocalDateTime) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Pine),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            if (next == null) {
                Text("24시간 안에 일정 없음", color = Snow, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            } else {
                Text("다음 일정 · ${next.time.format(HM)}", color = Snow.copy(alpha = 0.8f), fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(next.name, color = Snow, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Chip(next.cat.label, catColor(next.cat))
                }
                Text(next.where, color = Snow.copy(alpha = 0.8f), fontSize = 13.sp)
                Text(
                    fmtLeft(Duration.between(now, next.time)),
                    color = Snow,
                    fontSize = 52.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (nextOrc != null && nextOrc != next) {
                Text(
                    "다음 오크의 습격 ${nextOrc.time.format(HM)} · ${fmtLeft(Duration.between(now, nextOrc.time))} 남음",
                    color = Snow.copy(alpha = 0.9f),
                    fontSize = 14.sp,
                )
            }
            val na = Repo.nextAlarm
            Text(
                if (!Repo.settings.alarmsOn) "알림 꺼짐" else if (na != null) "다음 알림 ${na.format(HM)} · ${Repo.nextAlarmName}" else "예약된 알림 없음",
                color = Snow.copy(alpha = 0.7f),
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun EventRow(e: Ev, done: Boolean, past: Boolean, highlight: Boolean, onToggle: () -> Unit) {
    val border = if (highlight) BorderStroke(2.dp, Berry) else null
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = border,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val alpha = if (past) 0.45f else 1f
            Text(
                e.time.format(HM),
                fontFamily = FontFamily.Monospace,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                modifier = Modifier.width(66.dp),
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Chip(e.cat.label, catColor(e.cat).copy(alpha = alpha))
                    Spacer(Modifier.width(6.dp))
                    Text(e.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                }
                Text(e.where, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f * alpha))
            }
            Box(
                Modifier
                    .size(44.dp)
                    .background(if (done) Sage else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "참여 표시",
                    tint = if (done) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                )
            }
        }
    }
}

@Composable
fun CheckLine(text: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(
            text,
            textDecoration = if (checked) TextDecoration.LineThrough else null,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (checked) 0.5f else 1f),
        )
    }
}
