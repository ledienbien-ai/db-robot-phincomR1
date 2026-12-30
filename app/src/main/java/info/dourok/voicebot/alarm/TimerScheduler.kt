package info.dourok.voicebot.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import info.dourok.voicebot.data.Settings
import info.dourok.voicebot.domain.voice.AppLog
import info.dourok.voicebot.domain.voice.MediaCommands
import info.dourok.voicebot.media.LocalMusicPlayer
import info.dourok.voicebot.news.NewsSchedule
import java.util.TimeZone

/**
 * Keeps ONE AlarmManager alarm set for the next of the voice timers (TimerBook), beside the one
 * AlarmScheduler keeps for the alarms. AlarmScheduler.reschedule calls [reschedule], so timers are
 * set again on the same occasions: boot, clock change, app update.
 */
object TimerScheduler {
    private const val REQ = 4311

    fun timers(): List<TimerBook.Timer> = TimerBook.parse(Settings.timersJson)

    /** @return false when there is no room for another timer. */
    @Synchronized
    fun add(context: Context, timer: TimerBook.Timer): Boolean {
        val list = TimerBook.add(timers(), timer) ?: return false
        save(context, list)
        return true
    }

    /** @return the timer that was removed, or null when there is none with that id. */
    @Synchronized
    fun cancel(context: Context, id: String): TimerBook.Timer? {
        val list = timers()
        val gone = list.find { it.id == id } ?: return null
        save(context, list - gone)
        return gone
    }

    private fun save(context: Context, list: List<TimerBook.Timer>) {
        Settings.timersJson = TimerBook.toJson(list)
        reschedule(context)
    }

    @Synchronized
    internal fun fire(context: Context) {
        val now = System.currentTimeMillis()
        if (!NewsSchedule.clockIsTrustworthy(now)) return   // boot, 2018 clock: TIME_SET sets them again
        val list = timers()
        val due = TimerBook.due(list, now)
        val left = TimerBook.pending(list, now)
        if (left.size < list.size) Settings.timersJson = TimerBook.toJson(left)
        if (list.size - left.size > due.size) AppLog.i("Bỏ qua hẹn giờ đã lỡ lúc loa tắt")
        if (due.any { it.kind == TimerBook.STOP_MUSIC }) {
            AppLog.i("Hết giờ hẹn -> tắt nhạc")
            if (LocalMusicPlayer.isLoaded) LocalMusicPlayer.stop()
            else MediaCommands.flow.tryEmit(MediaCommands.Command.Stop)
        }
        val rings = due.filter { it.kind == TimerBook.RING }
        if (rings.isNotEmpty()) {
            val label = rings.map { it.label }.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Hẹn giờ" }
            AlarmRinger.start(context, AlarmBook.DEFAULT_SOUND, AlarmBook.clockText(rings[0].at, TimeZone.getDefault()), label)
        }
    }

    @Synchronized
    fun reschedule(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context, REQ, Intent(context, TimerReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.cancel(pi)
        if (!NewsSchedule.clockIsTrustworthy(System.currentTimeMillis())) return
        val next = TimerBook.next(timers()) ?: return
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms() ->
                    am.set(AlarmManager.RTC_WAKEUP, next.at, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
                else -> am.setExact(AlarmManager.RTC_WAKEUP, next.at, pi)
            }
        } catch (e: Throwable) {
            try { am.set(AlarmManager.RTC_WAKEUP, next.at, pi) } catch (_: Throwable) { }
        }
    }
}

/** A voice timer's time has come. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        Settings.init(app)   // a broadcast can arrive before the app is up
        try {
            TimerScheduler.fire(app)
        } catch (e: Exception) {
            AppLog.e("Hẹn giờ lỗi: ${e.message}")
        } finally {
            TimerScheduler.reschedule(app)
        }
    }
}
