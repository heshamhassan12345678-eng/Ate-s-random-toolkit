package com.accessibilitygiver

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The three tabs at the top of the Apps page. */
enum class AppFilter(val title: String) {
    ALL("All apps"),
    SYSTEM("System apps"),
    USER("User apps");

    fun matches(app: AccessibilityApp): Boolean = when (this) {
        ALL -> true
        SYSTEM -> app.isSystem
        USER -> !app.isSystem
    }
}

/** Bottom navigation pages. */
enum class Page(val title: String) { APPS("Apps"), ACTIONS("Actions"), SETTINGS("Settings") }

/** A change waiting for the user to confirm it in the prompt. */
data class PendingChange(
    val apps: List<AccessibilityApp>,
    val enable: Boolean,
    val fromSelection: Boolean,
)

/** A snackbar message; [undoId] adds an Undo button for that action. */
data class UiMessage(val text: String, val undoId: Long? = null)

data class UiState(
    val loading: Boolean = true,
    val apps: List<AccessibilityApp> = emptyList(),
    val enabled: Set<ComponentName> = emptySet(),
    /** Packages currently being changed. */
    val busy: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
    val query: String = "",
    val filter: AppFilter = AppFilter.ALL,
    val page: Page = Page.APPS,
    val shizuku: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    /** We hold WRITE_SECURE_SETTINGS ourselves, so Shizuku is optional from now on. */
    val directAccess: Boolean = false,
    /** Setting: ask before turning accessibility on or off. */
    val confirmChanges: Boolean = true,
    val pendingChange: PendingChange? = null,
    /** Saved actions, newest first. */
    val actions: List<ActionRecord> = emptyList(),
    /** Action ids currently being undone. */
    val undoing: Set<Long> = emptySet(),
) {
    val canWrite: Boolean get() = directAccess || shizuku == ShizukuStatus.READY

    fun isEnabled(app: AccessibilityApp): Boolean =
        app.services.isNotEmpty() && app.services.all { it in enabled }

    /** Apps in the current tab. */
    val tabApps: List<AccessibilityApp>
        get() = apps.filter { filter.matches(it) }

    /** Apps in the current tab that match the search. */
    val visibleApps: List<AccessibilityApp>
        get() = tabApps.filter {
            query.isBlank() ||
                it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val shizuku = ShizukuManager(application)
    private val controller = AccessibilityController(application, shizuku)
    private val prefs = AppPreferences(application)

    private val _state = MutableStateFlow(
        UiState(
            shizuku = shizuku.status.value,
            directAccess = controller.hasDirectAccess(),
            confirmChanges = prefs.confirmChanges,
            actions = prefs.loadActions(),
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages: Flow<UiMessage> = _messages.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            shizuku.status.collect { status ->
                _state.update { it.copy(shizuku = status) }
                // As soon as Shizuku is usable, grant ourselves WRITE_SECURE_SETTINGS
                // so toggles are instant and keep working after Shizuku stops.
                if (status == ShizukuStatus.READY && !controller.hasDirectAccess()) {
                    val granted = controller.tryGrantSelfWriteSecureSettings()
                    _state.update { it.copy(directAccess = granted) }
                }
            }
        }
    }

    fun onResume() {
        shizuku.refresh()
        _state.update { it.copy(directAccess = controller.hasDirectAccess()) }
        reload()
    }

    fun reload() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (_state.value.apps.isEmpty()) _state.update { it.copy(loading = true) }
            val apps = runCatching { controller.loadApps() }.getOrElse {
                send("Couldn't load apps: ${it.message}")
                emptyList()
            }
            val enabled = runCatching { controller.enabledComponents() }.getOrDefault(emptySet())
            val packages = apps.map { it.packageName }.toSet()
            _state.update { s ->
                s.copy(loading = false, apps = apps, enabled = enabled, selected = s.selected intersect packages)
            }
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setFilter(filter: AppFilter) = _state.update { it.copy(filter = filter) }

    fun setPage(page: Page) = _state.update {
        if (page == Page.APPS) it.copy(page = page)
        else it.copy(page = page, selectionMode = false, selected = emptySet())
    }

    fun requestShizukuPermission() = shizuku.requestPermission()

    /** One-click: the circle on each card. */
    fun toggle(app: AccessibilityApp) {
        val s = _state.value
        if (app.packageName in s.busy || !ensureCanWrite()) return
        requestChange(PendingChange(listOf(app), enable = !s.isEnabled(app), fromSelection = false))
    }

    // ---- Batch selection ----

    fun startSelection(app: AccessibilityApp? = null) = _state.update {
        it.copy(selectionMode = true, selected = if (app != null) it.selected + app.packageName else it.selected)
    }

    fun toggleSelection(app: AccessibilityApp) = _state.update {
        val pkg = app.packageName
        it.copy(selected = if (pkg in it.selected) it.selected - pkg else it.selected + pkg)
    }

    /** Selects every visible app, or clears them if they're all selected already. */
    fun selectAll() = _state.update { s ->
        val visible = s.visibleApps.map { it.packageName }.toSet()
        s.copy(selected = if (s.selected.containsAll(visible)) s.selected - visible else s.selected + visible)
    }

    fun exitSelection() = _state.update { it.copy(selectionMode = false, selected = emptySet()) }

    fun applyToSelected(enable: Boolean) {
        val s = _state.value
        val apps = s.apps.filter { it.packageName in s.selected }
        if (apps.isEmpty()) {
            send("Select some apps first")
            return
        }
        if (!ensureCanWrite()) return
        requestChange(PendingChange(apps, enable, fromSelection = true))
    }

    // ---- Confirmation prompt ----

    private fun requestChange(change: PendingChange) {
        if (_state.value.confirmChanges) {
            _state.update { it.copy(pendingChange = change) }
        } else {
            perform(change)
        }
    }

    fun confirmPendingChange() {
        val change = _state.value.pendingChange ?: return
        _state.update { it.copy(pendingChange = null) }
        perform(change)
    }

    fun dismissPendingChange() = _state.update { it.copy(pendingChange = null) }

    private fun perform(change: PendingChange) {
        change(change.apps, change.enable)
        if (change.fromSelection) exitSelection()
    }

    // ---- Settings ----

    fun setConfirmChanges(value: Boolean) {
        prefs.confirmChanges = value
        _state.update { it.copy(confirmChanges = value) }
    }

    fun clearActions() {
        prefs.saveActions(emptyList())
        _state.update { it.copy(actions = emptyList()) }
    }

    // ---- Undo ----

    fun undo(id: Long) {
        val s = _state.value
        val record = s.actions.firstOrNull { it.id == id } ?: return
        if (record.undone || id in s.undoing || !ensureCanWrite()) return
        val packages = record.services.map { it.packageName }.toSet()
        _state.update { it.copy(undoing = it.undoing + id, busy = it.busy + packages) }

        viewModelScope.launch {
            val result = runCatching { controller.setEnabled(record.services, !record.enable) }
            val enabled = runCatching { controller.enabledComponents() }.getOrDefault(_state.value.enabled)
            _state.update {
                it.copy(
                    undoing = it.undoing - id,
                    busy = it.busy - packages,
                    enabled = enabled,
                    directAccess = controller.hasDirectAccess(),
                )
            }
            result.onFailure {
                send("Undo failed: ${it.message ?: it.javaClass.simpleName}")
                return@launch
            }
            updateActions { list -> list.map { if (it.id == id) it.copy(undone = true) else it } }
            send("Undone: ${record.summary}")
        }
    }

    // ---- Internals ----

    private fun ensureCanWrite(): Boolean {
        val s = _state.value
        if (s.canWrite) return true
        when (s.shizuku) {
            ShizukuStatus.NEEDS_PERMISSION -> {
                shizuku.requestPermission()
                send("Allow Accessibility Giver in the Shizuku dialog, then try again")
            }
            ShizukuStatus.DENIED -> send("Shizuku access was denied. Allow it in the Shizuku app.")
            ShizukuStatus.OUTDATED -> send("Please update Shizuku")
            else -> send("Start Shizuku first")
        }
        return false
    }

    private fun change(apps: List<AccessibilityApp>, enable: Boolean) {
        val packages = apps.map { it.packageName }.toSet()
        val services = apps.flatMap { it.services }.distinct()
        _state.update { it.copy(busy = it.busy + packages) }

        viewModelScope.launch {
            val before = runCatching { controller.enabledComponents() }.getOrDefault(_state.value.enabled)
            val result = runCatching { controller.setEnabled(services, enable) }
            val enabled = runCatching { controller.enabledComponents() }.getOrDefault(_state.value.enabled)
            _state.update {
                it.copy(busy = it.busy - packages, enabled = enabled, directAccess = controller.hasDirectAccess())
            }

            result.onFailure {
                send("Failed: ${it.message ?: it.javaClass.simpleName}")
                return@launch
            }

            // Save only what really changed, so undo puts back exactly the previous state.
            val changed = services.filter {
                if (enable) it !in before && it in enabled else it in before && it !in enabled
            }
            val record = if (changed.isEmpty()) null else addAction(
                enable = enable,
                labels = apps.filter { app -> app.services.any { it in changed } }.map { it.label },
                services = changed,
            )

            val done = apps.count { app ->
                if (enable) app.services.all { it in enabled } else app.services.none { it in enabled }
            }
            val verb = if (enable) "Turned on" else "Turned off"
            val text = when {
                apps.size == 1 && done == 1 -> "$verb accessibility for ${apps.first().label}"
                apps.size == 1 -> "Android didn't accept the change for ${apps.first().label}"
                done == apps.size -> "$verb accessibility for ${apps.size} apps"
                else -> "$verb $done of ${apps.size} apps; Android didn't accept the rest"
            }
            _messages.trySend(UiMessage(text, undoId = record?.id))
        }
    }

    private fun addAction(enable: Boolean, labels: List<String>, services: List<ComponentName>): ActionRecord {
        val now = System.currentTimeMillis()
        val lastId = _state.value.actions.maxOfOrNull { it.id } ?: 0L
        val record = ActionRecord(
            id = maxOf(now, lastId + 1),
            time = now,
            enable = enable,
            appLabels = labels,
            services = services,
        )
        updateActions { listOf(record) + it }
        return record
    }

    private fun updateActions(transform: (List<ActionRecord>) -> List<ActionRecord>) {
        val updated = transform(_state.value.actions)
        _state.update { it.copy(actions = updated) }
        prefs.saveActions(updated)
    }

    private fun send(message: String) {
        _messages.trySend(UiMessage(message))
    }

    override fun onCleared() {
        shizuku.release()
    }
}
