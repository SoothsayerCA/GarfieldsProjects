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
import android.widget.Toast
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.core.*
import androidx.camera.video.*

/** Home screen: pick Main or Second camera, or open a saved swing. */
class MainActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private lateinit var currentInfo: TextView
    private lateinit var stats: LinearLayout
    private var pendingRole: String? = null
    private lateinit var modeA: Button
    private lateinit var modeL: Button
    private lateinit var modeInfo: TextView
    private lateinit var bagBtn: Button
    private lateinit var statsTitle: TextView
    private lateinit var updateBtn: Button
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

    private val camPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) cameraCheck() else Toast.makeText(this, "Camera permission is needed to check the camera.", Toast.LENGTH_LONG).show()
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

        // Shown only when a newer build is found.
        updateBtn = Ui.button(this, "", Ui.RED) { Updates.checkNow(this) }
        updateBtn.visibility = android.view.View.GONE
        col.addView(updateBtn, Ui.gap(this, 10))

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
        col.addView(Ui.button(this, "Setup guide · where to put the phones", Color.parseColor("#2F4A3A")) {
            startActivity(Intent(this, SetupGuideActivity::class.java).putExtra(SetupGuideActivity.EXTRA_MODE, mode))
        }, Ui.gap(this, 10))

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

        col.addView(Ui.text(this, "Range sessions", 22f, Ui.INK, bold = true), Ui.gap(this, 32))
        currentInfo = Ui.text(this, "", 15f, Ui.INK)
        col.addView(currentInfo, Ui.gap(this, 4))
        col.addView(Ui.button(this, "Start a new session", Ui.GREEN) { newSession() }, Ui.gap(this, 8))
        col.addView(
            Ui.text(this, "Each outing's swings are kept together. A new session also starts by itself when you record after a break of more than 4 hours. Tap a session to see its swings and averages.", 14f, Ui.MUTED),
            Ui.gap(this, 6)
        )
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, Ui.gap(this, 8))

        col.addView(
            Ui.text(this, "Swing Sync build ${Updates.installedBuild(this)}", 14f, Ui.MUTED),
            Ui.gap(this, 32)
        )
        col.addView(Ui.button(this, "Check for updates", Color.parseColor("#7A8A80")) { Updates.checkNow(this) }, Ui.gap(this, 6))
        col.addView(Ui.button(this, "Check this phone's camera", Color.parseColor("#7A8A80")) { cameraCheck() }, Ui.gap(this, 8))
        col.addView(Ui.button(this, "Share app log for troubleshooting", Color.parseColor("#7A8A80")) {
            ShareSwing.offer(this, emptyList(), "log")
        }, Ui.gap(this, 8))
        col.addView(Ui.button(this, "Forget the paired phone", Color.parseColor("#7A8A80")) {
            prefs.edit().remove("trustedPeer").apply()
            Toast.makeText(this, "Done. Next time, pick the other phone and check the code again.", Toast.LENGTH_LONG).show()
        }, Ui.gap(this, 8))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F2F5EE"))
            addView(col)
        })
    }

    override fun onResume() {
        super.onResume()
        refreshList()
        autoCheck()
    }

    /** Quietly looks for a newer build at most every 6 hours and shows a banner if there is one. */
    private fun autoCheck() {
        val mine = Updates.installedBuild(this)
        val cached = prefs.getInt("knownLatest", 0)
        if (cached > mine) showBanner(cached) else updateBtn.visibility = android.view.View.GONE
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("lastUpdateCheck", 0L) < 6 * 3600_000L) return
        prefs.edit().putLong("lastUpdateCheck", now).apply()
        Updates.latest(this) { rel, _ ->
            if (rel == null || isFinishing) return@latest
            prefs.edit().putInt("knownLatest", rel.build).apply()
            if (rel.build > Updates.installedBuild(this)) showBanner(rel.build)
            else updateBtn.visibility = android.view.View.GONE
        }
    }

    /** Reports what this phone's back camera offers to apps: resolutions, 60 fps, and high-speed slow motion. */
    @kotlin.OptIn(ExperimentalSessionConfig::class, ExperimentalHighSpeedVideo::class)
    private fun cameraCheck() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            camPermLauncher.launch(Manifest.permission.CAMERA)
            return
        }
        Toast.makeText(this, "Checking the camera…", Toast.LENGTH_SHORT).show()
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isFinishing) return@addListener
            val name = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
            val msg = StringBuilder(name).append("\n\n")
            var verdict: String
            try {
                val provider = future.get()
                val info = provider.getCameraInfo(CameraSelector.DEFAULT_BACK_CAMERA)
                fun q(x: Quality) = when (x) {
                    Quality.UHD -> "4K"; Quality.FHD -> "1080p"; Quality.HD -> "720p"; Quality.SD -> "480p"; else -> "other"
                }
                val normal = try { Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR).map { q(it) } } catch (e: Exception) { emptyList() }
                val ranges = info.supportedFrameRateRanges
                val has60 = ranges.any { it.lower == 60 && it.upper == 60 }
                val maxNormal = ranges.maxOfOrNull { it.upper } ?: 30
                msg.append("Video sizes: ").append(if (normal.isEmpty()) "unknown" else normal.joinToString(", ")).append("\n")
                msg.append("60 fps (Swing analysis): ").append(if (has60) "yes" else "no, up to $maxNormal fps").append("\n")

                var hsFps = emptyList<Int>()
                var hsSize = ""
                val hs = try { Recorder.getHighSpeedVideoCapabilities(info) } catch (e: Exception) { null }
                val hsQual = try { hs?.getSupportedQualities(DynamicRange.SDR) ?: emptyList() } catch (e: Exception) { emptyList() }
                if (hsQual.isNotEmpty()) {
                    val best = if (hsQual.contains(Quality.FHD)) Quality.FHD else hsQual.first()
                    hsSize = q(best)
                    try {
                        val vc = VideoCapture.withOutput(Recorder.Builder().setQualitySelector(QualitySelector.from(best)).build())
                        hsFps = info.getSupportedFrameRateRanges(HighSpeedVideoSessionConfig.Builder(vc).build())
                            .map { it.upper }.distinct().sorted()
                    } catch (e: Exception) { }
                }
                msg.append("Slow motion for apps: ").append(
                    if (hsFps.isEmpty()) "not available" else hsFps.joinToString(" / ") + " fps at $hsSize"
                ).append("\n\n")
                verdict = when {
                    hsFps.any { it >= 240 } -> "Great as the MAIN (face-on) camera for Launch monitor."
                    hsFps.any { it >= 120 } -> "Works as the main camera for Launch monitor at ${hsFps.max()} fps. Numbers will be rougher than at 240 fps."
                    has60 -> "Best as the SECOND (down-the-line) camera. It can't do slow motion for apps, so use the other phone as the main camera for Launch monitor."
                    else -> "Works as the SECOND camera at $maxNormal fps. Use a phone with slow motion as the main camera."
                }
            } catch (e: Exception) {
                verdict = "Couldn't read the camera (${e.message}). Close other camera apps and try again."
            }
            msg.append(verdict)
            AlertDialog.Builder(this).setTitle("This phone's camera").setMessage(msg.toString()).setPositiveButton("OK", null).show()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun showBanner(build: Int) {
        updateBtn.text = "Update available: build $build  ·  tap to install"
        updateBtn.visibility = android.view.View.VISIBLE
    }

    private fun refreshStats() {
        stats.removeAllViews()
        val bag = Bag.active(this)
        bagBtn.text = "Bag: ${bag.name}  ·  clubs, lofts, switch"
        statsTitle.text = "Your numbers  ·  ${bag.name}"
        StatsView.render(this, stats, Sessions.shots(this, bag.id, Bag.firstId(this)), "No measured swings yet.")
    }

    private fun refreshList() {
        refreshStats()
        list.removeAllViews()
        val active = Outings.active(this)
        val groups = Outings.groups(this)
        currentInfo.text = if (active != null) {
            val n = groups.firstOrNull { it.id == active.id }?.swings?.size ?: 0
            "Current: ${active.name}  ·  $n swing${if (n == 1) "" else "s"}"
        } else "Your next swing starts a new session."
        if (groups.isEmpty()) {
            list.addView(Ui.text(this, "No swings yet.", 15f, Ui.MUTED), Ui.gap(this, 8))
            return
        }
        val fmt = java.text.SimpleDateFormat("EEE MMM d", java.util.Locale.getDefault())
        for (g in groups) {
            val measured = Sessions.shotsIn(g.swings).size
            val label = g.name + "\n" + fmt.format(java.util.Date(g.start)) +
                "  ·  ${g.swings.size} swing${if (g.swings.size == 1) "" else "s"}" +
                (if (measured > 0) "  ·  $measured measured" else "") +
                (if (active?.id == g.id) "  ·  current" else "") +
                Sessions.clubTags(this, g.swings).let { if (it.isEmpty()) "" else "\n$it" }
            list.addView(Ui.button(this, label, Color.parseColor("#2F4A3A")) {
                startActivity(Intent(this, RangeSessionActivity::class.java).putExtra(RangeSessionActivity.EXTRA_ID, g.id))
            }, Ui.gap(this, 8))
        }
    }

    private fun newSession() {
        val pad = Ui.dp(this, 20)
        val field = android.widget.EditText(this).apply {
            hint = Outings.defaultName(System.currentTimeMillis())
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle("Start a new session")
            .setMessage("Name it (optional), e.g. the range or what you're working on.")
            .setView(box)
            .setPositiveButton("Start") { _, _ ->
                Outings.startNew(this, field.text.toString().trim().replace('|', '/'))
                refreshList()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
