package com.garfield.swingsync

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.content.res.Configuration
import android.widget.ScrollView
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale
import android.util.Range
import android.view.Gravity
import android.view.OrientationEventListener
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.camera.core.*
import androidx.camera.video.*
import androidx.core.content.ContextCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import java.io.File

/**
 * Camera screen for both phones.
 *
 * MAIN phone (face-on): finds the second phone, syncs clocks, and controls Record/Stop.
 * SECOND phone (down-the-line): waits to be found, records when told, then sends its clip back.
 *
 * Messages between phones are short text: PING, PONG, REC, STOP, META.
 * Clock sync: offsetNs = secondClock - mainClock, measured from the fastest PING/PONG round trip.
 */
class CaptureActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ROLE = "role"
        const val EXTRA_MODE = "mode"
        const val MAIN = "main"
        const val SECOND = "second"
        private const val SERVICE_ID = "com.garfield.swingsync.v1"
        private val STRATEGY: Strategy = Strategy.P2P_POINT_TO_POINT
        private const val START_DELAY_NS = 900_000_000L
    }

    private data class Meta(val session: String, val startNs: Long, val fps: Int)

    private lateinit var role: String
    private var mode: String = Sessions.ANALYSIS
    private val isLaunch get() = mode == Sessions.LAUNCH
    private val prefs by lazy { getSharedPreferences("swing", MODE_PRIVATE) }
    private var club = "Driver"
    private var clubBtn: Button? = null
    private val isMain get() = role == MAIN

    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var root: LinearLayout
    private lateinit var previewHolder: FrameLayout
    private lateinit var panelScroll: ScrollView
    private var preview: Preview? = null
    private var startEstNs = Long.MAX_VALUE
    private var ackPending = false
    private val ackCheck = Runnable {
        if (ackPending) {
            ackPending = false
            log("No start confirmation from the second camera")
            setStatus(status.text.toString() + "\n⚠ The second camera didn't confirm it started. Check that phone's screen is on and showing the camera.")
        }
    }
    // Spirit level: launch angle is measured against the picture's horizon, so the phone must be level.
    private var levelView: TextView? = null
    private var sensors: SensorManager? = null
    private var lastLevelUi = 0L
    private val levelListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastLevelUi < 200) return
            lastLevelUi = now
            val a = Math.toDegrees(Math.atan2(e.values[0].toDouble(), e.values[1].toDouble()))
            val tilt = a - 90.0 * Math.round(a / 90.0)
            val flat = Math.abs(e.values[2]) > 8.5f
            levelView?.apply {
                if (flat) { text = "Stand the phone up"; setBackgroundColor(Color.parseColor("#CCB35C00")) }
                else if (Math.abs(tilt) < 1.0) { text = "Level ✓"; setBackgroundColor(Color.parseColor("#CC1B6A39")) }
                else { text = "Tilt %.1f° · straighten".format(Math.abs(tilt)); setBackgroundColor(Color.parseColor("#CCB35C00")) }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
    private fun log(m: String) = DebugLog.add(this, (if (isMain) "[main] " else "[second] ") + m)
    private var sessionLine: TextView? = null
    private lateinit var devices: LinearLayout
    private var recBtn: Button? = null
    private var watchBtn: Button? = null

    private val handler = Handler(Looper.getMainLooper())
    private val conn: ConnectionsClient by lazy { Nearby.getConnectionsClient(this) }

    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var fps = 30
    private var provider: ProcessCameraProvider? = null
    private var highSpeed = false
    private var highSpeedAvailable = false
    private var wantHighSpeed = true
    private var fpsBtn: Button? = null

    // Voice control (main phone): say "record" to start and "stop" to stop.
    private var voiceBtn: Button? = null
    private var recognizer: SpeechRecognizer? = null
    private var voiceOn = false
    private var lastCmdAt = 0L
    private val autoStop = Runnable { if (isRecording) { stopTake(); setStatus("Stopped automatically after 30 seconds.") } }
    private val tone: ToneGenerator? by lazy { try { ToneGenerator(AudioManager.STREAM_MUSIC, 90) } catch (e: Exception) { null } }
    private var orientationListener: OrientationEventListener? = null

    private var peerId: String? = null
    private var peerName = ""
    private val found = LinkedHashMap<String, String>()

    private var offsetNs = 0L
    private var bestRttNs = Long.MAX_VALUE
    private var pongs = 0

    private var session: String? = null
    private var localStartNs = 0L
    private var isRecording = false
    private var pendingStart: Runnable? = null

    private val incomingFiles = HashMap<Long, Payload>()
    private val incomingMeta = HashMap<Long, Meta>()
    private val doneIds = HashSet<Long>()
    private var outgoingId: Long? = null

    // ---------- setup ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        role = intent.getStringExtra(EXTRA_ROLE) ?: MAIN
        mode = intent.getStringExtra(EXTRA_MODE) ?: Sessions.ANALYSIS
        wantHighSpeed = isLaunch
        val bag = Bag.load(this)
        club = prefs.getString("club", null)?.takeIf { n -> n == Sessions.DRILL || bag.any { it.name == n } } ?: bag.first().name
        if (club == Sessions.DRILL && isLaunch) club = bag.first().name
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
        startCamera()
        startNearby()
        orientationListener = object : OrientationEventListener(this) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN || isRecording) return
                val r = when (o) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                videoCapture?.targetRotation = r
            }
        }
    }

    override fun onResume() {
        super.onResume()
        orientationListener?.enable()
        if (voiceOn) listen()
        sensors = sensors ?: getSystemService(SENSOR_SERVICE) as? SensorManager
        sensors?.let { sm ->
            (sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))?.let {
                sm.registerListener(levelListener, it, SensorManager.SENSOR_DELAY_UI)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        orientationListener?.disable()
        try { recognizer?.cancel() } catch (_: Exception) {}
        sensors?.unregisterListener(levelListener)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { recording?.stop() } catch (_: Exception) {}
        try { recognizer?.destroy() } catch (_: Exception) {}
        try { tone?.release() } catch (_: Exception) {}
        try {
            conn.stopDiscovery()
            conn.stopAdvertising()
            conn.stopAllEndpoints()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewHolder = FrameLayout(this)
        previewView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
        previewHolder.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        val badge = Ui.text(
            this,
            (if (isMain) "MAIN · FACE-ON" else "SECOND · DOWN-THE-LINE") +
                if (isMain) (if (isLaunch) "  ·  LAUNCH MONITOR" else "  ·  SWING ANALYSIS") else "",
            13f, Color.WHITE, bold = true
        ).apply {
            val p = Ui.dp(this@CaptureActivity, 8)
            setPadding(p, p / 2, p, p / 2)
            setBackgroundColor(Ui.PANEL)
        }
        previewHolder.addView(badge, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            val m = Ui.dp(this@CaptureActivity, 12)
            setMargins(m, m * 3, m, m)
        })

        levelView = Ui.text(this, "", 13f, Color.WHITE, bold = true).apply {
            val p = Ui.dp(this@CaptureActivity, 8)
            setPadding(p, p / 2, p, p / 2)
        }
        previewHolder.addView(levelView, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            val m = Ui.dp(this@CaptureActivity, 12)
            setMargins(m, m * 3, m, m)
        })

        val panel = Ui.column(this, 14).apply { setBackgroundColor(Ui.PANEL) }
        if (isMain) {
            val sl = Ui.text(this, "", 13f, Color.parseColor("#B8CFC0"))
            panel.addView(sl)
            sessionLine = sl
            showSession()
        }
        status = Ui.text(this, "Starting camera…", 16f, Color.WHITE)
        panel.addView(status)
        devices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(devices, Ui.gap(this, 4))
        if (isMain) {
            val cb = Ui.button(this, clubLabel(), Ui.GREEN) { pickClub() }
            cb.textSize = 15f
            panel.addView(cb, Ui.gap(this, 8))
            clubBtn = cb
            if (isLaunch) {
                val fb = Ui.button(this, "Checking for 240 fps…", Ui.INK) { toggleHighSpeed() }
                fb.textSize = 14f
                panel.addView(fb, Ui.gap(this, 8))
                fpsBtn = fb
            }
            val vb = Ui.button(this, "Voice control: off · tap to turn on", Ui.INK) { setVoice(!voiceOn) }
            vb.textSize = 14f
            panel.addView(vb, Ui.gap(this, 8))
            voiceBtn = vb
            val tips = Ui.button(this, "Setup tips", Color.parseColor("#2F4A3A")) {
                startActivity(Intent(this, SetupGuideActivity::class.java).putExtra(SetupGuideActivity.EXTRA_MODE, mode))
            }
            tips.textSize = 14f
            panel.addView(tips, Ui.gap(this, 8))
            val rb = Ui.button(this, "Record", Ui.RED) { onRecordTapped() }
            panel.addView(rb, Ui.gap(this, 10))
            recBtn = rb
            val wb = Ui.button(this, "Watch this swing", Ui.GREEN) { openPlayer() }
            wb.visibility = View.GONE
            panel.addView(wb, Ui.gap(this, 8))
            watchBtn = wb
        } else {
            val tips = Ui.button(this, "Setup tips", Color.parseColor("#2F4A3A")) {
                startActivity(Intent(this, SetupGuideActivity::class.java).putExtra(SetupGuideActivity.EXTRA_MODE, mode))
            }
            tips.textSize = 14f
            panel.addView(tips, Ui.gap(this, 8))
        }
        panelScroll = ScrollView(this).apply { setBackgroundColor(Ui.PANEL); addView(panel) }
        root.addView(previewHolder)
        root.addView(panelScroll)
        applyOrientation()
        setContentView(root)
    }

    /** Portrait: camera on top, controls below. Landscape: camera on the left, controls on the right. */
    private fun applyOrientation() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val dm = resources.displayMetrics
        root.orientation = if (land) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        previewHolder.layoutParams = if (land) LinearLayout.LayoutParams(0, -1, 1f) else LinearLayout.LayoutParams(-1, 0, 1f)
        panelScroll.layoutParams = if (land) LinearLayout.LayoutParams((dm.widthPixels * 0.38).toInt(), -1)
        else LinearLayout.LayoutParams(-1, (dm.heightPixels * 0.42).toInt())
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientation()
        val rot = previewView.display?.rotation ?: return
        preview?.targetRotation = rot
        if (!isRecording) videoCapture?.targetRotation = rot
    }

    private fun setStatus(s: String) { status.text = s }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------- camera ----------

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val p = try { future.get() } catch (e: Exception) {
                setStatus("Couldn't open the camera: ${e.message}")
                return@addListener
            }
            provider = p
            bindCamera()
        }, ContextCompat.getMainExecutor(this))
    }

    /** Main phone: try 240 fps high-speed first (if wanted), else normal 60/30 fps with sound. */
    private fun bindCamera() {
        val p = provider ?: return
        val selector = CameraSelector.DEFAULT_BACK_CAMERA
        val preview = Preview.Builder().build()
        preview.setSurfaceProvider(previewView.surfaceProvider)
        this.preview = preview

        if (isMain && wantHighSpeed && bindHighSpeed(p, selector, preview)) {
            updateFpsButton()
            return
        }
        highSpeed = false

        val can60 = try {
            val info = selector.filter(p.availableCameraInfos).firstOrNull()
            info?.supportedFrameRateRanges?.any { it.lower == 60 && it.upper == 60 } ?: false
        } catch (e: Exception) { false }

        fun bind(target60: Boolean): Boolean = try {
            val recorder = Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
                )
                .build()
            val builder = VideoCapture.Builder(recorder)
            if (target60) builder.setTargetFrameRate(Range(60, 60))
            val vc = builder.build()
            p.unbindAll()
            p.bindToLifecycle(this, selector, preview, vc)
            videoCapture = vc
            fps = if (target60) 60 else 30
            true
        } catch (e: Exception) { false }

        val ok = (can60 && bind(true)) || bind(false)
        if (!ok) setStatus("Couldn't open the camera. Close other camera apps and try again.")
        updateFpsButton()
    }

    @kotlin.OptIn(ExperimentalSessionConfig::class, ExperimentalHighSpeedVideo::class)
    private fun bindHighSpeed(p: ProcessCameraProvider, selector: CameraSelector, preview: Preview): Boolean {
        try {
            val info = p.getCameraInfo(selector)
            val caps = Recorder.getHighSpeedVideoCapabilities(info) ?: return false
            val qualities = caps.getSupportedQualities(DynamicRange.SDR)
            if (qualities.isEmpty()) return false
            highSpeedAvailable = true
            val q = if (qualities.contains(Quality.FHD)) Quality.FHD else qualities.first()
            val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(q)).build()
            val vc = VideoCapture.withOutput(recorder)
            val builder = HighSpeedVideoSessionConfig.Builder(vc).setPreview(preview)
            val ranges = info.getSupportedFrameRateRanges(builder.build())
            val best = ranges.filter { it.lower == it.upper }.maxByOrNull { it.upper }
                ?: ranges.maxByOrNull { it.upper }
                ?: return false
            builder.setFrameRateRange(best)
            p.unbindAll()
            p.bindToLifecycle(this, selector, builder.build())
            videoCapture = vc
            fps = best.upper
            highSpeed = true
            return true
        } catch (e: Exception) {
            highSpeed = false
            return false
        }
    }

    private fun clubLabel(): String =
        if (club == Sessions.DRILL) "Club: none (drill)  ·  tap to change"
        else "Club: $club  ·  ${Bag.active(this).name}  ·  tap to change"

    private fun showSession() {
        val a = Outings.active(this)
        sessionLine?.text = if (a != null) "Session: ${a.name}" else "Session: a new one starts with your first swing"
    }

    private fun pickClub() {
        val bag = Bag.load(this)
        // Swing analysis also offers "No club" for drills and practice swings; measuring needs a real club.
        val clubs = (bag.map { it.name } + if (isLaunch) emptyList() else listOf(Sessions.DRILL)).toTypedArray()
        val labels = (bag.map { Bag.label(it) } + if (isLaunch) emptyList() else listOf("No club / drill")).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Which club?")
            .setSingleChoiceItems(labels, clubs.indexOf(club).coerceAtLeast(0)) { d, i ->
                club = clubs[i]
                prefs.edit().putString("club", club).apply()
                clubBtn?.text = clubLabel()
                d.dismiss()
            }
            .show()
    }

    private fun toggleHighSpeed() {
        if (isRecording || pendingStart != null) { toast("Stop recording first."); return }
        if (!highSpeedAvailable && !highSpeed) { toast("This phone's camera doesn't offer 240 fps to apps."); return }
        wantHighSpeed = !wantHighSpeed
        bindCamera()
    }

    private fun updateFpsButton() {
        val b = fpsBtn ?: return
        b.text = when {
            highSpeed -> "$fps fps slow motion (no sound) · tap for 60 fps"
            highSpeedAvailable -> "$fps fps with sound · tap for 240 fps"
            else -> "$fps fps (240 fps not available on this phone)"
        }
    }

    private fun scheduleStart(atNs: Long, name: String, fileName: String) {
        pendingStart?.let { handler.removeCallbacks(it) }
        val r = Runnable { pendingStart = null; startRecording(name, fileName) }
        pendingStart = r
        val delayMs = ((atNs - SystemClock.elapsedRealtimeNanos()) / 1_000_000L).coerceAtLeast(0L)
        handler.postDelayed(r, delayMs)
        setStatus("Get ready…")
    }

    @SuppressLint("MissingPermission")
    private fun startRecording(name: String, fileName: String) {
        val vc = videoCapture ?: run {
            setStatus("The camera isn't ready yet.")
            log("REC but camera not ready")
            if (!isMain) peerId?.let { send(it, "ERR|camera not ready") }
            return
        }
        val file = File(Sessions.dir(this, name), fileName)
        val opts = FileOutputOptions.Builder(file).build()
        var pending = vc.output.prepareRecording(this, opts)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
            && !highSpeed && !(voiceOn && isMain)
        ) pending = pending.withAudioEnabled()
        isRecording = true
        startEstNs = Long.MAX_VALUE
        log("Recording $fileName at $fps fps (highSpeed=$highSpeed)")
        try {
            recording = pending.start(ContextCompat.getMainExecutor(this)) { ev -> onRecordEvent(ev, name, file) }
        } catch (e: Exception) {
            isRecording = false
            log("Recording failed to start: ${e.message}")
            setStatus("Couldn't start recording: ${e.message}")
            if (!isMain) peerId?.let { send(it, "ERR|${e.message}") }
        }
    }

    private fun onRecordEvent(ev: VideoRecordEvent, name: String, file: File) {
        when (ev) {
            is VideoRecordEvent.Status -> {
                // Start time = now minus recorded media duration. Event delivery only ever adds delay,
                // so the smallest value seen is the best estimate of when the first frame was captured.
                val est = SystemClock.elapsedRealtimeNanos() - ev.recordingStats.recordedDurationNanos
                if (ev.recordingStats.recordedDurationNanos > 0 && est < startEstNs) {
                    startEstNs = est
                    localStartNs = est
                    if (isMain) Sessions.writeMeta(Sessions.dir(this, name)) { it.put("aStart", est) }
                }
            }
            is VideoRecordEvent.Start -> {
                localStartNs = SystemClock.elapsedRealtimeNanos()
                log("Started (event) at $localStartNs")
                if (!isMain) peerId?.let { send(it, "ACK|$fps") }
                if (voiceOn && isMain) {
                    beep(1)
                    handler.removeCallbacks(autoStop)
                    handler.postDelayed(autoStop, 30_000L)
                }
                setStatus("● Recording at $fps fps" + if (highSpeed) " (slow motion, no sound)" else "")
                if (isMain) Sessions.writeMeta(Sessions.dir(this, name)) {
                    it.put("aStart", localStartNs)
                    it.put("fpsA", fps)
                    it.put("highSpeedA", highSpeed)
                }
            }
            is VideoRecordEvent.Finalize -> {
                isRecording = false
                recording = null
                log("Finalized ${file.name}: error=${ev.error} bytes=${file.length()} startEst=$startEstNs startEvent-est=${(localStartNs - startEstNs) / 1_000_000} ms")
                handler.removeCallbacks(autoStop)
                if (voiceOn && isMain) beep(2)
                if (!file.exists() || file.length() == 0L) {
                    setStatus("Recording failed (error ${ev.error}). Try again.")
                    if (!isMain) peerId?.let { send(it, "ERR|recording failed (error ${ev.error})") }
                    return
                }
                if (isMain) clipsReady(name) else sendClip(name, file)
            }
            else -> {}
        }
    }

    // ---------- voice control ----------

    private fun setVoice(on: Boolean) {
        if (on) {
            if (recognizer == null) recognizer = makeRecognizer()?.also { it.setRecognitionListener(speechListener) }
            if (recognizer == null) {
                toast("Speech recognition isn't available on this phone.")
                return
            }
            voiceOn = true
            listen()
            if (!highSpeed) toast("While voice control is on, this phone records without sound so it can hear \"stop\". The other phone still records sound for syncing.")
        } else {
            voiceOn = false
            try { recognizer?.cancel() } catch (_: Exception) {}
        }
        voiceBtn?.text = if (voiceOn) "Listening: say \"record\" or \"stop\" · tap to turn off" else "Voice control: off · tap to turn on"
        voiceBtn?.let { Ui.tint(it, if (voiceOn) Ui.GREEN else Ui.INK) }
    }

    private fun makeRecognizer(): SpeechRecognizer? {
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        }
        if (SpeechRecognizer.isRecognitionAvailable(this)) return SpeechRecognizer.createSpeechRecognizer(this)
        return null
    }

    private fun listen() {
        if (!voiceOn) return
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try { recognizer?.startListening(i) } catch (_: Exception) {}
    }

    /** Looks for "record"/"start" or "stop"/"cut" in what was heard. Returns true if it acted. */
    private fun handleSpeech(b: Bundle?): Boolean {
        val heard = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.joinToString(" ")?.lowercase() ?: return false
        val now = SystemClock.elapsedRealtime()
        if (now - lastCmdAt < 1500) return false
        val words = heard.split(Regex("[^a-z]+"))
        val busy = isRecording || pendingStart != null
        val start = !busy && words.any { it == "record" || it == "start" }
        val stop = busy && words.any { it == "stop" || it == "cut" }
        if (!start && !stop) return false
        lastCmdAt = now
        try { recognizer?.cancel() } catch (_: Exception) {}
        if (start) onRecordTapped() else stopTake()
        handler.postDelayed({ listen() }, 400)
        return true
    }

    private val speechListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) { handleSpeech(partialResults) }
        override fun onResults(results: Bundle?) {
            if (!handleSpeech(results)) handler.postDelayed({ listen() }, 150)
        }
        override fun onError(error: Int) {
            if (!voiceOn) return
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                setVoice(false)
                toast("Voice control needs the microphone permission.")
                return
            }
            handler.postDelayed({ listen() }, if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 800L else 250L)
        }
    }

    private fun beep(times: Int) {
        val t = tone ?: return
        t.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
        if (times > 1) handler.postDelayed({ t.startTone(ToneGenerator.TONE_PROP_BEEP, 150) }, 300)
    }

    // ---------- main phone: record / stop / watch ----------

    private fun onRecordTapped() {
        if (isRecording || pendingStart != null) { stopTake(); return }
        if (videoCapture == null) { toast("The camera isn't ready yet."); return }
        if (peerId != null && pongs < 3) { toast("Still syncing clocks with the other phone. Try again in a second."); return }
        val name = Sessions.newName()
        session = name
        watchBtn?.visibility = View.GONE
        val outing = Outings.forNextSwing(this)
        Outings.touch(this)
        showSession()
        Sessions.writeMeta(Sessions.dir(this, name)) {
            it.put("outing", outing.id)
            it.put("outingName", outing.name)
            it.put("expectB", peerId != null)
            it.put("mode", mode)
            it.put("club", club)
            val bag = Bag.active(this)
            it.put("profile", bag.id)
            it.put("profileName", bag.name)
            if (isLaunch) {
                bag.clubs.firstOrNull { k -> k.name == club }?.loft?.takeIf { l -> !l.isNaN() }?.let { l -> it.put("loft", l) }
            }
        }
        val startAt = SystemClock.elapsedRealtimeNanos() + START_DELAY_NS
        peerId?.let { send(it, "REC|${startAt + offsetNs}|$name|${outing.id}|${outing.name.replace('|', '/')}") }
        scheduleStart(startAt, name, "a.mp4")
        if (peerId != null) {
            ackPending = true
            handler.removeCallbacks(ackCheck)
            handler.postDelayed(ackCheck, 4000L)
        }
        log("REC sent: session=$name offset=${offsetNs / 1_000_000} ms peer=${peerId != null}")
        recBtn?.text = "Stop"
    }

    private fun stopTake() {
        pendingStart?.let { handler.removeCallbacks(it); pendingStart = null }
        peerId?.let { send(it, "STOP") }
        try { recording?.stop() } catch (_: Exception) {}
        recBtn?.text = "Record"
        if (!isRecording) setStatus("Cancelled.")
    }

    private val autoOpened = HashSet<String>()

    private fun clipsReady(name: String) {
        if (!isMain) return
        val dir = Sessions.dir(this, name)
        val a = File(dir, "a.mp4").exists()
        // Launch monitor: the numbers come from this phone's clip, so show them straight away.
        if (isLaunch && a) {
            watchBtn?.visibility = View.VISIBLE
            watchBtn?.text = "Show results again"
            setStatus("Saved ✓  Showing the results… Tap Record for the next shot.")
            if (autoOpened.add(name)) {
                log("Opening results for $name")
                startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_SESSION, name))
            }
            return
        }
        val b = File(dir, "b.mp4").exists()
        val expectB = Sessions.readMeta(dir).optBoolean("expectB", false)
        when {
            a && b -> {
                setStatus("Both angles saved ✓  Tap Watch, or Record the next swing.")
                watchBtn?.visibility = View.VISIBLE
            }
            a && !expectB -> {
                setStatus("Saved ✓  (only this phone was connected)")
                watchBtn?.visibility = View.VISIBLE
            }
            a -> setStatus("Saved here. Waiting for the down-the-line clip…")
        }
    }

    private fun openPlayer() {
        val s = session ?: return
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_SESSION, s))
    }

    // ---------- second phone: send clip back ----------

    private fun sendClip(name: String, file: File) {
        val id = peerId ?: run { setStatus("Saved on this phone. Not connected, so it wasn't sent."); return }
        val payload = try { Payload.fromFile(file) } catch (e: Exception) {
            setStatus("Couldn't read the clip to send it."); return
        }
        outgoingId = payload.id
        send(id, "META|${payload.id}|$name|$localStartNs|$fps")
        conn.sendPayload(id, payload)
        setStatus("Sending clip to the main phone…")
    }

    // ---------- nearby connection ----------

    private fun startNearby() {
        found.clear()
        renderDevices()
        if (isMain) {
            conn.startDiscovery(SERVICE_ID, discoveryCb, DiscoveryOptions.Builder().setStrategy(STRATEGY).build())
                .addOnFailureListener {
                    setStatus("Couldn't search for the other phone (${it.message}). Check that Bluetooth, Wi-Fi and Location are on.")
                }
            setStatus("Looking for the second phone…\nOpen Swing Sync on it and tap Second camera.")
        } else {
            conn.startAdvertising(Build.MODEL, SERVICE_ID, lifecycleCb, AdvertisingOptions.Builder().setStrategy(STRATEGY).build())
                .addOnFailureListener {
                    setStatus("Couldn't make this phone visible (${it.message}). Check that Bluetooth, Wi-Fi and Location are on.")
                }
            setStatus("Waiting for the main phone…\nOn it, tap \"Connect to ${Build.MODEL}\".")
        }
    }

    private fun restartNearby() {
        try { if (isMain) conn.stopDiscovery() else conn.stopAdvertising() } catch (_: Exception) {}
        handler.postDelayed({ if (!isFinishing && peerId == null) startNearby() }, 800)
    }

    private val discoveryCb = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            found[endpointId] = info.endpointName
            renderDevices()
            log("Found ${info.endpointName}")
            if (peerId == null && !connecting && info.endpointName == trustedPeer()) {
                connecting = true
                setStatus("Reconnecting to ${info.endpointName}…")
                conn.requestConnection(Build.MODEL, endpointId, lifecycleCb)
                    .addOnFailureListener { e -> connecting = false; log("Auto-connect failed: ${e.message}"); setStatus("Couldn't reconnect (${e.message}). Tap the phone's name below.") }
            }
        }
        override fun onEndpointLost(endpointId: String) {
            found.remove(endpointId)
            renderDevices()
        }
    }

    private fun renderDevices() {
        devices.removeAllViews()
        if (!isMain || peerId != null) return
        for ((id, name) in found) {
            devices.addView(Ui.button(this, "Connect to $name", Ui.GREEN) {
                setStatus("Connecting to $name…")
                connecting = true
                conn.requestConnection(Build.MODEL, id, lifecycleCb)
                    .addOnFailureListener { e -> setStatus("Couldn't connect (${e.message}). Tap the name again.") }
            }, Ui.gap(this, 8))
        }
    }

    private val lifecycleCb = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            peerName = info.endpointName
            if (isFinishing) return
            if (info.endpointName == trustedPeer()) {
                log("Auto-accepting ${info.endpointName}")
                conn.acceptConnection(endpointId, payloadCb)
                return
            }
            AlertDialog.Builder(this@CaptureActivity)
                .setTitle("Pair with ${info.endpointName}?")
                .setMessage("Check that both phones show this code:\n\n${info.authenticationDigits}")
                .setCancelable(false)
                .setPositiveButton("Pair") { _, _ -> conn.acceptConnection(endpointId, payloadCb) }
                .setNegativeButton("Cancel") { _, _ -> conn.rejectConnection(endpointId) }
                .show()
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            connecting = false
            log("Connection result: ${result.status.statusCode} with $peerName")
            if (result.status.isSuccess) {
                peerId = endpointId
                prefs.edit().putString("trustedPeer", peerName).apply()
                try { if (isMain) conn.stopDiscovery() else conn.stopAdvertising() } catch (_: Exception) {}
                renderDevices()
                if (isMain) startClockSync()
                else setStatus("Paired with $peerName ✓\nThe main phone starts and stops recording. Keep this phone pointed down the line.")
            } else {
                setStatus("Pairing didn't go through. Trying again…")
                restartNearby()
            }
        }

        override fun onDisconnected(endpointId: String) {
            log("Disconnected from $peerName")
            if (peerId == endpointId) peerId = null
            pongs = 0
            bestRttNs = Long.MAX_VALUE
            setStatus("Lost the connection to $peerName. Searching again…")
            restartNearby()
        }
    }

    private var connecting = false
    private fun trustedPeer(): String? = prefs.getString("trustedPeer", null)

    private fun startClockSync() {
        pongs = 0
        bestRttNs = Long.MAX_VALUE
        setStatus("Paired with $peerName. Syncing clocks…")
        for (i in 0 until 15) {
            handler.postDelayed({
                peerId?.let { send(it, "PING|${SystemClock.elapsedRealtimeNanos()}") }
            }, i * 120L)
        }
    }

    private fun send(endpointId: String, msg: String) {
        conn.sendPayload(endpointId, Payload.fromBytes(msg.toByteArray(Charsets.UTF_8)))
    }

    private val payloadCb = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> payload.asBytes()?.let { onMessage(String(it, Charsets.UTF_8)) }
                Payload.Type.FILE -> incomingFiles[payload.id] = payload
                else -> {}
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, u: PayloadTransferUpdate) {
            val id = u.payloadId
            val pct = if (u.totalBytes > 0) (100 * u.bytesTransferred / u.totalBytes).toInt() else 0
            if (isMain && incomingFiles.containsKey(id)) {
                when (u.status) {
                    PayloadTransferUpdate.Status.IN_PROGRESS -> setStatus("Receiving the down-the-line clip… $pct%")
                    PayloadTransferUpdate.Status.SUCCESS -> { doneIds.add(id); log("Clip received"); finishIncoming(id) }
                    PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> {
                        incomingFiles.remove(id)
                        setStatus("The clip transfer failed. It's still saved on the other phone.")
                    }
                }
            } else if (!isMain && id == outgoingId) {
                when (u.status) {
                    PayloadTransferUpdate.Status.IN_PROGRESS -> setStatus("Sending clip to the main phone… $pct%")
                    PayloadTransferUpdate.Status.SUCCESS -> setStatus("Sent to the main phone ✓\nReady for the next swing.")
                    PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED ->
                        setStatus("Sending failed. The clip is still saved on this phone.")
                }
            }
        }
    }

    private fun onMessage(msg: String) {
        val p = msg.split("|")
        when (p.firstOrNull()) {
            // second phone
            "PING" -> if (!isMain) peerId?.let { send(it, "PONG|${p[1]}|${SystemClock.elapsedRealtimeNanos()}") }
            "REC" -> if (!isMain && p.size >= 3) {
                session = p[2]
                if (p.size >= 5) {
                    // File this phone's copy under the same range session as the main phone.
                    Outings.follow(this, p[3], p[4])
                    Outings.touch(this)
                    Sessions.writeMeta(Sessions.dir(this, p[2])) { it.put("outing", p[3]); it.put("outingName", p[4]) }
                }
                log("REC received: session=${p[2]} startsIn=${(p[1].toLong() - SystemClock.elapsedRealtimeNanos()) / 1_000_000} ms")
                scheduleStart(p[1].toLong(), p[2], "b.mp4")
            }
            "STOP" -> if (!isMain) {
                pendingStart?.let { handler.removeCallbacks(it); pendingStart = null }
                try { recording?.stop() } catch (_: Exception) {}
            }
            // main phone
            "PONG" -> if (isMain && p.size >= 3) {
                val t3 = SystemClock.elapsedRealtimeNanos()
                val t1 = p[1].toLong()
                val t2 = p[2].toLong()
                val rtt = t3 - t1
                if (rtt < bestRttNs) {
                    bestRttNs = rtt
                    offsetNs = t2 - (t1 + t3) / 2
                }
                pongs++
                if (pongs == 15) log("Clock sync: offset=${offsetNs / 1_000_000.0} ms rtt=${bestRttNs / 1_000_000.0} ms")
                if (pongs >= 3 && !isRecording && pendingStart == null) {
                    val ms = bestRttNs / 2_000_000.0
                    setStatus("Paired with $peerName ✓  Clocks synced (±${"%.0f".format(ms)} ms).\nTap Record, swing, then tap Stop.")
                }
            }
            "ACK" -> if (isMain) {
                ackPending = false
                handler.removeCallbacks(ackCheck)
                log("Second camera started (${p.getOrNull(1)} fps)")
                setStatus(status.text.toString() + "\nSecond camera recording ✓")
            }
            "ERR" -> if (isMain) {
                ackPending = false
                handler.removeCallbacks(ackCheck)
                log("Second camera error: ${p.getOrNull(1)}")
                setStatus(status.text.toString() + "\n⚠ Second camera: ${p.getOrNull(1) ?: "problem"}")
            }
            "META" -> if (isMain && p.size >= 5) {
                val id = p[1].toLong()
                incomingMeta[id] = Meta(p[2], p[3].toLong(), p[4].toIntOrNull() ?: 30)
                finishIncoming(id)
            }
        }
    }

    private fun finishIncoming(id: Long) {
        val meta = incomingMeta[id] ?: return
        val payload = incomingFiles[id] ?: return
        if (id !in doneIds) return
        incomingMeta.remove(id)
        incomingFiles.remove(id)
        doneIds.remove(id)
        val dir = Sessions.dir(this, meta.session)
        val offset = offsetNs
        setStatus("Saving the down-the-line clip…")
        Thread {
            val ok = copyIncoming(payload, File(dir, "b.mp4"))
            runOnUiThread {
                if (ok) {
                    Sessions.writeMeta(dir) {
                        it.put("bStart", meta.startNs - offset)
                        it.put("fpsB", meta.fps)
                    }
                    clipsReady(meta.session)
                } else {
                    setStatus("Couldn't save the down-the-line clip. It's still on the other phone.")
                }
            }
        }.start()
    }

    private fun copyIncoming(p: Payload, dest: File): Boolean {
        val pf = p.asFile() ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val uri = pf.asUri() ?: return false
                val input = contentResolver.openInputStream(uri) ?: return false
                input.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
                try { contentResolver.delete(uri, null, null) } catch (_: Exception) {}
            } else {
                @Suppress("DEPRECATION")
                val f = pf.asJavaFile() ?: return false
                f.copyTo(dest, overwrite = true)
                f.delete()
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
