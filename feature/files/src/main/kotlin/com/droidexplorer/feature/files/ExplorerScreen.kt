package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme

/**
 * File Explorer shell modelled on Windows 11 File Explorer: tab strip, toolbar with address bar and search,
 * command bar, navigation pane (wide screens), details list and status bar.
 * Width classes: Wide >= 840dp (all columns + nav pane), Medium >= 600dp, Narrow below.
 */
@Composable
fun ExplorerScreen(
    modifier: Modifier = Modifier,
    items: List<ExplorerItem> = SampleData.downloads,
    actions: ExplorerActions = ExplorerActions(),
    crumbs: List<String>? = null,
    title: String? = null,
    emptyText: String? = null,
    interactive: Boolean = true,
    nav: NavPaneModel? = null,
    revealPath: String? = null,
    onRevealed: () -> Unit = {},
) {
    val c = FluentTheme.colors
    var navOpen by remember { mutableStateOf(false) }
    val renameBounds = remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var rootOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val rootFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var keyMenu by remember { mutableStateOf<ContextKind?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    val typeAhead = remember { TypeAhead() }
    androidx.compose.runtime.CompositionLocalProvider(LocalRenameBounds provides renameBounds) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(c.windowBackground)
            .onGloballyPositioned { rootOrigin = it.positionInWindow() }
            // A tap outside the open name editor confirms it, like clicking elsewhere in Windows.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val b = renameBounds.value
                        if (b != null && e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                            val p = e.changes.first().position + rootOrigin
                            if (!b.contains(p)) runCatching { rootFocus.requestFocus() }
                        }
                    }
                }
            }
            .focusRequester(rootFocus)
            .focusable()
            .onKeyEvent { ev ->
                handleExplorerKey(ev, actions.copy(selectedCount = items.count { it.selected })) { keyMenu = it } ||
                    (ev.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && !ev.isCtrlPressed && !ev.isAltPressed &&
                        ev.utf16CodePoint.let { it > 32 && Character.isLetterOrDigit(it) } &&
                        typeAhead.type(ev.utf16CodePoint.toChar(), items)?.let { hit ->
                            actions.onSelectNone(); actions.onToggleSelect(hit); true
                        } == true)
            },
    ) {
        val layout = when {
            maxWidth >= 840.dp -> ExplorerLayout.Wide
            maxWidth >= 600.dp -> ExplorerLayout.Medium
            else -> ExplorerLayout.Narrow
        }
        val selectedItems = items.filter { it.selected }
        val derived = actions.copy(selectedCount = selectedItems.size, singleIsFolder = selectedItems.singleOrNull()?.kind == ItemKind.Folder)
        @Suppress("NAME_SHADOWING") val actions = derived
        val toolbarActions = if (nav != null && layout != ExplorerLayout.Wide) actions.copy(onMenu = { navOpen = true }) else actions
        Column(Modifier.fillMaxSize()) {
            ExplorerTabStrip(
                titles = actions.tabTitles ?: listOf(title ?: stringResource(R.string.nav_downloads)),
                selectedIndex = actions.selectedTab,
                onSelect = actions.onSelectTab,
                onClose = actions.onCloseTab,
                onNew = actions.onNewTab,
                onDuplicate = actions.onDuplicateTab,
                onCloseOthers = actions.onCloseOtherTabs,
                onCloseRight = actions.onCloseTabsToRight,
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .background(c.layer),
            ) {
                ExplorerToolbar(showSearchBox = layout != ExplorerLayout.Narrow, actions = toolbarActions, crumbs = crumbs)
                ExplorerCommandBar(
                    hasSelection = items.any { it.selected },
                    compact = layout == ExplorerLayout.Narrow,
                    actions = actions,
                    singleSelection = items.count { it.selected } == 1,
                    interactive = interactive,
                )
                Row(Modifier.weight(1f)) {
                    if (layout == ExplorerLayout.Wide) ExplorerNavPane(model = nav)
                    var emptyMenuAt by remember { mutableStateOf<androidx.compose.ui.unit.IntOffset?>(null) }
                    Box(
                        Modifier.weight(1f).fillMaxSize().pointerInput(Unit) {
                            detectTapGestures(onLongPress = { p -> emptyMenuAt = androidx.compose.ui.unit.IntOffset(p.x.toInt(), p.y.toInt()) })
                        },
                    ) {
                        if (actions.home != null) {
                            HomeScreen(actions.home, Modifier.fillMaxSize())
                        } else if (actions.viewMode == ViewMode.Details) {
                            ExplorerDetailsList(items, layout, Modifier.fillMaxSize(), actions, emptyText, revealPath, onRevealed)
                        } else {
                            ExplorerGridList(items, actions.viewMode, Modifier.fillMaxSize(), actions, emptyText, revealPath, onRevealed)
                        }
                        keyMenu?.let { kind ->
                            Box(Modifier.offset(x = 24.dp, y = 24.dp)) {
                                ExplorerContextMenu(kind, true, { keyMenu = null }, actions)
                            }
                        }
                        emptyMenuAt?.let { at ->
                            Box(Modifier.offset { at }) {
                                ExplorerContextMenu(ContextKind.EmptyArea, true, { emptyMenuAt = null }, actions)
                            }
                        }
                    }
                    if (actions.showDetailsPane && layout == ExplorerLayout.Wide) ExplorerDetailsPane(items.filter { it.selected })
                    if (actions.showPreviewPane && layout == ExplorerLayout.Wide) ExplorerPreviewPane(items.filter { it.selected })
                }
                if (actions.showStatusBar) ExplorerStatusBar(items, actions.viewMode, actions.onViewMode, limited = actions.searchLimited)
            }
        }
        if (navOpen && nav != null && layout != ExplorerLayout.Wide) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { navOpen = false },
            )
            ExplorerNavPane(
                modifier = Modifier.align(Alignment.CenterStart),
                model = nav.copy(onNavigate = { navOpen = false; nav.onNavigate(it) }),
            )
        }
    }
    }
}

/** Keyboard use on tablets and desktops, as in Windows: the Menu key or Shift+F10 opens the context menu, plus the usual file keys. */
internal fun handleExplorerKey(
    ev: androidx.compose.ui.input.key.KeyEvent,
    actions: ExplorerActions,
    openMenu: (ContextKind) -> Unit,
): Boolean {
    if (ev.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return false
    val hasSel = actions.selectedCount > 0
    val ctrl = ev.isCtrlPressed
    return when {
        ev.key == Key.Menu || (ev.isShiftPressed && ev.key == Key.F10) ->
            { openMenu(if (hasSel) ContextKind.Item else ContextKind.EmptyArea); true }
        ev.key == Key.F2 && actions.selectedCount == 1 -> { actions.onRename(); true }
        ev.key == Key.F1 -> { actions.onShowShortcuts(); true }
        ev.key == Key.F5 -> { actions.onRefresh(); true }
        ev.key == Key.Delete && hasSel -> { if (ev.isShiftPressed) actions.onDeletePermanent() else actions.onDelete(); true }
        ev.isAltPressed && ev.key == Key.DirectionLeft -> { actions.onBack(); true }
        ev.isAltPressed && ev.key == Key.DirectionRight -> { actions.onForward(); true }
        ev.isAltPressed && ev.key == Key.DirectionUp -> { actions.onUp(); true }
        ctrl && ev.key == Key.C && hasSel -> { actions.onCopy(); true }
        ctrl && ev.key == Key.X && hasSel -> { actions.onCut(); true }
        ctrl && ev.key == Key.V -> { actions.onPaste(); true }
        ctrl && ev.key == Key.Z && !ev.isShiftPressed && actions.undoLabel != null -> { actions.onUndo(); true }
        ctrl && (ev.key == Key.Y || (ev.key == Key.Z && ev.isShiftPressed)) && actions.redoLabel != null -> { actions.onRedo(); true }
        ctrl && ev.key == Key.A -> { actions.onSelectAll(); true }
        ctrl && ev.isShiftPressed && ev.key == Key.N -> { actions.onNewFolder(); true }
        ev.isAltPressed && ev.key == Key.Enter && hasSel -> { actions.onProperties(); true }
        ctrl && ev.key == Key.Tab && (actions.tabTitles?.size ?: 1) > 1 -> {
            val n = actions.tabTitles!!.size
            actions.onSelectTab(if (ev.isShiftPressed) (actions.selectedTab + n - 1) % n else (actions.selectedTab + 1) % n); true
        }
        ctrl && ev.isShiftPressed && viewModeForKey(ev.key) != null -> { actions.onViewMode(viewModeForKey(ev.key)!!); true }
        ctrl && ev.key == Key.T -> { actions.onNewTab(); true }
        ctrl && ev.key == Key.W && (actions.tabTitles?.size ?: 1) > 1 -> { actions.onCloseTab(actions.selectedTab); true }
        else -> false
    }
}

/** Ctrl+Shift+1…6 pick a view, in the order of the View menu. */
internal fun viewModeForKey(key: Key): ViewMode? = when (key) {
    Key.One -> ViewMode.Details; Key.Two -> ViewMode.List; Key.Three -> ViewMode.Tiles
    Key.Four -> ViewMode.Icons; Key.Five -> ViewMode.Content; Key.Six -> ViewMode.Gallery
    else -> null
}
