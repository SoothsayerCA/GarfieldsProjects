package com.garfield.swingsync

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Packs swings (videos + meta.json) with the app log and phone details into one .zip,
 * then shares it or saves it to Downloads, so it can be attached to a chat for troubleshooting.
 */
object ShareSwing {

    fun offer(a: Activity, dirs: List<File>, label: String) {
        val mb = dirs.sumOf { d -> d.listFiles()?.sumOf { it.length() } ?: 0L } / 1_000_000
        androidx.appcompat.app.AlertDialog.Builder(a)
            .setTitle("Share for troubleshooting")
            .setMessage("Packs ${if (dirs.size == 1) "this swing" else "${dirs.size} swings"} (about $mb MB) with the app's log into one .zip file.\n\nSave to Downloads, then attach it in the Claude app with + → Files. Or share it straight to another app.")
            .setPositiveButton("Save to Downloads") { _, _ -> build(a, dirs, label, save = true) }
            .setNeutralButton("Share…") { _, _ -> build(a, dirs, label, save = false) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deviceInfo(a: Activity): String =
        "Phone: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n" +
            "Swing Sync build: ${Updates.installedBuild(a)}\n"

    private fun build(a: Activity, dirs: List<File>, label: String, save: Boolean) {
        Toast.makeText(a, "Packing… this can take a few seconds.", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val outDir = File(a.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val safe = label.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').take(40).ifEmpty { "swing" }
                val zip = File(outDir, "SwingSync_${safe}_${Build.MODEL.replace(' ', '_')}.zip")
                ZipOutputStream(zip.outputStream().buffered()).use { z ->
                    z.setLevel(Deflater.NO_COMPRESSION)
                    for (d in dirs) for (f in d.listFiles() ?: emptyArray()) {
                        z.putNextEntry(ZipEntry("${d.name}/${f.name}"))
                        f.inputStream().use { it.copyTo(z) }
                        z.closeEntry()
                    }
                    z.putNextEntry(ZipEntry("device.txt")); z.write(deviceInfo(a).toByteArray()); z.closeEntry()
                    val log = DebugLog.file(a)
                    if (log.exists()) { z.putNextEntry(ZipEntry("log.txt")); log.inputStream().use { it.copyTo(z) }; z.closeEntry() }
                }
                if (save && Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, zip.name)
                        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                        put(MediaStore.Downloads.RELATIVE_PATH, "Download/SwingSync")
                    }
                    val uri = a.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                        ?: throw Exception("couldn't create the file in Downloads")
                    a.contentResolver.openOutputStream(uri)!!.use { o -> zip.inputStream().use { it.copyTo(o) } }
                    zip.delete()
                    a.runOnUiThread {
                        Toast.makeText(a, "Saved to Downloads/SwingSync/${zip.name}", Toast.LENGTH_LONG).show()
                    }
                } else {
                    a.runOnUiThread {
                        val uri = FileProvider.getUriForFile(a, "${a.packageName}.files", zip)
                        val send = Intent(Intent.ACTION_SEND).setType("application/zip")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        a.startActivity(Intent.createChooser(send, "Share swing"))
                    }
                }
            } catch (e: Exception) {
                a.runOnUiThread { Toast.makeText(a, "Couldn't pack the swing: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }
}
