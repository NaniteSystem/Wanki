package app.wanki.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.wanki.R
import app.wanki.data.Lesson
import app.wanki.data.LessonAlarm
import app.wanki.data.LessonSchedule
import app.wanki.data.LessonSlot
import app.wanki.data.NotebookEntity
import app.wanki.graph
import app.wanki.launch.Launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * «Начать пару: <предмет>» a few minutes before each lesson of the subjects' timetables ([LessonSchedule]). One alarm at a time, for
 * the next lesson of all notebooks; the receiver ([ReminderReceiver]) posts what is due and sets the next one. Exact when the system
 * allows it, else within the 10 minutes before the start ([LessonAlarm]). A tap starts the lesson: a new entry «Лекция N · дата».
 */
object LessonReminders {
    const val ACTION = "app.wanki.LESSON"
    private const val CHANNEL = "lessons"
    private const val REQUEST = 1

    /** Sets the alarm of the next lesson not reminded of yet (or none). */
    suspend fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(context)
        alarms.cancel(pi)
        val zone = ZoneId.systemDefault()
        val schedules = load(context).mapValues { it.value.second }
        val next = LessonSchedule.nextToRemind(schedules, local(now, zone), notifiedUntil(context, zone)) ?: return
        val start = next.start.atZone(zone).toInstant().toEpochMilli()
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        val t = LessonAlarm.time(start, now, exact)
        try {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
            else alarms.setWindow(AlarmManager.RTC_WAKEUP, t.at, t.window, pi)
        } catch (e: SecurityException) {
            Log.w("Wanki", "exact lesson alarm refused", e)
            alarms.setWindow(AlarmManager.RTC_WAKEUP, t.at, LessonAlarm.WINDOW_MS, pi)
        }
    }

    /** The alarm went off: a notification for each lesson about to start, then the next alarm. */
    internal suspend fun fire(context: Context, now: Long = System.currentTimeMillis()) {
        val zone = ZoneId.systemDefault()
        val notebooks = load(context)
        val due = LessonSchedule.due(notebooks.mapValues { it.value.second }, local(now, zone), notifiedUntil(context, zone))
        if (due.isEmpty()) return
        if (Reminders.canNotify(context)) {
            ensureChannel(context)
            for (lesson in due) notebooks[lesson.notebookId]?.let { (nb, _) -> notify(context, nb, lesson) }
        }
        context.graph.settings.lessonNotifiedUntil = due.maxOf { it.start }.atZone(zone).toInstant().toEpochMilli()
    }

    private fun notify(context: Context, nb: NotebookEntity, lesson: Lesson) {
        val start = PendingIntent.getActivity(
            context, nb.id.hashCode(), Launch.startLesson(context, nb.id, lesson.slot.sectionId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val time = LessonSchedule.time(lesson.slot.start) + "–" + LessonSchedule.time(lesson.slot.end)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Начать пару: ${nb.title}")
            .setContentText("$time · нажмите, чтобы открыть новую запись")
            .setContentIntent(start)
            .addAction(0, "Начать пару", start)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // gone once the lesson is over
            .setTimeoutAfter(lesson.slot.length * 60_000L + LessonSchedule.EARLY_MINUTES * 60_000L)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify("lesson", nb.id.hashCode(), n) }
    }

    /** Notebooks with a timetable: id → (notebook, its lessons). */
    private suspend fun load(context: Context): Map<String, Pair<NotebookEntity, List<LessonSlot>>> =
        context.graph.repository.schedules().associate { it.id to (it to LessonSchedule.decode(it.schedule)) }.filterValues { it.second.isNotEmpty() }

    private fun notifiedUntil(context: Context, zone: ZoneId): LocalDateTime? =
        context.graph.settings.lessonNotifiedUntil.takeIf { it > 0 }?.let { local(it, zone) }

    private fun local(millis: Long, zone: ZoneId): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Начало пары", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, ReminderReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
