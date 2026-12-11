/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/** 五个一级页面。图标只用 material-icons-core 里有的，不额外拉扩展包。 */
enum class Dest(val label: String, val icon: ImageVector) {
    Overview("概览", Icons.Filled.Home),
    Config("配置", Icons.Filled.Settings),
    Bridge("能力桥", Icons.Filled.Build),
    Logs("日志", Icons.Filled.List),
    About("关于", Icons.Filled.Info),
}
