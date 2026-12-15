package com.jayj.elan

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDateTime
import java.time.ZoneId

object Alarms {
    const val CH = "elan_alarm_v1"
    private const val REQ = 1001

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CH) != null) return
        val ch = NotificationChannel(CH, "일정 알림", NotificationManager.IMPORTANCE_HIGH)
        ch.description = "필드 보스 · 오크의 습격 · 길드 던전 · 초기화 알림"
        ch.enableVibration(true)
        ch.vibrationPattern = longArrayOf(0, 400, 200, 400)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), attrs)
        nm.createNotificationChannel(ch)
    }

    fun canExact(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    fun hasNotifPermission(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun alertTime(e: Ev, lead: Int): LocalDateTime = e.time.minusMinutes(lead.toLong())

    fun scheduleNext(ctx: Context, from: LocalDateTime = LocalDateTime.now()) {
        Repo.init(ctx)
        val s = Repo.settings
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.cancel(pi)
        Repo.nextAlarm = null
        Repo.nextAlarmName = ""
        if (!s.alarmsOn) return
        val cands = Sched.between(from, from.plusHours(48), s)
            .map { it to alertTime(it, s.lead) }
            .filter { it.second.isAfter(from) }
        if (cands.isEmpty()) return
        val first = cands.minOf { it.second }
        val names = cands.filter { it.second == first }.joinToString(", ") { it.first.name }
        val ms = first.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val show = PendingIntent.getActivity(
            ctx, REQ + 1, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            if (canExact(ctx)) {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, show), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        }
        Repo.nextAlarm = first
        Repo.nextAlarmName = names
    }

    @SuppressLint("MissingPermission")
    fun notify(ctx: Context, e: Ev, lead: Int) {
        if (!hasNotifPermission(ctx)) return
        ensureChannel(ctx)
        val tab = when (e.cat) {
            Cat.ORC -> 2
            Cat.GD -> 3
            else -> 0
        }
        val open = PendingIntent.getActivity(
            ctx, e.id.hashCode(),
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("tab", tab),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (lead > 0) "${e.name} ${lead}분 전 (${e.time.format(HM)})" else "${e.name} 시작 (${e.time.format(HM)})"
        val n = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title)
            .setContentText(e.where)
            .setStyle(NotificationCompat.BigTextStyle().bigText(e.where))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setColor(0xFF1F4D3A.toInt())
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        NotificationManagerCompat.from(ctx).notify(e.id.hashCode(), n)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        Repo.init(ctx)
        Alarms.ensureChannel(ctx)
        val s = Repo.settings
        val now = LocalDateTime.now()
        val due = Sched.between(now.minusHours(2), now.plusHours(2), s).filter {
            val a = it.time.minusMinutes(s.lead.toLong())
            !a.isAfter(now.plusSeconds(60)) && a.isAfter(now.minusMinutes(3))
        }
        for (e in due) Alarms.notify(ctx, e, s.lead)
        Alarms.scheduleNext(ctx, now.plusSeconds(61))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Alarms.scheduleNext(context.applicationContext)
    }
}
