package com.jayj.elan

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
val DTF: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).map { optString(it) }
}

fun JSONArray?.ints(): List<Int> {
    if (this == null) return emptyList()
    return (0 until length()).map { optInt(it) }
}

fun fmtNum(n: Long): String = String.format("%,d", n)

data class GdTime(val time: String, val days: List<Int>)

data class Settings(
    val alarmsOn: Boolean = true,
    val lead: Int = 5,
    val orc: Boolean = true,
    val orcFrom: Int = 8,
    val orcTo: Int = 24,
    val bossOff: Set<String> = emptySet(),
    val reset: Boolean = true,
    val gd: List<GdTime> = emptyList(),
    val altAnchor: String? = null,
    val raidTypes: List<String> = listOf("오크의 습격", "설인"),
    val extraDaily: List<String> = emptyList(),
    val myName: String = "",
    val myServer: String = "슈브1",
    val syncUrl: String = "",
    val syncKey: String = "",
    val memberId: String = "",
    val shareRaids: Boolean = true,
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("alarmsOn", alarmsOn)
        o.put("lead", lead)
        o.put("orc", orc)
        o.put("orcFrom", orcFrom)
        o.put("orcTo", orcTo)
        o.put("bossOff", JSONArray(bossOff.toList()))
        o.put("reset", reset)
        val g = JSONArray()
        for (t in gd) g.put(JSONObject().put("t", t.time).put("d", JSONArray(t.days)))
        o.put("gd", g)
        o.put("altAnchor", altAnchor ?: "")
        o.put("raidTypes", JSONArray(raidTypes))
        o.put("extraDaily", JSONArray(extraDaily))
        o.put("myName", myName)
        o.put("myServer", myServer)
        o.put("syncUrl", syncUrl)
        o.put("syncKey", syncKey)
        o.put("memberId", memberId)
        o.put("shareRaids", shareRaids)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject?): Settings {
            val d = Settings()
            if (o == null) return d
            val gdArr = o.optJSONArray("gd")
            val gd = mutableListOf<GdTime>()
            if (gdArr != null) {
                for (i in 0 until gdArr.length()) {
                    val x = gdArr.optJSONObject(i) ?: continue
                    gd += GdTime(x.optString("t", "21:00"), x.optJSONArray("d").ints())
                }
            }
            val types = o.optJSONArray("raidTypes").strings().filter { it.isNotBlank() }
            return Settings(
                alarmsOn = o.optBoolean("alarmsOn", d.alarmsOn),
                lead = o.optInt("lead", d.lead),
                orc = o.optBoolean("orc", d.orc),
                orcFrom = o.optInt("orcFrom", d.orcFrom),
                orcTo = o.optInt("orcTo", d.orcTo),
                bossOff = o.optJSONArray("bossOff").strings().toSet(),
                reset = o.optBoolean("reset", d.reset),
                gd = gd,
                altAnchor = o.optString("altAnchor", "").ifBlank { null },
                raidTypes = if (types.isEmpty()) d.raidTypes else types,
                extraDaily = o.optJSONArray("extraDaily").strings().filter { it.isNotBlank() },
                myName = o.optString("myName", ""),
                myServer = o.optString("myServer", d.myServer),
                syncUrl = o.optString("syncUrl", ""),
                syncKey = o.optString("syncKey", ""),
                memberId = o.optString("memberId", ""),
                shareRaids = o.optBoolean("shareRaids", true),
            )
        }
    }
}

data class RaidItem(val name: String, val qty: Long)

data class Raid(
    val id: String,
    val at: String,
    val type: String,
    val loc: String,
    val items: List<RaidItem>,
    val memo: String,
    val by: String = "",
    val member: String = "",
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (i in items) arr.put(JSONObject().put("n", i.name).put("q", i.qty))
        return JSONObject().put("id", id).put("at", at).put("type", type).put("loc", loc).put("items", arr).put("memo", memo)
            .put("by", by).put("member", member)
    }

    companion object {
        fun fromJson(o: JSONObject): Raid {
            val arr = o.optJSONArray("items")
            val items = mutableListOf<RaidItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val x = arr.optJSONObject(i) ?: continue
                    items += RaidItem(x.optString("n"), x.optLong("q"))
                }
            }
            return Raid(
                o.optString("id"), o.optString("at"), o.optString("type"), o.optString("loc"), items, o.optString("memo"),
                o.optString("by"), o.optString("member"),
            )
        }

        fun fromShared(o: JSONObject): Raid {
            val arr = parseArr(o.opt("items"))
            val items = mutableListOf<RaidItem>()
            for (i in 0 until arr.length()) {
                val x = arr.optJSONObject(i) ?: continue
                items += RaidItem(x.optString("n"), x.optString("q").toDoubleOrNull()?.toLong() ?: x.optLong("q"))
            }
            return Raid(
                o.optString("id"), o.optString("at"), o.optString("type"), o.optString("loc"), items, o.optString("memo"),
                o.optString("by"), o.optString("member"),
            )
        }
    }
}

data class GdRow(val rank: Int?, val name: String, val damage: Long?)

data class GdRun(
    val id: String,
    val date: String,
    val rows: List<GdRow>,
    val note: String,
    val by: String = "",
    val member: String = "",
) {
    fun rowsJson(): JSONArray {
        val arr = JSONArray()
        for (r in rows) {
            val x = JSONObject().put("n", r.name)
            if (r.rank != null) x.put("r", r.rank)
            if (r.damage != null) x.put("d", r.damage)
            arr.put(x)
        }
        return arr
    }

    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (r in rows) {
            val x = JSONObject().put("n", r.name)
            if (r.rank != null) x.put("r", r.rank)
            if (r.damage != null) x.put("d", r.damage)
            arr.put(x)
        }
        return JSONObject().put("id", id).put("date", date).put("note", note).put("rows", arr)
            .put("by", by).put("member", member)
    }

    companion object {
        fun fromJson(o: JSONObject): GdRun {
            val arr = o.optJSONArray("rows")
            val rows = mutableListOf<GdRow>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val x = arr.optJSONObject(i) ?: continue
                    rows += GdRow(
                        if (x.has("r")) x.optInt("r") else null,
                        x.optString("n"),
                        if (x.has("d")) x.optLong("d") else null,
                    )
                }
            }
            return GdRun(o.optString("id"), o.optString("date"), rows, o.optString("note"), o.optString("by"), o.optString("member"))
        }

        fun fromShared(o: JSONObject): GdRun {
            val arr = parseArr(o.opt("rows"))
            val rows = mutableListOf<GdRow>()
            for (i in 0 until arr.length()) {
                val x = arr.optJSONObject(i) ?: continue
                rows += GdRow(
                    if (x.has("r")) x.optString("r").toDoubleOrNull()?.toInt() else null,
                    x.optString("n"),
                    if (x.has("d")) x.optString("d").toDoubleOrNull()?.toLong() else null,
                )
            }
            return GdRun(o.optString("id"), o.optString("date"), rows, o.optString("note"), o.optString("by"), o.optString("member"))
        }
    }
}

fun parseArr(v: Any?): JSONArray = when (v) {
    is JSONArray -> v
    is String -> try { JSONArray(v) } catch (e: Exception) { JSONArray() }
    else -> JSONArray()
}

fun parseObj(v: Any?): JSONObject = when (v) {
    is JSONObject -> v
    is String -> try { JSONObject(v) } catch (e: Exception) { JSONObject() }
    else -> JSONObject()
}

val ABILS = listOf("격투", "창", "검", "도", "단검", "활", "현금", "발굴", "낚시", "스미스", "재단", "세공", "목공", "연금술", "요리", "미용")
val CLASSES = listOf("평민", "무도가", "투사", "검객", "자객", "궁사", "검사", "악사")

data class Profile(
    val member: String = "",
    val name: String = "",
    val server: String = "",
    val cls: String = "",
    val level: String = "",
    val cp: Long? = null,
    val abil: Map<String, String> = emptyMap(),
    val ts: String = "",
) {
    fun abilJson(): JSONObject {
        val o = JSONObject()
        for ((k, v) in abil) if (v.isNotBlank()) o.put(k, v)
        return o
    }

    fun toJson(): JSONObject = JSONObject()
        .put("member", member).put("name", name).put("server", server).put("cls", cls)
        .put("level", level).put("cp", cp?.toString() ?: "").put("abil", abilJson()).put("ts", ts)

    companion object {
        fun fromJson(o: JSONObject?): Profile {
            if (o == null) return Profile()
            val a = parseObj(o.opt("abil"))
            val m = mutableMapOf<String, String>()
            val keys = a.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                m[k] = a.optString(k)
            }
            return Profile(
                o.optString("member"), o.optString("name"), o.optString("server"), o.optString("cls"),
                o.optString("level"), o.optString("cp").replace(",", "").toDoubleOrNull()?.toLong(), m, o.optString("ts"),
            )
        }
    }
}

data class RunInfo(val id: String, val ts: String, val label: String, val summary: String)

data class NewsItem(
    val id: String,
    val run: String,
    val ts: String,
    val prio: Int,
    val source: String,
    val tag: String,
    val title: String,
    val body: String,
    val url: String,
)

object Repo {
    private var dir: File? = null

    var settings by mutableStateOf(Settings())
        private set
    val raids = mutableStateListOf<Raid>()
    val gdRuns = mutableStateListOf<GdRun>()
    var checks by mutableStateOf<Map<String, Set<String>>>(emptyMap())
        private set
    var newsSeen by mutableStateOf("")
        private set
    var runs by mutableStateOf<List<RunInfo>>(emptyList())
        private set
    var news by mutableStateOf<List<NewsItem>>(emptyList())
        private set
    var feedStatus by mutableStateOf("")
    var nextAlarm by mutableStateOf<LocalDateTime?>(null)
    var nextAlarmName by mutableStateOf("")
    var latestTag by mutableStateOf<String?>(null)

    var myProfile by mutableStateOf(Profile())
        private set
    var sharedProfiles by mutableStateOf<List<Profile>>(emptyList())
        private set
    var sharedRaids by mutableStateOf<List<Raid>>(emptyList())
        private set
    var sharedGd by mutableStateOf<List<GdRun>>(emptyList())
        private set
    var syncStatus by mutableStateOf("")
    var pendingCount by mutableStateOf(0)
        private set
    private val pending = mutableListOf<JSONObject>()

    fun connected(): Boolean = settings.syncUrl.isNotBlank() && settings.syncKey.isNotBlank()

    fun init(ctx: Context) {
        if (dir != null) return
        dir = ctx.applicationContext.filesDir
        load()
        loadFeedCache()
        loadSharedCache()
        if (settings.memberId.isBlank()) {
            settings = settings.copy(memberId = java.util.UUID.randomUUID().toString().take(12))
            save()
        }
    }

    private fun dataFile() = File(dir, "data.json")
    private fun feedFile() = File(dir, "feed.json")
    private fun sharedFile() = File(dir, "shared.json")

    private fun load() {
        val f = dataFile()
        if (!f.exists()) return
        try {
            fromJson(JSONObject(f.readText()))
        } catch (e: Exception) {
            // keep defaults if the file is broken
        }
    }

    private fun fromJson(o: JSONObject) {
        settings = Settings.fromJson(o.optJSONObject("settings"))
        raids.clear()
        val ra = o.optJSONArray("raids")
        if (ra != null) for (i in 0 until ra.length()) ra.optJSONObject(i)?.let { raids += Raid.fromJson(it) }
        raids.sortByDescending { it.at }
        gdRuns.clear()
        val ga = o.optJSONArray("gd")
        if (ga != null) for (i in 0 until ga.length()) ga.optJSONObject(i)?.let { gdRuns += GdRun.fromJson(it) }
        gdRuns.sortByDescending { it.date }
        val co = o.optJSONObject("checks")
        val m = mutableMapOf<String, Set<String>>()
        if (co != null) {
            val keys = co.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                m[k] = co.optJSONArray(k).strings().toSet()
            }
        }
        checks = m
        newsSeen = o.optJSONObject("meta")?.optString("newsSeen", "") ?: ""
        myProfile = Profile.fromJson(o.optJSONObject("profile"))
        pending.clear()
        val pa = o.optJSONArray("pending")
        if (pa != null) for (i in 0 until pa.length()) pa.optJSONObject(i)?.let { pending += it }
        pendingCount = pending.size
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("version", 1)
        o.put("settings", settings.toJson())
        val ra = JSONArray()
        for (r in raids) ra.put(r.toJson())
        o.put("raids", ra)
        val ga = JSONArray()
        for (g in gdRuns) ga.put(g.toJson())
        o.put("gd", ga)
        val co = JSONObject()
        val cutoff = LocalDate.now().minusDays(21).toString()
        for ((k, v) in checks) {
            val day = k.removePrefix("w-")
            if (day >= cutoff) co.put(k, JSONArray(v.toList()))
        }
        o.put("checks", co)
        o.put("meta", JSONObject().put("newsSeen", newsSeen))
        o.put("profile", myProfile.toJson())
        o.put("pending", JSONArray(pending))
        return o
    }

    private fun save() {
        val d = dir ?: return
        try {
            val tmp = File(d, "data.json.tmp")
            tmp.writeText(toJson().toString())
            tmp.renameTo(dataFile())
        } catch (e: Exception) {
        }
    }

    fun importJson(ctx: Context, text: String): Boolean {
        return try {
            val o = JSONObject(text.trim())
            fromJson(o)
            save()
            Alarms.scheduleNext(ctx)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun updateSettings(ctx: Context, s: Settings) {
        settings = s
        save()
        Alarms.scheduleNext(ctx)
    }

    fun newId(): String = System.currentTimeMillis().toString(36) + (1000..9999).random().toString()

    private fun enqueue(op: JSONObject) {
        if (!connected()) return
        pending += op
        pendingCount = pending.size
    }

    fun pendingOps(): List<JSONObject> = pending.toList()

    fun removePending(op: JSONObject) {
        pending.remove(op)
        pendingCount = pending.size
        save()
    }

    fun addRaid(r: Raid) {
        raids.add(0, r)
        raids.sortByDescending { it.at }
        if (settings.shareRaids) {
            val item = r.toJson()
            item.put("items", JSONArray().also { a -> r.items.forEach { a.put(JSONObject().put("n", it.name).put("q", it.qty)) } })
            enqueue(JSONObject().put("action", "add").put("kind", "raids").put("item", item))
        }
        save()
    }

    fun deleteRaid(id: String) {
        raids.removeAll { it.id == id }
        sharedRaids = sharedRaids.filterNot { it.id == id && it.member == settings.memberId }
        enqueue(JSONObject().put("action", "delete").put("kind", "raids").put("id", id).put("member", settings.memberId))
        save()
    }

    fun addGd(g: GdRun) {
        gdRuns.add(0, g)
        gdRuns.sortByDescending { it.date }
        val item = JSONObject().put("id", g.id).put("member", g.member).put("by", g.by).put("date", g.date)
            .put("rows", g.rowsJson()).put("note", g.note)
        enqueue(JSONObject().put("action", "add").put("kind", "gd").put("item", item))
        save()
    }

    fun deleteGd(id: String) {
        gdRuns.removeAll { it.id == id }
        sharedGd = sharedGd.filterNot { it.id == id && it.member == settings.memberId }
        enqueue(JSONObject().put("action", "delete").put("kind", "gd").put("id", id).put("member", settings.memberId))
        save()
    }

    fun saveProfile(p: Profile) {
        val now = LocalDateTime.now().format(DTF)
        val np = p.copy(member = settings.memberId, ts = now)
        myProfile = np
        if (np.name.isNotBlank() && np.name != settings.myName) settings = settings.copy(myName = np.name)
        if (np.server.isNotBlank() && np.server != settings.myServer) settings = settings.copy(myServer = np.server)
        val item = np.toJson()
        enqueue(JSONObject().put("action", "add").put("kind", "profiles").put("item", item))
        save()
    }

    fun allGdRuns(): List<GdRun> = (gdRuns.toList() + sharedGd).distinctBy { it.id }.sortedByDescending { it.date }

    private fun loadSharedCache() {
        val f = sharedFile()
        if (!f.exists()) return
        try {
            parseShared(f.readText())
        } catch (e: Exception) {
        }
    }

    fun applyShared(text: String) {
        parseShared(text)
        try {
            sharedFile().writeText(text)
        } catch (e: Exception) {
        }
    }

    private fun parseShared(text: String) {
        val o = JSONObject(text)
        val pl = mutableListOf<Profile>()
        val pa = o.optJSONArray("profiles")
        if (pa != null) for (i in 0 until pa.length()) pa.optJSONObject(i)?.let { pl += Profile.fromJson(it) }
        val rl = mutableListOf<Raid>()
        val ra = o.optJSONArray("raids")
        if (ra != null) for (i in 0 until ra.length()) ra.optJSONObject(i)?.let { rl += Raid.fromShared(it) }
        val gl = mutableListOf<GdRun>()
        val ga = o.optJSONArray("gd")
        if (ga != null) for (i in 0 until ga.length()) ga.optJSONObject(i)?.let { gl += GdRun.fromShared(it) }
        sharedProfiles = pl.sortedBy { it.ts }
        sharedRaids = rl.distinctBy { it.id }.sortedByDescending { it.at }
        sharedGd = gl.distinctBy { it.id }.sortedByDescending { it.date }
    }

    fun toggleCheck(key: String, id: String) {
        val cur = checks[key] ?: emptySet()
        val next = if (id in cur) cur - id else cur + id
        checks = checks + (key to next)
        save()
    }

    fun markNewsSeen() {
        val mx = news.maxOfOrNull { it.ts } ?: return
        if (mx > newsSeen) {
            newsSeen = mx
            save()
        }
    }

    fun unseenCount(): Int = news.count { it.ts > newsSeen }

    private fun loadFeedCache() {
        val f = feedFile()
        if (!f.exists()) return
        try {
            parseFeed(f.readText())
        } catch (e: Exception) {
        }
    }

    fun applyFeed(text: String) {
        parseFeed(text)
        try {
            feedFile().writeText(text)
        } catch (e: Exception) {
        }
    }

    private fun parseFeed(text: String) {
        val o = JSONObject(text)
        val ra = o.optJSONArray("runs")
        val rl = mutableListOf<RunInfo>()
        if (ra != null) for (i in 0 until ra.length()) {
            val x = ra.optJSONObject(i) ?: continue
            rl += RunInfo(x.optString("id"), x.optString("ts"), x.optString("label"), x.optString("summary"))
        }
        val na = o.optJSONArray("news")
        val nl = mutableListOf<NewsItem>()
        if (na != null) for (i in 0 until na.length()) {
            val x = na.optJSONObject(i) ?: continue
            nl += NewsItem(
                x.optString("id"), x.optString("run"), x.optString("ts"), x.optInt("prio"),
                x.optString("source"), x.optString("tag"), x.optString("title"), x.optString("body"), x.optString("url"),
            )
        }
        runs = rl.sortedByDescending { it.ts }
        news = nl.sortedByDescending { it.ts }
        feedStatus = "업데이트: " + o.optString("updated", "")
    }
}
