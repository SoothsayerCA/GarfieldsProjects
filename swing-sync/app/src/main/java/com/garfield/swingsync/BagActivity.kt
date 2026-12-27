package com.garfield.swingsync

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** Bag profiles: switch, create, rename and delete bags, and edit the clubs and lofts in the active one. */
class BagActivity : AppCompatActivity() {

    private lateinit var bagTitle: TextView
    private lateinit var count: TextView
    private lateinit var list: LinearLayout
    private var clubs = mutableListOf<Bag.Club>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bg = Color.parseColor("#F2F5EE")
        val col = Ui.column(this, 20)

        col.addView(Ui.text(this, "Bag", 15f, Ui.MUTED, bold = true))
        bagTitle = Ui.text(this, "", 30f, Ui.GREEN, bold = true)
        col.addView(bagTitle, Ui.gap(this, 2))
        count = Ui.text(this, "", 14f, Ui.MUTED)
        col.addView(count, Ui.gap(this, 2))

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(Ui.button(this, "Switch bag", Ui.INK) { switchBag() }, half(true))
        row1.addView(Ui.button(this, "New bag", Ui.INK) { newBag() }, half(false))
        col.addView(row1, Ui.gap(this, 12))
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(Ui.button(this, "Rename", Color.parseColor("#7A8A80")) { renameBag() }, half(true))
        row2.addView(Ui.button(this, "Delete bag", Color.parseColor("#7A8A80")) { deleteBag() }, half(false))
        col.addView(row2, Ui.gap(this, 8))

        col.addView(
            Ui.text(
                this,
                "Each bag keeps its own clubs, lofts and averages, so you can set one up per golfer or per set. " +
                    "The bag shown here is the one used when you record in Launch monitor mode.\n\n" +
                    "Enter each club's loft. It's usually printed on the club, or listed on the maker's website " +
                    "for your model. Swing Sync uses it to estimate spin and carry.",
                14f, Ui.MUTED
            ),
            Ui.gap(this, 16)
        )
        col.addView(Ui.text(this, "Clubs", 20f, Ui.INK, bold = true), Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, Ui.gap(this, 8))
        col.addView(Ui.button(this, "Add a club") { edit(-1) }, Ui.gap(this, 16))
        col.addView(Ui.button(this, "Reset this bag to typical lofts", Color.parseColor("#7A8A80")) {
            AlertDialog.Builder(this)
                .setTitle("Reset ${Bag.active(this).name}?")
                .setMessage("This replaces the clubs and lofts in this bag with the typical list.")
                .setPositiveButton("Reset") { _, _ -> Bag.reset(this); refresh() }
                .setNegativeButton("Cancel", null)
                .show()
        }, Ui.gap(this, 8))
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(col) })
        refresh()
    }

    private fun half(left: Boolean) = LinearLayout.LayoutParams(0, -2, 1f).apply {
        if (left) marginEnd = Ui.dp(this@BagActivity, 6) else marginStart = Ui.dp(this@BagActivity, 6)
    }

    private fun refresh() {
        val p = Bag.active(this)
        val n = Bag.profiles(this).size
        bagTitle.text = p.name
        count.text = if (n == 1) "Your only bag" else "1 of $n bags"
        clubs = p.clubs.toMutableList()
        list.removeAllViews()
        clubs.forEachIndexed { i, k ->
            list.addView(Ui.button(this, Bag.label(k), Color.parseColor("#2F4A3A")) { edit(i) }, Ui.gap(this, 8))
        }
    }

    // ----- profiles -----

    private fun switchBag() {
        val ps = Bag.profiles(this)
        if (ps.size == 1) { toast("You have one bag. Tap New bag to add another."); return }
        val activeId = Bag.active(this).id
        AlertDialog.Builder(this)
            .setTitle("Switch to which bag?")
            .setSingleChoiceItems(ps.map { it.name }.toTypedArray(), ps.indexOfFirst { it.id == activeId }) { d, i ->
                Bag.setActive(this, ps[i].id)
                d.dismiss()
                refresh()
            }
            .show()
    }

    private fun nameField(initial: String): EditText = EditText(this).apply {
        hint = "Bag name, e.g. Travel set or Sam's clubs"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        setText(initial)
    }

    private fun padded(v: android.view.View): LinearLayout {
        val pad = Ui.dp(this, 20)
        return LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0); addView(v) }
    }

    private fun validName(n: String, exceptId: String?): Boolean {
        if (n.isEmpty()) { toast("Enter a bag name."); return false }
        if (Bag.profiles(this).any { it.id != exceptId && it.name.equals(n, ignoreCase = true) }) {
            toast("You already have a bag called $n."); return false
        }
        return true
    }

    private fun newBag() {
        val field = nameField("")
        AlertDialog.Builder(this)
            .setTitle("New bag")
            .setMessage("Start from typical lofts, or copy the clubs in ${Bag.active(this).name}?")
            .setView(padded(field))
            .setPositiveButton("Typical lofts") { _, _ ->
                val n = field.text.toString().trim()
                if (validName(n, null)) { Bag.create(this, n, Bag.DEFAULT); refresh() }
            }
            .setNeutralButton("Copy this bag") { _, _ ->
                val n = field.text.toString().trim()
                if (validName(n, null)) { Bag.create(this, n, Bag.active(this).clubs); refresh() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renameBag() {
        val p = Bag.active(this)
        val field = nameField(p.name)
        AlertDialog.Builder(this)
            .setTitle("Rename bag")
            .setView(padded(field))
            .setPositiveButton("Save") { _, _ ->
                val n = field.text.toString().trim()
                if (validName(n, p.id)) { Bag.rename(this, p.id, n); refresh() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteBag() {
        val p = Bag.active(this)
        if (Bag.profiles(this).size <= 1) { toast("You need at least one bag."); return }
        AlertDialog.Builder(this)
            .setTitle("Delete ${p.name}?")
            .setMessage("Its clubs and lofts are removed. Swings you recorded with it stay in your list.")
            .setPositiveButton("Delete") { _, _ -> Bag.delete(this, p.id); refresh() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ----- clubs -----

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
                    clubs.withIndex().any { (j, c) -> j != index && c.name.equals(n, ignoreCase = true) } ->
                        toast("This bag already has a club called $n.")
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

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
