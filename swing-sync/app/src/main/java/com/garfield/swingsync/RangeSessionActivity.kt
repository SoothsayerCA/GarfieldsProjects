package com.garfield.swingsync

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One range session: its swings, its per-club averages, rename, make current, delete. */
class RangeSessionActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "outing"
    }

    private lateinit var id: String
    private lateinit var name: TextView
    private lateinit var info: TextView
    private lateinit var stats: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var makeCurrent: android.widget.Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getStringExtra(EXTRA_ID) ?: run { finish(); return }
        val bg = Color.parseColor("#F2F5EE")
        val col = Ui.column(this, 20)
        col.addView(Ui.text(this, "Range session", 15f, Ui.MUTED, bold = true))
        name = Ui.text(this, "", 28f, Ui.GREEN, bold = true)
        col.addView(name, Ui.gap(this, 2))
        info = Ui.text(this, "", 14f, Ui.MUTED)
        col.addView(info, Ui.gap(this, 2))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Ui.button(this, "Rename", Ui.INK) { rename() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Ui.dp(this@RangeSessionActivity, 6) })
        row.addView(Ui.button(this, "Delete", Color.parseColor("#7A8A80")) { delete() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Ui.dp(this@RangeSessionActivity, 6) })
        col.addView(row, Ui.gap(this, 12))
        makeCurrent = Ui.button(this, "Add new swings to this session", Color.parseColor("#2F4A3A")) {
            Outings.setActive(this, id)
            refresh()
        }
        col.addView(makeCurrent, Ui.gap(this, 8))

        col.addView(Ui.text(this, "Averages", 20f, Ui.INK, bold = true), Ui.gap(this, 24))
        col.addView(Ui.text(this, "From measured swings in this session (Launch monitor mode).", 14f, Ui.MUTED), Ui.gap(this, 2))
        stats = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(stats, Ui.gap(this, 8))

        col.addView(Ui.text(this, "Swings", 20f, Ui.INK, bold = true), Ui.gap(this, 24))
        col.addView(Ui.text(this, "Tap to watch. Press and hold to delete.", 14f, Ui.MUTED), Ui.gap(this, 2))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, Ui.gap(this, 8))
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(col) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val g = Outings.group(this, id) ?: run { finish(); return }
        name.text = g.name
        val fmt = SimpleDateFormat("EEE MMM d, yyyy", Locale.getDefault())
        val measured = Sessions.shotsIn(g.swings).size
        val current = Outings.active(this)?.id == g.id
        info.text = fmt.format(Date(g.start)) + "  ·  ${g.swings.size} swing${if (g.swings.size == 1) "" else "s"}" +
            (if (measured > 0) "  ·  $measured measured" else "") + (if (current) "  ·  current session" else "")
        makeCurrent.visibility = if (current || !g.real) android.view.View.GONE else android.view.View.VISIBLE
        StatsView.render(this, stats, Sessions.shotsIn(g.swings), "No measured swings in this session.")
        list.removeAllViews()
        for (dir in g.swings) {
            val b = Ui.button(this, Sessions.label(dir), Color.parseColor("#2F4A3A")) {
                startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_SESSION, dir.name))
            }
            b.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Delete this swing?")
                    .setMessage(Sessions.label(dir))
                    .setPositiveButton("Delete") { _, _ -> dir.deleteRecursively(); refresh() }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
            list.addView(b, Ui.gap(this, 8))
        }
    }

    private fun rename() {
        val g = Outings.group(this, id) ?: return
        val pad = Ui.dp(this, 20)
        val field = EditText(this).apply {
            hint = "e.g. Monterey range, driver work"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(g.name)
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle("Rename session")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val n = field.text.toString().trim().replace('|', '/')
                if (n.isNotEmpty()) {
                    Outings.rename(this, g, n)
                    if (!g.real) id = "o${g.start}"
                    refresh()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun delete() {
        val g = Outings.group(this, id) ?: return
        AlertDialog.Builder(this)
            .setTitle("Delete ${g.name}?")
            .setMessage("This deletes all ${g.swings.size} swings in this session from this phone. It can't be undone.")
            .setPositiveButton("Delete") { _, _ -> Outings.delete(this, g); finish() }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
