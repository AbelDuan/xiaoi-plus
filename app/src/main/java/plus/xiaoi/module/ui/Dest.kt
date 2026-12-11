/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 三个一级页面。
 *
 * 划分依据是「用户来这儿想干什么」，不是功能清单：
 * - 主页：只读。看现在是什么状态
 * - 增强：主动改动。换模型、改记忆、接 MCP / Skill / Agent
 * - 关于：日志与元信息
 */
enum class Dest(val label: String, val icon: ImageVector) {
    Home("主页", Icons.Filled.Home),
    Enhance("增强", Icons.Filled.Build),
    About("关于", Icons.Filled.Info),
}
