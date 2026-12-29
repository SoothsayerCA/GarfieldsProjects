package com.garfield.swingsync

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A "session" is one swing recorded from one or two angles.
 * Files live in the app's private storage: files/sessions/<name>/a.mp4, b.mp4, meta.json
 * a.mp4 = face-on (main phone), b.mp4 = down-the-line (second phone).
 * Start times are in the main phone's clock (nanoseconds), so the player can line them up.
 */
object Sessions {
    const val ANALYSIS = "analysis"
    const val LAUNCH = "lm"
    /** Club value for drills and practice swings with no club chosen. */
    const val DRILL = "Drill"

    val CLUBS = listOf("Driver", "3-wood", "5-wood", "Hybrid", "3-iron", "4-iron", "5-iron", "6-iron",
        "7-iron", "8-iron", "9-iron", "PW", "Gap wedge", "Sand wedge", "Lob wedge")

    fun root(c: Context): File = File(c.filesDir, "sessions").apply { mkdirs() }

    fun newName(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun dir(c: Context, name: String): File = File(root(c), name).apply { mkdirs() }

    fun list(c: Context): List<File> =
        root(c).listFiles()
            ?.filter { it.isDirectory && (File(it, "a.mp4").exists() || File(it, "b.mp4").exists()) }
            ?.sortedByDescending { it.name }
            ?: emptyList()

    fun label(dir: File): String {
        val date = try {
            val d = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(dir.name)
            SimpleDateFormat("EEE MMM d, h:mm a", Locale.getDefault()).format(d!!)
        } catch (e: Exception) {
            dir.name
        }
        val a = File(dir, "a.mp4").exists()
        val b = File(dir, "b.mp4").exists()
        val angles = when {
            a && b -> "both angles"
            a -> "face-on only"
            else -> "down-the-line only"
        }
        val bagName = readMeta(dir).optString("profileName", "")
        val res = readMeta(dir).optJSONObject("result")?.optJSONObject("res")
        val club = clubOf(dir)
        val bag = if (bagName.isNotEmpty() && club != DRILL) " ($bagName)" else ""
        val carry = res?.optDouble("carry", Double.NaN) ?: Double.NaN
        val shot = when {
            club.isEmpty() -> ""
            !carry.isNaN() -> "\n$club$bag · ${carry.toInt()} yd carry (est.)"
            else -> "\n$club$bag"
        }
        val mode = when (readMeta(dir).optString("mode", "")) {
            LAUNCH -> "Launch monitor  ·  "
            ANALYSIS -> "Swing analysis  ·  "
            else -> ""
        }
        return "$mode$date  ·  $angles$shot"
    }

    /** The club a swing was hit with: from its measurement if measured, else as picked when recording ("" if unknown). */
    fun clubOf(dir: File): String {
        val m = readMeta(dir)
        return m.optJSONObject("result")?.optJSONObject("res")?.optString("club", "")?.takeIf { it.isNotEmpty() }
            ?: m.optString("club", "")
    }

    /** Clubs hit among some swings, most-used order of the bag: "Driver ×6 · 7-iron ×4 · Drill ×2". */
    fun clubCounts(c: Context, dirs: List<File>): List<Pair<String, Int>> {
        val counts = dirs.map { clubOf(it) }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
        val order = Bag.load(c).map { it.name } + CLUBS
        return counts.entries.sortedWith(compareBy<Map.Entry<String, Int>> {
            if (it.key == DRILL) 999 else order.indexOf(it.key).let { i -> if (i < 0) 500 else i }
        }.thenBy { it.key }).map { it.key to it.value }
    }

    fun clubTags(c: Context, dirs: List<File>): String =
        clubCounts(c, dirs).joinToString("  ·  ") { (k, n) -> "$k ×$n" }

    /** One measured shot, read from a session's meta.json. */
    data class Shot(val club: String, val clubMph: Double, val ballMph: Double, val launch: Double, val carry: Double)

    /** Measured shots for one bag profile. Swings from before profiles existed count toward the first bag. */
    fun shots(c: Context, profileId: String, firstId: String): List<Shot> = shotsIn(list(c).filter { d ->
        readMeta(d).optString("profile", "").ifEmpty { firstId } == profileId
    })

    /** Measured shots among some swings (e.g. one range session). */
    fun shotsIn(dirs: List<File>): List<Shot> = dirs.mapNotNull { d ->
        val meta = readMeta(d)
        val r = meta.optJSONObject("result")?.optJSONObject("res") ?: return@mapNotNull null
        Shot(
            r.optString("club", "?"),
            r.optDouble("clubMph", Double.NaN),
            r.optDouble("ballMph", Double.NaN),
            r.optDouble("launch", Double.NaN),
            r.optDouble("carry", Double.NaN)
        )
    }

    fun readMeta(dir: File): JSONObject =
        try { JSONObject(File(dir, "meta.json").readText()) } catch (e: Exception) { JSONObject() }

    fun writeMeta(dir: File, update: (JSONObject) -> Unit) {
        val m = readMeta(dir)
        update(m)
        File(dir, "meta.json").writeText(m.toString())
    }
}
