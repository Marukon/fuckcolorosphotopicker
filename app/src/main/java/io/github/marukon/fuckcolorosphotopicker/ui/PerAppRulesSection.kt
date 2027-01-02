package io.github.marukon.fuckcolorosphotopicker.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class ModeOption<T>(
    val value: T,
    val label: String,
    val shortLabel: String,
    val description: String
)

internal fun filterAppsForRules(
    installedApps: List<InstalledAppItem>,
    configuredPackages: Set<String>,
    searchQuery: String,
    onlyConfigured: Boolean,
    showSystemApps: Boolean
): List<InstalledAppItem> {
    val q = searchQuery.trim().lowercase()
    return installedApps.asSequence()
        .filter { item ->
            val hasRule = item.packageName in configuredPackages
            if (onlyConfigured && !hasRule) return@filter false
            if (!showSystemApps && item.isSystem && !hasRule) return@filter false
            if (q.isNotEmpty()) {
                item.label.lowercase().contains(q) || item.packageName.lowercase().contains(q)
            } else {
                true
            }
        }
        .sortedWith(
            compareByDescending<InstalledAppItem> { it.packageName in configuredPackages }
        )
        .toList()
}

internal fun LazyListScope.perAppRulesSection(
    keyPrefix: String,
    configuredCount: Int,
    appsLoading: Boolean,
    hasInstalledApps: Boolean,
    filteredApps: List<InstalledAppItem>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onlyConfigured: Boolean,
    onOnlyConfiguredChange: (Boolean) -> Unit,
    showSystemApps: Boolean,
    onShowSystemAppsChange: (Boolean) -> Unit,
    selectionMode: Boolean,
    onToggleSelectionMode: () -> Unit,
    selectedPackages: Set<String>,
    onToggleSelectPackage: (String) -> Unit,
    onToggleSelectAllVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onOpenBatchSheet: () -> Unit,
    onRequestClearRules: () -> Unit,
    overrideShortLabelForApp: (String) -> String?,
    onClickApp: (InstalledAppItem) -> Unit
) {
    item(key = "${keyPrefix}_per_app_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                SectionTitle("按应用配置")
                StatusPill(
                    text = "已设 $configuredCount 个",
                    containerColor = if (configuredCount > 0) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (configuredCount > 0) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (!appsLoading && hasInstalledApps) {
                    TextButton(
                        onClick = onToggleSelectionMode,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = if (selectionMode) Icons.Rounded.Close else Icons.Rounded.Checklist,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (selectionMode) "退出批量" else "批量编辑",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (configuredCount > 0 && !selectionMode) {
                    TextButton(
                        onClick = onRequestClearRules,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "清空规则",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    item(key = "${keyPrefix}_per_app_search") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                placeholder = {
                    Text(
                        text = "搜索应用名或包名",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(imageVector = Icons.Rounded.Close, contentDescription = null)
                        }
                    }
                }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !onlyConfigured,
                    onClick = { onOnlyConfiguredChange(false) },
                    label = {
                        Text(
                            text = "全部应用",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                FilterChip(
                    selected = onlyConfigured,
                    onClick = { onOnlyConfiguredChange(true) },
                    label = {
                        Text(
                            text = "仅已配置",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                FilterChip(
                    selected = showSystemApps,
                    onClick = { onShowSystemAppsChange(!showSystemApps) },
                    label = {
                        Text(
                            text = "系统应用",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }

    if (selectionMode) {
        item(key = "${keyPrefix}_batch_bar") {
            val allVisibleSelected = filteredApps.isNotEmpty() &&
                filteredApps.all { it.packageName in selectedPackages }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "已选 ${selectedPackages.size} 项",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (filteredApps.isNotEmpty()) {
                            TextButton(
                                onClick = onToggleSelectAllVisible,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (allVisibleSelected) "取消全选" else "全选当前",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (selectedPackages.isNotEmpty()) {
                            TextButton(
                                onClick = onClearSelection,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "清空选择",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onOpenBatchSheet,
                            enabled = selectedPackages.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "批量设置",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (appsLoading) {
        item(key = "${keyPrefix}_apps_loading") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        }
    } else if (filteredApps.isEmpty()) {
        item(key = "${keyPrefix}_apps_empty") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (onlyConfigured) "暂无单独配置的应用" else "未找到匹配的应用",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else {
        itemsIndexed(
            items = filteredApps,
            key = { _, app -> "${keyPrefix}_${app.packageName}" }
        ) { index, app ->
            val overrideShortLabel = overrideShortLabelForApp(app.packageName)
            val isSelected = app.packageName in selectedPackages
            AppRuleRowCard(
                app = app,
                overrideShortLabel = overrideShortLabel,
                isFirst = index == 0,
                isLast = index == filteredApps.lastIndex,
                selectionMode = selectionMode,
                selected = isSelected,
                onClick = {
                    if (selectionMode) {
                        onToggleSelectPackage(app.packageName)
                    } else {
                        onClickApp(app)
                    }
                }
            )
        }
    }
}

@Composable
internal fun AppRuleRowCard(
    app: InstalledAppItem,
    overrideShortLabel: String?,
    isFirst: Boolean,
    isLast: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var iconBitmap by remember(app.packageName) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(app.packageName) {
        iconBitmap = AppListLoader.loadAppIcon(context, app.packageName)
    }

    val shape = RoundedCornerShape(
        topStart = if (isFirst) 16.dp else 4.dp,
        topEnd = if (isFirst) 16.dp else 4.dp,
        bottomStart = if (isLast) 16.dp else 4.dp,
        bottomEnd = if (isLast) 16.dp else 4.dp
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() }
                )
            }

            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap!!,
                    contentDescription = null,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Android,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            StatusPill(
                text = overrideShortLabel ?: "跟随默认",
                containerColor = if (overrideShortLabel != null) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (overrideShortLabel != null) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> RuleModeBottomSheet(
    title: String,
    subtitle: String,
    defaultModeShortLabel: String,
    options: List<ModeOption<T>>,
    currentSelection: T?,
    showCurrentSelection: Boolean,
    onSelectDefault: () -> Unit,
    onSelectOption: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    RadioOptionRow(
                        title = "跟随全局默认",
                        subtitle = "当前默认：$defaultModeShortLabel",
                        selected = showCurrentSelection && currentSelection == null,
                        onSelect = onSelectDefault
                    )
                    options.forEach { option ->
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        RadioOptionRow(
                            title = option.label,
                            subtitle = option.description,
                            selected = showCurrentSelection && currentSelection == option.value,
                            onSelect = { onSelectOption(option.value) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClearRulesConfirmDialog(
    ruleTypeLabel: String,
    ruleCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "清空${ruleTypeLabel}规则") },
        text = {
            Text(
                text = "确定要清空全部 $ruleCount 条${ruleTypeLabel}规则吗？清空后所有应用将恢复跟随全局默认设置。"
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "确认清空",
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "取消")
            }
        }
    )
}
