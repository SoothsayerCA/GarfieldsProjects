package com.garfield.swingsync

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The golfer's clubs and lofts. Loft feeds the spin and carry estimates. */
object Bag {
    data class Club(val name: String, val loft: Double)

    /** Typical modern lofts, used until the golfer edits their bag. */
    val DEFAULT = listOf(
        Club("Driver", 10.5), Club("3-wood", 15.0), Club("5-wood", 18.0), Club("7-wood", 21.0),
        Club("4 hybrid", 22.0), Club("5-iron", 24.0), Club("6-iron", 27.0), Club("7-iron", 31.0),
        Club("8-iron", 35.0), Club("9-iron", 40.0), Club("PW", 45.0), Club("Gap wedge", 50.0),
        Club("Sand wedge", 54.0), Club("Lob wedge", 58.0)
    )

    private fun prefs(c: Context) = c.getSharedPreferences("swing", Context.MODE_PRIVATE)

    fun load(c: Context): List<Club> {
        val s = prefs(c).getString("bag", null) ?: return DEFAULT
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Club(o.getString("name"), o.optDouble("loft", Double.NaN))
            }.ifEmpty { DEFAULT }
        } catch (e: Exception) {
            DEFAULT
        }
    }

    fun save(c: Context, clubs: List<Club>) {
        prefs(c).edit().putString("bag", toJson(clubs)).apply()
    }

    fun reset(c: Context) {
        prefs(c).edit().remove("bag").apply()
    }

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
