package com.garfield.swingsync

import android.content.Context
import android.widget.LinearLayout

/** Per-club averages from measured swings, shown on the home screen and on each range session. */
object StatsView {
    fun render(c: Context, box: LinearLayout, shots: List<Sessions.Shot>, empty: String) {
        box.removeAllViews()
        if (shots.isEmpty()) {
            box.addView(Ui.text(c, empty, 15f, Ui.MUTED))
            return
        }
        val order = Bag.load(c).map { it.name } + Sessions.CLUBS
        val byClub = shots.groupBy { it.club }.toSortedMap(compareBy<String> { order.indexOf(it).let { i -> if (i < 0) 99 else i } }.thenBy { it })
        fun avg(v: List<Double>): String = v.filter { !it.isNaN() }.let { if (it.isEmpty()) "—" else it.average().toInt().toString() }
        for ((club, group) in byClub) {
            val carries = group.map { it.carry }.filter { !it.isNaN() }
            val best = if (carries.isEmpty()) "—" else carries.max().toInt().toString()
            val line = "$club  ·  ${group.size} shot${if (group.size == 1) "" else "s"}\n" +
                "Club ${avg(group.map { it.clubMph })} mph  ·  Ball ${avg(group.map { it.ballMph })} mph  ·  " +
                "Carry ${avg(carries)} yd (best $best, est.)"
            box.addView(Ui.text(c, line, 15f, Ui.INK), Ui.gap(c, 8))
        }
    }
}
