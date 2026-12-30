package info.dourok.voicebot.alarm

import android.content.Context
import info.dourok.voicebot.data.Settings
import info.dourok.voicebot.domain.voice.AppLog
import info.dourok.voicebot.lunar.LunarAnswers
import info.dourok.voicebot.mcp.DeviceActions
import info.dourok.voicebot.news.NewsSchedule
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

/**
 * Alarms and timers as the assistant's tools use them (mcp/DeviceTools). Every answer is a sentence
 * that names the resulting time, so the owner hears it if the model got the time wrong. Failures are
 * exceptions with a message fit to be read out.
 */
object VoiceAlarms {
    private const val MAX_AHEAD_MS = 366L * 24 * 3600 * 1000
    private const val MAX_TIMER_S = 24L * 3600

    fun setAlarm(time: String, days: String, date: String, label: String): String {
        val context = ready()
        val hm = AlarmBook.parseTime(time)
            ?: throw IllegalArgumentException("Giờ báo thức phải có dạng HH:mm, ví dụ 06:30.")
        val mask = AlarmBook.parseDays(days)
        if (mask < 0) throw IllegalArgumentException("Không hiểu ngày lặp lại \"$days\".")
        val zone = TimeZone.getDefault()
        val now = System.currentTimeMillis()
        if (date.isNotBlank()) {
            if (mask != 0) throw IllegalArgumentException("Chỉ chọn một trong hai: ngày cụ thể hoặc ngày lặp lại.")
            var at = AlarmBook.atDayWord(date, hm[0], hm[1], now, zone)
            if (at < 0) at = instant(LunarAnswers.parseDate(date, LunarAnswers.today(zone, now)), hm, zone)
            if (at <= now) throw IllegalArgumentException("Thời điểm đó đã qua.")
            if (at - now > MAX_AHEAD_MS) throw IllegalArgumentException("Chỉ hẹn trước được tối đa một năm.")
            // An alarm without days rings at its next occurrence; any later date needs a timer.
            val once = AlarmBook.Alarm("", true, hm[0], hm[1], 0, null, "")
            if (AlarmBook.nextFor(once, now, zone) != at) {
                addTimer(context, TimerBook.RING, at, label)
                return "Đã hẹn báo lúc ${AlarmBook.whenText(at, zone)}."
            }
        }
        val list = AlarmBook.withVoiceAlarm(AlarmScheduler.alarms(), hm[0], hm[1], mask, label, "v$now")
            ?: throw IllegalStateException("Đã đủ ${AlarmBook.MAX_ALARMS} báo thức, cần xoá bớt trước.")
        AlarmScheduler.save(context, list)
        val at = AlarmBook.nextFor(AlarmBook.Alarm("", true, hm[0], hm[1], mask, null, ""), now, zone)
        return "Đã đặt báo thức ${AlarmBook.daysText(mask).lowercase()}, lần báo tới lúc ${AlarmBook.whenText(at, zone)}."
    }

    fun setTimer(seconds: Long, label: String): String {
        val context = ready()
        if (seconds < 1 || seconds > MAX_TIMER_S) throw IllegalArgumentException("Hẹn giờ phải từ 1 giây đến 24 giờ.")
        val at = System.currentTimeMillis() + seconds * 1000
        addTimer(context, TimerBook.RING, at, label.ifBlank { "Hẹn giờ ${TimerBook.durationText(seconds * 1000)}" })
        return "Đã hẹn ${TimerBook.durationText(seconds * 1000)}, chuông kêu lúc ${AlarmBook.clockText(at, TimeZone.getDefault())}."
    }

    /** [minutes] 0 takes the music stop back. */
    fun stopMusicIn(minutes: Int): String {
        val context = ready()
        if (minutes == 0) {
            val old = TimerScheduler.timers().find { it.kind == TimerBook.STOP_MUSIC }
                ?: return "Không có hẹn giờ tắt nhạc nào."
            TimerScheduler.cancel(context, old.id)
            return "Đã bỏ hẹn giờ tắt nhạc."
        }
        if (minutes < 0 || minutes > 24 * 60) throw IllegalArgumentException("Hẹn tắt nhạc phải từ 1 phút đến 24 giờ.")
        val at = System.currentTimeMillis() + minutes * 60_000L
        addTimer(context, TimerBook.STOP_MUSIC, at, "")
        return "Sẽ tắt nhạc sau ${TimerBook.durationText(minutes * 60_000L)}, lúc ${AlarmBook.clockText(at, TimeZone.getDefault())}."
    }

    fun list(): String {
        val zone = TimeZone.getDefault()
        val now = System.currentTimeMillis()
        val alarms = JSONArray()
        AlarmScheduler.alarms().forEach { a ->
            val o = JSONObject().put("id", a.id).put("time", a.time()).put("repeat", AlarmBook.daysText(a.days))
                .put("enabled", a.enabled).put("label", a.label)
            val at = AlarmBook.nextFor(a, now, zone)
            if (at > 0) o.put("next", AlarmBook.whenText(at, zone))
            alarms.put(o)
        }
        return JSONObject().put("now", AlarmBook.whenText(now, zone)).put("alarms", alarms)
            .put("timers", timersJson()).put("ringing", AlarmRinger.isRinging).toString()
    }

    /** The running timers, for the assistant and for the panel. */
    fun timersJson(): JSONArray {
        val now = System.currentTimeMillis()
        val out = JSONArray()
        TimerScheduler.timers().filter { it.at > now }.sortedBy { it.at }.forEach { t ->
            out.put(JSONObject().put("id", t.id).put("kind", t.kind).put("label", t.label)
                .put("when", AlarmBook.whenText(t.at, TimeZone.getDefault()))
                .put("remaining", TimerBook.durationText(t.at - now)))
        }
        return out
    }

    /**
     * Take back one alarm or timer by id, or "all". A repeating alarm is only switched off: the
     * owner set it up in the panel, and a misheard sentence must not cost them that.
     */
    fun cancel(id: String): String {
        val context = ready()
        if (id.isBlank()) throw IllegalArgumentException("Thiếu id của báo thức hoặc hẹn giờ cần huỷ.")
        val all = id == "all"
        var timers = 0
        TimerScheduler.timers().filter { all || it.id == id }.forEach { if (TimerScheduler.cancel(context, it.id) != null) timers++ }
        val list = AlarmScheduler.alarms()
        val hit = list.filter { (all && it.enabled) || it.id == id }
        if (hit.isNotEmpty()) {
            AlarmScheduler.save(context, list.mapNotNull { a ->
                when {
                    a !in hit -> a
                    a.once() -> null
                    else -> a.withEnabled(false)
                }
            })
        }
        if (timers == 0 && hit.isEmpty()) throw IllegalStateException("Không có báo thức hay hẹn giờ nào như vậy.")
        val done = ArrayList<String>()
        if (hit.isNotEmpty()) done.add("tắt báo thức " + hit.joinToString(", ") { it.time() })
        if (timers > 0) done.add("huỷ $timers hẹn giờ")
        return "Đã " + done.joinToString(" và ") + "."
    }

    private fun addTimer(context: Context, kind: String, at: Long, label: String) {
        val timer = TimerBook.Timer("t${System.nanoTime()}", kind, at, label)
        if (!TimerScheduler.add(context, timer)) {
            throw IllegalStateException("Đã đủ ${TimerBook.MAX_TIMERS} hẹn giờ, cần huỷ bớt trước.")
        }
        AppLog.i((if (kind == TimerBook.STOP_MUSIC) "Hẹn tắt nhạc: " else "Hẹn giờ: ") + AlarmBook.whenText(at, TimeZone.getDefault()))
    }

    private fun ready(): Context {
        val context = DeviceActions.appContext ?: throw IllegalStateException("Loa chưa sẵn sàng.")
        if (!NewsSchedule.clockIsTrustworthy(System.currentTimeMillis())) {
            throw IllegalStateException("Đồng hồ của loa chưa đúng giờ, thử lại sau ít phút.")
        }
        return context
    }

    /** [day] is {day, month, year}. */
    private fun instant(day: IntArray, hm: IntArray, zone: TimeZone): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(day[2], day[1] - 1, day[0], hm[0], hm[1], 0)
        }.timeInMillis
}
