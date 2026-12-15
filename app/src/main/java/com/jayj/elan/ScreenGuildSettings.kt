@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.jayj.elan

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

private data class RowDraft(val rank: String, val name: String, val dmg: String)

@Composable
fun GuildScreen() {
    var mode by rememberSaveable { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("던전 참여") })
            FilterChip(selected = mode == 1, onClick = {
                mode = 1
                if (Repo.connected()) scope.launch { Sync.syncAll() }
            }, label = { Text("길드원 전투력") })
            Spacer(Modifier.weight(1f))
            if (Repo.connected()) {
                TextButton(onClick = { scope.launch { Sync.syncAll() } }) { Text("동기화") }
            }
        }
        if (Repo.connected()) {
            Muted(
                Repo.syncStatus + if (Repo.pendingCount > 0) " · 보낼 기록 ${Repo.pendingCount}건" else "",
                Modifier.padding(horizontal = 16.dp),
            )
        }
        Box(Modifier.weight(1f)) {
            if (mode == 0) DungeonPane() else MembersPane()
        }
    }
}

@Composable
private fun DungeonPane() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = Repo.settings
    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    val rows = remember { mutableStateListOf<RowDraft>() }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var note by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<GdRun?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { list ->
        if (list.isNotEmpty()) {
            uris = list
            msg = "${list.size}장 선택됨. '캡쳐 읽기'를 누르세요."
        }
    }

    val runs = Repo.allGdRuns()
    val latest = runs.firstOrNull()
    val latestNames = latest?.rows?.map { it.name }?.toSet() ?: emptySet()
    data class St(var c: Int = 0, var dmg: Long = 0, var dn: Int = 0, var last: String = "")
    val stats = LinkedHashMap<String, St>()
    for (r in runs) for (x in r.rows) {
        val o = stats.getOrPut(x.name) { St() }
        o.c++
        val d = x.damage
        if (d != null) {
            o.dmg += d
            o.dn++
        }
        if (r.date > o.last) o.last = r.date
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { Text("길드 던전 참여 기록", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item {
            ElanCard {
                Muted("데미지 순위 화면을 캡쳐해서 올리면 이름과 데미지를 읽어 와요. 저장 전에 틀린 글자를 고쳐 주세요." +
                    if (Repo.connected()) " 저장하면 길드원 모두에게 공유돼요." else "")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, modifier = Modifier.weight(1f)) { Text("캡쳐 고르기") }
                    Button(
                        enabled = uris.isNotEmpty() && !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                msg = "읽는 중…"
                                try {
                                    val found = Ocr.read(ctx, uris)
                                    rows.clear()
                                    found.forEach { rows += RowDraft(it.rank?.toString() ?: "", it.name, it.damage?.toString() ?: "") }
                                    if (rows.isEmpty()) rows += RowDraft("", "", "")
                                    msg = "${found.size}명을 읽었어요. 확인 후 저장하세요."
                                    date = LocalDate.now().toString()
                                    editing = true
                                } catch (e: Exception) {
                                    msg = "읽기 실패: ${e.message ?: "오류"}. 직접 입력할 수 있어요."
                                    if (rows.isEmpty()) rows += RowDraft("", "", "")
                                    editing = true
                                }
                                busy = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (busy) "읽는 중" else "캡쳐 읽기") }
                }
                TextButton(onClick = {
                    rows += RowDraft("", "", "")
                    editing = true
                }) { Text("+ 직접 입력") }
                if (msg.isNotEmpty()) Muted(msg)
            }
        }
        if (editing) {
            item {
                ElanCard {
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("날짜 (yyyy-MM-dd)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    rows.forEachIndexed { i, r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = r.rank, onValueChange = { v -> rows[i] = r.copy(rank = v.filter { it.isDigit() }) },
                                label = { Text("순위") }, singleLine = true, modifier = Modifier.width(72.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                            Spacer(Modifier.width(4.dp))
                            OutlinedTextField(
                                value = r.name, onValueChange = { v -> rows[i] = r.copy(name = v) },
                                label = { Text("이름") }, singleLine = true, modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(4.dp))
                            OutlinedTextField(
                                value = r.dmg, onValueChange = { v -> rows[i] = r.copy(dmg = v.filter { it.isDigit() }) },
                                label = { Text("데미지") }, singleLine = true, modifier = Modifier.width(110.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                            IconButton(onClick = { rows.removeAt(i) }) { Icon(Icons.Filled.Close, contentDescription = "빼기") }
                        }
                    }
                    TextButton(onClick = { rows += RowDraft("", "", "") }) { Text("+ 한 줄 추가") }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("메모") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            rows.clear()
                            editing = false
                            msg = ""
                        }, modifier = Modifier.weight(1f)) { Text("취소") }
                        Button(onClick = {
                            val list = rows.filter { it.name.isNotBlank() }.map {
                                GdRow(it.rank.toIntOrNull(), it.name.trim(), it.dmg.toLongOrNull())
                            }
                            if (list.isEmpty()) {
                                msg = "참여자 이름이 없어요."
                            } else {
                                Repo.addGd(GdRun(Repo.newId(), date.trim().ifBlank { LocalDate.now().toString() }, list, note.trim(), s.myName, s.memberId))
                                msg = "${list.size}명 참여 기록을 저장했어요."
                                rows.clear()
                                note = ""
                                uris = emptyList()
                                editing = false
                                if (Repo.connected()) scope.launch { Sync.syncAll() }
                            }
                        }, modifier = Modifier.weight(1f)) { Text("저장") }
                    }
                }
            }
        }
        item { SectionTitle("길드원 참여 현황") }
        item {
            ElanCard {
                if (stats.isEmpty()) {
                    Muted("기록이 쌓이면 길드원별 참여 횟수와 최근 불참자가 보여요.")
                } else {
                    Muted("총 ${runs.size}회 · 빨간 이름은 최근 회차(${latest?.date ?: "-"})에 없던 길드원")
                    stats.entries.sortedByDescending { it.value.c }.forEach { (n, o) ->
                        val absent = latest != null && n !in latestNames
                        RowSpaced {
                            Text(n, color = if (absent) Berry else MaterialTheme.colorScheme.onSurface, fontWeight = if (absent) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            Text("${o.c}/${runs.size}회", fontSize = 14.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(if (o.dn > 0) fmtNum(o.dmg / o.dn) else "-", fontSize = 14.sp, modifier = Modifier.width(110.dp))
                        }
                    }
                }
            }
        }
        item { SectionTitle("회차별 기록") }
        if (runs.isEmpty()) item { Muted("아직 기록이 없어요.") }
        items(runs, key = { it.id }) { r ->
            var open by remember(r.id) { mutableStateOf(false) }
            ElanCard {
                RowSpaced {
                    Column(Modifier.weight(1f).clickable { open = !open }) {
                        Text("${r.date} · ${r.rows.size}명 참여", fontWeight = FontWeight.Bold)
                        if (r.by.isNotBlank()) Muted("기록: ${r.by}")
                        if (r.note.isNotBlank()) Muted(r.note)
                        Muted(if (open) "접기" else "펼쳐서 명단 보기")
                    }
                    if (r.member.isBlank() || r.member == s.memberId) {
                        IconButton(onClick = { toDelete = r }) { Icon(Icons.Filled.Delete, contentDescription = "삭제") }
                    }
                }
                if (open) {
                    r.rows.forEach { x ->
                        RowSpaced {
                            Text(x.rank?.toString() ?: "-", modifier = Modifier.width(36.dp))
                            Text(x.name, modifier = Modifier.weight(1f))
                            Text(x.damage?.let { fmtNum(it) } ?: "")
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    toDelete?.let { r ->
        ConfirmDelete("${r.date} 길드 던전 기록 (${r.rows.size}명)", onConfirm = {
            Repo.deleteGd(r.id)
            if (Repo.connected()) scope.launch { Sync.syncAll() }
        }, onDismiss = { toDelete = null })
    }
}

@Composable
private fun MembersPane() {
    val scope = rememberCoroutineScope()
    val s = Repo.settings
    val mine = Repo.myProfile
    var name by remember { mutableStateOf(mine.name.ifBlank { s.myName }) }
    var server by remember { mutableStateOf(mine.server.ifBlank { s.myServer }) }
    var cls by remember { mutableStateOf(mine.cls) }
    var level by remember { mutableStateOf(mine.level) }
    var cp by remember { mutableStateOf(mine.cp?.toString() ?: "") }
    val abil = remember { mutableStateMapOf<String, String>().apply { putAll(mine.abil) } }
    var msg by remember { mutableStateOf("") }
    var openMember by remember { mutableStateOf<String?>(null) }

    val all = Repo.sharedProfiles
    val latest = all.groupBy { it.member }.mapNotNull { (_, list) -> list.maxByOrNull { it.ts } }
        .sortedByDescending { it.cp ?: 0L }
    val weekAgo = LocalDateTime.now().minusDays(7).format(DTF)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { Text("내 캐릭터", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item {
            ElanCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("캐릭터 이름") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = server, onValueChange = { server = it }, label = { Text("서버") }, singleLine = true, modifier = Modifier.width(110.dp))
                }
                Muted("직업")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CLASSES.forEach { c -> FilterChip(selected = cls == c, onClick = { cls = c }, label = { Text(c) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = cp, onValueChange = { v -> cp = v.filter { it.isDigit() } }, label = { Text("전투력") }, singleLine = true,
                        modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = level, onValueChange = { v -> level = v.filter { it.isDigit() || it == '.' } }, label = { Text("레벨") }, singleLine = true,
                        modifier = Modifier.width(110.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Muted("어빌리티 (올린 것만 적어도 돼요. 예: 67.18)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ABILS.forEach { a ->
                        OutlinedTextField(
                            value = abil[a] ?: "", onValueChange = { v -> abil[a] = v.filter { it.isDigit() || it == '.' } },
                            label = { Text(a) }, singleLine = true, modifier = Modifier.width(104.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    if (name.isBlank()) {
                        msg = "캐릭터 이름을 넣어 주세요."
                    } else {
                        Repo.saveProfile(
                            Profile(
                                name = name.trim(), server = server.trim(), cls = cls, level = level.trim(),
                                cp = cp.toLongOrNull(), abil = abil.filterValues { it.isNotBlank() },
                            ),
                        )
                        msg = if (Repo.connected()) "저장했어요. 길드에 공유 중…" else "저장했어요. 설정에서 길드를 연결하면 공유돼요."
                        if (Repo.connected()) scope.launch { Sync.syncAll() }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("저장 · 공유") }
                if (mine.ts.isNotBlank()) Muted("마지막 저장 ${mine.ts}")
                if (msg.isNotEmpty()) Muted(msg)
            }
        }
        item { SectionTitle("길드원 전투력") }
        if (!Repo.connected()) {
            item { Muted("설정 → 길드 공유에서 연결 코드를 넣으면 길드원들의 전투력과 어빌리티가 보여요.") }
        } else if (latest.isEmpty()) {
            item { Muted("아직 공유된 캐릭터가 없어요.") }
        }
        items(latest, key = { "m-" + it.member }) { p ->
            val hist = all.filter { it.member == p.member }.sortedBy { it.ts }
            val past = hist.lastOrNull { it.ts <= weekAgo } ?: hist.firstOrNull()
            val nowCp = p.cp
            val oldCp = past?.cp
            val diff = if (nowCp != null && oldCp != null && past !== p) nowCp - oldCp else null
            val top = p.abil.entries.sortedByDescending { it.value.toDoubleOrNull() ?: 0.0 }.take(3)
            ElanCard(Modifier.clickable { openMember = if (openMember == p.member) null else p.member }) {
                RowSpaced {
                    Column(Modifier.weight(1f)) {
                        Text(
                            p.name + (if (p.server.isNotBlank()) " [${p.server}]" else "") + (if (p.member == s.memberId) " (나)" else ""),
                            fontWeight = FontWeight.Bold,
                        )
                        Muted(listOf(p.cls, if (p.level.isNotBlank()) "Lv.${p.level}" else "").filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "-" })
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(p.cp?.let { fmtNum(it) } ?: "-", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        if (diff != null && diff != 0L) {
                            Text((if (diff > 0) "+" else "") + fmtNum(diff) + " (7일)", fontSize = 12.sp, color = if (diff > 0) Sage else Berry)
                        }
                    }
                }
                if (top.isNotEmpty()) Muted(top.joinToString(" · ") { "${it.key} ${it.value}" })
                if (openMember == p.member) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    p.abil.entries.sortedBy { ABILS.indexOf(it.key) }.forEach { (k, v) ->
                        RowSpaced {
                            Text(k)
                            Text(v)
                        }
                    }
                    Muted("업데이트 ${p.ts} · 기록 ${hist.size}회")
                    hist.takeLast(6).reversed().forEach { h ->
                        Muted("${h.ts}  전투력 ${h.cp?.let { fmtNum(it) } ?: "-"}")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val s = Repo.settings
    fun upd(n: Settings) = Repo.updateSettings(ctx, n)
    var gdTime by remember { mutableStateOf("21:00") }
    val gdDays = remember { mutableStateListOf<Int>() }
    var newType by remember { mutableStateOf("") }
    var newDaily by remember { mutableStateOf("") }
    var importOpen by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var codeIn by remember { mutableStateOf("") }
    var myName by remember { mutableStateOf(s.myName) }
    var myServer by remember { mutableStateOf(s.myServer) }
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("설정", fontSize = 24.sp, fontWeight = FontWeight.Bold)

        ElanCard {
            Text("알림", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            RowSpaced {
                Text("알림 켜기")
                Switch(checked = s.alarmsOn, onCheckedChange = { upd(s.copy(alarmsOn = it)) })
            }
            Muted("몇 분 전에 알릴까요")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 1, 3, 5, 10, 15).forEach { m ->
                    FilterChip(selected = s.lead == m, onClick = { upd(s.copy(lead = m)) }, label = { Text(if (m == 0) "정각" else "${m}분 전") })
                }
            }
            val na = Repo.nextAlarm
            Muted(if (na != null) "다음 알림: ${na.format(DTF)} · ${Repo.nextAlarmName}" else "예약된 알림 없음")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    Alarms.notify(ctx, Ev("test-" + System.currentTimeMillis(), Cat.BOSS, "알림 테스트", "이렇게 알림이 와요", LocalDateTime.now().plusMinutes(s.lead.toLong())), s.lead)
                    info = if (Alarms.hasNotifPermission(ctx)) "테스트 알림을 보냈어요." else "알림 권한이 꺼져 있어요. 아래 '앱 설정 열기'에서 켜 주세요."
                }) { Text("알림 테스트") }
                OutlinedButton(onClick = {
                    val i = Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(i)
                }) { Text("앱 설정 열기") }
            }
            if (!Alarms.canExact(ctx) && Build.VERSION.SDK_INT >= 31) {
                Muted("정확한 알람 권한이 꺼져 있어 알림이 몇 분 늦을 수 있어요.")
                OutlinedButton(onClick = {
                    val i = Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName))
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(i) }
                }) { Text("정확한 알람 허용") }
            }
            Muted("알림이 늦거나 안 오면: 휴대폰 설정 → 애플리케이션 → 일랜 수첩 → 배터리 → '제한 없음'으로 바꿔 주세요.")
            if (info.isNotEmpty()) Muted(info)
        }

        ElanCard {
            Text("오크의 습격 (매시 정각)", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            RowSpaced {
                Text("오크 일정·알림")
                Switch(checked = s.orc, onCheckedChange = { upd(s.copy(orc = it)) })
            }
            RowSpaced {
                Text("시간대")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stepper(s.orcFrom, 0, 23) { upd(s.copy(orcFrom = it)) }
                    Text(" ~ ")
                    Stepper(s.orcTo, 1, 24) { upd(s.copy(orcTo = it)) }
                }
            }
            Muted("${s.orcFrom}시부터 ${s.orcTo}시 전까지 매시 정각")
        }

        ElanCard {
            Text("필드 보스", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            BOSSES.forEach { b ->
                RowSpaced {
                    Column(Modifier.weight(1f)) {
                        Text(b.name)
                        Muted(b.times.joinToString(" · ") + (if (b.alt) " (격일)" else "") + (if (b.dow != null) " (토)" else ""))
                    }
                    Switch(checked = b.key !in s.bossOff, onCheckedChange = { on ->
                        upd(s.copy(bossOff = if (on) s.bossOff - b.key else s.bossOff + b.key))
                    })
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Text("에필로리아 격일 보스 (페페 · 아이스고렘 · 고블린왕)")
            Muted(if (s.altAnchor != null) "출현 기준일 ${s.altAnchor} — 이날부터 이틀 간격" else "출현일을 한 번 지정해 주세요. 지정 전에는 매일 표시돼요.")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { upd(s.copy(altAnchor = LocalDate.now().toString())) }) { Text("오늘 출현") }
                OutlinedButton(onClick = { upd(s.copy(altAnchor = LocalDate.now().plusDays(1).toString())) }) { Text("내일 출현") }
                TextButton(onClick = { upd(s.copy(altAnchor = null)) }) { Text("해제") }
            }
        }

        ElanCard {
            Text("길드 던전 시간", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (s.gd.isEmpty()) Muted("등록된 시간이 없어요.")
            s.gd.forEachIndexed { i, g ->
                RowSpaced {
                    Text(g.time + "  " + (if (g.days.isEmpty()) "매일" else g.days.sorted().joinToString(" ") { DOW_KO[it - 1] }))
                    IconButton(onClick = { upd(s.copy(gd = s.gd.filterIndexed { j, _ -> j != i })) }) { Icon(Icons.Filled.Delete, contentDescription = "삭제") }
                }
            }
            OutlinedTextField(value = gdTime, onValueChange = { gdTime = it }, label = { Text("시간 (HH:mm)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Muted("요일 (선택 안 하면 매일)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..7).forEach { d ->
                    FilterChip(selected = d in gdDays, onClick = { if (d in gdDays) { gdDays.remove(d) } else { gdDays.add(d) } }, label = { Text(DOW_KO[d - 1]) })
                }
            }
            Button(onClick = {
                val ok = Regex("^\\d{1,2}:\\d{2}$").matches(gdTime.trim())
                if (ok) {
                    val p = gdTime.trim().split(":")
                    val t = String.format("%02d:%02d", p[0].toInt().coerceIn(0, 23), p[1].toInt().coerceIn(0, 59))
                    upd(s.copy(gd = (s.gd + GdTime(t, gdDays.toList().sorted())).sortedBy { it.time }))
                    gdDays.clear()
                    info = ""
                } else {
                    info = "시간은 21:00 형식으로 넣어 주세요."
                }
            }) { Text("시간 추가") }
        }

        ElanCard {
            Text("초기화 알림", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            RowSpaced {
                Text("05:00 일일 · 09:00 의뢰판 · 월 05:00 주간", modifier = Modifier.weight(1f))
                Switch(checked = s.reset, onCheckedChange = { upd(s.copy(reset = it)) })
            }
        }

        ElanCard {
            Text("습격 종류", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.raidTypes.forEach { t ->
                    InputChip(selected = false, onClick = {
                        if (s.raidTypes.size > 1) upd(s.copy(raidTypes = s.raidTypes - t))
                    }, label = { Text("$t ✕") })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newType, onValueChange = { newType = it }, label = { Text("새 종류") }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val v = newType.trim()
                    if (v.isNotEmpty() && v !in s.raidTypes) upd(s.copy(raidTypes = s.raidTypes + v))
                    newType = ""
                }) { Text("추가") }
            }
        }

        ElanCard {
            Text("일일 숙제 항목 추가", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            s.extraDaily.forEachIndexed { i, t ->
                RowSpaced {
                    Text(t, modifier = Modifier.weight(1f))
                    IconButton(onClick = { upd(s.copy(extraDaily = s.extraDaily.filterIndexed { j, _ -> j != i })) }) { Icon(Icons.Filled.Delete, contentDescription = "삭제") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newDaily, onValueChange = { newDaily = it }, label = { Text("항목") }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val v = newDaily.trim()
                    if (v.isNotEmpty()) upd(s.copy(extraDaily = s.extraDaily + v))
                    newDaily = ""
                }) { Text("추가") }
            }
        }

        ElanCard {
            Text("길드 공유", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Muted("길드원들과 길드 던전 · 습격 기록 · 전투력을 구글 시트로 함께 봐요. 길드장이 만든 연결 코드를 붙여넣으세요.")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = myName, onValueChange = { myName = it }, label = { Text("내 캐릭터 이름") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = myServer, onValueChange = { myServer = it }, label = { Text("서버") }, singleLine = true, modifier = Modifier.width(110.dp))
            }
            TextButton(onClick = {
                upd(s.copy(myName = myName.trim(), myServer = myServer.trim()))
                info = "이름을 저장했어요."
            }) { Text("이름 저장") }
            if (Repo.connected()) {
                Text("연결됨", color = Sage, fontWeight = FontWeight.Bold)
                Muted(Repo.syncStatus.ifBlank { "아직 동기화 전" } + if (Repo.pendingCount > 0) " · 보낼 기록 ${Repo.pendingCount}건" else "")
                RowSpaced {
                    Text("습격 기록도 공유", modifier = Modifier.weight(1f))
                    Switch(checked = s.shareRaids, onCheckedChange = { upd(s.copy(shareRaids = it)) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { scope.launch { Sync.syncAll() } }) { Text("지금 동기화") }
                    OutlinedButton(onClick = {
                        clip.setText(AnnotatedString(s.syncUrl + "|" + s.syncKey))
                        info = "연결 코드를 복사했어요. 길드 단톡방에 붙여넣어 주세요."
                    }) { Text("연결 코드 복사") }
                }
                TextButton(onClick = {
                    upd(s.copy(syncUrl = "", syncKey = ""))
                    info = "길드 연결을 해제했어요."
                }) { Text("연결 해제", color = Berry) }
            } else {
                OutlinedTextField(
                    value = codeIn, onValueChange = { codeIn = it },
                    label = { Text("연결 코드 (https://script.google.com/...|키)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    val parsed = Sync.parseCode(codeIn)
                    if (parsed == null) {
                        info = "연결 코드 형식이 맞지 않아요. '웹 앱 주소|키' 형태인지 확인해 주세요."
                    } else if (myName.isBlank()) {
                        info = "먼저 내 캐릭터 이름을 넣어 주세요."
                    } else {
                        upd(s.copy(syncUrl = parsed.first, syncKey = parsed.second, myName = myName.trim(), myServer = myServer.trim()))
                        codeIn = ""
                        info = "연결 중…"
                        scope.launch {
                            val ok = Sync.syncAll()
                            info = if (ok) "길드에 연결됐어요." else "연결에 실패했어요. 코드를 확인해 주세요. (" + Repo.syncStatus + ")"
                        }
                    }
                }) { Text("연결") }
            }
        }

        ElanCard {
            Text("백업", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Muted("기록은 이 휴대폰에만 저장돼요. 폰을 바꾸기 전에 내보내 두세요.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "일랜 수첩 백업 " + LocalDate.now())
                        putExtra(Intent.EXTRA_TEXT, Repo.toJson().toString())
                    }
                    ctx.startActivity(Intent.createChooser(send, "백업 내보내기").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("내보내기") }
                OutlinedButton(onClick = { importOpen = true }) { Text("가져오기") }
            }
        }

        ElanCard {
            Text("앱 정보", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("현재 버전 v" + BuildConfig.VERSION_NAME)
            val lt = Repo.latestTag
            if (lt != null && lt != "v" + BuildConfig.VERSION_NAME) {
                Text("새 버전 $lt 이 있어요", color = Berry, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { runCatching { uri.openUri(Feed.RELEASES_URL) } }, contentPadding = PaddingValues(0.dp)) {
                Text("최신 버전 받기 (GitHub)")
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (importOpen) {
        AlertDialog(
            onDismissRequest = { importOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    val ok = Repo.importJson(ctx, importText)
                    info = if (ok) "백업을 불러왔어요." else "백업 내용을 읽지 못했어요."
                    importOpen = false
                    importText = ""
                }) { Text("불러오기") }
            },
            dismissButton = { TextButton(onClick = { importOpen = false }) { Text("취소") } },
            title = { Text("백업 가져오기") },
            text = {
                OutlinedTextField(
                    value = importText, onValueChange = { importText = it },
                    label = { Text("내보낸 백업 내용을 붙여넣기") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp),
                )
            },
        )
    }
}

@Composable
private fun Stepper(value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { if (value > min) onChange(value - 1) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(40.dp)) { Text("−", fontSize = 20.sp) }
        Text(String.format("%02d시", value), fontWeight = FontWeight.Bold)
        TextButton(onClick = { if (value < max) onChange(value + 1) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(40.dp)) { Text("+", fontSize = 20.sp) }
    }
}
