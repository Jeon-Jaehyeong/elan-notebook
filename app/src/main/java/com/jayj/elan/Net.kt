package com.jayj.elan

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Feed {
    const val OWNER = "Jeon-Jaehyeong"
    const val REPO = "elan-notebook"
    const val FEED_URL = "https://raw.githubusercontent.com/$OWNER/$REPO/main/feed/news.json"
    const val RELEASES_URL = "https://github.com/$OWNER/$REPO/releases/latest"
    private const val LATEST_API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("Cache-Control", "no-cache")
        c.setRequestProperty("User-Agent", "elan-notebook")
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("HTTP " + c.responseCode)
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        try {
            val text = get(FEED_URL + "?t=" + System.currentTimeMillis())
            JSONObject(text)
            withContext(Dispatchers.Main) { Repo.applyFeed(text) }
            true
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { Repo.feedStatus = "소식을 불러오지 못했어요 (" + (e.message ?: "오류") + ")" }
            false
        }
    }

    suspend fun checkUpdate() = withContext(Dispatchers.IO) {
        try {
            val tag = JSONObject(get(LATEST_API)).optString("tag_name", "")
            if (tag.isNotBlank()) withContext(Dispatchers.Main) { Repo.latestTag = tag }
        } catch (e: Exception) {
        }
    }
}

object Ocr {
    private val UI_WORDS = setOf(
        "순위", "이름", "닉네임", "캐릭터", "데미지", "대미지", "피해", "피해량", "기여", "기여도",
        "닫기", "확인", "길드", "던전", "랭킹", "전체", "기록", "총", "합계", "보상", "직업",
    )

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
    }

    suspend fun read(ctx: Context, uris: List<Uri>): List<GdRow> {
        val rec = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        val all = mutableListOf<GdRow>()
        try {
            for (u in uris) {
                val img = InputImage.fromFilePath(ctx, u)
                val t = rec.process(img).awaitTask()
                all += parse(t)
            }
        } finally {
            rec.close()
        }
        val byName = LinkedHashMap<String, GdRow>()
        for (r in all) {
            val k = r.name.replace(" ", "")
            val old = byName[k]
            if (old == null) {
                byName[k] = r
            } else {
                val better = if ((r.damage ?: 0L) > (old.damage ?: 0L)) r else old
                byName[k] = better.copy(rank = better.rank ?: old.rank ?: r.rank)
            }
        }
        return byName.values.sortedWith(
            compareBy<GdRow> { it.rank ?: Int.MAX_VALUE }.thenByDescending { it.damage ?: 0L },
        )
    }

    private class Ln(val text: String, val cy: Int, val h: Int, val x: Int)

    fun parse(t: Text): List<GdRow> {
        val lines = mutableListOf<Ln>()
        for (b in t.textBlocks) for (l in b.lines) {
            val r = l.boundingBox ?: continue
            lines += Ln(l.text, r.centerY(), r.height(), r.left)
        }
        lines.sortBy { it.cy }
        val rows = mutableListOf<MutableList<Ln>>()
        for (l in lines) {
            val last = rows.lastOrNull()
            if (last != null) {
                val avg = last.map { it.cy }.average()
                val tol = maxOf(l.h, last.first().h) * 0.6
                if (kotlin.math.abs(avg - l.cy) < tol) {
                    last += l
                    continue
                }
            }
            rows += mutableListOf(l)
        }
        val out = mutableListOf<GdRow>()
        for (row in rows) {
            val text = row.sortedBy { it.x }.joinToString(" ") { it.text }
            val g = rowToGd(text)
            if (g != null) out += g
        }
        return out
    }

    fun parseAmount(raw: String): Long? {
        var x = raw.replace(",", "").trim()
        var mul = 1.0
        when {
            x.endsWith("억") -> { mul = 1e8; x = x.dropLast(1) }
            x.endsWith("만") -> { mul = 1e4; x = x.dropLast(1) }
            x.endsWith("K") || x.endsWith("k") -> { mul = 1e3; x = x.dropLast(1) }
            x.endsWith("M") || x.endsWith("m") -> { mul = 1e6; x = x.dropLast(1) }
        }
        val v = x.toDoubleOrNull() ?: return null
        return (v * mul).toLong()
    }

    private val AMOUNT = Regex("^[0-9][0-9,]*(\\.[0-9]+)?(만|억|K|k|M|m)?$")
    private val RANK = Regex("^(\\d{1,3})(위|등|\\.)?$")
    private val LETTER = Regex("[가-힣A-Za-z]")

    fun rowToGd(s: String): GdRow? {
        val toks = s.split(Regex("\\s+")).map { it.trim('.', ':', '|', '(', ')', '[', ']', '·') }.filter { it.isNotBlank() }
        var dmg: Long? = null
        var dmgIdx = -1
        for (i in toks.indices) {
            if (!AMOUNT.matches(toks[i])) continue
            val v = parseAmount(toks[i]) ?: continue
            val cur = dmg
            if (v >= 100 && (cur == null || v > cur)) {
                dmg = v
                dmgIdx = i
            }
        }
        var rank: Int? = null
        var rankIdx = -1
        for (i in toks.indices) {
            if (i == dmgIdx || rank != null) continue
            val m = RANK.find(toks[i]) ?: continue
            val v = m.groupValues[1].toIntOrNull() ?: continue
            if (v in 1..300) {
                rank = v
                rankIdx = i
            }
        }
        val nameToks = mutableListOf<String>()
        for (i in toks.indices) {
            if (i == dmgIdx || i == rankIdx) continue
            val tk = toks[i]
            if (!LETTER.containsMatchIn(tk)) continue
            if (tk in UI_WORDS) continue
            nameToks += tk
        }
        val name = nameToks.joinToString(" ").trim()
        if (name.isEmpty()) return null
        if (dmg == null && rank == null) return null
        return GdRow(rank, name, dmg)
    }
}

object Sync {
    private val mutex = kotlinx.coroutines.sync.Mutex()

    private fun open(url: String, method: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "elan-notebook")
        return c
    }

    private fun follow(first: HttpURLConnection): String {
        var c = first
        var code = c.responseCode
        var hops = 0
        while (code in 300..399 && hops < 5) {
            val loc = c.getHeaderField("Location") ?: break
            c.disconnect()
            c = open(loc, "GET")
            code = c.responseCode
            hops++
        }
        try {
            if (code !in 200..299) throw RuntimeException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun post(url: String, body: String): String {
        val c = open(url, "POST")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        return follow(c)
    }

    private fun get(url: String): String = follow(open(url, "GET"))

    /** "URL|KEY" 형식의 연결 코드를 나눈다. */
    fun parseCode(code: String): Pair<String, String>? {
        val p = code.trim().split("|")
        if (p.size < 2) return null
        val url = p[0].trim()
        val key = p[1].trim()
        if (!url.startsWith("https://script.google.com/") || key.isBlank()) return null
        return url to key
    }

    suspend fun syncAll(): Boolean = withContext(Dispatchers.IO) {
        if (!Repo.connected()) return@withContext false
        mutex.lock()
        try {
            val s = Repo.settings
            for (op in Repo.pendingOps()) {
                val body = JSONObject(op.toString()).put("key", s.syncKey).toString()
                val res = JSONObject(post(s.syncUrl, body))
                if (!res.optBoolean("ok")) throw RuntimeException(res.optString("error", "거절됨"))
                withContext(Dispatchers.Main) { Repo.removePending(op) }
            }
            val url = s.syncUrl + "?key=" + java.net.URLEncoder.encode(s.syncKey, "UTF-8") + "&t=" + System.currentTimeMillis()
            val text = get(url)
            val o = JSONObject(text)
            if (!o.optBoolean("ok")) throw RuntimeException(o.optString("error", "거절됨"))
            withContext(Dispatchers.Main) {
                Repo.applyShared(text)
                Repo.syncStatus = "동기화 " + java.time.LocalTime.now().format(HM)
            }
            true
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { Repo.syncStatus = "동기화 실패: " + (e.message ?: "오류") }
            false
        } finally {
            mutex.unlock()
        }
    }
}
