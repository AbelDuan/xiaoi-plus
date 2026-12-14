/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

/**
 * 二级页面。
 *
 * 只有「参数多、需要慢慢填 / 需要整屏看」的板块才有二级页；简单开关留在列表里一键切换。
 * 二级页顶部是返回箭头，底部不放导航栏——用户是进来改一件事的，不是来切页的。
 */
enum class Detail(val title: String) {
    Model("第三方大模型"),
    Memory("记忆"),
    Mcp("MCP（能力桥）"),
    Logs("日志"),
    Usage("用量"),
    Settings("设置"),
}
