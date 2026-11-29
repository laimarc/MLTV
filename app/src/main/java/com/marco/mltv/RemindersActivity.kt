package com.marco.mltv

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Liste des rappels de programmes posés par l'utilisateur. */
class RemindersActivity : AppCompatActivity() {

    private lateinit var rv: RecyclerView
    private lateinit var empty: TextView
    private val fmt = SimpleDateFormat("EEE d MMM • HH:mm", Locale.FRANCE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.apply(this)
        setContentView(R.layout.activity_reminders)
        rv = findViewById(R.id.rv_reminders)
        empty = findViewById(R.id.tv_empty)
        rv.layoutManager = LinearLayoutManager(this)
        findViewById<Button>(R.id.btn_back).setOnClickListener { finish() }
        refresh()
    }

    private fun refresh() {
        val list = Store.reminders(this).sortedBy { it.start }
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        rv.adapter = Adapter(list)
    }

    private inner class Adapter(val items: List<Reminder>) : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val whenTv: TextView = v.findViewById(R.id.tv_when)
            val title: TextView = v.findViewById(R.id.tv_title)
            val channel: TextView = v.findViewById(R.id.tv_channel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_reminder, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val r = items[position]
            holder.whenTv.text = fmt.format(Date(r.start))
            holder.title.text = r.title
            holder.channel.text = r.channelName
            holder.itemView.setOnClickListener { confirmRemove(r) }
        }

        override fun getItemCount() = items.size
    }

    private fun confirmRemove(r: Reminder) {
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle(r.title)
            .setItems(arrayOf("Retirer ce rappel")) { _, _ ->
                Store.removeReminder(this, r.channelUrl, r.start)
                refresh()
            }
            .show()
    }
}
