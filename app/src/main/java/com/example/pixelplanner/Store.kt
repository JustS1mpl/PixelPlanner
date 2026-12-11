package com.example.pixelplanner

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Lesson(val id: Long, val day: Int, val start: String, val end: String, val title: String, val room: String)
data class Task(val id: Long, val title: String, val date: String, val time: String)

data class Prefs(
    val theme: Int = 0, // 0 Material You, 1 Light, 2 Dark, 3 Custom
    val bg: Int = 0xFF202124.toInt(),
    val text: Int = 0xFFE8EAED.toInt(),
    val accent: Int = 0xFF8AB4F8.toInt(),
    val opacity: Int = 100,
    val timeSize: Int = 64,
    val dateSize: Int = 16,
    val itemSize: Int = 14,
    val use24h: Boolean = true,
    val timeBold: Boolean = false,
    val showDate: Boolean = true,
    val showLessons: Boolean = true,
    val showTasks: Boolean = true,
    val showRoom: Boolean = true,
    val showEnd: Boolean = false,
    val maxLessons: Int = 4,
    val maxTasks: Int = 3,
    val dateFormat: String = "EEEE, d MMM"
)

object Store {
    private fun sp(c: Context) = c.getSharedPreferences("planner", Context.MODE_PRIVATE)

    fun lessons(c: Context): List<Lesson> = try {
        val a = JSONArray(sp(c).getString("lessons", "[]"))
        List(a.length()) { i ->
            a.getJSONObject(i).let {
                Lesson(it.getLong("id"), it.getInt("day"), it.getString("start"), it.getString("end"),
                    it.getString("title"), it.optString("room"))
            }
        }
    } catch (e: Exception) { emptyList() }

    fun saveLessons(c: Context, list: List<Lesson>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("day", it.day).put("start", it.start)
                .put("end", it.end).put("title", it.title).put("room", it.room))
        }
        sp(c).edit().putString("lessons", a.toString()).apply()
    }

    fun tasks(c: Context): List<Task> = try {
        val a = JSONArray(sp(c).getString("tasks", "[]"))
        List(a.length()) { i ->
            a.getJSONObject(i).let { Task(it.getLong("id"), it.getString("title"), it.getString("date"), it.optString("time")) }
        }
    } catch (e: Exception) { emptyList() }

    fun saveTasks(c: Context, list: List<Task>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title).put("date", it.date).put("time", it.time)) }
        sp(c).edit().putString("tasks", a.toString()).apply()
    }

    fun prefs(c: Context): Prefs {
        val d = Prefs()
        val o = try { JSONObject(sp(c).getString("prefs", "{}")) } catch (e: Exception) { JSONObject() }
        return Prefs(
            o.optInt("theme", d.theme), o.optInt("bg", d.bg), o.optInt("text", d.text), o.optInt("accent", d.accent),
            o.optInt("opacity", d.opacity), o.optInt("timeSize", d.timeSize), o.optInt("dateSize", d.dateSize),
            o.optInt("itemSize", d.itemSize), o.optBoolean("use24h", d.use24h), o.optBoolean("timeBold", d.timeBold),
            o.optBoolean("showDate", d.showDate), o.optBoolean("showLessons", d.showLessons),
            o.optBoolean("showTasks", d.showTasks), o.optBoolean("showRoom", d.showRoom),
            o.optBoolean("showEnd", d.showEnd), o.optInt("maxLessons", d.maxLessons),
            o.optInt("maxTasks", d.maxTasks), o.optString("dateFormat", d.dateFormat)
        )
    }

    fun savePrefs(c: Context, p: Prefs) {
        val o = JSONObject()
            .put("theme", p.theme).put("bg", p.bg).put("text", p.text).put("accent", p.accent)
            .put("opacity", p.opacity).put("timeSize", p.timeSize).put("dateSize", p.dateSize)
            .put("itemSize", p.itemSize).put("use24h", p.use24h).put("timeBold", p.timeBold)
            .put("showDate", p.showDate).put("showLessons", p.showLessons).put("showTasks", p.showTasks)
            .put("showRoom", p.showRoom).put("showEnd", p.showEnd).put("maxLessons", p.maxLessons)
            .put("maxTasks", p.maxTasks).put("dateFormat", p.dateFormat)
        sp(c).edit().putString("prefs", o.toString()).apply()
    }
}
