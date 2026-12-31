package com.garfield.swingsync

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity

/**
 * Where to put each phone, with a top-down diagram, for Swing analysis and Launch monitor mode.
 * Opened from the home screen ("Setup guide") and from the camera screen ("Setup tips").
 */
class SetupGuideActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
    }

    private var mode = Sessions.ANALYSIS
    private var leftHanded = false
    private lateinit var body: LinearLayout
    private lateinit var tabA: Button
    private lateinit var tabL: Button
    private lateinit var handBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("swing", MODE_PRIVATE)
        mode = intent.getStringExtra(EXTRA_MODE) ?: prefs.getString("mode", Sessions.ANALYSIS) ?: Sessions.ANALYSIS
        leftHanded = prefs.getBoolean("leftHanded", false)

        val col = Ui.column(this, 18)
        col.addView(Ui.text(this, "Setup guide", 30f, Ui.GREEN, bold = true))
        col.addView(Ui.text(this, "Where to put each phone. Both phones go sideways (landscape) on a tripod or stand.", 15f, Ui.MUTED), Ui.gap(this, 4))

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabA = Ui.button(this, "Swing analysis") { mode = Sessions.ANALYSIS; render() }
        tabL = Ui.button(this, "Launch monitor") { mode = Sessions.LAUNCH; render() }
        tabs.addView(tabA, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Ui.dp(this@SetupGuideActivity, 6) })
        tabs.addView(tabL, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Ui.dp(this@SetupGuideActivity, 6) })
        col.addView(tabs, Ui.gap(this, 14))

        handBtn = Ui.button(this, "", Color.parseColor("#2F4A3A")) {
            leftHanded = !leftHanded
            prefs.edit().putBoolean("leftHanded", leftHanded).apply()
            render()
        }
        handBtn.textSize = 14f
        col.addView(handBtn, Ui.gap(this, 8))

        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(body, Ui.gap(this, 8))
        col.addView(Ui.button(this, "Done") { finish() }, Ui.gap(this, 24))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F4F7F2"))
            addView(col)
        })
        render()
    }

    private fun render() {
        val launch = mode == Sessions.LAUNCH
        Ui.tint(tabA, if (!launch) Ui.GREEN else Color.parseColor("#9AA89F"))
        Ui.tint(tabL, if (launch) Ui.GREEN else Color.parseColor("#9AA89F"))
        handBtn.text = if (leftHanded) "Showing: left-handed golfer · tap for right-handed" else "Showing: right-handed golfer · tap for left-handed"
        body.removeAllViews()

        body.addView(DiagramView(this, launch, leftHanded), LinearLayout.LayoutParams(-1, Ui.dp(this, 300)))
        body.addView(Ui.text(this, "Seen from above. The cones show which way each camera points.", 13f, Ui.MUTED), Ui.gap(this, 4))

        val side = if (leftHanded) "right" else "left"
        if (!launch) {
            section("Main phone · face-on", listOf(
                "Stand it directly across from you, facing you. Picture a line through the ball at right angles to the target line: the phone goes on that line.",
                "About 10 ft (3 m) from the ball.",
                "Camera at about waist height.",
                "Frame your whole body, with room above your head for the club at the top of your swing. The ball goes near the middle of the picture.",
                "Check the camera screen shows \"Level ✓\".",
            ))
            section("Second phone · down-the-line", listOf(
                "Behind you, on the line through your hands, pointing straight at your target.",
                "About 10 ft (3 m) behind your hands.",
                "Camera at about waist height. Not on the ground: from there you only see your feet.",
                "Frame your whole body and the club at the top of your swing.",
                "Never put a phone in front of the ball or out toward the target.",
            ))
        } else {
            section("Main phone · face-on (does all the measuring)", listOf(
                "Lay a club on the ground pointing at your target. Stand the phone across from you, facing straight across that club, so the ball flies sideways across the picture.",
                "Low: camera at about ball height, 6–12 in (15–30 cm) off the ground.",
                "Distance: move the phone until a driver laid on the ground along the target line, through the ball, covers about two-thirds of the screen's width. Closer makes the ball bigger and the numbers more accurate, but the ball has to stay in view for a few frames after impact.",
                "Put the ball about one third of the way in from the $side edge of the picture, so most of the picture is on the target side.",
                "Check the camera screen shows \"Level ✓\". A tilted phone changes the launch angle by the same amount.",
                "Keep the area around the ball clear: no other balls, bag or people near the tee or behind it.",
                "Daylight works best. Keep the sun behind or beside the phone, not shining into the lens.",
                "Pick the club on the camera screen before each shot. Spin and carry are worked out from its loft.",
            ))
            section("Second phone · optional", listOf(
                "The numbers come from the main phone only, so the second phone isn't needed in this mode.",
                "If you want the down-the-line video too, set it up as in Swing analysis: about 10 ft behind your hands, waist height, pointing at the target.",
                "Never put a phone in front of the ball or out toward the target.",
            ))
        }
        section("Each session", listOf(
            "Charge both phones and turn on auto-rotate.",
            "Open Swing Sync on both phones. Tap Main camera on the phone you'll watch on, and Second camera on the other. After the first pairing they reconnect by themselves.",
            "Start recording just before your pre-shot routine and stop once the ball is gone. Shorter clips give faster results.",
            if (launch) "The results screen opens by itself after each shot. Tap Next shot to go back to the camera."
            else "Tap Watch this swing to see both angles lined up at impact.",
        ))
        section("If something goes wrong", listOf(
            "No numbers: the ball may be too small, hidden or out of frame, or the phone moved. Tap Show video to check, and move the phone closer.",
            "\"Second camera didn't confirm\": check the other phone's screen is on and showing the camera.",
            "Choppy down-the-line video: that phone is recording at 30 fps. Tap \"Check this phone's camera\" on the home screen of that phone to see what it can do.",
        ))
    }

    private fun section(title: String, steps: List<String>) {
        body.addView(Ui.text(this, title, 20f, Ui.INK, bold = true), Ui.gap(this, 22))
        steps.forEachIndexed { i, s ->
            body.addView(Ui.text(this, "${i + 1}.  $s", 16f, Ui.INK), Ui.gap(this, 8))
        }
    }

    /** Top-down sketch: target line, ball, golfer and the two phones with their viewing cones. */
    private class DiagramView(c: Context, val launch: Boolean, val left: Boolean) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val density = c.resources.displayMetrics.density

        override fun onDraw(cv: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            fun x(f: Float) = if (left) w * (1 - f) else w * f
            val d = density

            p.style = Paint.Style.FILL
            p.color = Color.parseColor("#D7E8D2")
            cv.drawRoundRect(RectF(0f, 0f, w, h), 14 * d, 14 * d, p)

            // Phone positions: main across the line facing the golfer (closer in launch monitor mode),
            // second behind the hands pointing at the target.
            val gx = x(0.5f)
            val gy = h * 0.67f
            val ly = h * 0.46f
            val my = if (launch) h * 0.2f else h * 0.1f
            val sx = x(0.1f)
            val sy = h * 0.56f
            val mainCol = Color.parseColor("#1B6A39")
            val secCol = if (launch) Color.parseColor("#8A9A90") else Color.parseColor("#1F5FA8")
            val secAngle = if (left) 180f else 0f
            cone(cv, gx, my, 90f, mainCol, if (launch) 0.55f else 0.62f)
            cone(cv, sx, sy, secAngle, secCol, 0.5f)

            // Target line and arrow.
            p.color = Color.WHITE
            p.strokeWidth = 3 * d
            p.style = Paint.Style.STROKE
            p.pathEffect = DashPathEffect(floatArrayOf(10 * d, 8 * d), 0f)
            cv.drawLine(x(0.04f), ly, x(0.9f), ly, p)
            p.pathEffect = null
            val tip = x(0.96f)
            val back = x(0.9f)
            p.style = Paint.Style.FILL
            cv.drawPath(Path().apply { moveTo(tip, ly); lineTo(back, ly - 9 * d); lineTo(back, ly + 9 * d); close() }, p)
            label(cv, "Target", x(0.87f), ly - 16 * d, Color.parseColor("#2F4A3A"), true)

            // Golfer (top-down: body and head), standing on the near side of the line.
            p.color = Color.parseColor("#C0392B")
            cv.drawOval(RectF(gx - 30 * d, gy - 12 * d, gx + 30 * d, gy + 12 * d), p)
            p.color = Color.parseColor("#E9C9A9")
            cv.drawCircle(gx, gy, 9 * d, p)
            label(cv, "You", gx, gy + 32 * d, Ui.INK, true)

            // Ball on the line in front of the golfer.
            p.color = Color.parseColor("#F2D21B")
            cv.drawCircle(gx, ly, 6 * d, p)
            p.color = Color.parseColor("#7A6A00")
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f * d
            cv.drawCircle(gx, ly, 6 * d, p)
            p.style = Paint.Style.FILL

            body(cv, gx, my, 90f, mainCol)
            body(cv, sx, sy, secAngle, secCol)
            label(cv, if (launch) "Main phone · low, close" else "Main phone · about 10 ft", gx, my - 14 * d, mainCol, true)
            label(cv, if (launch) "Second phone · optional" else "Second phone · about 10 ft behind", x(0.03f), h - 12 * d,
                if (launch) Color.parseColor("#6B7A70") else secCol, false)
        }

        /** Translucent viewing cone pointing in [angleDeg] (0 = right, 90 = down). */
        private fun cone(cv: Canvas, cx: Float, cy: Float, angleDeg: Float, color: Int, reach: Float) {
            val len = height * reach
            val a = Math.toRadians(angleDeg.toDouble())
            val spread = Math.toRadians(28.0)
            val path = Path().apply {
                moveTo(cx, cy)
                lineTo(cx + (len * Math.cos(a - spread)).toFloat(), cy + (len * Math.sin(a - spread)).toFloat())
                lineTo(cx + (len * Math.cos(a + spread)).toFloat(), cy + (len * Math.sin(a + spread)).toFloat())
                close()
            }
            p.style = Paint.Style.FILL
            p.color = color
            p.alpha = 45
            cv.drawPath(path, p)
            p.alpha = 255
        }

        /** The phone itself, side-on to the direction it faces. */
        private fun body(cv: Canvas, cx: Float, cy: Float, angleDeg: Float, color: Int) {
            val d = density
            p.style = Paint.Style.FILL
            p.color = color
            cv.save()
            cv.rotate(angleDeg + 90f, cx, cy)
            cv.drawRoundRect(RectF(cx - 18 * d, cy - 5 * d, cx + 18 * d, cy + 5 * d), 3 * d, 3 * d, p)
            cv.restore()
        }

        private fun label(cv: Canvas, s: String, x: Float, y: Float, color: Int, center: Boolean) {
            p.style = Paint.Style.FILL
            p.color = color
            p.textSize = 13 * density
            p.isFakeBoldText = true
            p.textAlign = if (center) Paint.Align.CENTER else if (left) Paint.Align.RIGHT else Paint.Align.LEFT
            cv.drawText(s, x, y, p)
        }
    }
}
