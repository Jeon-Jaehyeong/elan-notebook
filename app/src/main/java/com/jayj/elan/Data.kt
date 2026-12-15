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
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (i in items) arr.put(JSONObject().put("n", i.name).put("q", i.qty))
        return JSONObject().put("id", id).put("at", at).put("type", type).put("loc", loc).put("items", arr).put("memo", memo)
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
            return Raid(o.optString("id"), o.optString("at"), o.optString("type"), o.optString("loc"), items, o.optString("memo"))
        }
    }
}

data class GdRow(val rank: Int?, val name: String, val damage: Long?)

data class GdRun(val id: String, val date: String, val rows: List<GdRow>, val note: String) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (r in rows) {
            val x = JSONObject().put("n", r.name)
            if (r.rank != null) x.put("r", r.rank)
            if (r.damage != null) x.put("d", r.damage)
            arr.put(x)
        }
        return JSONObject().put("id", id).put("date", date).put("note", note).put("rows", arr)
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
            return GdRun(o.optString("id"), o.optString("date"), rows, o.optString("note"))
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

    fun init(ctx: Context) {
        if (dir != null) return
        dir = ctx.applicationContext.filesDir
        load()
        loadFeedCache()
    }

    private fun dataFile() = File(dir, "data.json")
    private fun feedFile() = File(dir, "feed.json")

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

    fun addRaid(r: Raid) {
        raids.add(0, r)
        raids.sortByDescending { it.at }
        save()
    }

    fun deleteRaid(id: String) {
        raids.removeAll { it.id == id }
        save()
    }

    fun addGd(g: GdRun) {
        gdRuns.add(0, g)
        gdRuns.sortByDescending { it.date }
        save()
    }

    fun deleteGd(id: String) {
        gdRuns.removeAll { it.id == id }
        save()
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
