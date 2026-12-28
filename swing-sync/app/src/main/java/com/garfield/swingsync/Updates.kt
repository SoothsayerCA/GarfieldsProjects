package com.garfield.swingsync

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks this repo's GitHub Releases for a newer Swing Sync build, downloads the APK
 * and hands it to Android's installer. Build N is tagged "swing-sync-v0.1.N" and has versionCode N.
 */
object Updates {
    private const val API = "https://api.github.com/repos/SoothsayerCA/GarfieldsProjects/releases?per_page=20"
    const val PAGE = "https://github.com/SoothsayerCA/GarfieldsProjects/releases/latest"
    private const val APK_MIME = "application/vnd.android.package-archive"

    data class Release(val build: Int, val apkUrl: String)

    fun installedBuild(c: Context): Int = try {
        PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(c.packageName, 0)).toInt()
    } catch (e: Exception) { 0 }

    /** Looks up the newest build on a background thread; calls back on the main thread (null on failure). */
    fun latest(a: Activity, done: (Release?, String?) -> Unit) {
        Thread {
            var rel: Release? = null
            var err: String? = null
            try {
                val con = URL(API).openConnection() as HttpURLConnection
                con.connectTimeout = 10_000
                con.readTimeout = 10_000
                con.setRequestProperty("Accept", "application/vnd.github+json")
                con.setRequestProperty("User-Agent", "SwingSync-Android")
                val code = con.responseCode
                if (code != 200) throw Exception("GitHub answered $code")
                val arr = JSONArray(con.inputStream.bufferedReader().use { it.readText() })
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                    val n = r.optString("tag_name").removePrefix("swing-sync-v0.1.").toIntOrNull() ?: continue
                    val assets = r.optJSONArray("assets") ?: continue
                    var url: String? = null
                    for (j in 0 until assets.length()) {
                        val s = assets.getJSONObject(j)
                        if (s.optString("name").endsWith(".apk")) { url = s.optString("browser_download_url"); break }
                    }
                    if (url != null && (rel == null || n > rel.build)) rel = Release(n, url)
                }
            } catch (e: Exception) {
                err = e.message ?: "no connection"
            }
            a.runOnUiThread { done(rel, err) }
        }.start()
    }

    /** "Check for updates" button: tells the user the result and offers to install. */
    fun checkNow(a: Activity) {
        Toast.makeText(a, "Checking for updates…", Toast.LENGTH_SHORT).show()
        latest(a) { rel, err ->
            if (a.isFinishing || a.isDestroyed) return@latest
            val mine = installedBuild(a)
            when {
                rel == null -> AlertDialog.Builder(a)
                    .setTitle("Couldn't check for updates")
                    .setMessage("Check your internet connection and try again. (${err ?: "no builds found"})")
                    .setPositiveButton("OK", null)
                    .setNeutralButton("Open download page") { _, _ -> openPage(a) }
                    .show()
                rel.build > mine -> offer(a, rel, mine)
                else -> AlertDialog.Builder(a)
                    .setTitle("You're up to date")
                    .setMessage("Build $mine is the newest.")
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    fun offer(a: Activity, rel: Release, mine: Int) {
        AlertDialog.Builder(a)
            .setTitle("Build ${rel.build} is available")
            .setMessage("You have build $mine. Download and install the update? Your saved swings and bags are kept.\n\nUpdate the other phone too, so both run the same build.")
            .setPositiveButton("Download and install") { _, _ -> download(a, rel) }
            .setNeutralButton("Open download page") { _, _ -> openPage(a) }
            .setNegativeButton("Later", null)
            .show()
    }

    fun openPage(a: Activity) {
        try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAGE))) } catch (_: Exception) {}
    }

    private fun download(a: Activity, rel: Release) {
        // Android asks once for permission to let Swing Sync install apps.
        if (Build.VERSION.SDK_INT >= 26 && !a.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(a)
                .setTitle("Allow Swing Sync to install updates")
                .setMessage("On the next screen, turn on \"Allow from this source\", then come back and tap Check for updates again.")
                .setPositiveButton("Continue") { _, _ ->
                    try {
                        a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))
                    } catch (e: Exception) { openPage(a) }
                }
                .setNeutralButton("Use the browser instead") { _, _ -> openPage(a) }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        try {
            val dm = a.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(rel.apkUrl))
                .setTitle("Swing Sync build ${rel.build}")
                .setMimeType(APK_MIME)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, "SwingSync-${rel.build}.apk")
            val id = dm.enqueue(req)
            val app = a.applicationContext
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != id) return
                    try { app.unregisterReceiver(this) } catch (_: Exception) {}
                    val uri = dm.getUriForDownloadedFile(id)
                    if (uri == null) {
                        Toast.makeText(app, "The download didn't finish. Try again, or use the download page.", Toast.LENGTH_LONG).show()
                        return
                    }
                    try {
                        app.startActivity(
                            Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) {
                        Toast.makeText(app, "Couldn't open the installer. Open the download from your notifications.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            ContextCompat.registerReceiver(
                app, receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED
            )
            Toast.makeText(a, "Downloading build ${rel.build}… Android will ask you to install it when it's done.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            openPage(a)
        }
    }
}
