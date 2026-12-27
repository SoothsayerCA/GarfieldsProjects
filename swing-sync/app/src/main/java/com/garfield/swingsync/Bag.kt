package com.garfield.swingsync

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bag profiles: each has a name and its own clubs and lofts (for example "My bag", "Travel set", "Sam's clubs").
 * One profile is active; Launch monitor swings are tagged with it, and the per-club averages are shown per profile.
 */
object Bag {
    data class Club(val name: String, val loft: Double)
    data class Profile(val id: String, val name: String, val clubs: List<Club>)

    /** Typical modern lofts, used for new bags until the golfer edits them. */
    val DEFAULT = listOf(
        Club("Driver", 10.5), Club("3-wood", 15.0), Club("5-wood", 18.0), Club("7-wood", 21.0),
        Club("4 hybrid", 22.0), Club("5-iron", 24.0), Club("6-iron", 27.0), Club("7-iron", 31.0),
        Club("8-iron", 35.0), Club("9-iron", 40.0), Club("PW", 45.0), Club("Gap wedge", 50.0),
        Club("Sand wedge", 54.0), Club("Lob wedge", 58.0)
    )

    private fun prefs(c: Context) = c.getSharedPreferences("swing", Context.MODE_PRIVATE)

    private data class Store(val active: String, val profiles: List<Profile>)

    private fun read(c: Context): Store {
        val p = prefs(c)
        p.getString("bags", null)?.let { s ->
            try {
                val o = JSONObject(s)
                val arr = o.getJSONArray("profiles")
                val list = (0 until arr.length()).map { i ->
                    val po = arr.getJSONObject(i)
                    Profile(po.getString("id"), po.optString("name", "Bag"), clubsFrom(po.optJSONArray("clubs")))
                }.filter { it.clubs.isNotEmpty() }
                if (list.isNotEmpty()) {
                    val active = o.optString("active", list.first().id).takeIf { a -> list.any { it.id == a } } ?: list.first().id
                    return Store(active, list)
                }
            } catch (_: Exception) {
            }
        }
        // First run, or upgrading from the single bag of build 5.
        val old = p.getString("bag", null)?.let { s -> try { clubsFrom(JSONArray(s)) } catch (e: Exception) { null } }
        val first = Profile("p1", "My bag", old?.takeIf { it.isNotEmpty() } ?: DEFAULT)
        val store = Store(first.id, listOf(first))
        write(c, store)
        return store
    }

    private fun write(c: Context, s: Store) {
        val arr = JSONArray()
        for (pr in s.profiles) arr.put(JSONObject().put("id", pr.id).put("name", pr.name).put("clubs", JSONArray(toJson(pr.clubs))))
        prefs(c).edit().putString("bags", JSONObject().put("active", s.active).put("profiles", arr).toString()).apply()
    }

    private fun clubsFrom(a: JSONArray?): List<Club> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val n = o.optString("name", "").trim()
            if (n.isEmpty()) null else Club(n, o.optDouble("loft", Double.NaN))
        }
    }

    // ----- profiles -----

    fun profiles(c: Context): List<Profile> = read(c).profiles
    fun active(c: Context): Profile = read(c).let { s -> s.profiles.first { it.id == s.active } }
    fun profile(c: Context, id: String?): Profile? = if (id == null) null else read(c).profiles.firstOrNull { it.id == id }

    /** The profile that swings recorded before profiles existed belong to. */
    fun firstId(c: Context): String = read(c).profiles.first().id

    fun setActive(c: Context, id: String) {
        val s = read(c)
        if (s.profiles.any { it.id == id }) write(c, s.copy(active = id))
    }

    fun create(c: Context, name: String, clubs: List<Club>): Profile {
        val s = read(c)
        val p = Profile("p" + System.currentTimeMillis(), name, clubs)
        write(c, Store(p.id, s.profiles + p))
        return p
    }

    fun rename(c: Context, id: String, name: String) {
        val s = read(c)
        write(c, s.copy(profiles = s.profiles.map { if (it.id == id) it.copy(name = name) else it }))
    }

    /** Returns false if it's the last profile (there must always be one). */
    fun delete(c: Context, id: String): Boolean {
        val s = read(c)
        if (s.profiles.size <= 1) return false
        val rest = s.profiles.filter { it.id != id }
        write(c, Store(if (s.active == id) rest.first().id else s.active, rest))
        return true
    }

    // ----- clubs of the active profile -----

    fun load(c: Context): List<Club> = active(c).clubs

    fun save(c: Context, clubs: List<Club>) {
        val s = read(c)
        write(c, s.copy(profiles = s.profiles.map { if (it.id == s.active) it.copy(clubs = clubs) else it }))
    }

    fun reset(c: Context) = save(c, DEFAULT)

    fun toJson(clubs: List<Club>): String {
        val a = JSONArray()
        for (k in clubs) {
            val o = JSONObject().put("name", k.name)
            if (!k.loft.isNaN()) o.put("loft", k.loft)
            a.put(o)
        }
        return a.toString()
    }

    fun label(k: Club): String = if (k.loft.isNaN()) k.name else "${k.name}  ·  ${fmt(k.loft)}°"

    fun fmt(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()
}
