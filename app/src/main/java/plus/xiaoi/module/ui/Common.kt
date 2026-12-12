/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
 * - 卡片圆角用 `extraLarge`（28dp），卡片内边距 20dp、行间距 20dp
 * - 信息行是「图标 + 标题 + 值」，不是左标签右数值的表格
 * - 提示用带图标的圆角横幅（tonal 底），不用纯文本
 * - 空态是「大圆 + 图标 + 标题 + 说明」，整块居中
 */

/** 分组卡片。 */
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
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
        shape = MaterialTheme.shapes.extraLarge,
        colors = colors,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
 * 带开关的一行。
 *
 * M3 的 `ListItem` 默认给不透明 `surface` 底色，放进卡片会画出一块突兀的深色方块
 * （实测），这里统一改透明。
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
        headlineContent = {
            Text(headline, style = MaterialTheme.typography.bodyLarge)
        },
        supportingContent = {
            Text(supporting, style = MaterialTheme.typography.bodyMedium)
        },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = MaterialTheme.colorScheme.onSurface,
            supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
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

// ----------------------------------------------------------------- 行卡片（分段圆角）
//
// 同一板块的行仍是**独立的卡**，但相接的两条边用小圆角、缝隙 2dp；
// 只有板块首行的顶边与末行的底边是大圆角。视觉上是「一整块被切成几片」。
//
//      ┌──────────────┐  ← 28
//      │ 首行          │
//      └──────────────┘  ← 6
//        ↕ 2dp
//      ┌──────────────┐  ← 6
//      │ 中间行        │
//      └──────────────┘  ← 6
//        ↕ 2dp
//      ┌──────────────┐  ← 6
//      │ 末行          │
//      └──────────────┘  ← 28

/** 行在板块中的位置，决定上下圆角。 */
enum class RowPos { Only, First, Middle, Last }

private val ROW_RADIUS_LARGE = 28.dp
private val ROW_RADIUS_SMALL = 6.dp

private fun shapeFor(pos: RowPos): androidx.compose.ui.graphics.Shape {
    val big = ROW_RADIUS_LARGE
    val small = ROW_RADIUS_SMALL
    return when (pos) {
        RowPos.Only -> androidx.compose.foundation.shape.RoundedCornerShape(big)
        RowPos.First -> androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = big, topEnd = big, bottomStart = small, bottomEnd = small,
        )
        RowPos.Middle -> androidx.compose.foundation.shape.RoundedCornerShape(small)
        RowPos.Last -> androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = small, topEnd = small, bottomStart = big, bottomEnd = big,
        )
    }
}

/** 按索引算位置。 */
fun rowPos(index: Int, count: Int): RowPos = when {
    count <= 1 -> RowPos.Only
    index == 0 -> RowPos.First
    index == count - 1 -> RowPos.Last
    else -> RowPos.Middle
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

/** 行卡片的统一外壳（分段圆角）。 */
@Composable
private fun RowCardShell(
    pos: RowPos,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shapeFor(pos),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

/** 标题 + 说明的竖排文字块。 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.RowText(title: String, subtitle: String) {
    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 可点进行详情的行卡片。 */
@Composable
fun EntryCard(
    pos: RowPos,
    icon: ImageVector?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    RowCardShell(pos = pos, onClick = onClick) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        RowText(title, subtitle)
        Icon(
            Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * 带开关的行卡片：**右侧开关管开关，开关左侧整行点进二级页**。
 *
 * 外壳不整体可点（否则点开关也会触发跳转）；左侧文字块单独 clickable。
 */
@Composable
fun SwitchEntryCard(
    pos: RowPos,
    icon: ImageVector?,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shapeFor(pos),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen)
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (icon != null) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
                RowText(title, subtitle)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.padding(end = 20.dp),
            )
        }
    }
}

/** 信息行卡片：标题在上、值在下（长值要能换行）。 */
@Composable
fun InfoCard(pos: RowPos, title: String, value: String) {
    RowCardShell(pos = pos) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
        shape = MaterialTheme.shapes.extraLarge,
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
