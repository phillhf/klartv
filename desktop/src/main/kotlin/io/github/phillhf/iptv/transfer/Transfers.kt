package io.github.phillhf.iptv.transfer

import androidx.compose.runtime.mutableStateListOf
import io.github.phillhf.iptv.PlayItem
import io.github.phillhf.iptv.data.friendlyError
import io.github.phillhf.iptv.platform.AppContext
import io.github.phillhf.iptv.platform.SecureFile
import org.json.JSONArray
import java.io.File
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.concurrent.thread

/**
 * Downloads und Aufnahmen unter Windows. Sie laufen, solange das Programm offen ist.
 * Alle Änderungen laufen über den Oberflächenfaden, damit die Liste stimmig bleibt.
 */
object Transfers {
    val list = mutableStateListOf<Transfer>()
    private var store: File? = null
    private val running: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val cancelled: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val timer = Timer(1000) { tick() }

    fun init(context: AppContext) {
        val f = File(context.dataDir, "transfers.dat")
        if (store == f) return
        store = f
        list.clear()
        val saved = runCatching {
            val arr = JSONArray(SecureFile.read(f) ?: "[]")
            (0 until arr.length()).map { Transfer.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        // Was beim letzten Mal lief, wurde mit dem Programm beendet
        list.addAll(
            saved.map {
                when {
                    it.state == TransferState.RUNNING && it.type == TransferType.DOWNLOAD -> it.copy(state = TransferState.QUEUED)
                    it.active && it.type == TransferType.RECORD ->
                        it.copy(state = if (it.bytes > 0) TransferState.DONE else TransferState.FAILED, total = it.bytes)
                    it.state == TransferState.SCHEDULED && it.endAt <= System.currentTimeMillis() -> it.copy(state = TransferState.FAILED, error = "verpasst")
                    else -> it
                }
            },
        )
        timer.start()
    }

    fun folder(): File = (System.getProperty("klartv.videos")?.let(::File) ?: File(File(System.getProperty("user.home"), "Videos"), "Klar TV")).apply { mkdirs() }

    fun find(key: String, type: TransferType): Transfer? = list.firstOrNull { it.key == key && it.type == type }

    /** Läuft gerade etwas, das beim Schließen abbräche? */
    val busy: Boolean get() = list.any { it.active }

    private fun save() {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        runCatching { SecureFile.write(store ?: return, arr.toString()) }
    }

    fun update(id: String, persist: Boolean = true, change: (Transfer) -> Transfer) = SwingUtilities.invokeLater {
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) {
            list[i] = change(list[i])
            if (persist) save()
        }
    }

    private fun fileName(title: String, id: String, ext: String): String {
        val clean = title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().trimEnd('.').take(70).ifEmpty { "Video" }
        return Stores.newLocation(folder(), "$clean-${id.take(8)}.$ext")
    }

    fun download(item: PlayItem) {
        val old = find(item.key, TransferType.DOWNLOAD)
        if (old != null && (old.active || old.state == TransferState.DONE)) return
        if (old != null) {
            retry(old)
            return
        }
        val id = UUID.randomUUID().toString()
        val ext = item.url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
            .takeIf { it.length in 2..4 && it.all { c -> c.isLetterOrDigit() } } ?: "mp4"
        add(
            Transfer(
                id, TransferType.DOWNLOAD, item.key, item.title, item.subtitle, item.image, item.url,
                fileName(item.title, id, ext), TransferState.QUEUED, parentKey = item.recentKey, episode = item.episode,
            ),
        )
        next()
    }

    /** Nimmt ab [startAt] (0 = sofort) bis [endAt] auf. */
    fun record(key: String, title: String, subtitle: String?, image: String?, url: String, startAt: Long, endAt: Long): Boolean {
        val now = System.currentTimeMillis()
        if (endAt <= now) return false
        val id = UUID.randomUUID().toString()
        val later = startAt > now + 5_000
        add(
            Transfer(
                id, TransferType.RECORD, key, title, subtitle, image, url, fileName(title, id, "ts"),
                if (later) TransferState.SCHEDULED else TransferState.QUEUED,
                startAt = if (later) startAt else now,
                endAt = endAt,
            ),
        )
        next()
        return true
    }

    fun runningRecording(key: String): Transfer? =
        list.firstOrNull { it.key == key && it.type == TransferType.RECORD && it.active }

    /** Beendet eine laufende Aufnahme; das bisher Aufgenommene bleibt. */
    fun stop(t: Transfer) {
        cancelled += t.id
        if (t.state == TransferState.SCHEDULED) remove(t)
        if (t.state == TransferState.QUEUED) update(t.id) { it.copy(state = TransferState.FAILED) }
    }

    fun retry(t: Transfer) {
        update(t.id) { it.copy(state = TransferState.QUEUED, error = null) }
        SwingUtilities.invokeLater { next() }
    }

    fun remove(t: Transfer) {
        cancelled += t.id
        list.removeAll { it.id == t.id }
        save()
        // Die Datei wird erst gleich geschlossen; danach löschen
        thread(name = "loeschen", isDaemon = true) {
            Thread.sleep(1500)
            runCatching {
                val (store, name) = Stores.resolve(t.file)
                store.delete(name)
                store.delete("$name.part")
            }
        }
    }

    private fun add(t: Transfer) {
        list.add(0, t)
        save()
    }

    /** Vor dem Beenden: laufende Aufnahmen sauber schließen. */
    fun shutdown() {
        running.forEach { cancelled += it }
        val end = System.currentTimeMillis() + 3_000
        while (running.isNotEmpty() && System.currentTimeMillis() < end) Thread.sleep(50)
        SwingUtilities.invokeLater { save() }
    }

    fun canSchedule(): Boolean = true

    private fun tick() {
        val now = System.currentTimeMillis()
        // Eine halbe Minute früher, damit der Anfang nicht fehlt
        list.filter { it.state == TransferState.SCHEDULED && it.startAt - 30_000 <= now }.forEach { t ->
            val i = list.indexOfFirst { it.id == t.id }
            list[i] = if (t.endAt <= now) t.copy(state = TransferState.FAILED, error = "verpasst") else t.copy(state = TransferState.QUEUED)
            save()
        }
        next()
    }

    /** Startet, was dran ist: alle fälligen Aufnahmen, aber immer nur einen Download. */
    private fun next() {
        val queued = list.filter { it.state == TransferState.QUEUED && it.id !in running }
        queued.filter { it.type == TransferType.RECORD }.forEach { launch(it) }
        val loading = list.any { it.type == TransferType.DOWNLOAD && it.id in running }
        if (!loading) queued.lastOrNull { it.type == TransferType.DOWNLOAD }?.let { launch(it) }
    }

    private fun launch(item: Transfer) {
        running += item.id
        cancelled -= item.id
        update(item.id) { it.copy(state = TransferState.RUNNING, error = null) }
        thread(name = "transfer-${item.id.take(6)}", isDaemon = true) {
            var lastReport = 0L
            var lastBytes = -1L
            var speed = 0.0
            val loader = Loader({ item.id in cancelled }) { bytes, total ->
                val now = System.currentTimeMillis()
                if (now - lastReport > 700) {
                    // Geschwindigkeit, geglättet, damit die Anzeige nicht springt
                    if (lastBytes in 0..bytes && lastReport > 0) {
                        val current = (bytes - lastBytes) * 1000.0 / (now - lastReport)
                        speed = if (speed == 0.0) current else speed * 0.7 + current * 0.3
                    }
                    lastBytes = bytes
                    lastReport = now
                    update(item.id, persist = false) { it.copy(bytes = bytes, total = total, speed = speed.toLong()) }
                }
            }
            val (store, name) = Stores.resolve(item.file)
            val length = { runCatching { store.size(name) }.getOrDefault(0L) }
            val stopped = { item.type == TransferType.RECORD && length() > 0 }
            try {
                if (item.type == TransferType.DOWNLOAD) loader.download(item.url, store, name) else loader.record(item.url, store, name, item.endAt)
                val size = length()
                update(item.id) {
                    if (size > 0) it.copy(state = TransferState.DONE, bytes = size, total = size) else it.copy(state = TransferState.FAILED, error = "Es kam kein Bild an.")
                }
            } catch (e: Loader.Cancelled) {
                val size = length()
                update(item.id) {
                    if (stopped()) it.copy(state = TransferState.DONE, bytes = size, total = size) else it.copy(state = TransferState.FAILED, error = "Angehalten")
                }
            } catch (e: Exception) {
                val size = length()
                update(item.id) {
                    // Eine abgerissene Aufnahme ist immer noch etwas wert
                    if (stopped()) {
                        it.copy(state = TransferState.DONE, bytes = size, total = size, error = friendlyError(e))
                    } else {
                        it.copy(state = TransferState.FAILED, error = friendlyError(e))
                    }
                }
            } finally {
                // Erst nach der Zustandsänderung freigeben, sonst würde derselbe Auftrag doppelt starten
                SwingUtilities.invokeLater { running -= item.id }
            }
        }
    }
}
