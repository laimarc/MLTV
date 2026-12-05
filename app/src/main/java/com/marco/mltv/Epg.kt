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

    /** Charge l'EPG depuis le cache disque s'il existe (instantané, sans réseau). */
    @Synchronized
    fun loadFromCache(cacheFile: java.io.File): Boolean {
        if (loaded) return true
        if (!cacheFile.exists() || cacheFile.length() <= 0L) return false
        return try {
            val parsed = cacheFile.inputStream().use { parse(it) }
            if (parsed.isEmpty()) {           // cache vide/corrompu : on l'ignore et on le supprime
                cacheFile.delete()
                return false
            }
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

    /** Recopie le flux lu vers un fichier « au passage », sans jamais faire échouer la lecture. */
    private class TeeInputStream(
        private val src: java.io.InputStream,
        private val out: java.io.OutputStream?
    ) : java.io.InputStream() {
        override fun read(): Int {
            val b = src.read()
            if (b >= 0) try { out?.write(b) } catch (_: Exception) {}
            return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = src.read(b, off, len)
            if (n > 0) try { out?.write(b, off, n) } catch (_: Exception) {}
            return n
        }
        override fun close() { try { src.close() } catch (_: Exception) {} }
    }

    /** Télécharge le XMLTV et met à jour la carte en mémoire.
     *  L'EPG est analysé DIRECTEMENT depuis le flux réseau : il fonctionne même si
     *  l'écriture du cache échoue (le cache disque n'est qu'une copie « au passage »). */
    @Synchronized
    fun refresh(host: String, user: String, pass: String, cacheFile: java.io.File) {
        val base = host.trimEnd('/')
        val url = "$base/xmltv.php?username=${enc(user)}&password=${enc(pass)}"
        val req = Request.Builder().url(url).build()
        val tmp = java.io.File(cacheFile.parentFile, cacheFile.name + ".part")
        val out: java.io.OutputStream? = try { tmp.outputStream() } catch (_: Exception) { null }
        var wrote = false
        val parsed = try {
            Http.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw RuntimeException("HTTP ${resp.code}")
                val stream = resp.body?.byteStream() ?: throw RuntimeException("EPG vide")
                TeeInputStream(stream, out).use { parse(it) }   // lecture réseau + copie cache best-effort
            }
        } finally {
            try { out?.flush(); out?.close(); wrote = out != null } catch (_: Exception) {}
        }
        if (parsed.isEmpty()) { tmp.delete(); throw RuntimeException("EPG illisible") }
        map = parsed
        loaded = true
        // finalise le cache seulement s'il a bien été écrit ; tout échec ici est sans incidence
        try {
            if (wrote && tmp.length() > 0L) {
                if (cacheFile.exists()) cacheFile.delete()
                tmp.renameTo(cacheFile)
            } else tmp.delete()
        } catch (_: Exception) {}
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
        val minKeep = now - 8L * 24 * 3600_000L        // -8 jours (replay / rattrapage)
        val maxKeep = now + 3L * 24 * 3600_000L        // +3 jours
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
