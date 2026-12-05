package com.marco.mltv

import android.util.Xml
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Guide des programmes (EPG) à partir du XMLTV Xtream (xmltv.php). */
object Epg {

    data class Prog(val start: Long, val stop: Long, val title: String, val desc: String)

    @Volatile
    var loaded = false
        private set

    private var map: Map<String, List<Prog>> = emptyMap()

    // Cache binaire compact : bien plus rapide à relire que de ré-analyser 40+ Mo de XML.
    private const val CACHE_MAGIC = 0x4D4C5456   // "MLTV"
    private const val CACHE_VERSION = 2   // v2 : fenêtre réduite (-2j/+2j)

    /** Charge l'EPG depuis le cache binaire (quasi instantané, sans réseau ni ré-analyse XML). */
    @Synchronized
    fun loadFromCache(cacheFile: java.io.File): Boolean {
        if (loaded) return true
        if (!cacheFile.exists() || cacheFile.length() <= 0L) return false
        return try {
            val parsed = readBinary(cacheFile)
            if (parsed.isEmpty()) { cacheFile.delete(); return false }  // cache vide/corrompu : on l'ignore
            map = parsed
            loaded = true
            true
        } catch (e: Exception) {
            cacheFile.delete()
            false
        }
    }

    /** Âge du cache en millisecondes (Long.MAX_VALUE si absent). */
    fun cacheAgeMs(cacheFile: java.io.File): Long =
        if (cacheFile.exists()) System.currentTimeMillis() - cacheFile.lastModified() else Long.MAX_VALUE

    /** Télécharge le XMLTV, met à jour la carte en mémoire puis écrit le cache binaire.
     *  L'EPG est analysé DIRECTEMENT depuis le flux réseau : il fonctionne même si
     *  l'écriture du cache échoue (le cache n'est qu'une optimisation de démarrage). */
    @Synchronized
    fun refresh(host: String, user: String, pass: String, cacheFile: java.io.File) {
        val base = host.trimEnd('/')
        val url = "$base/xmltv.php?username=${enc(user)}&password=${enc(pass)}"
        val req = Request.Builder().url(url).build()
        val parsed = Http.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw RuntimeException("HTTP ${resp.code}")
            val stream = resp.body?.byteStream() ?: throw RuntimeException("EPG vide")
            stream.use { parse(it) }
        }
        if (parsed.isEmpty()) throw RuntimeException("EPG illisible")
        map = parsed
        loaded = true
        // écriture du cache binaire (best-effort : un échec n'empêche pas l'EPG de fonctionner)
        try { writeBinary(cacheFile, parsed) } catch (_: Exception) { try { cacheFile.delete() } catch (_: Exception) {} }
    }

    // ---------- cache binaire ----------
    private fun wstr(o: java.io.DataOutputStream, s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        o.writeInt(b.size); o.write(b)
    }

    private fun rstr(i: java.io.DataInputStream): String {
        val n = i.readInt()
        if (n < 0 || n > 4_000_000) throw java.io.IOException("chaîne invalide")
        val b = ByteArray(n); i.readFully(b); return String(b, Charsets.UTF_8)
    }

    private fun writeBinary(file: java.io.File, m: Map<String, List<Prog>>) {
        java.io.DataOutputStream(java.io.BufferedOutputStream(file.outputStream())).use { o ->
            o.writeInt(CACHE_MAGIC)
            o.writeInt(CACHE_VERSION)
            o.writeInt(m.size)
            for ((ch, list) in m) {
                wstr(o, ch)
                o.writeInt(list.size)
                for (p in list) {
                    o.writeLong(p.start); o.writeLong(p.stop)
                    wstr(o, p.title); wstr(o, p.desc)
                }
            }
        }
    }

    private fun readBinary(file: java.io.File): Map<String, List<Prog>> {
        java.io.DataInputStream(java.io.BufferedInputStream(file.inputStream())).use { i ->
            if (i.readInt() != CACHE_MAGIC || i.readInt() != CACHE_VERSION) return emptyMap()
            val n = i.readInt()
            if (n < 0 || n > 1_000_000) return emptyMap()
            val out = HashMap<String, List<Prog>>(n * 2)
            repeat(n) {
                val ch = rstr(i)
                val cnt = i.readInt()
                if (cnt < 0 || cnt > 1_000_000) throw java.io.IOException("compteur invalide")
                val list = ArrayList<Prog>(cnt)
                repeat(cnt) {
                    val start = i.readLong(); val stop = i.readLong()
                    val title = rstr(i); val desc = rstr(i)
                    list.add(Prog(start, stop, title, desc))
                }
                out[ch] = list
            }
            return out
        }
    }

    /** Compatibilité : charge si besoin (cache puis réseau). */
    @Synchronized
    fun ensureLoaded(host: String, user: String, pass: String, cacheFile: java.io.File) {
        if (loaded) return
        if (loadFromCache(cacheFile)) return
        refresh(host, user, pass, cacheFile)
    }

    fun nowTitle(channelId: String): String? = nowProg(channelId)?.title

    fun nowProg(channelId: String): Prog? {
        val t = System.currentTimeMillis()
        return map[channelId]?.firstOrNull { it.start <= t && t < it.stop }
    }

    fun nextProg(channelId: String): Prog? {
        val t = System.currentTimeMillis()
        return map[channelId]?.firstOrNull { it.start > t }
    }

    fun list(channelId: String): List<Prog> = map[channelId] ?: emptyList()

    // ---------- parsing ----------
    private fun parse(stream: java.io.InputStream): Map<String, MutableList<Prog>> {
        val now = System.currentTimeMillis()
        // Fenêtre volontairement réduite : garder 11 jours de programmes pour TOUTES les chaînes
        // sature la RAM d'une box et provoque des micro-gels (ramasse-miettes) pendant la vidéo.
        val minKeep = now - 2L * 24 * 3600_000L        // -2 jours (replay récent)
        val maxKeep = now + 2L * 24 * 3600_000L        // +2 jours
        val out = HashMap<String, MutableList<Prog>>()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        var event = parser.eventType
        var chan = ""
        var start = 0L
        var stop = 0L
        var title = ""
        var desc = ""

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "programme" -> {
                        chan = parser.getAttributeValue(null, "channel") ?: ""
                        start = parseTime(parser.getAttributeValue(null, "start") ?: "")
                        stop = parseTime(parser.getAttributeValue(null, "stop") ?: "")
                        title = ""
                        desc = ""
                    }
                    "title" -> title = safeText(parser)
                    "desc" -> desc = safeText(parser)
                }
                XmlPullParser.END_TAG -> if (parser.name == "programme") {
                    if (chan.isNotEmpty() && stop >= minKeep && start <= maxKeep) {
                        out.getOrPut(chan) { ArrayList() }.add(Prog(start, stop, title, desc))
                    }
                }
            }
            event = parser.next()
        }
        for (list in out.values) list.sortBy { it.start }
        return out
    }

    private fun safeText(parser: XmlPullParser): String {
        return try {
            if (parser.next() == XmlPullParser.TEXT) parser.text ?: "" else ""
        } catch (e: Exception) {
            ""
        }
    }

    private val fmtTz = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
    private val fmtUtc = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    private fun parseTime(s: String): Long {
        val t = s.trim()
        if (t.isEmpty()) return 0L
        return try {
            fmtTz.parse(t)?.time ?: 0L
        } catch (e: Exception) {
            try {
                if (t.length >= 14) fmtUtc.parse(t.substring(0, 14))?.time ?: 0L else 0L
            } catch (e2: Exception) {
                0L
            }
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
