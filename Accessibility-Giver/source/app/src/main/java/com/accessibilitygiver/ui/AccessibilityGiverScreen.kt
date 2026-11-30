package com.accessibilitygiver.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.accessibilitygiver.AccessibilityApp
import com.accessibilitygiver.ActionRecord
import com.accessibilitygiver.AppFilter
import com.accessibilitygiver.MainViewModel
import com.accessibilitygiver.Page
import com.accessibilitygiver.PendingChange
import com.accessibilitygiver.ShizukuManager
import com.accessibilitygiver.ShizukuStatus
import com.accessibilitygiver.UiState
import kotlinx.coroutines.flow.collectLatest

@Composable
fun AccessibilityGiverScreen(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.messages.collectLatest { message ->
            val result = snackbar.showSnackbar(
                message = message.text,
                actionLabel = if (message.undoId != null) "Undo" else null,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed && message.undoId != null) vm.undo(message.undoId)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    BackHandler(enabled = state.selectionMode || state.page != Page.APPS) {
        if (state.selectionMode) vm.exitSelection() else vm.setPage(Page.APPS)
    }

    state.pendingChange?.let { change ->
        ConfirmChangeDialog(
            change = change,
            onConfirm = vm::confirmPendingChange,
            onDismiss = vm::dismissPendingChange,
        )
    }

    Scaffold(
        containerColor = GiverColors.Background,
        topBar = {
            when (state.page) {
                Page.APPS -> Column(Modifier.background(GiverColors.Background)) {
                    TopBar(
                        state = state,
                        onSelect = { vm.startSelection() },
                        onRefresh = vm::reload,
                        onSelectAll = vm::selectAll,
                        onCancel = vm::exitSelection,
                    )
                    FilterTabs(selected = state.filter, onSelect = vm::setFilter)
                }
                Page.ACTIONS -> PageTitle("Actions")
                Page.SETTINGS -> PageTitle("Settings")
            }
        },
        bottomBar = {
            if (state.selectionMode) {
                SelectionBar(
                    count = state.selected.size,
                    onGrant = { vm.applyToSelected(enable = true) },
                    onRevoke = { vm.applyToSelected(enable = false) },
                )
            } else {
                BottomNav(page = state.page, onPage = vm::setPage)
            }
        },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = GiverColors.TextPrimary,
                    contentColor = GiverColors.Background,
                    actionColor = Color(0xFF1E8C4A),
                )
            }
        },
    ) { padding ->
        when (state.page) {
            Page.APPS -> AppsPage(state, padding, vm)
            Page.ACTIONS -> ActionsPage(state, padding, onUndo = vm::undo)
            Page.SETTINGS -> SettingsPage(
                state = state,
                padding = padding,
                onConfirmChanges = vm::setConfirmChanges,
                onClearActions = vm::clearActions,
            )
        }
    }
}

@Composable
private fun AppsPage(state: UiState, padding: PaddingValues, vm: MainViewModel) {
    val context = LocalContext.current
    val visibleApps = state.visibleApps

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "status") {
            StatusCard(
                status = state.shizuku,
                directAccess = state.directAccess,
                packageName = context.packageName,
                onAllow = vm::requestShizukuPermission,
                onOpenShizuku = { openShizuku(context) },
            )
        }
        item(key = "search") {
            SearchField(query = state.query, onQueryChange = vm::setQuery)
        }

        when {
            state.loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GiverColors.Accent)
                }
            }

            visibleApps.isEmpty() -> item(key = "empty") {
                val text = when {
                    state.query.isNotBlank() -> "No apps match \"${state.query}\"."
                    state.filter == AppFilter.SYSTEM -> "No system apps have an accessibility service."
                    state.filter == AppFilter.USER -> "No user apps have an accessibility service."
                    else -> "No installed apps have an accessibility service."
                }
                Text(text = text, color = GiverColors.TextSecondary, modifier = Modifier.fillMaxWidth().padding(32.dp))
            }

            else -> {
                item(key = "count") {
                    val tabApps = state.tabApps
                    val on = tabApps.count { state.isEnabled(it) }
                    Text(
                        text = "${tabApps.size} apps · $on enabled",
                        color = GiverColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                }
                items(visibleApps, key = { it.packageName }) { app ->
                    AppCard(
                        app = app,
                        enabled = state.isEnabled(app),
                        busy = app.packageName in state.busy,
                        selectionMode = state.selectionMode,
                        selected = app.packageName in state.selected,
                        onToggle = { vm.toggle(app) },
                        onSelect = { vm.toggleSelection(app) },
                        onLongPress = {
                            if (state.selectionMode) vm.toggleSelection(app) else vm.startSelection(app)
                        },
                    )
                }
            }
        }
        item(key = "bottomSpace") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TopBar(
    state: UiState,
    onSelect: () -> Unit,
    onRefresh: () -> Unit,
    onSelectAll: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(GiverColors.Background)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.selectionMode) {
            IconButton(onClick = onCancel) {
                Icon(Icons.Default.Close, contentDescription = "Cancel selection", tint = GiverColors.TextPrimary)
            }
            Text(
                text = "${state.selected.size} selected",
                color = GiverColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            val allSelected = state.visibleApps.isNotEmpty() &&
                state.selected.containsAll(state.visibleApps.map { it.packageName })
            TextButton(onClick = onSelectAll) {
                Text(if (allSelected) "None" else "All", color = GiverColors.Accent)
            }
        } else {
            Text(
                text = "Accessibility Giver",
                color = GiverColors.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSelect, enabled = state.apps.isNotEmpty()) {
                Text("Select", color = GiverColors.Accent)
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = GiverColors.TextPrimary)
            }
        }
    }
}

/** Title bar for the Actions and Settings pages. */
@Composable
private fun PageTitle(title: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(GiverColors.Background)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)
            .height(48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(title, color = GiverColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

/** The three tabs at the top: All apps, System apps, User apps. */
@Composable
private fun FilterTabs(selected: AppFilter, onSelect: (AppFilter) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(GiverColors.Card)
            .padding(4.dp),
    ) {
        AppFilter.entries.forEach { filter ->
            val isSelected = filter == selected
            val background by animateColorAsState(
                targetValue = if (isSelected) GiverColors.Accent else Color.Transparent,
                label = "tabBackground",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(background)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(filter) })
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = filter.title,
                    color = if (isSelected) GiverColors.OnAccent else GiverColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BottomNav(page: Page, onPage: (Page) -> Unit) {
    NavigationBar(containerColor = GiverColors.Card) {
        Page.entries.forEach { item ->
            NavigationBarItem(
                selected = item == page,
                onClick = { onPage(item) },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(item.title) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = GiverColors.OnAccent,
                    selectedTextColor = GiverColors.TextPrimary,
                    indicatorColor = GiverColors.Accent,
                    unselectedIconColor = GiverColors.TextSecondary,
                    unselectedTextColor = GiverColors.TextSecondary,
                ),
            )
        }
    }
}

private val Page.icon: ImageVector
    get() = when (this) {
        Page.APPS -> Icons.Default.Home
        Page.ACTIONS -> Icons.AutoMirrored.Filled.List
        Page.SETTINGS -> Icons.Default.Settings
    }

/** Shown before turning accessibility on or off, unless turned off in Settings. */
@Composable
private fun ConfirmChangeDialog(change: PendingChange, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val names = change.apps.map { it.label }
    val target = if (names.size == 1) names.first() else "${names.size} apps"
    val message = buildString {
        append(
            if (change.enable) "This gives $target accessibility access."
            else "This removes accessibility access from $target."
        )
        if (names.size > 1) {
            append("\n\n")
            append(names.take(5).joinToString(", "))
            if (names.size > 5) append(" and ${names.size - 5} more")
        }
        append("\n\nYou can turn off this prompt in Settings.")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GiverColors.Card,
        titleContentColor = GiverColors.TextPrimary,
        textContentColor = GiverColors.TextSecondary,
        title = { Text(if (change.enable) "Turn on accessibility?" else "Turn off accessibility?") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = if (change.enable) "Turn on" else "Turn off",
                    color = GiverColors.Accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = GiverColors.TextPrimary)
            }
        },
    )
}

/** Every saved action, newest first, each with its own Undo button. */
@Composable
private fun ActionsPage(state: UiState, padding: PaddingValues, onUndo: (Long) -> Unit) {
    if (state.actions.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "No actions yet.\nEvery time you turn accessibility on or off it's saved here, so you can undo it.",
                color = GiverColors.TextSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.actions, key = { it.id }) { record ->
            ActionCard(record = record, undoing = record.id in state.undoing, onUndo = { onUndo(record.id) })
        }
        item(key = "bottomSpace") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ActionCard(record: ActionRecord, undoing: Boolean, onUndo: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(GiverColors.Card)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(
                    when {
                        record.undone -> GiverColors.Outline
                        record.enable -> GiverColors.Accent
                        else -> GiverColors.Warning
                    }
                )
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (record.enable) "Turned on" else "Turned off",
                color = if (record.undone) GiverColors.TextSecondary else GiverColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = record.appLabels.joinToString(", "),
                color = GiverColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = DateUtils.getRelativeTimeSpanString(
                    record.time,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                ).toString(),
                color = GiverColors.Outline,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            record.undone -> Text("Undone", color = GiverColors.Outline, fontSize = 13.sp)
            undoing -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = GiverColors.Accent,
                strokeWidth = 2.5.dp,
            )
            else -> OutlinedButton(onClick = onUndo, shape = RoundedCornerShape(12.dp)) {
                Text("Undo", color = GiverColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun SettingsPage(
    state: UiState,
    padding: PaddingValues,
    onConfirmChanges: (Boolean) -> Unit,
    onClearActions: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "confirm") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GiverColors.Card)
                    .toggleable(
                        value = state.confirmChanges,
                        role = Role.Switch,
                        onValueChange = onConfirmChanges,
                    )
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Ask before changing",
                        color = GiverColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Show a prompt before turning accessibility on or off for apps.",
                        color = GiverColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = state.confirmChanges,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = GiverColors.OnAccent,
                        checkedTrackColor = GiverColors.Accent,
                        uncheckedThumbColor = GiverColors.Outline,
                        uncheckedTrackColor = GiverColors.Background,
                        uncheckedBorderColor = GiverColors.Outline,
                    ),
                )
            }
        }
        item(key = "history") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GiverColors.Card)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Action history",
                        color = GiverColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    val count = state.actions.size
                    Text(
                        if (count == 1) "1 saved action" else "$count saved actions",
                        color = GiverColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(
                    onClick = onClearActions,
                    enabled = state.actions.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        "Clear",
                        color = if (state.actions.isNotEmpty()) GiverColors.TextPrimary else GiverColors.Outline,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppCard(
    app: AccessibilityApp,
    enabled: Boolean,
    busy: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val background by animateColorAsState(
        targetValue = if (selected) GiverColors.CardSelected else GiverColors.Card,
        label = "cardBackground",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (selected) Modifier.border(2.dp, GiverColors.Accent, shape) else Modifier)
            .combinedClickable(
                onClick = { if (selectionMode) onSelect() else onToggle() },
                onLongClick = onLongPress,
            )
            .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // App icon
        Image(
            bitmap = app.icon,
            contentDescription = null,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(14.dp))

        // App name
        Column(Modifier.weight(1f)) {
            Text(
                text = app.label,
                color = GiverColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val details = buildList {
                if (app.services.size > 1) add("${app.services.size} services")
                if (app.isSystem) add("System")
                if (isEmpty()) add(app.packageName)
            }.joinToString(" · ")
            Text(
                text = details,
                color = GiverColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // One-click checkbox (or selection mark in batch mode)
        if (selectionMode) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                SelectionMark(selected)
            }
        } else {
            EnableCheck(checked = enabled, busy = busy, label = app.label, onToggle = onToggle)
        }
    }
}

/** The round checkbox from the sketch: one tap grants or revokes accessibility. */
@Composable
private fun EnableCheck(checked: Boolean, busy: Boolean, label: String, onToggle: () -> Unit) {
    val fill by animateColorAsState(if (checked) GiverColors.Accent else Color.Transparent, label = "checkFill")
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = checked, enabled = !busy, role = Role.Checkbox, onValueChange = { onToggle() }),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = GiverColors.Accent,
                strokeWidth = 2.5.dp,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(fill)
                    .then(if (checked) Modifier else Modifier.border(2.dp, GiverColors.Outline, CircleShape)),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Accessibility on for $label",
                        tint = GiverColors.OnAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionMark(selected: Boolean) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(shape)
            .background(if (selected) GiverColors.Accent else Color.Transparent)
            .then(if (selected) Modifier else Modifier.border(2.dp, GiverColors.Outline, shape)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = "Selected", tint = GiverColors.OnAccent, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SelectionBar(count: Int, onGrant: () -> Unit, onRevoke: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(GiverColors.Background)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = onRevoke,
            enabled = count > 0,
            modifier = Modifier.weight(1f).height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text("Revoke", color = if (count > 0) GiverColors.TextPrimary else GiverColors.Outline)
        }
        Button(
            onClick = onGrant,
            enabled = count > 0,
            modifier = Modifier.weight(1f).height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = GiverColors.Accent,
                contentColor = GiverColors.OnAccent,
            ),
        ) {
            Text(if (count > 0) "Grant ($count)" else "Grant", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StatusCard(
    status: ShizukuStatus,
    directAccess: Boolean,
    packageName: String,
    onAllow: () -> Unit,
    onOpenShizuku: () -> Unit,
) {
    val ok = directAccess || status == ShizukuStatus.READY
    val (title, body) = when {
        directAccess -> "Ready" to "Tap the circle next to an app to grant or revoke accessibility. Long-press to select several."
        status == ShizukuStatus.READY -> "Connected to Shizuku" to "Tap the circle next to an app to grant or revoke accessibility."
        status == ShizukuStatus.NEEDS_PERMISSION -> "Allow Shizuku access" to "Accessibility Giver needs Shizuku to change accessibility settings."
        status == ShizukuStatus.DENIED -> "Shizuku access denied" to "Open Shizuku and allow Accessibility Giver under authorized apps."
        status == ShizukuStatus.OUTDATED -> "Shizuku is too old" to "Update Shizuku to version 11 or newer."
        else -> "Shizuku isn't running" to "Install and start Shizuku, or run this once from a computer instead:"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(GiverColors.Card)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (ok) GiverColors.Accent else GiverColors.Warning)
            )
            Spacer(Modifier.width(10.dp))
            Text(title, color = GiverColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(body, color = GiverColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)

        if (!ok && status == ShizukuStatus.NOT_RUNNING) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS",
                color = GiverColors.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(GiverColors.Background)
                    .padding(10.dp),
            )
        }

        if (!ok) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status == ShizukuStatus.NEEDS_PERMISSION) {
                    Button(
                        onClick = onAllow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GiverColors.Accent,
                            contentColor = GiverColors.OnAccent,
                        ),
                    ) { Text("Allow") }
                }
                OutlinedButton(onClick = onOpenShizuku) {
                    Text("Open Shizuku", color = GiverColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("Search apps") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                }
            }
        },
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = GiverColors.Card,
            unfocusedContainerColor = GiverColors.Card,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = GiverColors.TextPrimary,
            unfocusedTextColor = GiverColors.TextPrimary,
            cursorColor = GiverColors.Accent,
            focusedPlaceholderColor = GiverColors.TextSecondary,
            unfocusedPlaceholderColor = GiverColors.TextSecondary,
            focusedLeadingIconColor = GiverColors.TextSecondary,
            unfocusedLeadingIconColor = GiverColors.TextSecondary,
            focusedTrailingIconColor = GiverColors.TextSecondary,
            unfocusedTrailingIconColor = GiverColors.TextSecondary,
        ),
    )
}

private fun openShizuku(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
