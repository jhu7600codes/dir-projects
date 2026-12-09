package app.subhop

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class Filter { ALL, FOUND, MAYBE, MISSING, FOLLOWED, SKIPPED }
enum class Sort { ADDED, NAME, FOLLOWERS, STATUS }

data class Progress(val done: Int, val total: Int)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val matcher = Matcher()

    private val _creators = MutableStateFlow(store.load())
    val creators: StateFlow<List<Creator>> = _creators.asStateFlow()

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    val filter = MutableStateFlow(Filter.ALL)
    val sort = MutableStateFlow(Sort.ADDED)
    val query = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)

    private var job: Job? = null

    private fun edit(block: (List<Creator>) -> List<Creator>) {
        _creators.update(block)
        val snapshot = _creators.value
        viewModelScope.launch(Dispatchers.IO) { store.save(snapshot) }
    }

    private fun replace(c: Creator) = edit { list -> list.map { if (it.id == c.id) c else it } }

    fun import(uri: Uri) = viewModelScope.launch {
        val found = withContext(Dispatchers.IO) {
            runCatching { getApplication<Application>().contentResolver.openInputStream(uri)?.use(Takeout::read) }.getOrNull()
        }
        if (found.isNullOrEmpty()) {
            message.value = "no subscriptions in that file. pick subscriptions.csv or the takeout zip"
            return@launch
        }
        val have = _creators.value.map { it.id }.toSet()
        val fresh = found.filter { it.id !in have }
        edit { it + fresh }
        message.value = if (fresh.isEmpty()) "you already have all ${found.size} of those" else "added ${fresh.size} channels"
        if (fresh.isNotEmpty()) findAll()
    }

    fun addManual(input: String): Boolean {
        val c = Links.manualCreator(input) ?: return false
        if (_creators.value.any { it.id == c.id || (it.ytHandle != null && it.ytHandle.equals(c.ytHandle, true)) }) {
            message.value = "that one's already on your list"
            return true
        }
        edit { listOf(c) + it }
        viewModelScope.launch { replace(matcher.match(c)) }
        return true
    }

    /** looks up everyone not found yet (or everyone, with [again]) */
    fun findAll(again: Boolean = false) {
        if (job?.isActive == true) return
        val todo = _creators.value.filter {
            !it.followed && it.match != Match.MANUAL &&
                !it.skipped && (again || it.match == Match.UNCHECKED || it.match == Match.ERROR)
        }
        if (todo.isEmpty()) { message.value = "everyone's been checked already"; return }
        job = viewModelScope.launch {
            var done = 0
            _progress.value = Progress(0, todo.size)
            val gate = Semaphore(3)
            todo.map { c ->
                launch {
                    gate.withPermit {
                        val r = runCatching { matcher.match(c) }.getOrElse { c.copy(match = Match.ERROR) }
                        // keep anything the user did while we were looking
                        edit { list -> list.map { if (it.id == c.id) r.copy(followed = it.followed, skipped = it.skipped) else it } }
                        _progress.value = Progress(++done, todo.size)
                    }
                }
            }.forEach { it.join() }
            _progress.value = null
            val errors = _creators.value.count { it.match == Match.ERROR }
            if (errors > 0) message.value = "$errors couldn't be checked, tap check again later"
        }
    }

    fun stop() { job?.cancel(); _progress.value = null }

    fun recheck(c: Creator) = viewModelScope.launch {
        val r = matcher.match(c.copy(match = Match.UNCHECKED))
        val now = _creators.value.firstOrNull { it.id == c.id } ?: return@launch
        replace(r.copy(followed = now.followed, skipped = now.skipped))
    }

    fun setFollowed(c: Creator, followed: Boolean) = replace(c.copy(followed = followed, skipped = if (followed) false else c.skipped))

    fun setSkipped(c: Creator, skipped: Boolean) = replace(c.copy(skipped = skipped, followed = if (skipped) false else c.followed))

    /** puts a creator back exactly how it was, for undo */
    fun put(c: Creator) = replace(c)

    fun setHandle(c: Creator, handle: String) {
        val h = handle.trim().removePrefix("https://").removePrefix("www.").removePrefix("tiktok.com/").removePrefix("@").trim('/').lowercase()
        if (h.isBlank()) replace(c.copy(tiktok = null, ttName = null, ttAvatar = null, ttFollowers = null, match = Match.NONE))
        else {
            replace(c.copy(tiktok = h, ttName = null, ttAvatar = null, ttFollowers = null, match = Match.MANUAL))
            // fill in their picture and name if tiktok answers
            viewModelScope.launch {
                val p = matcher.profile(h) ?: return@launch
                val now = _creators.value.firstOrNull { it.id == c.id && it.tiktok == h } ?: return@launch
                replace(now.copy(ttName = p.name, ttAvatar = p.avatar, ttFollowers = p.followers))
            }
        }
    }

    fun remove(c: Creator) = edit { list -> list.filter { it.id != c.id } }

    fun restore(c: Creator, index: Int) = edit { list ->
        list.toMutableList().apply { add(index.coerceIn(0, size), c) }
    }

    fun clearAll() { stop(); edit { emptyList() } }

    /** the next creator worth following, for the big button */
    fun next(): Creator? = queue(_creators.value).firstOrNull()

    /** tiktok handles as text, for the share sheet */
    fun shareText(): String {
        val list = _creators.value.filter { it.hasTiktok && !it.skipped }
        return "my tiktok list, moved from youtube with subhop\n\n" +
            list.joinToString("\n") { "${it.title}: ${tiktokProfile(it.tiktok!!)}" }
    }

    fun exportCsv(uri: Uri) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
                    w.write("youtube channel,youtube url,tiktok,tiktok url,match,followed,skipped\n")
                    for (c in _creators.value) {
                        w.write(listOf(c.title, c.ytUrl, c.tiktok?.let { "@$it" }.orEmpty(), c.tiktok?.let(::tiktokProfile).orEmpty(),
                            c.match.name.lowercase(), c.followed.toString(), c.skipped.toString()).joinToString(",", transform = ::csvCell))
                        w.write("\n")
                    }
                } ?: error("no stream")
            }.isSuccess
        }
        message.value = if (ok) "saved" else "couldn't save the file"
    }

    companion object {
        fun queue(list: List<Creator>) = list.filter { it.todo }.sortedBy { if (it.match == Match.GUESS) 1 else 0 }
        fun csvCell(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}
