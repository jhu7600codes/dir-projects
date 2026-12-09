package app.subhop

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** the one list, shared by the app and the floating bar over tiktok */
object Repo {
    private var store: Store? = null
    private val _creators = MutableStateFlow<List<Creator>>(emptyList())
    val creators: StateFlow<List<Creator>> = _creators.asStateFlow()
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saving = Mutex()

    @Synchronized
    fun init(context: Context) {
        if (store != null) return
        store = Store(context.applicationContext).also { _creators.value = it.load() }
    }

    fun edit(block: (List<Creator>) -> List<Creator>) {
        _creators.update(block)
        val s = store ?: return
        // always writes the newest list, so saves can't land out of order
        io.launch { saving.withLock { s.save(_creators.value) } }
    }
}
