/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 界面通用积木，严格按 Material 3 的形态走：
 *
 * - 分组卡用 `extraLarge`（28dp）、内边距 20dp；卡片之间 12dp
 * - 列表行用官方 `SegmentedListItem`（`segmentedShapes` + `SegmentedGap`），
 *   不再手写圆角；底色仍用 `surfaceContainer` 以便和页面分开
 * - 信息行是「标题 + 值」上下排，不是左标签右数值的表格
 * - 提示用带图标的圆角横幅（tonal 底），不用纯文本
 * - 空态是「大圆 + 图标 + 标题 + 说明」，整块居中
 */

/**
 * 分组卡片。
 *
 * 规格按官方 filled card 走（m3.material.io/components/cards/specs）：
 * 圆角 `shapes.medium`(12dp)、容器 `surfaceContainerHighest`、内边距 16dp。
 * 之前用的是 28dp + `surfaceContainer`，那是照抄系统设置页的观感，不是官方的值。
 */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tone: CardTone = CardTone.Neutral,
    content: @Composable () -> Unit,
) {
    val colors = when (tone) {
        CardTone.Neutral -> CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        CardTone.Warn -> CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
        CardTone.Ok -> CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = colors,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

enum class CardTone { Neutral, Warn, Ok }

/**
 * 带开关的一行（放在 `SectionCard` 内部用，不是列表行）。
 *
 * 三件事都交给官方 `ListItem`：
 * 1. 用 `checked + onCheckedChange` 重载，整行自带 toggleable 语义与热区，
 *    不用自己拼「Row + Switch」再把无障碍补齐；
 * 2. `Switch` 的 `onCheckedChange` 传 null —— 点击由整行处理，避免双触发；
 * 3. `ContentPadding` 左右清零：`ListItem` 默认 16dp 会和卡片的 16dp 内边距叠加。
 */
@Composable
fun SwitchRow(
    headline: String,
    supporting: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        content = {
            Text(
                headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
        },
        supportingContent = {
            Text(supporting, style = MaterialTheme.typography.bodyMedium)
        },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = MaterialTheme.colorScheme.onSurface,
            supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
    )
}

/** 图标 + 标题 + 值。信息卡的主要形态。 */
@Composable
fun IconInfoRow(icon: ImageVector, title: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 圆角提示横幅（tonal 底 + 前置图标）。 */
@Composable
fun InfoBanner(text: String, icon: ImageVector, warn: Boolean = false) {
    val container = if (warn) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val content = if (warn) MaterialTheme.colorScheme.onErrorContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(container, MaterialTheme.shapes.large)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = content)
    }
}

/** 整块空态：大圆 + 图标 + 标题 + 说明（可带动作按钮）。 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp),
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) action()
    }
}

/** 状态圆点 + 文案。 */
@Composable
fun StatusPill(on: Boolean, onText: String, offText: String, warnOnFalse: Boolean = true) {
    val color = when {
        on -> MaterialTheme.colorScheme.primary
        warnOnFalse -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(color = color, shape = CircleShape, modifier = Modifier.size(10.dp)) {}
        Text(if (on) onText else offText, style = MaterialTheme.typography.titleSmall, color = color)
    }
}

/** 等宽小字，用于原始 JSON / 日志正文 / 命令。 */
@Composable
fun MonoText(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        color = color ?: MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** 次要说明文字。 */
@Composable
fun MutedText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 紧凑的一行键值（用于工具数、字符数这类密集信息）。 */
@Composable
fun KeyValueRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

/** 行内空态说明。 */
@Composable
fun EmptyHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * 一级页里「点进去看详情」的一行。
 *
 * 复杂参数不在一级页铺开：一级只给摘要 + 入口，二级页才展开表单。
 * 这样一级页扫一眼就知道每块是什么状态，也不会因为表单太多而没法滚。
 */
@Composable
fun SettingsEntry(
    title: String,
    summary: String,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.bodyLarge) },
        supportingContent = {
            Text(summary, style = MaterialTheme.typography.bodyMedium)
        },
        trailingContent = {
            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    Icons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = MaterialTheme.colorScheme.onSurface,
            supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

// ------------------------------------------------------- 行（官方 segmented list）
//
// 用 material3 1.5.0 的 `SegmentedListItem`，不再手写圆角：
//
// - 形状交给 `ListItemDefaults.segmentedShapes(index, count)`：首/末行外侧 16dp、
//   中间行 4dp，按压/选中时还会自己变形（这些都由官方 token 决定）
// - 行间缝隙用 `ListItemDefaults.SegmentedGap`（2dp）
//
// 早先我们按 28/6dp 手搓过一版，那是 HyperOS 那类系统设置页的观感，**不是 Google 的值**
// （官方就是 16/4）。既然官方有 stable 组件，就别自己维护一套几何。

/** 行组容器：行间缝隙取官方 `SegmentedGap`（2dp）。 */
@Composable
fun RowGroup(content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        content()
    }
}

/**
 * 行底色仍用 `surfaceContainer`（官方默认是 `surface`，会和页面糊成一片，
 * 2dp 缝隙就看不出来了）。颜色以外的几何全部走官方。
 */
@Composable
private fun rowColors(): ListItemColors = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    contentColor = MaterialTheme.colorScheme.onSurface,
    supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    leadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    trailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** 所有行卡片的统一外壳。 */
@Composable
private fun SegmentedRow(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    headline: @Composable () -> Unit,
    supporting: (@Composable () -> Unit)? = null,
) {
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    val colors = rowColors()
    if (onClick != null) {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            modifier = modifier,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            colors = colors,
            content = headline,
        )
    } else {
        SegmentedListItem(
            shapes = shapes,
            modifier = modifier,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            colors = colors,
            content = headline,
        )
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(
        icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(24.dp),
    )
}

@Composable
private fun RowTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
}

@Composable
private fun RowSupporting(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 卡外的分组小标题。 */
@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 2.dp),
    )
}

/** 信息行：标题在上、值在下（长值要能换行，所以不做左右分栏）。 */
@Composable
fun InfoCard(index: Int, count: Int, title: String, value: String) {
    SegmentedRow(
        index = index,
        count = count,
        headline = { RowTitle(title) },
        supporting = { RowSupporting(value) },
    )
}

/** 可点进行详情的行。 */
@Composable
fun EntryCard(
    index: Int,
    count: Int,
    icon: ImageVector?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    SegmentedRow(
        index = index,
        count = count,
        onClick = onClick,
        leading = if (icon != null) { { RowIcon(icon) } } else null,
        trailing = {
            Icon(
                Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        },
        headline = { RowTitle(title) },
        supporting = { RowSupporting(subtitle) },
    )
}

/**
 * 带开关的行：**开关自己消费点击，其余整行点进二级页**。
 *
 * 官方 `SegmentedListItem` 的 `onClick` 加在整行上；`Switch` 内建自己的点击处理，
 * 点开关不会冒泡成跳转，所以这里不需要以前那种「左半区单独 clickable」的写法。
 */
@Composable
fun SwitchEntryCard(
    index: Int,
    count: Int,
    icon: ImageVector?,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    SegmentedRow(
        index = index,
        count = count,
        onClick = onOpen,
        leading = if (icon != null) { { RowIcon(icon) } } else null,
        trailing = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
        headline = { RowTitle(title) },
        supporting = { RowSupporting(subtitle) },
    )
}

/**
 * 配置服务未连接时的说明卡。
 *
 * 为什么不再用整屏「等待…」挡住：作用域没勾、刚装完没重启、框架服务没起来，
 * 这些情况下用户仍然该能进来看看版本、适配列表。挡住整页只会让人以为模块坏了。
 * 这里只说原因和下一步，界面其余部分照常可用。
 */
@Composable
fun ServiceMissingCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "配置服务未连接 · 模块不可运行",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    "多半是 Vector / LSPosed 里还没给本模块勾选「超级小爱」作用域，" +
                        "或刚安装/更新完还没重启。勾选并重启小爱后这里会自动恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
