package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.platform.testTag
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.storage.api.SortKey
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentShapes
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.icons.FluentIcon
import com.droidexplorer.ui.design.icons.FluentIcons

enum class ExplorerLayout { Wide, Medium, Narrow }

private data class Columns(val modified: Dp?, val type: Dp?, val size: Dp?)

private fun ExplorerLayout.columns(fontScale: Float, hidden: Set<String> = emptySet()): Columns = base(fontScale).let {
    Columns(
        modified = it.modified.takeIf { "modified" !in hidden },
        type = it.type.takeIf { "type" !in hidden },
        size = it.size.takeIf { "size" !in hidden },
    )
}

private fun ExplorerLayout.base(fontScale: Float): Columns = when (this) {
    ExplorerLayout.Wide -> Columns(modified = 170.dp * fontScale, type = 140.dp * fontScale, size = 100.dp * fontScale)
    ExplorerLayout.Medium -> Columns(modified = 150.dp * fontScale, type = null, size = 90.dp * fontScale)
    ExplorerLayout.Narrow -> Columns(modified = 130.dp * fontScale, type = null, size = null)
}

/** True when rows use the compact spacing (Folder Options > View). */
val LocalCompactRows = androidx.compose.runtime.compositionLocalOf { false }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HeaderCell(
    text: String,
    modifier: Modifier,
    sorted: Boolean = false,
    ascending: Boolean = true,
    alignEnd: Boolean = false,
    onLongClick: () -> Unit = {},
    onClick: () -> Unit = {},
) {
    val c = FluentTheme.colors
    Row(modifier.height(32.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text,
            style = FluentTheme.typography.body,
            color = c.textPrimary,
            maxLines = 1,
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        if (sorted) FluentIcon(if (ascending) FluentIcons.Up else FluentIcons.ChevronDown, tint = c.textSecondary, size = 10.dp)
        Spacer(Modifier.width(6.dp))
        Box(Modifier.width(1.dp).height(20.dp).background(c.controlStrokeSecondary))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ColumnHeader(layout: ExplorerLayout, actions: ExplorerActions) {
    val cols = layout.columns(maxOf(1f, androidx.compose.ui.platform.LocalDensity.current.fontScale), actions.hiddenColumns)
    fun toggle(key: SortKey) = actions.onSort(key, if (actions.sortKey == key) !actions.sortAscending else true)
    var chooser by remember { androidx.compose.runtime.mutableStateOf(false) }
    val more = { chooser = true }
    Box(Modifier.fillMaxWidth().testTag("column-header")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            HeaderCell(stringResource(R.string.col_name), Modifier.weight(1f), actions.sortKey == SortKey.NAME, actions.sortAscending, onLongClick = more) { toggle(SortKey.NAME) }
            cols.modified?.let { HeaderCell(stringResource(R.string.col_modified), Modifier.width(it), actions.sortKey == SortKey.MODIFIED, actions.sortAscending, onLongClick = more) { toggle(SortKey.MODIFIED) } }
            cols.type?.let { HeaderCell(stringResource(R.string.col_type), Modifier.width(it), actions.sortKey == SortKey.TYPE, actions.sortAscending, onLongClick = more) { toggle(SortKey.TYPE) } }
            cols.size?.let { HeaderCell(stringResource(R.string.col_size), Modifier.width(it), actions.sortKey == SortKey.SIZE, actions.sortAscending, alignEnd = true, onLongClick = more) { toggle(SortKey.SIZE) } }
        }
        com.droidexplorer.ui.design.controls.FluentDropdownMenu(expanded = chooser, onDismissRequest = { chooser = false }) {
            com.droidexplorer.ui.design.controls.FluentMenuItem(stringResource(R.string.col_name), {}, checked = true, enabled = false)
            listOf("modified" to R.string.col_modified, "type" to R.string.col_type, "size" to R.string.col_size).forEach { (id, label) ->
                com.droidexplorer.ui.design.controls.FluentMenuItem(stringResource(label), { chooser = false; actions.onToggleColumn(id) }, checked = id !in actions.hiddenColumns)
            }
        }
    }
}

@Composable
internal fun GroupHeader(sample: ExplorerItem, groupBy: GroupBy, count: Int) {
    val title = when (groupBy) {
        GroupBy.Type -> sample.kind.typeLabel()
        GroupBy.Size -> sizeBucketOf(sample.sizeKb).label()
        GroupBy.Name -> nameGroupOf(sample.name)
        else -> sample.group.label()
    }
    val c = FluentTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FluentIcon(FluentIcons.ChevronDown, tint = c.textSecondary, size = 10.dp)
        Spacer(Modifier.width(8.dp))
        Text("$title ($count)", style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).height(1.dp).background(c.controlStrokeSecondary))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(item: ExplorerItem, layout: ExplorerLayout, actions: ExplorerActions) {
    val c = FluentTheme.colors
    val cols = layout.columns(maxOf(1f, androidx.compose.ui.platform.LocalDensity.current.fontScale), actions.hiddenColumns)
    var menuOpen by remember { androidx.compose.runtime.mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val fill = when {
        pressed -> c.textPrimary.copy(alpha = 0.14f)
        item.selected -> c.accent.copy(alpha = if (c.isDark) 0.22f else 0.14f)
        hovered -> c.subtleFillSecondary
        else -> Color.Transparent
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .height(if (LocalCompactRows.current) 24.dp else 32.dp)
            .clip(FluentShapes.control)
            .background(fill, FluentShapes.control)
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = c.textPrimary),
                onClick = { actions.onOpen(item) },
                onLongClick = { if (item.selected) menuOpen = true else actions.onToggleSelect(item) },
            ),
    ) {
        ExplorerContextMenu(ContextKind.Item, menuOpen, { menuOpen = false }, actions)
        if (item.selected) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(16.dp)
                    .background(c.accent, RoundedCornerShape(2.dp)),
            )
        }
        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).alpha(if (item.hidden) 0.5f else 1f).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (actions.showCheckboxes) {
                    FluentCheckBox(item.selected, { actions.onToggleSelect(item) }, Modifier.testTag("row-check"))
                    Spacer(Modifier.width(8.dp))
                }
                FileGlyph(item.kind)
                Spacer(Modifier.width(10.dp))
                if (actions.renamingPath == item.path) {
                    InlineRenameField(
                        initial = item.name,
                        isFolder = item.kind == ItemKind.Folder,
                        onCommit = { actions.onRenameCommit(item.path, it) },
                        onCancel = actions.onRenameCancel,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Text(
                        displayName(item, actions.hideExtensions),
                        style = FluentTheme.typography.body,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.location?.let { loc ->
                    Spacer(Modifier.width(10.dp))
                    Text(loc, style = FluentTheme.typography.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            cols.modified?.let {
                Box(Modifier.width(it).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                    Text(
                        item.modified,
                        style = FluentTheme.typography.body.copy(textDirection = TextDirection.Ltr),
                        color = c.textPrimary,
                        maxLines = 1,
                    )
                }
            }
            cols.type?.let {
                Text(
                    item.kind.typeLabel(),
                    style = FluentTheme.typography.body,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(it).padding(horizontal = 8.dp),
                )
            }
            cols.size?.let {
                Box(Modifier.width(it).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterEnd) {
                    Text(
                        item.sizeKb?.let(::formatSizeKb).orEmpty(),
                        style = FluentTheme.typography.body.copy(textDirection = TextDirection.Ltr),
                        color = c.textPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Details view: sortable column header, optional groups with a rule line, and rows with a selection pill. */
@Composable
fun ExplorerDetailsList(
    items: List<ExplorerItem>,
    layout: ExplorerLayout,
    modifier: Modifier = Modifier,
    actions: ExplorerActions = ExplorerActions(),
    emptyText: String? = null,
    revealPath: String? = null,
    onRevealed: () -> Unit = {},
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val groupBy = actions.groupBy
    val groups = androidx.compose.runtime.remember(items, groupBy) { groupItems(items, groupBy) }
    androidx.compose.runtime.LaunchedEffect(revealPath, groups) {
        if (revealPath == null) return@LaunchedEffect
        val found = flatIndexOf(groups, revealPath)
        if (found >= 0) {
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == found }) listState.animateScrollToItem(found)
            onRevealed()
        }
    }
    androidx.compose.foundation.layout.Column(modifier.testTag("view-details")) {
        ColumnHeader(layout, actions)
        LazyColumn(Modifier.weight(1f), state = listState) {
            groups.forEach { (header, rows) ->
                if (header != null) item(key = "group-${header.group.name}-${header.kind.name}") { GroupHeader(header, groupBy, rows.size) }
                items(rows, key = { it.path }) { ItemRow(it, layout, actions) }
            }
            if (items.isEmpty() && emptyText != null) {
                item(key = "empty") {
                    Text(
                        emptyText,
                        style = FluentTheme.typography.body,
                        color = FluentTheme.colors.textSecondary,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SizeBucket.label(): String = stringResource(
    when (this) {
        SizeBucket.Folders -> R.string.size_g_folders
        SizeBucket.Empty -> R.string.size_g_empty
        SizeBucket.Tiny -> R.string.size_g_tiny
        SizeBucket.Small -> R.string.size_g_small
        SizeBucket.Medium -> R.string.size_g_medium
        SizeBucket.Large -> R.string.size_g_large
        SizeBucket.Huge -> R.string.size_g_huge
        SizeBucket.Gigantic -> R.string.size_g_gigantic
    },
)
