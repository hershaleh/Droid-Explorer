package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.platform.testTag
import com.droidexplorer.storage.api.SortOrder
import com.droidexplorer.storage.api.Sorting
import com.droidexplorer.storage.api.StorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentShapes
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.icons.FluentIcon
import com.droidexplorer.ui.design.icons.FluentIcons

@Composable
private fun NavTreeItem(
    label: String,
    icon: @Composable () -> Unit,
    depth: Int = 0,
    expanded: Boolean? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onToggle: (() -> Unit)? = null,
    toggleTag: String? = null,
) {
    val c = FluentTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .height(32.dp)
            .clip(FluentShapes.control)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = androidx.compose.material3.ripple(color = c.textPrimary),
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .background(if (selected) c.subtleFillSecondary else Color.Transparent, FluentShapes.control),
    ) {
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(16.dp)
                    .background(c.accent, RoundedCornerShape(2.dp)),
            )
        }
        Row(
            Modifier.align(Alignment.CenterStart).padding(start = (4 + depth * 16).dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(width = 24.dp, height = 32.dp)
                    .then(if (onToggle != null && expanded != null) Modifier.clickable(onClick = onToggle) else Modifier)
                    .then(if (toggleTag != null) Modifier.testTag(toggleTag) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (expanded != null) {
                    FluentIcon(
                        if (expanded) FluentIcons.ChevronDown else FluentIcons.ChevronRight,
                        tint = c.textSecondary,
                        size = 10.dp,
                    )
                }
            }
            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                style = FluentTheme.typography.body,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NavEditButton(text: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(28.dp).clip(FluentShapes.control).clickable(onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = FluentTheme.typography.caption, color = FluentTheme.colors.textPrimary) }
}

@Composable
private fun NavDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .height(1.dp)
            .background(FluentTheme.colors.controlStrokeSecondary),
    )
}

/** A Quick access shortcut shown in the live navigation pane. */
data class QuickEntry(val label: String, val icon: FluentIcons, val path: String)

/**
 * Expanded/collapsed state and lazily loaded sub-folders of the navigation tree.
 * "This device" and "Quick access" start expanded, like in Windows.
 */
class NavTreeState(private val provider: StorageProvider) {
    private val expanded = mutableStateMapOf(THIS_DEVICE to true, QUICK_ACCESS to true)
    private val loaded = mutableStateMapOf<String, List<String>>()

    fun isExpanded(key: String) = expanded[key] == true
    fun expand(key: String) { expanded[key] = true }
    fun toggle(key: String) { expanded[key] = !isExpanded(key) }
    fun childrenOf(path: String): List<String>? = loaded[path]

    /** Forget loaded folders so expanded nodes reload (after a refresh or a file operation). */
    fun invalidate() = loaded.clear()

    suspend fun load(path: String) {
        if (loaded.containsKey(path)) return
        val folders = withContext(Dispatchers.IO) {
            try {
                Sorting.sort(provider.list(path, false).filter { it.isDirectory }, SortOrder()).map { it.path }
            } catch (_: Exception) {
                emptyList()
            }
        }
        loaded[path] = folders
    }

    companion object { const val QUICK_ACCESS = "::quick-access" }
}

/** What the live navigation pane shows and does. Only working destinations are listed. */
object NavWidth {
    const val DEFAULT = 260
    const val MIN = 180
    const val MAX = 420
    fun clamp(w: Int) = w.coerceIn(MIN, MAX)
    /** The width after a horizontal drag of [deltaDp]; in a right-to-left layout the pane is on the right, so dragging left widens it. */
    fun after(width: Int, deltaDp: Float, rtl: Boolean): Int = clamp(width + (if (rtl) -deltaDp else deltaDp).toInt())
}

/** Which navigation-pane groups are shown and in what order. Ids are stable; unknown ids are ignored. */
object NavGroups {
    const val QUICK = "quick"
    const val DEVICE = "device"
    val all = listOf(QUICK, DEVICE)
    fun order(saved: List<String>): List<String> = (saved.filter { it in all }.distinct() + all).distinct()
    fun visible(order: List<String>, hidden: Collection<String>): List<String> = order.filter { it !in hidden }
    fun move(order: List<String>, id: String, delta: Int): List<String> {
        val i = order.indexOf(id)
        val j = i + delta
        if (i < 0 || j !in order.indices) return order
        return order.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
    }
    fun hide(hidden: Set<String>, id: String, order: List<String>): Set<String> =
        if (order.count { it !in hidden } <= 1) hidden else hidden + id
    fun show(hidden: Set<String>, id: String): Set<String> = hidden - id
}

data class NavPaneModel(
    val tree: NavTreeState,
    val quick: List<QuickEntry>,
    /** Favorite folders (full paths), shown under Quick access. */
    val favorites: List<String> = emptyList(),
    val volumes: List<VolumeInfo>,
    val currentPath: String,
    val volumeFor: (String) -> VolumeInfo?,
    val onNavigate: (String) -> Unit,
    val width: Int = NavWidth.DEFAULT,
    val onResize: (Float) -> Unit = {},
    val onResizeDone: () -> Unit = {},
    val groupOrder: List<String> = NavGroups.all,
    val hiddenGroups: Set<String> = emptySet(),
    val onMoveGroup: (String, Int) -> Unit = { _, _ -> },
    val onHideGroup: (String) -> Unit = { _ -> },
    val onShowGroup: (String) -> Unit = { _ -> },
)

@Composable
private fun FolderNode(path: String, label: String, icon: @Composable () -> Unit, depth: Int, model: NavPaneModel) {
    val tree = model.tree
    val open = tree.isExpanded(path)
    val kids = tree.childrenOf(path)
    LaunchedEffect(path, open, kids == null) { if (open) tree.load(path) }
    NavTreeItem(
        label = label,
        icon = icon,
        depth = depth,
        expanded = if (kids != null && kids.isEmpty()) null else open,
        selected = model.currentPath == path,
        onClick = { model.onNavigate(path) },
        onToggle = { tree.toggle(path) },
        toggleTag = "nav-toggle-$path",
    )
    if (open) kids?.forEach { child -> FolderNode(child, child.substringAfterLast('/'), { FolderGlyph() }, depth + 1, model) }
}

@Composable
private fun LiveNavPane(model: NavPaneModel, modifier: Modifier) {
    val c = FluentTheme.colors
    val internal = stringResource(R.string.addr_internal)
    val tree = model.tree
    // Open the tree down to the folder being shown, so it is always visible and highlighted.
    LaunchedEffect(model.currentPath) {
        val root = model.volumeFor(model.currentPath)?.path ?: return@LaunchedEffect
        if (!model.currentPath.startsWith(root)) return@LaunchedEffect
        tree.expand(root)
        var acc = root.trimEnd('/')
        model.currentPath.removePrefix(root).trim('/').split('/').filter { it.isNotEmpty() }.dropLast(1).forEach {
            acc = "$acc/$it"
            tree.expand(acc)
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    Row(modifier.width(model.width.dp).fillMaxHeight()) {
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(c.windowBackground)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
    ) {
        var editing by remember { mutableStateOf(false) }
        val shown = if (editing) model.groupOrder else NavGroups.visible(model.groupOrder, model.hiddenGroups)
        shown.forEachIndexed { index, id ->
            if (index > 0) NavDivider()
            val hiddenNow = id in model.hiddenGroups
            if (editing) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(if (id == NavGroups.QUICK) R.string.nav_quick_access else R.string.nav_this_device),
                        style = FluentTheme.typography.caption,
                        color = if (hiddenNow) c.textSecondary else c.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    NavEditButton("▲", "nav-up-$id") { model.onMoveGroup(id, -1) }
                    NavEditButton("▼", "nav-down-$id") { model.onMoveGroup(id, 1) }
                    if (hiddenNow) NavEditButton("+", "nav-show-$id") { model.onShowGroup(id) }
                    else NavEditButton("✕", "nav-hide-$id") { model.onHideGroup(id) }
                }
            }
            if (!hiddenNow) {
                if (id == NavGroups.QUICK) {
        NavTreeItem(
            stringResource(R.string.nav_quick_access),
            { FluentIcon(FluentIcons.Home, tint = c.accent) },
            expanded = tree.isExpanded(NavTreeState.QUICK_ACCESS),
            selected = model.currentPath == HOME,
            onClick = { model.onNavigate(HOME) },
            onToggle = { tree.toggle(NavTreeState.QUICK_ACCESS) },
        )
        if (tree.isExpanded(NavTreeState.QUICK_ACCESS)) {
            model.quick.forEach { q ->
                NavTreeItem(
                    q.label,
                    { FluentIcon(q.icon) },
                    depth = 1,
                    selected = model.currentPath == q.path,
                    onClick = { model.onNavigate(q.path) },
                )
            }
            model.favorites.forEach { path ->
                NavTreeItem(
                    path.substringAfterLast('/'),
                    { FolderGlyph() },
                    depth = 1,
                    selected = model.currentPath == path,
                    onClick = { model.onNavigate(path) },
                )
            }
        }
                } else {
        NavTreeItem(
            stringResource(R.string.nav_this_device),
            { FluentIcon(FluentIcons.Network) },
            expanded = tree.isExpanded(THIS_DEVICE),
            selected = model.currentPath == THIS_DEVICE,
            onClick = { model.onNavigate(THIS_DEVICE) },
            onToggle = { tree.toggle(THIS_DEVICE) },
        )
        if (tree.isExpanded(THIS_DEVICE)) {
            model.volumes.forEach { v ->
                FolderNode(v.path, v.label.ifEmpty { internal }, { FluentIcon(FluentIcons.Drive) }, 1, model)
            }
        }
                }
            }
        }
        NavDivider()
        NavTreeItem(
            if (editing) stringResource(R.string.nav_customize_done) else stringResource(R.string.nav_customize),
            { Text("⚙", color = c.textSecondary) },
            onClick = { editing = !editing },
        )
    }
    Box(
        Modifier.width(6.dp).fillMaxHeight().background(c.windowBackground)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { model.onResizeDone() }, onDragCancel = { model.onResizeDone() }) { _, dx -> model.onResize(dx / density) }
            }
            .testTag("nav-resize"),
    )
    }
}

/** Navigation pane on the Mica background. With a [model] it is live; without one it is a static preview. */
@Composable
fun ExplorerNavPane(modifier: Modifier = Modifier, model: NavPaneModel? = null) {
    if (model != null) {
        LiveNavPane(model, modifier)
        return
    }
    val c = FluentTheme.colors
    Column(
        modifier = modifier
            .width(260.dp)
            .fillMaxHeight()
            .background(c.windowBackground)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        NavTreeItem(stringResource(R.string.nav_home), { FluentIcon(FluentIcons.Home) })
        NavDivider()
        NavTreeItem(stringResource(R.string.nav_quick_access), { FluentIcon(FluentIcons.Home, tint = c.accent) }, expanded = true)
        NavTreeItem(stringResource(R.string.nav_downloads), { FluentIcon(FluentIcons.Download) }, depth = 1, selected = true)
        NavTreeItem(stringResource(R.string.nav_documents), { FluentIcon(FluentIcons.Document) }, depth = 1)
        NavTreeItem(stringResource(R.string.nav_pictures), { FluentIcon(FluentIcons.Picture) }, depth = 1)
        NavTreeItem(stringResource(R.string.nav_music), { FluentIcon(FluentIcons.Music) }, depth = 1)
        NavTreeItem(stringResource(R.string.nav_videos), { FluentIcon(FluentIcons.Video) }, depth = 1)
        NavDivider()
        NavTreeItem(stringResource(R.string.nav_this_device), { FluentIcon(FluentIcons.Network) }, expanded = true)
        NavTreeItem(stringResource(R.string.nav_internal), { FluentIcon(FluentIcons.Drive) }, depth = 1, expanded = false)
        NavTreeItem(stringResource(R.string.nav_sd), { FluentIcon(FluentIcons.Drive) }, depth = 1, expanded = false)
        NavDivider()
        NavTreeItem(stringResource(R.string.nav_cloud), { FluentIcon(FluentIcons.Cloud) }, expanded = false)
        NavTreeItem(stringResource(R.string.nav_network), { FluentIcon(FluentIcons.Network) }, expanded = false)
    }
}
