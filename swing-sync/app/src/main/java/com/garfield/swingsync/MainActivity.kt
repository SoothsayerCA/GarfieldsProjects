package com.garfield.swingsync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/** Home screen: pick Main or Second camera, or open a saved swing. */
class MainActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private var pendingRole: String? = null

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val role = pendingRole ?: return@registerForActivityResult
            pendingRole = null
            val missing = result.filterValues { !it }.keys
            if (missing.isEmpty()) startCapture(role)
            else AlertDialog.Builder(this)
                .setTitle("Permissions needed")
                .setMessage(
                    "Swing Sync needs the camera, microphone and nearby-devices permissions " +
                        "to record and to find your other phone. On some phones Android also asks " +
                        "for location to find nearby phones; the app never uses your location.\n\n" +
                        "You can turn them on in Settings → Apps → Swing Sync → Permissions."
                )
                .setPositiveButton("OK", null)
                .show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = Ui.column(this, 20)
        col.setBackgroundColor(Color.parseColor("#F2F5EE"))

        col.addView(Ui.text(this, "Swing Sync", 32f, Ui.GREEN, bold = true))
        col.addView(
            Ui.text(
                this,
                "Record your swing from two phones at once, then watch both angles in sync.",
                16f, Ui.MUTED
            ),
            Ui.gap(this, 6)
        )

        col.addView(Ui.text(this, "1. On the phone you'll watch on:", 15f, Ui.INK, bold = true), Ui.gap(this, 24))
        col.addView(Ui.button(this, "Main camera (face-on)") { askThenStart(CaptureActivity.MAIN) }, Ui.gap(this, 8))
        col.addView(Ui.text(this, "2. On the other phone:", 15f, Ui.INK, bold = true), Ui.gap(this, 16))
        col.addView(
            Ui.button(this, "Second camera (down-the-line)", Ui.INK) { askThenStart(CaptureActivity.SECOND) },
            Ui.gap(this, 8)
        )

        col.addView(Ui.text(this, "Your swings", 22f, Ui.INK, bold = true), Ui.gap(this, 32))
        col.addView(Ui.text(this, "Tap to watch. Press and hold to delete.", 14f, Ui.MUTED), Ui.gap(this, 4))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, Ui.gap(this, 8))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F2F5EE"))
            addView(col)
        })
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    private fun refreshList() {
        list.removeAllViews()
        val sessions = Sessions.list(this)
        if (sessions.isEmpty()) {
            list.addView(Ui.text(this, "No swings yet.", 15f, Ui.MUTED))
            return
        }
        for (dir in sessions) {
            val b = Ui.button(this, Sessions.label(dir), Color.parseColor("#2F4A3A")) {
                startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_SESSION, dir.name))
            }
            b.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Delete this swing?")
                    .setMessage(Sessions.label(dir))
                    .setPositiveButton("Delete") { _, _ -> dir.deleteRecursively(); refreshList() }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
            list.addView(b, Ui.gap(this, 8))
        }
    }

    private fun neededPermissions(): Array<String> {
        val p = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 31) {
            p += Manifest.permission.BLUETOOTH_SCAN
            p += Manifest.permission.BLUETOOTH_ADVERTISE
            p += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.NEARBY_WIFI_DEVICES
        return p.toTypedArray()
    }

    private fun askThenStart(role: String) {
        val missing = neededPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startCapture(role)
        else {
            pendingRole = role
            permLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startCapture(role: String) {
        startActivity(Intent(this, CaptureActivity::class.java).putExtra(CaptureActivity.EXTRA_ROLE, role))
    }
}
