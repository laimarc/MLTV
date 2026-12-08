package com.marco.mltv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Grille des films (VOD Xtream) avec catégories. */
class MovieActivity : AppCompatActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var adapter: PosterAdapter<VodItem>
    private lateinit var catAdapter: GroupAdapter
    private lateinit var drawer: View
    private lateinit var rvCatDrawer: RecyclerView
    private lateinit var rvGrid: RecyclerView

    private var all: List<VodItem> = emptyList()
    private var cats: List<String> = listOf("Tout")
    private var curCat: String = "Tout"
    private var search: String = ""
    private var movingCat: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.apply(this)
        setContentView(R.layout.activity_grid)

        findViewById<TextView>(R.id.tv_header).text = "Films"
        status = findViewById(R.id.tv_status)
        drawer = findViewById(R.id.drawer)
        findViewById<Button>(R.id.btn_sort).setOnClickListener { showSortMenu() }

        rvGrid = findViewById(R.id.rv_grid)
        rvGrid.layoutManager = GridLayoutManager(this, spanCount())

        adapter = PosterAdapter(
            emptyList(),
            titleOf = { it.name },
            posterOf = { it.poster },
            onClick = { v ->
                startActivity(
                    Intent(this, MovieDetailActivity::class.java)
                        .putExtra("url", v.url)
                        .putExtra("title", v.name)
                        .putExtra("name", v.name)
                        .putExtra("poster", v.poster)
                        .putExtra("streamId", v.streamId)
                )
            },
            isWatched = { Store.isWatched(this, it.url) }
        )
        rvGrid.adapter = adapter

        rvCatDrawer = findViewById(R.id.rv_catdrawer)
        rvCatDrawer.layoutManager = LinearLayoutManager(this)
        catAdapter = GroupAdapter(
            cats, curCat,
            onClick = { c -> curCat = c; catAdapter.setCurrent(c); renderGrid() },
            onLongClick = { c -> showCatMenu(c) }
        )
        rvCatDrawer.adapter = catAdapter

        findViewById<EditText>(R.id.et_search).addTextChangedListener { e ->
            search = e?.toString() ?: ""
            render()
        }

        Thread {
            try {
                val list = XtreamClient.fetchVod(Store.host(this), Store.user(this), Store.pass(this))
                mainHandler.post {
                    all = list
                    buildCats()
                    curCat = "Tout"
                    render()
                    rvGrid.requestFocus()
                }
            } catch (e: Exception) {
                mainHandler.post { status.text = "Erreur : ${e.message}" }
            }
        }.start()
    }

    private fun buildCats() {
        val ordered = orderedRealVodCats()
        val hidden = Store.hiddenVodCats(this)
        val list = ArrayList<String>()
        list.add("Tout")
        list.add(WATCH)
        list.add(HIST)
        list.addAll(ordered.filter { !hidden.contains(it) })
        cats = list
    }

    /** Catégorie par défaut : la 1re vraie catégorie (après les rubriques fixes). */
    private fun defaultCat(): String? = cats.firstOrNull { it !in fixedCats }

    companion object {
        const val WATCH = "★ À regarder"
        const val HIST = "⟳ Historique"
        val fixedCats = setOf("Tout", WATCH, HIST)
    }

    private fun orderedRealVodCats(): MutableList<String> {
        val present = LinkedHashSet<String>()
        for (v in all) present.add(v.group)
        val saved = Store.vodCatOrder(this)
        val out = ArrayList<String>()
        for (g in saved) if (present.contains(g) && !out.contains(g)) out.add(g)
        for (g in present) if (!out.contains(g)) out.add(g)
        return out
    }

    private fun showCatMenu(c: String) {
        if (c in fixedCats) return
        val hidden = Store.isVodCatHidden(this, c)
        val items = arrayOf("Déplacer (haut/bas)", if (hidden) "Afficher" else "Masquer")
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle(c)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> startMove(c)
                    1 -> {
                        Store.toggleHiddenVodCat(this, c)
                        if (curCat == c) curCat = "Tout"
                        buildCats()
                        render()
                    }
                }
            }
            .show()
    }

    private fun startMove(c: String) {
        if (c in fixedCats) return
        movingCat = c
        catAdapter.setMoving(c)
    }

    private fun endMove() {
        movingCat = null
        catAdapter.setMoving(null)
    }

    private fun moveStep(up: Boolean) {
        val c = movingCat ?: return
        val from = cats.indexOf(c)
        val to = if (up) from - 1 else from + 1
        if (from < 0 || to < fixedCats.size || to > cats.lastIndex) return
        val list = cats.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        cats = list
        catAdapter.moveItem(from, to)
        Store.setVodCatOrder(this, cats.filter { it !in fixedCats })
    }

    private fun render() {
        if (!cats.contains(curCat)) curCat = "Tout"
        catAdapter.update(cats, curCat)
        renderGrid()
    }

    override fun onResume() {
        super.onResume()
        // rafraîchit les coches « déjà vu » au retour d'une lecture
        if (::adapter.isInitialized) adapter.notifyDataSetChanged()
    }

    private val sortLabels = arrayOf("Par défaut", "Date d'ajout (récent)", "Note (élevée)", "Nom (A → Z)")

    private fun showSortMenu() {
        val cur = Store.vodSort(this)
        val items = sortLabels.mapIndexed { i, s -> if (i == cur) "• $s" else s }.toTypedArray()
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle("Trier les films")
            .setItems(items) { _, which ->
                Store.setVodSort(this, which)
                renderGrid()
            }
            .show()
    }

    private fun applySort(list: List<VodItem>): List<VodItem> = when (Store.vodSort(this)) {
        1 -> list.sortedByDescending { it.added }
        2 -> list.sortedByDescending { it.rating }
        3 -> list.sortedBy { it.name.lowercase() }
        else -> list
    }

    private fun renderGrid() {
        var list = when (curCat) {
            "Tout" -> all.filter { !Store.isVodCatHidden(this, it.group) }
            WATCH -> all.filter { Store.isMovieWatch(this, it.streamId) }
            HIST -> {
                val order = Store.movieHistory(this)
                val byId = all.associateBy { it.streamId }
                order.mapNotNull { byId[it] }
            }
            else -> all.filter { it.group == curCat }
        }
        if (search.isNotBlank()) list = list.filter { it.name.contains(search, ignoreCase = true) }
        if (curCat != HIST) list = applySort(list)   // l'historique garde son ordre
        adapter.update(list)
        status.text = when {
            list.isNotEmpty() -> "${list.size} films"
            curCat == WATCH -> "Ta liste est vide — ouvre un film puis « À regarder »"
            curCat == HIST -> "Aucun film regardé pour l'instant"
            else -> "Aucun film"
        }
    }

    private fun spanCount(): Int {
        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        return (widthDp / 170).toInt().coerceIn(3, 8)
    }

    private fun openDrawer() {
        drawer.visibility = View.VISIBLE
        val idx = cats.indexOf(curCat)
        if (idx < 0) { rvCatDrawer.requestFocus(); return }
        val lm = rvCatDrawer.layoutManager as LinearLayoutManager
        lm.scrollToPositionWithOffset(idx, rvCatDrawer.height / 3)
        rvCatDrawer.post {
            rvCatDrawer.findViewHolderForAdapterPosition(idx)?.itemView?.findViewById<View>(R.id.tv_group)?.requestFocus()
                ?: rvCatDrawer.postDelayed({
                    rvCatDrawer.findViewHolderForAdapterPosition(idx)?.itemView?.findViewById<View>(R.id.tv_group)?.requestFocus()
                }, 120)
        }
    }

    private fun closeDrawer() {
        drawer.visibility = View.GONE
        rvGrid.requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val kc = event.keyCode
            if (movingCat != null) {
                when (kc) {
                    KeyEvent.KEYCODE_DPAD_UP -> moveStep(true)
                    KeyEvent.KEYCODE_DPAD_DOWN -> moveStep(false)
                    else -> endMove()
                }
                return true
            }
            if (drawer.visibility == View.VISIBLE) {
                if (kc == KeyEvent.KEYCODE_DPAD_RIGHT || kc == KeyEvent.KEYCODE_BACK) {
                    closeDrawer(); return true
                }
                if (kc == KeyEvent.KEYCODE_DPAD_LEFT) { finish(); return true }
            } else if (kc == KeyEvent.KEYCODE_DPAD_LEFT) {
                val cur = currentFocus
                if (cur !is EditText) {
                    val next = cur?.focusSearch(View.FOCUS_LEFT)
                    if (next == null || next === cur) { openDrawer(); return true }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
