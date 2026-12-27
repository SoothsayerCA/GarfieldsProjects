package com.garfield.swingsync

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** "My bag": the golfer's clubs and their lofts. */
class BagActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private var clubs = mutableListOf<Bag.Club>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bg = Color.parseColor("#F2F5EE")
        val col = Ui.column(this, 20)
        col.addView(Ui.text(this, "My bag", 32f, Ui.GREEN, bold = true))
        col.addView(
            Ui.text(
                this,
                "Enter the loft of each club. It's usually printed on the club, or listed on the maker's " +
                    "website for your model. Swing Sync uses it to estimate spin and carry in Launch monitor mode. " +
                    "Until you change them, these are typical lofts.",
                15f, Ui.MUTED
            ),
            Ui.gap(this, 6)
        )
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, Ui.gap(this, 16))
        col.addView(Ui.button(this, "Add a club") { edit(-1) }, Ui.gap(this, 16))
        col.addView(Ui.button(this, "Reset to typical lofts", Color.parseColor("#7A8A80")) {
            AlertDialog.Builder(this)
                .setTitle("Reset your bag?")
                .setMessage("This replaces your clubs and lofts with the typical list.")
                .setPositiveButton("Reset") { _, _ -> Bag.reset(this); refresh() }
                .setNegativeButton("Cancel", null)
                .show()
        }, Ui.gap(this, 8))
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(col) })
        refresh()
    }

    private fun refresh() {
        clubs = Bag.load(this).toMutableList()
        list.removeAllViews()
        clubs.forEachIndexed { i, k ->
            list.addView(Ui.button(this, Bag.label(k), Color.parseColor("#2F4A3A")) { edit(i) }, Ui.gap(this, 8))
        }
    }

    private fun edit(index: Int) {
        val k = clubs.getOrNull(index)
        val pad = Ui.dp(this, 20)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0) }
        val name = EditText(this).apply {
            hint = "Club name, e.g. 7-iron"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(k?.name ?: "")
        }
        val loft = EditText(this).apply {
            hint = "Loft in degrees, e.g. 31"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(if (k == null || k.loft.isNaN()) "" else Bag.fmt(k.loft))
        }
        box.addView(name)
        box.addView(loft)
        val b = AlertDialog.Builder(this)
            .setTitle(if (k == null) "Add a club" else "Edit ${k.name}")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val n = name.text.toString().trim()
                val l = loft.text.toString().trim().replace(',', '.').toDoubleOrNull()
                when {
                    n.isEmpty() -> toast("Enter a club name.")
                    l == null || l <= 0 || l > 70 -> toast("Enter a loft between 1 and 70 degrees.")
                    clubs.anyIndexed { j, c -> j != index && c.name.equals(n, ignoreCase = true) } -> toast("You already have a club called $n.")
                    else -> {
                        val c = Bag.Club(n, l)
                        if (index < 0) clubs.add(c) else clubs[index] = c
                        Bag.save(this, clubs)
                        refresh()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
        if (k != null) b.setNeutralButton("Delete") { _, _ ->
            if (clubs.size <= 1) toast("Keep at least one club.")
            else { clubs.removeAt(index); Bag.save(this, clubs); refresh() }
        }
        b.show()
    }

    private fun <T> List<T>.anyIndexed(p: (Int, T) -> Boolean): Boolean {
        forEachIndexed { i, t -> if (p(i, t)) return true }
        return false
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
