/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 外部跳转：仓库、Issue、个人主页。
 *
 * <p>集中在一个对象里，是因为这些地址散落在界面里最容易写错（少个 s、多道斜杠），
 * 而且将来换组织/改名只改这一处。全部用系统浏览器打开——不做内置 WebView：
 * 为了一个链接引入 WebView 组件要了不必要的权限，也更容易被当成「App 里套壳」。</p>
 */
internal object Links {

    const val GITHUB_REPO = "https://github.com/xuanyuanluoxue/xiaoi-plus"

    /** 新建 Issue：带个模板提示，省得用户只写「不好用」。 */
    const val GITHUB_NEW_ISSUE =
        "https://github.com/xuanyuanluoxue/xiaoi-plus/issues/new"

    const val GITHUB_PROFILE = "https://github.com/xuanyuanluoxue"

    /** 贡献者头像：GitHub 约定 {@code /<user>.png} 会 302 到 avatars.githubusercontent.com。 */
    const val GITHUB_AVATAR = "https://github.com/xuanyuanluoxue.png?size=120"

    fun openRepo(context: Context) = open(context, GITHUB_REPO)

    fun openNewIssue(context: Context) = open(context, GITHUB_NEW_ISSUE)

    fun openProfile(context: Context) = open(context, GITHUB_PROFILE)

    private fun open(context: Context, url: String) {
        // 打不开就静默失败：跳转失败不该把设置页搞崩（没有浏览器/被限制都属正常）
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
