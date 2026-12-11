package com.example.pixelplanner

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

class PlannerWidget : AppWidgetProvider() {

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = refreshAll(c)

    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = render(c, m, id)

    override fun onReceive(c: Context, i: Intent) {
        super.onReceive(c, i)
        when (i.action) {
            ACTION_REFRESH, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> refreshAll(c)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.example.pixelplanner.REFRESH"
        private val ROWS = intArrayOf(R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5, R.id.r6, R.id.r7)
        private const val OVERDUE = 0xFFE57373.toInt()

        fun refreshAll(c: Context) {
            val m = AppWidgetManager.getInstance(c)
            m.getAppWidgetIds(ComponentName(c, PlannerWidget::class.java)).forEach { render(c, m, it) }
            scheduleNext(c)
        }

        private fun safeTime(s: String): LocalTime = runCatching { LocalTime.parse(s) }.getOrDefault(LocalTime.MIN)

        private fun activity(c: Context, code: Int, i: Intent): PendingIntent =
            PendingIntent.getActivity(c, code, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        /** Returns background, text, accent. */
        private fun palette(c: Context, p: Prefs): Triple<Int, Int, Int> {
            val night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val light = Triple(0xFFF8F9FA.toInt(), 0xFF202124.toInt(), 0xFF1A73E8.toInt())
            val dark = Triple(0xFF202124.toInt(), 0xFFE8EAED.toInt(), 0xFF8AB4F8.toInt())
            return when {
                p.theme == 3 -> Triple(p.bg, p.text, p.accent)
                p.theme == 1 -> light
                p.theme == 2 -> dark
                Build.VERSION.SDK_INT >= 31 ->
                    if (night) Triple(c.getColor(android.R.color.system_accent2_800), c.getColor(android.R.color.system_accent2_50), c.getColor(android.R.color.system_accent1_200))
                    else Triple(c.getColor(android.R.color.system_accent2_100), c.getColor(android.R.color.system_neutral1_900), c.getColor(android.R.color.system_accent1_700))
                else -> if (night) dark else light
            }
        }

        private fun row(lead: String, body: String, tail: String, leadColor: Int, tailColor: Int, bold: Boolean): CharSequence {
            val s = SpannableStringBuilder(lead)
            s.setSpan(ForegroundColorSpan(leadColor), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            s.setSpan(StyleSpan(Typeface.BOLD), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            s.append("  ")
            val start = s.length
            s.append(body)
            if (bold && s.length > start) s.setSpan(StyleSpan(Typeface.BOLD), start, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (tail.isNotEmpty()) {
                val t = s.length
                s.append("  ·  ").append(tail)
                s.setSpan(ForegroundColorSpan(tailColor), t, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return s
        }

        private fun buildLines(c: Context, p: Prefs, fg: Int, accent: Int, dim: Int, cap: Int): List<Pair<CharSequence, Int>> {
            val out = mutableListOf<Pair<CharSequence, Int>>()
            if (cap == 0) return out
            val now = LocalDateTime.now()
            val today = now.toLocalDate()

            val tasks = if (p.showTasks) Store.tasks(c).mapNotNull { t ->
                runCatching { LocalDate.parse(t.date) }.getOrNull()?.let { it to t }
            }.sortedWith(compareBy({ it.first }, { it.second.time })) else emptyList()

            if (p.showLessons) {
                val all = Store.lessons(c).sortedBy { safeTime(it.start) }
                var list = all.filter { it.day == now.dayOfWeek.value && safeTime(it.end).isAfter(now.toLocalTime()) }
                var label: String? = null
                var isToday = true
                if (list.isEmpty()) {
                    isToday = false
                    list = all.filter { it.day == now.plusDays(1).dayOfWeek.value }
                    label = if (list.isEmpty()) c.getString(R.string.nothing_more) else c.getString(R.string.tomorrow)
                }
                if (label != null) out += label to dim
                val reserve = if (tasks.isNotEmpty() && cap > 1) 1 else 0
                val limit = minOf(p.maxLessons, cap - out.size - reserve).coerceAtLeast(0)
                list.take(limit).forEach { l ->
                    val current = isToday && !safeTime(l.start).isAfter(now.toLocalTime())
                    val time = if (p.showEnd) "${l.start}–${l.end}" else l.start
                    out += row(time, l.title, if (p.showRoom) l.room else "", accent, dim, current) to fg
                }
            }

            val room = (cap - out.size).coerceAtLeast(0)
            tasks.take(minOf(p.maxTasks, room)).forEach { (d, t) ->
                val days = ChronoUnit.DAYS.between(today, d)
                var lead = when {
                    days < 0 -> c.getString(R.string.overdue)
                    days == 0L -> c.getString(R.string.today)
                    days == 1L -> c.getString(R.string.tomorrow)
                    else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
                }
                if (t.time.isNotBlank()) lead += " ${t.time}"
                out += row(lead, t.title, "", if (days < 0) OVERDUE else accent, dim, false) to fg
            }
            return out.take(cap)
        }

        private fun render(c: Context, m: AppWidgetManager, id: Int) {
            val p = Store.prefs(c)
            val (bg, fg, accent) = palette(c, p)
            val dim = (fg and 0x00FFFFFF) or (0xB3 shl 24)
            val rv = RemoteViews(c.packageName, R.layout.widget_planner)

            rv.setInt(R.id.bg, "setColorFilter", bg)
            rv.setInt(R.id.bg, "setImageAlpha", p.opacity * 255 / 100)

            val timeFmt = if (p.use24h) "HH:mm" else "h:mm"
            val clockClick = activity(c, 1, Intent(AlarmClock.ACTION_SHOW_ALARMS))
            for ((vid, show) in listOf(R.id.time_light to !p.timeBold, R.id.time_bold to p.timeBold)) {
                rv.setViewVisibility(vid, if (show) View.VISIBLE else View.GONE)
                rv.setCharSequence(vid, "setFormat12Hour", timeFmt)
                rv.setCharSequence(vid, "setFormat24Hour", timeFmt)
                rv.setTextColor(vid, fg)
                rv.setTextViewTextSize(vid, TypedValue.COMPLEX_UNIT_SP, p.timeSize.toFloat())
                rv.setOnClickPendingIntent(vid, clockClick)
            }

            rv.setViewVisibility(R.id.date, if (p.showDate) View.VISIBLE else View.GONE)
            rv.setCharSequence(R.id.date, "setFormat12Hour", p.dateFormat)
            rv.setCharSequence(R.id.date, "setFormat24Hour", p.dateFormat)
            rv.setTextColor(R.id.date, accent)
            rv.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_SP, p.dateSize.toFloat())
            rv.setOnClickPendingIntent(R.id.date, activity(c, 2,
                Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}"))))

            rv.setOnClickPendingIntent(R.id.content, activity(c, 0, Intent(c, MainActivity::class.java)))

            // How many list rows fit at the current widget height
            val hDp = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
            val header = p.timeSize * 1.2 + (if (p.showDate) p.dateSize * 1.5 + 6 else 0.0)
            val cap = ((hDp - 32 - header) / (p.itemSize * 1.45 + 3)).toInt().coerceIn(0, 8)
            val lines = buildLines(c, p, fg, accent, dim, cap)

            ROWS.forEachIndexed { i, rid ->
                val l = lines.getOrNull(i)
                if (l == null) rv.setViewVisibility(rid, View.GONE) else {
                    rv.setViewVisibility(rid, View.VISIBLE)
                    rv.setTextViewText(rid, l.first)
                    rv.setTextColor(rid, l.second)
                    rv.setTextViewTextSize(rid, TypedValue.COMPLEX_UNIT_SP, p.itemSize.toFloat())
                }
            }
            m.updateAppWidget(id, rv)
        }

        /** Wake the widget at the next class start/end (or midnight) so the list stays correct. */
        private fun scheduleNext(c: Context) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().plusDays(1).atTime(0, 0, 5)
            Store.lessons(c).filter { it.day == now.dayOfWeek.value }.forEach { l ->
                for (t in listOf(l.start, l.end)) {
                    val dt = now.toLocalDate().atTime(safeTime(t))
                    if (dt.isAfter(now.plusSeconds(1)) && dt.isBefore(next)) next = dt
                }
            }
            val ms = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = PendingIntent.getBroadcast(c, 0,
                Intent(c, PlannerWidget::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            c.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, ms, pi)
        }
    }
}
