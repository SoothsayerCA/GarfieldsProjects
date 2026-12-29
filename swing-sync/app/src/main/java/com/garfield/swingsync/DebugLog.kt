package com.garfield.swingsync

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A small text log of what the app did (pairing, recording, syncing), included when sharing a swing for troubleshooting. */
object DebugLog {
    private const val MAX = 400_000L
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    fun file(c: Context): File = File(c.applicationContext.filesDir, "log.txt")

    @Synchronized
    fun add(c: Context, msg: String) {
        try {
            val f = file(c)
            if (f.length() > MAX) f.writeText(f.readText().takeLast(200_000))
            f.appendText(fmt.format(Date()) + "  " + msg + "\n")
        } catch (_: Exception) {
        }
    }
}
