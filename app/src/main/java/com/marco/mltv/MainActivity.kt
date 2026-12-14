package com.marco.mltv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@UnstableApi
class MainActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var rvCatDrawer: RecyclerView
    private lateinit var rvChannels: RecyclerView
    private lateinit var status: TextView
    private lateinit var drawer: View
    private lateinit var drawerActions: android.view.ViewGroup   // bande de boutons du menu
    private lateinit var tvCurCat: TextView

    private lateinit var tvClock: TextView
    private val clockFmt = SimpleDateFormat("EEE d MMM 'à' HH:mm", Locale.FRANCE)
    private val clockTick = object : Runnable {
        override fun run() {
            tvClock.text = clockFmt.format(Date()).replaceFirstChar { it.uppercase() }
            mainHandler.postDelayed(this, 30000)
        }
    }
    private fun startClock() { mainHandler.post(clockTick) }

    private lateinit var rvProgs: RecyclerView
    private lateinit var tvChHeader: TextView
    private lateinit var tvDetailTitle: TextView
    private lateinit var tvDetailTime: TextView
    private lateinit var tvDetailDesc: TextView
    private lateinit var pbDetail: ProgressBar
    private lateinit var progAdapter: EpgProgAdapter
    private val hm = SimpleDateFormat("HH:mm", Locale.FRANCE)
    private var curChannel: Channel? = null

    private lateinit var groupAdapter: GroupAdapter
    private lateinit var channelAdapter: ChannelAdapter

    private var allChannels: List<Channel> = emptyList()
    private var groups: List<String> = listOf("Tout")
    private var curGroup: String = "★ Favoris"
    private var curEpgId: String = ""
    private var curName: String = ""
    private var curStreamId: Int = -1
    private var curArchive: Boolean = false
    private var curUrl: String = ""
    private var keepPreviewAlive = false   // plein écran live en cours : préview gardée en lecture (muette)
    private var search: String = ""
    private var movingCat: String? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingPreview: Runnable? = null

    /** Aperçu auto : lance la chaîne survolée après une courte pause (anti-rafale au scroll). */
    private fun schedulePreview(c: Channel) {
        pendingPreview?.let { mainHandler.removeCallbacks(it) }
        if (c.url == curUrl) return
        val r = Runnable { if (c.url != curUrl) play(c) }
        pendingPreview = r
        mainHandler.postDelayed(r, 420)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.apply(this)
        setContentView(R.layout.activity_main)

        playerView = findViewById(R.id.player_view)
        rvCatDrawer = findViewById(R.id.rv_catdrawer)
        rvChannels = findViewById(R.id.rv_channels)
        status = findViewById(R.id.tv_status)
        drawer = findViewById(R.id.drawer)
        drawerActions = findViewById(R.id.drawer_actions)
        tvCurCat = findViewById(R.id.tv_curcat)
        tvClock = findViewById(R.id.tv_clock)
        startClock()
        rvProgs = findViewById(R.id.rv_progs)
        tvChHeader = findViewById(R.id.tv_ch_header)
        tvDetailTitle = findViewById(R.id.tv_detail_title)
        tvDetailTime = findViewById(R.id.tv_detail_time)
        tvDetailDesc = findViewById(R.id.tv_detail_desc)
        pbDetail = findViewById(R.id.pb_detail)

        findViewById<Button>(R.id.btn_cats).setOnClickListener { openDrawer() }

        findViewById<Button>(R.id.btn_search).setOnClickListener { showSearchDialog() }

        findViewById<Button>(R.id.btn_sources).setOnClickListener {
            val i = Intent(this, SourceActivity::class.java)
            i.putExtra("edit", true)
            startActivity(i)
            finish()
        }

        findViewById<Button>(R.id.btn_films).setOnClickListener {
            if (Store.type(this) == "xtream") {
                startActivity(Intent(this, MovieActivity::class.java))
            } else {
                Toast.makeText(this, "Disponible uniquement en Xtream", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btn_series).setOnClickListener {
            if (Store.type(this) == "xtream") {
                startActivity(Intent(this, SeriesListActivity::class.java))
            } else {
                Toast.makeText(this, "Disponible uniquement en Xtream", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btn_reminders).setOnClickListener {
            startActivity(Intent(this, RemindersActivity::class.java))
        }

        findViewById<EditText>(R.id.et_search).addTextChangedListener { e ->
            search = e?.toString() ?: ""
            render()
        }

        rvCatDrawer.layoutManager = LinearLayoutManager(this)
        rvChannels.layoutManager = LinearLayoutManager(this)
        rvProgs.layoutManager = LinearLayoutManager(this)

        progAdapter = EpgProgAdapter(
            emptyList(),
            onReplay = { prog -> replay(prog) },
            onFocus = { prog -> showDetails(prog) },
            onLongClick = { prog -> showProgMenu(prog) }
        )
        rvProgs.adapter = progAdapter

        groupAdapter = GroupAdapter(
            groups, curGroup,
            onClick = { g -> openGroup(g) },
            onLongClick = { g -> showGroupMenu(g) },
            isLocked = { g -> Store.isGroupLocked(this, g) }
        )
        rvCatDrawer.adapter = groupAdapter

        channelAdapter = ChannelAdapter(
            emptyList(),
            favUrls = { Store.favorites(this) },
            nowTitle = { id -> Epg.nowTitle(id) },
            onClick = { c ->
                if (c.url == curUrl) {
                    // 2e appui sur la chaîne déjà lancée → plein écran
                    openFullscreen()
                } else {
                    // 1er appui → lecture dans la vue liste
                    play(c)
                }
            },
            onLongClick = { c -> showChannelMenu(c) }
        )
        rvChannels.adapter = channelAdapter

        player = PlayerFactory.create(this)
        playerView.player = player
        playerView.useController = false
        player?.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                mainHandler.postDelayed({
                    player?.let { it.seekToDefaultPosition(); it.prepare(); it.playWhenReady = true }
                }, 1500)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // garde l'ecran allume pendant la lecture (sinon la box s'endort par inactivite)
                if (isPlaying) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        })

        loadChannels()
        Updater.checkAsync(this)
    }

    private fun loadChannels() {
        status.text = "Chargement…"
        Thread {
            try {
                val list = ChannelRepository.load(this)
                mainHandler.post {
                    allChannels = list
                    buildGroups()
                    render()
                    // restaure la dernière chaîne regardée (survit à la recréation de l'activité),
                    // sinon la première de la liste
                    val saved = Store.lastChannel(this)
                    val savedCh = if (saved.isNotEmpty()) allChannels.firstOrNull { it.url == saved } else null
                    if (savedCh != null) {
                        // si la chaîne n'est pas dans le groupe courant, bascule sur « Tout »
                        if (currentFiltered().none { it.url == saved }) {
                            curGroup = "Tout"
                            render()
                        }
                        play(savedCh)
                        rvChannels.postDelayed({ focusCurrentChannel() }, 250)
                    } else {
                        currentFiltered().firstOrNull()?.let { play(it) }
                        rvChannels.requestFocus()
                    }
                    loadEpg()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    status.text = "Erreur : ${e.message}\nAppuie sur « Sources » pour vérifier."
                }
            }
        }.start()
    }

    // TEST (temporaire) : EPG entièrement désactivé pour isoler la cause des coupures.
    // Aucun téléchargement, aucune analyse, aucune carte en mémoire. Si le direct devient
    // stable, la cause est l'EPG ; sinon elle est ailleurs (lecteur/réseau).
    private val EPG_DISABLED_FOR_TEST = false

    private fun loadEpg() {
        if (EPG_DISABLED_FOR_TEST) return
        if (Store.type(this) != "xtream" || Epg.loaded) {
            if (Epg.loaded) {
                channelAdapter.update(currentFiltered())
                curChannel?.let { loadChannelEpg(it) }
            }
            return
        }
        val cacheFile = java.io.File(filesDir, "epg.bin")
        java.io.File(filesDir, "epg.xml").delete()   // ménage : ancien cache XML (volumineux) devenu inutile
        Thread {
            // priorité basse : le téléchargement EPG ne doit jamais priver la vidéo en direct
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            // 1) cache disque -> EPG affiché immédiatement, sans attendre le réseau
            val fromCache = Epg.loadFromCache(cacheFile)
            if (fromCache) mainHandler.post {
                channelAdapter.update(currentFiltered())
                curChannel?.let { loadChannelEpg(it) }
            }
            // 2) rafraîchissement SEULEMENT si pas de cache ou cache vieux de plus de 12 h.
            //    Évite de re-télécharger ~44 Mo à chaque lancement (ce qui saturait la bande
            //    passante et faisait figer le direct par à-coups).
            val stale = Epg.cacheAgeMs(cacheFile) > 24L * 3600_000L   // 1 fois par jour
            if (!fromCache || stale) {
                try {
                    Epg.refresh(Store.host(this), Store.user(this), Store.pass(this), cacheFile)
                    mainHandler.post {
                        channelAdapter.update(currentFiltered())
                        curChannel?.let { loadChannelEpg(it) }
                    }
                } catch (e: Exception) {
                    // EPG indisponible : on garde ce qu'on a (cache), pas de blocage
                }
            }
        }.start()
    }

    private fun buildGroups() {
        val present = LinkedHashSet<String>()
        for (c in allChannels) present.add(c.group)
        val hidden = Store.hiddenGroups(this)
        val saved = Store.groupOrder(this)
        val ordered = ArrayList<String>()
        for (g in saved) if (present.contains(g) && !ordered.contains(g)) ordered.add(g)
        for (g in present) if (!ordered.contains(g)) ordered.add(g)
        val list = ArrayList<String>()
        list.add("Tout")
        list.add("★ Favoris")
        list.addAll(ordered.filter { !hidden.contains(it) })
        groups = list
    }

    private fun currentFiltered(): List<Channel> {
        val favs = Store.favorites(this)
        val hiddenCh = Store.hiddenChannels(this)
        val hiddenGrp = Store.hiddenGroups(this)
        val base = applyOrder(
            allChannels.filter { !hiddenCh.contains(it.url) && !hiddenGrp.contains(it.group) }
        )
        val byGroup = when (curGroup) {
            "Tout" -> base
            "★ Favoris" -> base.filter { favs.contains(it.url) }
            else -> base.filter { it.group == curGroup }
        }
        return if (search.isBlank()) byGroup
        else byGroup.filter { it.name.contains(search, ignoreCase = true) }
    }

    private fun applyOrder(list: List<Channel>): List<Channel> {
        val order = Store.channelOrder(this)
        if (order.isEmpty()) return list
        val idx = HashMap<String, Int>()
        for ((i, u) in order.withIndex()) idx[u] = i
        return list.sortedBy { idx[it.url] ?: Int.MAX_VALUE }
    }

    private fun render() {
        if (!groups.contains(curGroup)) curGroup = "Tout"
        groupAdapter.update(groups, curGroup)
        renderList()
    }

    private fun renderList() {
        tvCurCat.text = curGroup
        val filtered = currentFiltered()
        channelAdapter.positional = (curGroup == "★ Favoris")   // favoris numérotés 1…N
        channelAdapter.update(filtered)
        status.text = "${filtered.size} chaîne" + if (filtered.size > 1) "s" else ""
    }

    // Bouquets déverrouillés pour la session en cours (le code est redemandé au prochain démarrage)
    private val unlockedGroups = HashSet<String>()

    /** Ouvre un bouquet, en demandant le code s'il est verrouillé. */
    private fun openGroup(g: String) {
        if (Store.isGroupLocked(this, g) && !unlockedGroups.contains(g)) {
            promptPin("🔒 $g", "Entrez le code pour accéder à ce bouquet") { entered ->
                if (entered == Store.lockPin(this)) {
                    unlockedGroups.add(g)
                    curGroup = g; groupAdapter.setCurrent(g); renderList()
                } else {
                    Toast.makeText(this, "Code incorrect", Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        curGroup = g; groupAdapter.setCurrent(g); renderList()
    }

    private fun showGroupMenu(g: String) {
        if (g == "Tout" || g == "★ Favoris") return
        val hidden = Store.isGroupHidden(this, g)
        val locked = Store.isGroupLocked(this, g)
        val items = arrayOf(
            "Déplacer (haut/bas)",
            if (hidden) "Afficher" else "Masquer",
            if (locked) "🔓 Déverrouiller" else "🔒 Verrouiller"
        )
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle(g)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> startMove(g)
                    1 -> {
                        Store.toggleHiddenGroup(this, g)
                        if (curGroup == g) curGroup = "Tout"
                        buildGroups()
                        render()
                    }
                    2 -> if (locked) requestUnlockGroup(g) else lockGroup(g)
                }
            }
            .show()
    }

    /** Verrouille un bouquet (crée le code à la première utilisation). */
    private fun lockGroup(g: String) {
        if (Store.lockPin(this) == null) {
            promptNewPin { pin ->
                Store.setLockPin(this, pin)
                Store.setGroupLocked(this, g, true)
                unlockedGroups.remove(g)
                groupAdapter.notifyDataSetChanged()
                Toast.makeText(this, "Bouquet verrouillé", Toast.LENGTH_SHORT).show()
            }
        } else {
            Store.setGroupLocked(this, g, true)
            unlockedGroups.remove(g)
            groupAdapter.notifyDataSetChanged()
            Toast.makeText(this, "Bouquet verrouillé", Toast.LENGTH_SHORT).show()
        }
    }

    /** Retire le verrou d'un bouquet (code requis). */
    private fun requestUnlockGroup(g: String) {
        promptPin("🔓 Déverrouiller", "Entrez le code pour retirer le verrou") { entered ->
            if (entered == Store.lockPin(this)) {
                Store.setGroupLocked(this, g, false)
                unlockedGroups.add(g)
                groupAdapter.notifyDataSetChanged()
                Toast.makeText(this, "Verrou retiré", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Code incorrect", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Champ de saisie d'un code de 4 chiffres : bloque le 5e chiffre et masque le clavier
     *  dès le 4e chiffre (pour laisser voir les boutons Annuler/Valider). */
    private fun pinEditText(masked: Boolean): EditText = EditText(this).apply {
        inputType = if (masked)
            android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else android.text.InputType.TYPE_CLASS_NUMBER
        filters = arrayOf(android.text.InputFilter.LengthFilter(4))   // 4 chiffres maximum
        hint = "4 chiffres"
        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.txt))
        setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.muted))
        addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                if ((s?.length ?: 0) >= 4) {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    imm.hideSoftInputFromWindow(windowToken, 0)   // on cache le clavier -> boutons visibles
                    clearFocus()
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    private fun pinContainer(input: EditText): FrameLayout = FrameLayout(this).apply {
        val pad = (20 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, 0); addView(input)
    }

    /** Demande un code existant (masqué). */
    private fun promptPin(title: String, message: String, onOk: (String) -> Unit) {
        val input = pinEditText(masked = true)
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle(title)
            .setMessage(message)
            .setView(pinContainer(input))
            .setPositiveButton("Valider") { _, _ -> onOk(input.text?.toString()?.trim().orEmpty()) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    /** Crée un nouveau code (visible, exactement 4 chiffres). */
    private fun promptNewPin(onOk: (String) -> Unit) {
        val input = pinEditText(masked = false)
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle("Créer un code")
            .setMessage("Code à 4 chiffres pour protéger les bouquets verrouillés. Notez-le : il n'y a pas de récupération.")
            .setView(pinContainer(input))
            .setPositiveButton("Créer") { _, _ ->
                val pin = input.text?.toString()?.trim().orEmpty()
                if (pin.length == 4) onOk(pin)
                else Toast.makeText(this, "Le code doit faire 4 chiffres", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    // ---- Menu et déplacement d'une CHAÎNE (appui long dans la liste) ----
    private var movingChUrl: String? = null

    private fun showChannelMenu(c: Channel) {
        val isFav = Store.isFavorite(this, c.url)
        val items = arrayOf(
            if (isFav) "Retirer des favoris" else "Ajouter aux favoris",
            "Déplacer (haut/bas)",
            "Masquer"
        )
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle(c.name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        Store.toggleFavorite(this, c.url)
                        renderList()
                        refocusChannel(c.url)
                        Toast.makeText(
                            this,
                            if (Store.isFavorite(this, c.url)) "Ajouté aux favoris" else "Retiré des favoris",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    1 -> startMoveChannel(c.url)
                    2 -> {
                        Store.toggleHiddenChannel(this, c.url)
                        renderList()
                        Toast.makeText(this, "Chaîne masquée (restauration dans ⚙ Réglages)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun refocusChannel(url: String) {
        val list = currentFiltered()
        val idx = list.indexOfFirst { it.url == url }
        if (idx >= 0) {
            (rvChannels.layoutManager as LinearLayoutManager)
                .scrollToPositionWithOffset(idx, rvChannels.height / 3)
            tryFocusChannel(idx, 0)
        }
    }

    private fun startMoveChannel(url: String) {
        movingChUrl = url
        Toast.makeText(this, "Haut/Bas pour déplacer, OK pour valider", Toast.LENGTH_SHORT).show()
    }

    private fun endMoveChannel() {
        movingChUrl = null
    }

    private fun moveChannelStep(up: Boolean) {
        val url = movingChUrl ?: return
        val filtered = currentFiltered()
        val from = filtered.indexOfFirst { it.url == url }
        if (from < 0) return
        val to = if (up) from - 1 else from + 1
        if (to < 0 || to > filtered.lastIndex) return
        val neighborUrl = filtered[to].url
        // on réordonne l'ordre GLOBAL de toutes les chaînes
        val global = applyOrder(allChannels).map { it.url }.toMutableList()
        global.remove(url)
        val insertAt = global.indexOf(neighborUrl)
        if (insertAt < 0) return
        global.add(if (up) insertAt else insertAt + 1, url)
        Store.setChannelOrder(this, global)
        renderList()
        refocusChannel(url)
    }

    private fun startMove(g: String) {
        if (g == "Tout" || g == "★ Favoris") return
        movingCat = g
        groupAdapter.setMoving(g)
        Toast.makeText(this, "Haut/Bas pour déplacer, OK pour valider", Toast.LENGTH_SHORT).show()
    }

    private fun endMove() {
        movingCat = null
        groupAdapter.setMoving(null)
    }

    private fun moveStep(up: Boolean) {
        val g = movingCat ?: return
        val from = groups.indexOf(g)
        val to = if (up) from - 1 else from + 1
        // 0 et 1 = "Tout" et "★ Favoris", on ne déplace pas au-dessus
        if (from < 0 || to < 2 || to > groups.lastIndex) return
        val list = groups.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        groups = list
        groupAdapter.moveItem(from, to)
        Store.setGroupOrder(this, groups.filter { it != "Tout" && it != "★ Favoris" })
    }

    private fun openDrawer() {
        drawer.visibility = View.VISIBLE
        // on se cale sur le bouquet AFFICHÉ (curGroup), pas sur le groupe d'origine de la chaîne
        val idx = groups.indexOf(curGroup)
        if (idx < 0) {
            rvCatDrawer.requestFocus()
            return
        }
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
        rvChannels.requestFocus()
    }

    /** Recherche d'une chaîne par son nom (depuis le menu). */
    private fun showSearchDialog() {
        val input = EditText(this).apply {
            setText(search)
            setSelection(search.length)
            hint = "Nom de chaîne…"
            setSingleLine()
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.txt))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.muted))
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle("Rechercher une chaîne")
            .setView(container)
            .setPositiveButton("Rechercher") { _, _ ->
                search = input.text?.toString()?.trim().orEmpty()
                if (search.isNotEmpty()) curGroup = "Tout"   // chercher dans toutes les chaînes
                closeDrawer()
                render()
                rvChannels.post { tryFocusChannel(0, 0) }
            }
            .setNeutralButton("Effacer") { _, _ ->
                search = ""
                closeDrawer()
                render()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun firstFocusable(vg: android.view.ViewGroup): View? {
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c.isFocusable && c.visibility == View.VISIBLE) return c
        }
        return null
    }

    private fun lastFocusable(vg: android.view.ViewGroup): View? {
        for (i in vg.childCount - 1 downTo 0) {
            val c = vg.getChildAt(i)
            if (c.isFocusable && c.visibility == View.VISIBLE) return c
        }
        return null
    }

    /** Vrai si [v] est [parent] ou l'un de ses descendants. */
    private fun isDescendant(v: View?, parent: View): Boolean {
        var p: View? = v
        while (p != null) {
            if (p === parent) return true
            p = p.parent as? View
        }
        return false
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
            if (movingChUrl != null) {
                when (kc) {
                    KeyEvent.KEYCODE_DPAD_UP -> moveChannelStep(true)
                    KeyEvent.KEYCODE_DPAD_DOWN -> moveChannelStep(false)
                    else -> endMoveChannel()
                }
                return true
            }
            // Saisie numérique : taper un numéro sélectionne la chaîne à cette position
            if (drawer.visibility != View.VISIBLE && currentFocus !is EditText) {
                val digit = digitOf(kc)
                if (digit >= 0) { onDigit(digit); return true }
            }
            // Boucle la liste des chaînes dans les deux sens (fin <-> début) pour rester
            // dans la catégorie (la barre du haut a été retirée de la liste).
            if (drawer.visibility != View.VISIBLE
                && (kc == KeyEvent.KEYCODE_DPAD_DOWN || kc == KeyEvent.KEYCODE_DPAD_UP)
                && isDescendant(currentFocus, rvChannels)
            ) {
                val fc = rvChannels.focusedChild
                val pos = if (fc != null) rvChannels.getChildAdapterPosition(fc) else RecyclerView.NO_POSITION
                val last = currentFiltered().lastIndex
                if (pos != RecyclerView.NO_POSITION && last >= 0) {
                    if (kc == KeyEvent.KEYCODE_DPAD_DOWN && pos >= last) { focusChannelAt(0); return true }
                    if (kc == KeyEvent.KEYCODE_DPAD_UP && pos <= 0) { focusChannelAt(last); return true }
                }
            }
            // Le défilement du guide reste dans le guide (ne bascule pas vers la liste des chaînes).
            // On sort du guide avec Gauche.
            if (drawer.visibility != View.VISIBLE
                && (kc == KeyEvent.KEYCODE_DPAD_DOWN || kc == KeyEvent.KEYCODE_DPAD_UP)
                && isDescendant(currentFocus, rvProgs)
            ) {
                val cur = currentFocus
                val dir = if (kc == KeyEvent.KEYCODE_DPAD_DOWN) View.FOCUS_DOWN else View.FOCUS_UP
                val next = cur?.focusSearch(dir)
                if (next != null && !isDescendant(next, rvProgs)) return true
            }
            if (drawer.visibility == View.VISIBLE) {
                if (kc == KeyEvent.KEYCODE_BACK) {
                    closeDrawer()
                    return true
                }
                if (kc == KeyEvent.KEYCODE_DPAD_DOWN || kc == KeyEvent.KEYCODE_DPAD_UP) {
                    val cur = currentFocus
                    val dir = if (kc == KeyEvent.KEYCODE_DPAD_DOWN) View.FOCUS_DOWN else View.FOCUS_UP
                    val next = cur?.focusSearch(dir)
                    // Dans la bande de boutons : rester dans les boutons et boucler (dernier <-> premier),
                    // sans basculer dans les catégories (on y va avec Droite).
                    if (isDescendant(cur, drawerActions)) {
                        if (next == null || !isDescendant(next, drawerActions)) {
                            val target = if (kc == KeyEvent.KEYCODE_DPAD_DOWN)
                                firstFocusable(drawerActions) else lastFocusable(drawerActions)
                            target?.requestFocus()
                            return true
                        }
                    } else if (next != null && !isDescendant(next, drawer)) {
                        // ailleurs dans le menu (bouquets) : ne pas sortir du menu
                        return true
                    }
                }
                if (kc == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    // sur les bouquets (rien à droite dans le tiroir) → fermer ;
                    // sur le bandeau d'actions → laisser le focus rejoindre les bouquets
                    if (isDescendant(currentFocus, rvCatDrawer)) {
                        closeDrawer()
                        return true
                    }
                }
            } else if (kc == KeyEvent.KEYCODE_DPAD_LEFT) {
                val cur = currentFocus
                // Depuis le guide (grille des programmes) : revenir sur la chaîne en cours
                if (isDescendant(cur, rvProgs)) {
                    if (curUrl.isNotEmpty()) focusCurrentChannel() else rvChannels.requestFocus()
                    return true
                }
                if (cur !is EditText) {
                    val next = cur?.focusSearch(View.FOCUS_LEFT)
                    if (next == null || next === cur) {
                        openDrawer()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---- Saisie numérique (sélection d'une chaîne par sa position) ----
    private var numBuffer = ""
    private var numToast: android.widget.Toast? = null
    private val numCommit = Runnable { commitNumber() }

    private fun digitOf(kc: Int): Int = when (kc) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> kc - KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> kc - KeyEvent.KEYCODE_NUMPAD_0
        else -> -1
    }

    private fun onDigit(d: Int) {
        numBuffer += d.toString()
        if (numBuffer.length > 4) numBuffer = numBuffer.takeLast(4)
        numToast?.cancel()
        numToast = android.widget.Toast.makeText(this, "➜  $numBuffer", android.widget.Toast.LENGTH_SHORT)
            .also { it.show() }
        mainHandler.removeCallbacks(numCommit)
        mainHandler.postDelayed(numCommit, 1300)
    }

    private fun commitNumber() {
        val n = numBuffer.toIntOrNull()
        numBuffer = ""
        numToast?.cancel(); numToast = null
        if (n == null || n < 1) return
        val list = currentFiltered()
        if (n <= list.size) {
            val c = list[n - 1]
            play(c)
            refocusChannel(c.url)
        } else {
            android.widget.Toast.makeText(this, "Numéro $n hors liste", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ---- Rappels de programmes (appui long dans le guide) ----
    private fun showProgMenu(p: Epg.Prog) {
        val ch = guideChannel ?: return
        if (p.start <= System.currentTimeMillis()) {
            Toast.makeText(this, "Rappel possible seulement pour un programme à venir", Toast.LENGTH_SHORT).show()
            return
        }
        val already = Store.hasReminder(this, ch.url, p.start)
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle(p.title)
            .setItems(arrayOf(if (already) "Retirer le rappel" else "⏰ À rappeler")) { _, _ ->
                if (already) {
                    Store.removeReminder(this, ch.url, p.start)
                    Toast.makeText(this, "Rappel retiré", Toast.LENGTH_SHORT).show()
                } else {
                    Store.addReminder(this, Reminder(ch.url, ch.name, p.title, p.start))
                    val hm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE).format(java.util.Date(p.start))
                    Toast.makeText(this, "Rappel ajouté pour $hm", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private var reminderDialogShowing = false
    private val reminderCheck = object : Runnable {
        override fun run() {
            checkReminders()
            mainHandler.postDelayed(this, 30_000)
        }
    }

    private fun checkReminders() {
        val now = System.currentTimeMillis()
        val all = Store.reminders(this)
        // purge des rappels dont l'heure est largement passée (appli fermée à ce moment-là)
        all.filter { now >= it.start + 5 * 60_000 }.forEach { Store.removeReminder(this, it.channelUrl, it.start) }
        if (reminderDialogShowing) return
        val due = Store.reminders(this)
            .filter { it.start - 60_000 <= now && now < it.start + 5 * 60_000 }
            .minByOrNull { it.start } ?: return
        Store.removeReminder(this, due.channelUrl, due.start)   // évite les re-déclenchements
        reminderDialogShowing = true
        AlertDialog.Builder(this, R.style.MLTVDialog)
            .setTitle("⏰ Rappel")
            .setMessage("« ${due.title} » commence sur ${due.channelName}.")
            .setPositiveButton("Regarder") { _, _ -> goToChannel(due.channelUrl) }
            .setNegativeButton("Plus tard", null)
            .setOnDismissListener { reminderDialogShowing = false }
            .show()
    }

    private fun goToChannel(url: String) {
        val c = allChannels.firstOrNull { it.url == url } ?: return
        if (currentFiltered().none { it.url == url }) { curGroup = "Tout"; render() }
        play(c)
        refocusChannel(url)
    }

    private fun play(c: Channel) {
        val p = player ?: return
        curChannel = c
        curEpgId = c.epgId
        curName = c.name
        curStreamId = c.streamId
        curArchive = c.archive
        curUrl = c.url
        Store.setLastChannel(this, c.url)
        p.setMediaItem(PlayerFactory.liveItem(c.url))   // direct : vitesse figée (anti à-coups)
        p.prepare()
        p.playWhenReady = true
        loadChannelEpg(c)
    }

    private var guideChannel: Channel? = null

    private fun loadChannelEpg(c: Channel) {
        guideChannel = c
        tvChHeader.text = (if (c.num > 0) "${c.num}  " else "") + c.name
        val progs = Epg.list(c.epgId)
        progAdapter.update(progs, c.archive)
        val now = System.currentTimeMillis()
        val idx = progs.indexOfFirst { it.start <= now && now < it.stop }
        when {
            idx >= 0 -> {
                (rvProgs.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(idx, 0)
                showDetails(progs[idx])
            }
            progs.isNotEmpty() -> showDetails(progs[0])
            else -> {
                tvDetailTitle.text = c.name
                tvDetailTime.text = ""
                tvDetailDesc.text = "Pas de guide pour cette chaîne."
                pbDetail.progress = 0
            }
        }
    }

    private fun showDetails(p: Epg.Prog) {
        tvDetailTitle.text = p.title
        val durMin = ((p.stop - p.start) / 60000L).toInt()
        tvDetailTime.text = "${hm.format(Date(p.start))} – ${hm.format(Date(p.stop))}  ·  $durMin min"
        val total = (p.stop - p.start).coerceAtLeast(1L)
        pbDetail.progress = (((System.currentTimeMillis() - p.start) * 100) / total).toInt().coerceIn(0, 100)
        tvDetailDesc.text = p.desc
    }

    private fun replay(prog: Epg.Prog) {
        val c = curChannel ?: return
        if (c.streamId < 0) return
        val dur = ((prog.stop - prog.start) / 60000L).toInt().coerceAtLeast(1)
        val url = XtreamClient.catchupUrl(Store.host(this), Store.user(this), Store.pass(this), c.streamId, prog.start, dur)
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("url", url)
                .putExtra("title", "⟲ " + prog.title)
                .putExtra("catchup", true)
        )
    }

    private fun openFullscreen() {
        if (curUrl.isEmpty()) return
        // plein écran live : on garde la préview en lecture (muette) pour un retour sans répétition
        keepPreviewAlive = true
        val list = currentFiltered()
        val idx = list.indexOfFirst { it.url == curUrl }
        LiveSession.channels = list
        LiveSession.index = if (idx >= 0) idx else 0
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("url", curUrl)
                .putExtra("title", curName)
                .putExtra("live", true)
                .putExtra("epgId", curEpgId)
                .putExtra("positional", curGroup == "★ Favoris")
        )
    }


    override fun onResume() {
        super.onResume()
        var reconnectedLive = false
        mainHandler.removeCallbacks(reminderCheck)
        mainHandler.post(reminderCheck)   // vérifie les rappels régulièrement
        // au retour d'un écran lancé depuis le tiroir (Films, Séries, À rappeler, Réglages),
        // on referme le tiroir pour revenir à la liste
        if (drawer.visibility == View.VISIBLE) drawer.visibility = View.GONE
        if (allChannels.isNotEmpty()) {
            buildGroups()
            render()
            // synchronise avec la dernière chaîne zappée en plein écran
            val ls = LiveSession.channels
            val li = LiveSession.index
            if (ls.isNotEmpty() && li in ls.indices && ls[li].url != curUrl) {
                play(ls[li])
                reconnectedLive = true
            }
            // au retour (plein écran, Films, Séries…) : le cadre revient sur la chaîne en lecture.
            // Android pose son focus auto (chaîne 1) APRÈS onResume ; on réapplique donc
            // notre focus après un court délai (pour passer après lui) ET au focus fenêtre.
            if (curUrl.isNotEmpty()) {
                focusCurrentPending = true
                rvChannels.postDelayed({ runPendingFocus() }, 250)
            }
        }
        if (curUrl.isNotEmpty()) player?.let {
            when {
                reconnectedLive -> { /* play(ls[li]) a déjà rebranché le direct (zap en plein écran) */ }
                keepPreviewAlive -> {
                    // la préview a continué au direct pendant le plein écran : on réactive juste le son,
                    // pas de reconnexion -> aucune répétition.
                    it.volume = 1f
                }
                else -> {
                    // retour de Films/Séries/arrière-plan (préview en pause) : reconnexion au direct
                    it.setMediaItem(PlayerFactory.liveItem(curUrl))
                    it.prepare()
                    it.volume = 1f
                }
            }
            it.playWhenReady = true
        }
        keepPreviewAlive = false
    }

    private var focusCurrentPending = false

    /** Exécuté une seule fois par retour (le 1er des 2 déclencheurs consomme le drapeau). */
    private fun runPendingFocus() {
        if (!focusCurrentPending) return
        focusCurrentPending = false
        if (curUrl.isNotEmpty()) focusCurrentChannel()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && focusCurrentPending) {
            rvChannels.postDelayed({ runPendingFocus() }, 250)
        }
    }

    private var focusAttachListener: RecyclerView.OnChildAttachStateChangeListener? = null

    private fun focusCurrentChannel() {
        val target = curUrl
        val idx = currentFiltered().indexOfFirst { it.url == target }
        if (idx < 0) return
        val lm = rvChannels.layoutManager as LinearLayoutManager
        lm.scrollToPositionWithOffset(idx, rvChannels.height / 3)

        // retire un éventuel écouteur précédent
        focusAttachListener?.let { rvChannels.removeOnChildAttachStateChangeListener(it) }
        focusAttachListener = null

        // la vue est déjà présente → on pose le cadre tout de suite
        val vh = rvChannels.findViewHolderForAdapterPosition(idx)
        if (vh != null && vh.itemView.requestFocus()) return

        // sinon on attend que la vue de la chaîne soit réellement attachée
        val l = object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                if (rvChannels.getChildAdapterPosition(view) == idx) {
                    view.requestFocus()
                    rvChannels.removeOnChildAttachStateChangeListener(this)
                    if (focusAttachListener === this) focusAttachListener = null
                }
            }
            override fun onChildViewDetachedFromWindow(view: View) {}
        }
        focusAttachListener = l
        rvChannels.addOnChildAttachStateChangeListener(l)
        // filet de sécurité temporel
        tryFocusChannel(idx, 0)
    }

    private fun focusChannelAt(idx: Int) {
        (rvChannels.layoutManager as LinearLayoutManager)
            .scrollToPositionWithOffset(idx, rvChannels.height / 3)
        tryFocusChannel(idx, 0)
    }

    private fun tryFocusChannel(idx: Int, attempt: Int) {
        val vh = rvChannels.findViewHolderForAdapterPosition(idx)
        if (vh != null && vh.itemView.requestFocus()) {
            focusAttachListener?.let { rvChannels.removeOnChildAttachStateChangeListener(it) }
            focusAttachListener = null
            return
        }
        if (attempt >= 15) return
        if (vh == null) {
            (rvChannels.layoutManager as LinearLayoutManager)
                .scrollToPositionWithOffset(idx, rvChannels.height / 3)
        }
        rvChannels.postDelayed({ tryFocusChannel(idx, attempt + 1) }, 70)
    }


    override fun onStop() {
        super.onStop()
        player?.let {
            if (keepPreviewAlive) {
                // plein écran live : la préview continue d'avancer au direct, mais en muet
                // (pas de double son) -> au retour elle est déjà au direct, sans répétition.
                it.volume = 0f
            } else {
                // films/séries/arrière-plan : on met en pause (pas de flux live inutile)
                it.pause()
            }
        }
        mainHandler.removeCallbacks(reminderCheck)
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(clockTick)
        player?.release()
        player = null
    }
}
