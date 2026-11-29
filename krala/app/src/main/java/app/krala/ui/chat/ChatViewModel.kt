package app.krala.ui.chat

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.krala.ActiveChat
import app.krala.core.KralaTags
import app.krala.data.chat.AttachmentStore
import app.krala.data.chat.ChatEngine
import app.krala.data.chat.ChatEvent
import app.krala.data.chat.ChatRepository
import app.krala.data.chat.ExportService
import app.krala.data.chat.LiveReply
import app.krala.data.db.ConversationEntity
import app.krala.data.db.MessageEntity
import app.krala.data.memory.MemoryRepository
import app.krala.data.memory.MemoryScheduler
import app.krala.data.memory.RecallResult
import app.krala.data.memory.RecallService
import app.krala.data.provider.Provider
import app.krala.data.provider.ProviderRepository
import app.krala.data.settings.AppSettings
import app.krala.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UiMessage(
    val entity: MessageEntity,
    val images: List<String>,
    val text: String,
    val streaming: Boolean,
    val started: Boolean,
    val docs: List<app.krala.data.chat.AttachedDoc> = emptyList(),
    val searching: Boolean = false,
    val reading: Boolean = false,
    val sources: List<Pair<String, String>> = emptyList(),
    val thinking: String = "",
    /** regenerated answers: which one this is, out of how many, and their ids in order */
    val variantIds: List<String> = emptyList(),
    val drawing: Boolean = false,
)

/** settings for a chat that doesn't exist yet (created on the first send) */
data class Draft(
    val incognito: Boolean = false,
    val providerId: String? = null,
    val model: String? = null,
    val systemPrompt: String? = null,
)

data class Composer(
    val text: String = "",
    val images: List<String> = emptyList(),
    val recall: List<KralaTags.RecallLine> = emptyList(),
    val editingId: String? = null,
    val importing: Boolean = false,
    val docs: List<app.krala.data.chat.AttachedDoc> = emptyList(),
    val webSearch: Boolean = false,
)

sealed interface RecallPanel {
    data object Hidden : RecallPanel
    data object Loading : RecallPanel
    data class Latest(val entries: List<app.krala.data.db.MemoryEntryEntity>) : RecallPanel
    data class Results(val query: String, val results: List<RecallResult>) : RecallPanel
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chats: ChatRepository,
    private val engine: ChatEngine,
    private val providersRepo: ProviderRepository,
    private val settingsRepo: SettingsRepository,
    private val memory: MemoryRepository,
    private val scheduler: MemoryScheduler,
    private val recall: RecallService,
    private val attachments: AttachmentStore,
    private val documents: app.krala.data.chat.Documents,
    private val codeRunner: app.krala.code.CodeRunner,
    private val pluginRepo: app.krala.data.plugins.PluginRepository,
    private val reminders: app.krala.notify.Reminders,
    private val memoryRepo: app.krala.data.memory.MemoryRepository,
    private val shares: app.krala.data.sync.ShareService,
    private val export: ExportService,
    private val activeChat: ActiveChat,
) : ViewModel() {
    private val _current = MutableStateFlow<String?>(null)
    val current: StateFlow<String?> = _current

    private val _draft = MutableStateFlow(Draft())
    val draft: StateFlow<Draft> = _draft

    private val _composer = MutableStateFlow(Composer())
    val composer: StateFlow<Composer> = _composer

    val events: SharedFlow<ChatEvent> = engine.events

    val settings: StateFlow<AppSettings> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val providers: StateFlow<List<Provider>> = providersRepo.providers.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val conversations: StateFlow<List<ConversationEntity>> = chats.all.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val conversation: StateFlow<ConversationEntity?> = _current.flatMapLatest { id ->
        if (id == null) flowOf(null) else chats.conversation(id)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val live: StateFlow<LiveReply?> = combine(_current, engine.live) { id, map -> id?.let { map[it] } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val messages: StateFlow<List<UiMessage>> = _current.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else combine(chats.messages(id), engine.live.map { it[id] }, engine.drawing) { all, lr, drawingIds ->
            val groups = all.filter { it.variantGroup != null }.groupBy { it.variantGroup }
            all.filter { !it.hidden }.map { m ->
                val isLive = lr != null && lr.messageId == m.id
                UiMessage(
                    entity = m,
                    images = attachments.images(m.attachments),
                    text = if (isLive) lr!!.text else m.content,
                    streaming = isLive,
                    started = if (isLive) lr!!.started else true,
                    docs = attachments.docs(m.attachments),
                    searching = isLive && lr!!.status == "searching",
                    reading = isLive && lr!!.status == "reading",
                    thinking = if (isLive) lr!!.thinking else m.reasoning.orEmpty(),
                    sources = m.sources?.lines()?.mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.orEmpty(),
                    variantIds = m.variantGroup?.let { g -> groups[g]?.sortedBy { it.createdAt }?.map { it.id } }.orEmpty(),
                    drawing = m.id in drawingIds,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---- drawer search ----
    private val _search = MutableStateFlow("")
    val search: StateFlow<String> = _search
    val searchMatches: StateFlow<Set<String>> = _search.debounce(200).mapLatest { q ->
        if (q.isBlank()) emptySet() else runCatching { chats.searchConversationIds(q) }.getOrDefault(emptySet())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun setSearch(q: String) {
        _search.value = q
    }

    // ---- /recall ----
    private val recallQuery = MutableStateFlow<String?>(null)
    val recallPanel: StateFlow<RecallPanel> = recallQuery.debounce(180).mapLatest { q ->
        when {
            q == null -> RecallPanel.Hidden
            q.isBlank() -> RecallPanel.Latest(memory.latest(8))
            else -> RecallPanel.Results(q, runCatching { recall.command(q, _current.value) }.getOrDefault(emptyList()))
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RecallPanel.Hidden)

    fun recallLabel(title: String, date: Long) = recall.label(title, date)

    // ---- lifecycle of a chat ----

    private fun leaveCurrent() {
        _current.value?.let { scheduler.chatEnded(it) }
    }

    fun open(id: String) {
        if (id == _current.value) return
        leaveCurrent()
        _current.value = id
        activeChat.id = id
        _composer.value = Composer()
        recallQuery.value = null
    }

    fun newChat(incognito: Boolean = false) {
        leaveCurrent()
        _current.value = null
        activeChat.id = null
        val s = settings.value
        _draft.value = Draft(incognito = incognito, providerId = s.defaultProviderId, model = s.defaultModel)
        _composer.value = Composer()
        recallQuery.value = null
    }

    fun setDraftIncognito(on: Boolean) = _draft.update { it.copy(incognito = on) }

    /** share sheet: a fresh chat with the shared text and images ready to send */
    fun startWithShare(text: String, images: List<Uri>) {
        newChat()
        _composer.value = Composer(text = text)
        onInput(text)
        images.forEach { addImage(it) }
    }

    // ---- composer ----

    fun onInput(text: String) {
        _composer.update { it.copy(text = text) }
        val t = text.trimStart()
        recallQuery.value = when {
            t.equals("/recall", ignoreCase = true) -> ""
            t.startsWith("/recall ", ignoreCase = true) -> t.substring(8).trim()
            else -> null
        }
    }

    fun closeRecall() {
        if (_composer.value.text.trimStart().startsWith("/recall", ignoreCase = true)) onInput("")
        recallQuery.value = null
    }

    fun giveToKrala(r: RecallResult) {
        val line = KralaTags.RecallLine(recall.label(r.title, r.date), recall.clean(app.krala.core.RecallQuery.stripHighlights(r.excerpt)))
        _composer.update { c -> c.copy(recall = (c.recall + line).distinctBy { it.excerpt }, text = "") }
        recallQuery.value = null
    }

    fun giveMemoryToKrala(e: app.krala.data.db.MemoryEntryEntity) {
        val line = KralaTags.RecallLine(recall.label(e.chatName, e.updatedAt) + " · notes", recall.clean(e.notes).take(1200))
        _composer.update { c -> c.copy(recall = (c.recall + line).distinctBy { it.excerpt }, text = "") }
        recallQuery.value = null
    }

    fun removeRecall(line: KralaTags.RecallLine) = _composer.update { c -> c.copy(recall = c.recall - line) }

    fun addImage(uri: Uri) {
        viewModelScope.launch {
            _composer.update { it.copy(importing = true) }
            val name = attachments.import(uri)
            _composer.update { c -> c.copy(importing = false, images = if (name != null) (c.images + name).take(6) else c.images) }
        }
    }

    private val _notice = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** short messages for a snackbar (a file that couldn't be read, ...) */
    val notice: kotlinx.coroutines.flow.SharedFlow<String> = _notice

    fun addDocument(uri: Uri) {
        viewModelScope.launch {
            _composer.update { it.copy(importing = true) }
            try {
                val d = documents.import(uri)
                _composer.update { c -> c.copy(importing = false, docs = (c.docs + d).take(8)) }
            } catch (e: app.krala.data.chat.Documents.Unsupported) {
                _composer.update { it.copy(importing = false) }
                _notice.emit("can’t read " + e.name)
            } catch (e: Exception) {
                _composer.update { it.copy(importing = false) }
                _notice.emit(e.message ?: "file")
            }
        }
    }

    fun removeDocument(d: app.krala.data.chat.AttachedDoc) {
        _composer.update { it.copy(docs = it.docs - d) }
        documents.delete(d.stored)
    }

    val codeActions = app.krala.ui.components.CodeActions(
        canRun = { codeRunner.language(it) != null },
        run = { lang, code -> codeRunner.run(lang, code) },
        send = { lang, r ->
            _current.value?.let { id ->
                val body = listOfNotNull(r.output.ifBlank { null }, r.error?.let { "error: $it" }).joinToString("\n").ifBlank { "(no output)" }
                engine.send(id, "ran the ${lang.lowercase()} code" + (if (r.ok) "" else ", it failed") + ":\n```text\n" + body.take(6_000) + "\n```", emptyList(), emptyList())
            }
        },
    )

    val plugins: StateFlow<List<app.krala.data.db.PluginEntity>> = pluginRepo.all.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    sealed interface UiCommand {
        data object Help : UiCommand
        data object Model : UiCommand
        data object Prompt : UiCommand
        data object Export : UiCommand
        data object Talk : UiCommand
        data object Plugins : UiCommand
        data object Reminders : UiCommand
        data object Share : UiCommand
        data class PluginDraft(val spec: app.krala.core.PluginSpec) : UiCommand
    }

    private val _ui = kotlinx.coroutines.flow.MutableSharedFlow<UiCommand>(extraBufferCapacity = 4)
    val ui: kotlinx.coroutines.flow.SharedFlow<UiCommand> = _ui

    private val _making = MutableStateFlow(false)
    /** true while krala writes a plugin from /plugin */
    val making: StateFlow<Boolean> = _making

    fun savePlugin(spec: app.krala.core.PluginSpec) = viewModelScope.launch {
        val name = pluginRepo.save(spec)
        _notice.emit("/$name ✓")
    }

    /** built-in slash commands; false when the text is a normal message (or a plugin call) */
    private fun runCommand(text: String): Boolean {
        val (cmd, rest) = app.krala.core.Commands.parse(text) ?: return false
        fun done() { _composer.value = Composer(webSearch = _composer.value.webSearch); recallQuery.value = null }
        when (cmd) {
            "help" -> { done(); _ui.tryEmit(UiCommand.Help) }
            "fetch", "read", "open" -> {
                if (rest.isBlank()) { viewModelScope.launch { _notice.emit("/fetch https://…") }; return true }
                _composer.update { it.copy(text = if (rest.startsWith("http")) rest else "https://$rest") }
                return false
            }
            "web", "search" -> {
                if (rest.isBlank()) { _composer.update { it.copy(webSearch = true, text = "") }; return true }
                _composer.update { it.copy(text = rest, webSearch = true) }
                return false
            }
            "new" -> { done(); newChat() }
            "incognito" -> { done(); newChat(incognito = true) }
            "talk" -> { done(); _ui.tryEmit(UiCommand.Talk) }
            "model" -> { done(); _ui.tryEmit(UiCommand.Model) }
            "prompt" -> { done(); _ui.tryEmit(UiCommand.Prompt) }
            "export" -> { done(); if (_current.value != null) _ui.tryEmit(UiCommand.Export) }
            "rename" -> { done(); _current.value?.let { id -> if (rest.isNotBlank()) rename(id, rest) } }
            "plugins" -> { done(); _ui.tryEmit(UiCommand.Plugins) }
            "reminders" -> { done(); _ui.tryEmit(UiCommand.Reminders) }
            "share" -> { done(); if (_current.value != null) _ui.tryEmit(UiCommand.Share) }
            "pin" -> {
                done()
                if (rest.isBlank()) return true
                viewModelScope.launch { memoryRepo.pin(rest); _notice.emit("📌 " + rest.take(60)) }
            }
            "draw" -> {
                done()
                if (rest.isBlank()) return true
                viewModelScope.launch {
                    val d = _draft.value
                    val convId = _current.value ?: engine.createConversation(d.incognito, d.providerId, d.model, d.systemPrompt).also {
                        _current.value = it; activeChat.id = it
                    }
                    engine.draw(convId, rest)
                }
            }
            "remind" -> {
                // krala reads the time and sets it with her <remind> tag
                if (rest.isBlank()) { done(); _ui.tryEmit(UiCommand.Reminders); return true }
                _composer.update { it.copy(text = "remind me: $rest") }
                return false
            }
            "plugin" -> {
                done()
                if (rest.isBlank()) { _ui.tryEmit(UiCommand.Plugins); return true }
                viewModelScope.launch {
                    _making.value = true
                    runCatching { pluginRepo.make(rest) }
                        .onSuccess { _ui.emit(UiCommand.PluginDraft(it)) }
                        .onFailure { _notice.emit(it.message ?: "plugin") }
                    _making.value = false
                }
            }
            else -> {
                // a plugin: sent as a normal message, the engine adds its instructions
                if (plugins.value.any { it.enabled && it.name == cmd }) return false
                viewModelScope.launch { _notice.emit("/$cmd ?  /help") }
                return true
            }
        }
        return true
    }

    suspend fun makeShareLink(id: String): kotlin.Result<String> = runCatching { shares.share(id) }

    fun chooseVariant(id: String) = viewModelScope.launch { engine.chooseVariant(id) }

    val upcomingReminders = reminders.upcoming.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun cancelReminder(id: String) = viewModelScope.launch { reminders.cancel(id) }

    fun toggleWeb() = _composer.update { it.copy(webSearch = !it.webSearch) }

    fun removeImage(name: String) {
        _composer.update { it.copy(images = it.images - name) }
        attachments.delete(name)
    }

    fun startEdit(m: UiMessage) {
        _composer.value = Composer(text = m.entity.content, editingId = m.entity.id)
    }

    fun cancelEdit() {
        _composer.value = Composer()
    }

    fun send() {
        if (_composer.value.editingId == null && runCommand(_composer.value.text.trim())) return
        val c = _composer.value
        val text = c.text.trim()
        if (text.startsWith("/recall", ignoreCase = true)) return
        if (text.isEmpty() && c.images.isEmpty() && c.docs.isEmpty()) return
        val id = _current.value
        if (c.editingId != null && id != null) {
            engine.editAndResend(id, c.editingId, text)
            _composer.value = Composer()
            return
        }
        // web search stays switched on for the next message until turned off
        _composer.value = Composer(webSearch = c.webSearch)
        recallQuery.value = null
        viewModelScope.launch {
            val convId = id ?: run {
                val d = _draft.value
                engine.createConversation(d.incognito, d.providerId, d.model, d.systemPrompt).also {
                    _current.value = it
                    activeChat.id = it
                }
            }
            engine.send(convId, text, c.images + c.docs.map { app.krala.data.chat.Documents.encode(it) }, c.recall, webSearch = c.webSearch)
        }
    }

    fun stop() {
        _current.value?.let { engine.stop(it) }
    }

    fun regenerate() {
        _current.value?.let { engine.regenerate(it) }
    }

    fun retry() = regenerate()

    // ---- chat settings ----

    fun selectModel(providerId: String?, model: String?) {
        val id = _current.value
        if (id == null) _draft.update { it.copy(providerId = providerId, model = model) }
        else viewModelScope.launch { chats.setModel(id, providerId, model) }
    }

    fun setDefaultModel(providerId: String?, model: String?) = viewModelScope.launch { settingsRepo.setDefaultModel(providerId, model) }

    fun setChatPrompt(prompt: String?) {
        val id = _current.value
        if (id == null) _draft.update { it.copy(systemPrompt = prompt?.takeIf { p -> p.isNotBlank() }) }
        else viewModelScope.launch { chats.setSystemPrompt(id, prompt) }
    }

    fun rename(id: String, title: String) = viewModelScope.launch { chats.rename(id, title) }
    fun togglePin(c: ConversationEntity) = viewModelScope.launch { chats.setPinned(c.id, !c.pinned) }

    fun delete(id: String, forgetMemory: Boolean) = viewModelScope.launch {
        chats.delete(id, forgetMemory)
        if (_current.value == id) {
            _current.value = null
            activeChat.id = null
        }
    }

    suspend fun shareIntent(id: String): Intent = export.shareIntent(id)
    suspend fun exportText(id: String, json: Boolean): Pair<String, String> = if (json) export.json(id) else export.markdown(id)
    fun writeExport(uri: Uri, text: String) = viewModelScope.launch { export.writeTo(uri, text) }
    fun safeName(title: String) = export.safeName(title)

    override fun onCleared() {
        leaveCurrent()
        super.onCleared()
    }
}
