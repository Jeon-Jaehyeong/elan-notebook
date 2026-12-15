package com.jayj.elan

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class Cat(val label: String) {
    ORC("오크의 습격"),
    BOSS("필드 보스"),
    RESET("초기화"),
    GD("길드 던전"),
}

data class Ev(val id: String, val cat: Cat, val name: String, val where: String, val time: LocalDateTime)

data class Boss(
    val key: String,
    val name: String,
    val where: String,
    val times: List<String>,
    val alt: Boolean = false,
    val dow: DayOfWeek? = null,
)

val BOSSES = listOf(
    Boss("golem", "고렘 대장", "로랜시아 · 고렘 봉인 구역 (1607, 696)", listOf("02:30", "08:30", "14:30", "20:30")),
    Boss("yuik", "유익인 대장", "로랜시아 · 유익인 대장섬 (594, 2031)", listOf("03:00", "15:00")),
    Boss("orcboss", "오크 대장", "로랜시아 · 왕의 영토 (2307, 1783)", listOf("16:00")),
    Boss("pepe", "페페 대장", "에필로리아 · 페페 대장의 영토 (1827, 140)", listOf("17:00"), alt = true),
    Boss("icegolem", "고대 아이스고렘", "에필로리아 · 아이스고렘 봉인 구역 (470, 1500)", listOf("18:00"), alt = true),
    Boss("goblin", "고블린왕", "에필로리아 · 북동 고원 (1871, 1508)", listOf("19:00"), alt = true),
    Boss("limo", "지배자 리모하즈", "에필로리아 · 비룡의 둥지 (1665, 1077)", listOf("21:00"), dow = DayOfWeek.SATURDAY),
)

val DAILY = listOf(
    "guild" to "길드 출석 · 기부 · 상점",
    "board" to "일일 의뢰판 3회 수락 (무료 갱신 2회)",
    "timed" to "일일 시간제 사냥터 (숲 · 하수도 · 두더지 굴 · 북동쪽 동굴)",
    "party" to "설산 파티 던전 클리어 · 우편 보상 수령",
    "pet" to "펫 탐험 재파견",
    "merchant" to "방랑 상인 확인",
    "ai" to "종료 전 포션 · 가방 정비 후 AI 모드",
)

val WEEKLY = listOf(
    "mineL" to "로랜시아 광산 7시간",
    "mineE" to "에필로리아 광산 7시간",
    "sea" to "로랜시아 해저 동굴 7시간",
    "secret" to "에필로리아 비밀 동굴 7시간",
    "limo" to "지배자 리모하즈 (토 21:00)",
)

val DOW_KO = listOf("월", "화", "수", "목", "금", "토", "일")

object Sched {
    private fun at(d: LocalDate, hm: String): LocalDateTime {
        val p = hm.split(":")
        val h = p.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
        val m = p.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        return d.atTime(h.coerceIn(0, 23), m.coerceIn(0, 59))
    }

    fun day(d: LocalDate, s: Settings): List<Ev> {
        val out = mutableListOf<Ev>()
        val key = d.toString()
        if (s.orc) {
            for (h in 0 until 24) {
                val inRange = if (s.orcFrom <= s.orcTo) h >= s.orcFrom && h < s.orcTo else h >= s.orcFrom || h < s.orcTo
                if (inRange) out += Ev("orc-$key-$h", Cat.ORC, "오크의 습격", "정각 5분 전 채팅으로 지역 공지", d.atTime(h, 0))
            }
        }
        for (b in BOSSES) {
            if (b.key in s.bossOff) continue
            if (b.dow != null && d.dayOfWeek != b.dow) continue
            var note = ""
            if (b.alt) {
                val anchor = s.altAnchor?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                if (anchor != null) {
                    if (Math.floorMod(ChronoUnit.DAYS.between(anchor, d), 2L) != 0L) continue
                } else {
                    note = " · 격일(출현일 미지정)"
                }
            }
            for (t in b.times) out += Ev("boss-${b.key}-$key-$t", Cat.BOSS, b.name, b.where + note, at(d, t))
        }
        if (s.reset) {
            out += Ev("reset-daily-$key", Cat.RESET, "일일 초기화", "시간제 사냥터 · 설산 파티 던전 · 길드 · 펫 탐험", d.atTime(5, 0))
            out += Ev("reset-board-$key", Cat.RESET, "의뢰판 초기화", "일일 의뢰 3회 · 무료 갱신 2회", d.atTime(9, 0))
            if (d.dayOfWeek == DayOfWeek.MONDAY) {
                out += Ev("reset-weekly-$key", Cat.RESET, "주간 초기화", "광산 · 해저 동굴 · 비밀 동굴 7시간", d.atTime(5, 0))
            }
        }
        for (g in s.gd) {
            if (g.days.isNotEmpty() && d.dayOfWeek.value !in g.days) continue
            out += Ev("gd-$key-${g.time}", Cat.GD, "길드 던전", "뒤틀린 맹약의 미궁", at(d, g.time))
        }
        return out
    }

    fun between(a: LocalDateTime, b: LocalDateTime, s: Settings): List<Ev> {
        val out = mutableListOf<Ev>()
        var d = a.toLocalDate().minusDays(1)
        val end = b.toLocalDate()
        while (!d.isAfter(end)) {
            out += day(d, s)
            d = d.plusDays(1)
        }
        return out.filter { !it.time.isBefore(a) && it.time.isBefore(b) }
            .sortedWith(compareBy<Ev> { it.time }.thenBy { it.cat.ordinal })
    }

    fun gameDay(now: LocalDateTime): LocalDate = now.minusHours(5).toLocalDate()

    fun monday(now: LocalDateTime): LocalDate =
        gameDay(now).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
