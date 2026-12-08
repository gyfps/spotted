package app.spotted.data

import app.spotted.core.Scan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** A real buy made from the app, signed by the user's wallet. */
@Serializable
data class Buy(val sig: String, val t: String, val usd: Double, val pay: String, val at: Long, val out: Double = 0.0)

@Serializable
private data class Saved(val scans: List<Scan> = emptyList(), val buys: List<Buy> = emptyList())

/** Everything stays on the phone, in one JSON file. */
class Store(dir: File) {
    private val file = File(dir, "spotted.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Mutex()

    private val _scans = MutableStateFlow<List<Scan>>(emptyList())
    val scans: StateFlow<List<Scan>> = _scans.asStateFlow()
    private val _buys = MutableStateFlow<List<Buy>>(emptyList())
    val buys: StateFlow<List<Buy>> = _buys.asStateFlow()

    suspend fun load() = lock.withLock {
        val s = withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString(Saved.serializer(), file.readText()) }.getOrDefault(Saved())
        }
        _scans.value = s.scans
        _buys.value = s.buys
    }

    /** Blocking read for the widget and the weekly worker. */
    fun loadNow(): List<Scan> =
        runCatching { json.decodeFromString(Saved.serializer(), file.readText()).scans }.getOrDefault(emptyList())

    suspend fun add(scan: Scan) = edit { it.copy(scans = listOf(scan) + it.scans.filter { s -> s.id != scan.id }) }
    suspend fun delete(id: String) = edit { it.copy(scans = it.scans.filter { s -> s.id != id }) }
    suspend fun clearSamples() = edit { it.copy(scans = it.scans.filter { s -> !s.sample }) }
    suspend fun addBuy(b: Buy) = edit { it.copy(buys = listOf(b) + it.buys) }

    private suspend fun edit(f: (Saved) -> Saved) = lock.withLock {
        val next = f(Saved(_scans.value, _buys.value))
        _scans.value = next.scans
        _buys.value = next.buys
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(Saved.serializer(), next))
            tmp.renameTo(file)
        }
    }
}
