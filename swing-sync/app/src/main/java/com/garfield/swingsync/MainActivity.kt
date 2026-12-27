package com.garfield.swingsync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/** Home screen: pick Main or Second camera, or open a saved swing. */
class MainActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private lateinit var stats: LinearLayout
    private var pendingRole: String? = null
    private lateinit var modeA: Button
    private lateinit var modeL: Button
    private lateinit var modeInfo: TextView
    private lateinit var bagBtn: Button
    private lateinit var statsTitle: TextView
    private val prefs by lazy { getSharedPreferences("swing", MODE_PRIVATE) }
    private var mode: String = Sessions.ANALYSIS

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

        mode = prefs.getString("mode", Sessions.ANALYSIS) ?: Sessions.ANALYSIS
        col.addView(Ui.text(this, "Mode", 22f, Ui.INK, bold = true), Ui.gap(this, 24))
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeA = Ui.button(this, "Swing analysis") { setMode(Sessions.ANALYSIS) }
        modeL = Ui.button(this, "Launch monitor") { setMode(Sessions.LAUNCH) }
        modes.addView(modeA, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Ui.dp(this@MainActivity, 6) })
        modes.addView(modeL, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Ui.dp(this@MainActivity, 6) })
        col.addView(modes, Ui.gap(this, 8))
        modeInfo = Ui.text(this, "", 14f, Ui.MUTED)
        col.addView(modeInfo, Ui.gap(this, 6))
        setMode(mode)
        bagBtn = Ui.button(this, "Bag", Color.parseColor("#2F4A3A")) {
            startActivity(Intent(this, BagActivity::class.java))
        }
        col.addView(bagBtn, Ui.gap(this, 10))

        col.addView(Ui.text(this, "1. On the phone you'll watch on:", 15f, Ui.INK, bold = true), Ui.gap(this, 24))
        col.addView(Ui.button(this, "Main camera (face-on)") { askThenStart(CaptureActivity.MAIN) }, Ui.gap(this, 8))
        col.addView(Ui.text(this, "2. On the other phone:", 15f, Ui.INK, bold = true), Ui.gap(this, 16))
        col.addView(
            Ui.button(this, "Second camera (down-the-line)", Ui.INK) { askThenStart(CaptureActivity.SECOND) },
            Ui.gap(this, 8)
        )

        statsTitle = Ui.text(this, "Your numbers", 22f, Ui.INK, bold = true)
        col.addView(statsTitle, Ui.gap(this, 32))
        col.addView(Ui.text(this, "Averages by club from measured swings with this bag (Launch monitor mode).", 14f, Ui.MUTED), Ui.gap(this, 4))
        stats = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(stats, Ui.gap(this, 8))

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

    private fun refreshStats() {
        stats.removeAllViews()
        val bag = Bag.active(this)
        bagBtn.text = "Bag: ${bag.name}  ·  clubs, lofts, switch"
        statsTitle.text = "Your numbers  ·  ${bag.name}"
        val shots = Sessions.shots(this, bag.id, Bag.firstId(this))
        if (shots.isEmpty()) {
            stats.addView(Ui.text(this, "No measured swings yet.", 15f, Ui.MUTED))
            return
        }
        val order = Bag.load(this).map { it.name } + Sessions.CLUBS
        val byClub = shots.groupBy { it.club }.toSortedMap(compareBy { order.indexOf(it).let { i -> if (i < 0) 99 else i } })
        fun avg(v: List<Double>): String = v.filter { !it.isNaN() }.let { if (it.isEmpty()) "—" else it.average().toInt().toString() }
        for ((club, group) in byClub) {
            val carries = group.map { it.carry }.filter { !it.isNaN() }
            val best = if (carries.isEmpty()) "—" else carries.max().toInt().toString()
            val line = "$club  ·  ${group.size} shot${if (group.size == 1) "" else "s"}\n" +
                "Club ${avg(group.map { it.clubMph })} mph  ·  Ball ${avg(group.map { it.ballMph })} mph  ·  " +
                "Carry ${avg(carries)} yd (best $best, est.)"
            stats.addView(Ui.text(this, line, 15f, Ui.INK), Ui.gap(this, 8))
        }
    }

    private fun refreshList() {
        refreshStats()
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

    private fun setMode(m: String) {
        mode = m
        prefs.edit().putString("mode", m).apply()
        val on = Ui.GREEN
        val off = Color.parseColor("#9AA89F")
        Ui.tint(modeA, if (m == Sessions.ANALYSIS) on else off)
        Ui.tint(modeL, if (m == Sessions.LAUNCH) on else off)
        modeInfo.text = if (m == Sessions.LAUNCH)
            "Main phone records at 240 fps (no sound). Pick your club before hitting; the player opens ready to measure club speed, ball speed, launch, attack angle, and estimated spin and carry. Set your lofts in My bag for better estimates."
        else
            "Both phones record smooth 60 fps video with sound. Watch both angles in sync, slow it down, loop and draw lines. No measuring."
    }

    private fun startCapture(role: String) {
        startActivity(
            Intent(this, CaptureActivity::class.java)
                .putExtra(CaptureActivity.EXTRA_ROLE, role)
                .putExtra(CaptureActivity.EXTRA_MODE, mode)
        )
    }
}
