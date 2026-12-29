package com.garfield.swingsync

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Range sessions: groups of swings from one outing. Swings are tagged with the session's id in their
 * meta.json ("outing"). A new session starts by itself when the last swing was more than 4 hours ago,
 * or when the golfer taps New session. Swings from before sessions existed are grouped by day.
 */
object Outings {
    data class Outing(val id: String, val name: String, val start: Long)
    data class Group(val id: String, val name: String, val start: Long, val swings: List<File>, val real: Boolean)

    private const val GAP_MS = 4 * 3600_000L

    private fun file(c: Context) = File(c.filesDir, "outings.json")
    private fun read(c: Context): JSONObject = try { JSONObject(file(c).readText()) } catch (e: Exception) { JSONObject() }
    private fun write(c: Context, o: JSONObject) = file(c).writeText(o.toString())

    private fun items(o: JSONObject): MutableList<Outing> {
        val a = o.optJSONArray("list") ?: return mutableListOf()
        return (0 until a.length()).mapNotNull { i ->
            val x = a.optJSONObject(i) ?: return@mapNotNull null
            Outing(x.optString("id"), x.optString("name"), x.optLong("start"))
        }.toMutableList()
    }

    private fun save(c: Context, o: JSONObject, list: List<Outing>) {
        val a = JSONArray()
        for (x in list) a.put(JSONObject().put("id", x.id).put("name", x.name).put("start", x.start))
        o.put("list", a)
        write(c, o)
    }

    fun defaultName(t: Long): String =
        "Range session · " + SimpleDateFormat("EEE MMM d", Locale.getDefault()).format(Date(t))

    fun get(c: Context, id: String?): Outing? = if (id.isNullOrEmpty()) null else items(read(c)).firstOrNull { it.id == id }

    fun active(c: Context): Outing? = get(c, read(c).optString("active", ""))

    fun startNew(c: Context, name: String? = null): Outing {
        val o = read(c)
        val now = System.currentTimeMillis()
        val x = Outing("o$now", name?.takeIf { it.isNotBlank() } ?: defaultName(now), now)
        val list = items(o).apply { add(x) }
        o.put("active", x.id)
        o.put("lastSwingAt", 0L)
        save(c, o, list)
        return x
    }

    /** The session the next swing goes into: the current one, or a new one after a 4-hour break. */
    fun forNextSwing(c: Context): Outing {
        val o = read(c)
        val a = active(c)
        val now = System.currentTimeMillis()
        val last = o.optLong("lastSwingAt", 0L)
        if (a != null && ((last == 0L && now - a.start < GAP_MS) || (last > 0L && now - last < GAP_MS))) return a
        return startNew(c)
    }

    fun touch(c: Context) {
        val o = read(c)
        o.put("lastSwingAt", System.currentTimeMillis())
        write(c, o)
    }

    /** Second phone: follow the session the main phone is using. */
    fun follow(c: Context, id: String, name: String) {
        val o = read(c)
        val list = items(o)
        if (list.none { it.id == id }) list.add(Outing(id, name, System.currentTimeMillis()))
        o.put("active", id)
        save(c, o, list)
    }

    fun setActive(c: Context, id: String) {
        val o = read(c)
        o.put("active", id)
        o.put("lastSwingAt", System.currentTimeMillis())
        write(c, o)
    }

    fun rename(c: Context, g: Group, name: String) {
        val o = read(c)
        val list = items(o)
        val id = if (g.real) g.id else "o${g.start}"
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) list[i] = list[i].copy(name = name) else list.add(Outing(id, name, g.start))
        save(c, o, list)
        for (d in g.swings) Sessions.writeMeta(d) { it.put("outing", id); it.put("outingName", name) }
    }

    fun delete(c: Context, g: Group) {
        for (d in g.swings) d.deleteRecursively()
        if (!g.real) return
        val o = read(c)
        val list = items(o).filter { it.id != g.id }
        if (o.optString("active") == g.id) o.put("active", "")
        save(c, o, list)
    }

    fun groups(c: Context): List<Group> {
        val known = items(read(c)).associateBy { it.id }
        val day = SimpleDateFormat("yyyyMMdd", Locale.US)
        val byKey = LinkedHashMap<String, MutableList<File>>()
        for (d in Sessions.list(c)) {
            val id = Sessions.readMeta(d).optString("outing", "")
            val key = if (id.isNotEmpty()) id else "day-" + d.name.take(8)
            byKey.getOrPut(key) { mutableListOf() }.add(d)
        }
        val out = byKey.map { (key, dirs) ->
            val k = known[key]
            if (k != null) Group(k.id, k.name, k.start, dirs, true)
            else if (key.startsWith("day-")) {
                val t = try { day.parse(key.removePrefix("day-"))!!.time } catch (e: Exception) { 0L }
                Group(key, defaultName(t), t, dirs, false)
            } else {
                val nm = Sessions.readMeta(dirs.first()).optString("outingName", "").ifEmpty { "Range session" }
                Group(key, nm, dirs.minOf { it.lastModified() }, dirs, true)
            }
        }
        // Newest swing first.
        return out.sortedByDescending { g -> g.swings.maxOf { it.name } }
    }

    fun group(c: Context, id: String): Group? = groups(c).firstOrNull { it.id == id }
}
