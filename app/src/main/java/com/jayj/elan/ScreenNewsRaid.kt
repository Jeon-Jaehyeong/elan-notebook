@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.jayj.elan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
fun NewsScreen() {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var busy by remember { mutableStateOf(false) }
    val seenAtOpen = remember { Repo.newsSeen }
    LaunchedEffect(Repo.news) {
        delay(2500)
        Repo.markNewsSeen()
    }
    val byRun = Repo.news.groupBy { it.run }
    val runIds = (Repo.runs.map { it.id } + byRun.keys).distinct()
    val runMap = Repo.runs.associateBy { it.id }
    val ordered = runIds.sortedByDescending { runMap[it]?.ts ?: byRun[it]?.firstOrNull()?.ts ?: it }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            RowSpaced {
                Column(Modifier.weight(1f)) {
                    Text("커뮤니티 소식", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Muted("매일 09·12·15·18·21시 무렵 정리돼요. ${Repo.feedStatus}")
                }
                IconButton(onClick = {
                    if (!busy) scope.launch {
                        busy = true
                        Feed.refresh()
                        busy = false
                    }
                }) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.Refresh, contentDescription = "새로고침")
                }
            }
        }
        if (ordered.isEmpty()) {
            item { Muted("아직 받은 소식이 없어요. 새로고침을 눌러 보세요.") }
        }
        for (id in ordered.take(30)) {
            val r = runMap[id]
            val list = (byRun[id] ?: emptyList()).sortedByDescending { it.prio }
            item(key = "run-$id") {
                Column(Modifier.padding(top = 8.dp)) {
                    RowSpaced {
                        Text(r?.label ?: id, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Muted(if (list.isEmpty()) "새 소식 없음" else "${list.size}건")
                    }
                    if (!r?.summary.isNullOrBlank()) Text(r?.summary ?: "", fontSize = 14.sp)
                    HorizontalDivider(Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.primary)
                }
            }
            items(list, key = { "n-" + it.id }) { n ->
                ElanCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (n.ts > seenAtOpen) {
                            Chip("NEW", Berry)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            n.source + if (n.tag.isNotBlank()) " · " + n.tag else "",
                            fontSize = 12.sp,
                            color = Berry,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(n.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 2.dp))
                    Text(n.body, fontSize = 14.sp)
                    if (n.url.startsWith("https://")) {
                        TextButton(onClick = { runCatching { uri.openUri(n.url) } }, contentPadding = PaddingValues(0.dp)) {
                            Text("원문 보기")
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private data class ItemDraft(val name: String, val qty: String)

@Composable
fun RaidScreen() {
    val s = Repo.settings
    var type by rememberSaveable { mutableStateOf(s.raidTypes.firstOrNull() ?: "오크의 습격") }
    var loc by rememberSaveable { mutableStateOf("") }
    var at by rememberSaveable { mutableStateOf(LocalDateTime.now().format(DTF)) }
    var memo by rememberSaveable { mutableStateOf("") }
    val drafts = remember {
        val last = Repo.raids.firstOrNull()?.items?.map { ItemDraft(it.name, "") }
        mutableStateListOf<ItemDraft>().apply { addAll(if (last.isNullOrEmpty()) listOf(ItemDraft("갈리드", "")) else last) }
    }
    var msg by remember { mutableStateOf("") }
    var range by rememberSaveable { mutableIntStateOf(1) }
    var toDelete by remember { mutableStateOf<Raid?>(null) }
    var guildView by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val connected = Repo.connected()
    val showGuild = connected && guildView
    val source = if (showGuild) Repo.sharedRaids else Repo.raids.toList()

    val recentLocs = Repo.raids.map { it.loc }.filter { it.isNotBlank() }.distinct().take(8)
    val recentItems = (listOf("갈리드") + Repo.raids.flatMap { r -> r.items.map { it.name } }).distinct().take(10)

    val today = LocalDate.now().toString()
    val cut = when (range) {
        1 -> today
        7 -> LocalDate.now().minusDays(6).toString()
        else -> "0"
    }
    val sel = source.filter { it.at.take(10) >= cut }
    val totals = mutableMapOf<String, Long>()
    for (r in sel) for (i in r.items) totals[i.name] = (totals[i.name] ?: 0L) + i.qty
    val byLoc = sel.groupBy { it.loc.ifBlank { "(위치 미기록)" } }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            RowSpaced {
                Text("습격 기록", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = !guildView, onClick = { guildView = false }, label = { Text("내 기록") })
                        FilterChip(selected = guildView, onClick = {
                            guildView = true
                            scope.launch { Sync.syncAll() }
                        }, label = { Text("길드 전체") })
                    }
                }
            }
            if (showGuild) Muted("길드원이 공유한 습격 기록이에요. ${Repo.syncStatus}")
        }
        item {
            ElanCard {
                Muted("종류")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.raidTypes.forEach { t -> FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) }) }
                }
                OutlinedTextField(
                    value = loc, onValueChange = { loc = it },
                    label = { Text("위치") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (recentLocs.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        recentLocs.forEach { l -> AssistChip(onClick = { loc = l }, label = { Text(l, fontSize = 12.sp) }) }
                    }
                }
                OutlinedTextField(
                    value = at, onValueChange = { at = it },
                    label = { Text("시각 (yyyy-MM-dd HH:mm)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Muted("얻은 재화 · 아이템")
                drafts.forEachIndexed { i, d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = d.name, onValueChange = { drafts[i] = d.copy(name = it) },
                            label = { Text("이름") }, singleLine = true, modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        OutlinedTextField(
                            value = d.qty, onValueChange = { v -> drafts[i] = d.copy(qty = v.filter { c -> c.isDigit() }) },
                            label = { Text("개수") }, singleLine = true, modifier = Modifier.width(110.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        IconButton(onClick = { if (drafts.size > 1) { drafts.removeAt(i) } else { drafts[0] = ItemDraft("", "") } }) {
                            Icon(Icons.Filled.Close, contentDescription = "빼기")
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    recentItems.forEach { n ->
                        AssistChip(onClick = {
                            val empty = drafts.indexOfFirst { it.name.isBlank() }
                            if (empty >= 0) { drafts[empty] = drafts[empty].copy(name = n) } else { drafts.add(ItemDraft(n, "")) }
                        }, label = { Text("+ $n", fontSize = 12.sp) })
                    }
                    AssistChip(onClick = { drafts.add(ItemDraft("", "")) }, label = { Text("+ 빈 줄", fontSize = 12.sp) })
                }
                OutlinedTextField(
                    value = memo, onValueChange = { memo = it },
                    label = { Text("메모") }, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val items = drafts.mapNotNull { d ->
                        val q = d.qty.toLongOrNull() ?: 0L
                        if (d.name.isNotBlank() && q > 0) RaidItem(d.name.trim(), q) else null
                    }
                    if (loc.isBlank() && items.isEmpty()) {
                        msg = "위치나 획득 재화를 하나 이상 넣어 주세요."
                    } else {
                        Repo.addRaid(Raid(Repo.newId(), at.trim(), type, loc.trim(), items, memo.trim(), s.myName, s.memberId))
                        msg = if (connected && s.shareRaids) "저장했어요. 길드에 공유 중…" else "저장했어요."
                        if (connected) scope.launch { Sync.syncAll() }
                        at = LocalDateTime.now().format(DTF)
                        memo = ""
                        for (k in drafts.indices) drafts[k] = drafts[k].copy(qty = "")
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("기록 저장") }
                if (msg.isNotEmpty()) Muted(msg)
            }
        }
        item {
            ElanCard {
                RowSpaced {
                    Text("합계", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1 to "오늘", 7 to "7일", 0 to "전체").forEach { (k, l) ->
                            FilterChip(selected = range == k, onClick = { range = k }, label = { Text(l) })
                        }
                    }
                }
                Text("참여 ${sel.size}회", fontWeight = FontWeight.Bold)
                if (totals.isEmpty()) Muted("기록이 없어요.")
                totals.entries.sortedByDescending { it.value }.forEach { (n, q) ->
                    RowSpaced {
                        Text(n)
                        Text("${fmtNum(q)}  (회당 ${fmtNum(if (sel.isEmpty()) 0 else q / sel.size)})")
                    }
                }
            }
        }
        if (byLoc.isNotEmpty()) item {
            ElanCard {
                Text("위치별 평균", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                byLoc.entries.sortedByDescending { it.value.size }.forEach { (l, list) ->
                    val t = mutableMapOf<String, Long>()
                    for (r in list) for (i in r.items) t[i.name] = (t[i.name] ?: 0L) + i.qty
                    Text("$l · ${list.size}회", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                    Muted(t.entries.joinToString(", ") { "${it.key} ${fmtNum(it.value / list.size)}" }.ifBlank { "-" })
                }
            }
        }
        item { SectionTitle(if (showGuild) "길드 최근 기록" else "최근 기록") }
        if (source.isEmpty()) item { Muted("아직 기록이 없어요.") }
        items(source.take(100), key = { it.id }) { r ->
            ElanCard {
                RowSpaced {
                    Column(Modifier.weight(1f)) {
                        Text("${r.at.drop(5)} · ${r.type}" + if (showGuild && r.by.isNotBlank()) " · ${r.by}" else "", fontWeight = FontWeight.Bold)
                        if (r.loc.isNotBlank()) Text(r.loc, fontSize = 14.sp)
                        if (r.items.isNotEmpty()) Muted(r.items.joinToString(", ") { "${it.name} ${fmtNum(it.qty)}" })
                        if (r.memo.isNotBlank()) Muted(r.memo)
                    }
                    if (!showGuild || r.member == s.memberId) {
                        IconButton(onClick = { toDelete = r }) { Icon(Icons.Filled.Delete, contentDescription = "삭제") }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    toDelete?.let { r ->
        ConfirmDelete("${r.at} ${r.type} 기록", onConfirm = {
            Repo.deleteRaid(r.id)
            if (connected) scope.launch { Sync.syncAll() }
        }, onDismiss = { toDelete = null })
    }
}
