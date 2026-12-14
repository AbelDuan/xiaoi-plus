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

    /**
     * GitHub Sponsors：账号级赞助页。
     *
     * <p>它不是仓库页的一块——没有 `.github/FUNDING.yml` 时 GitHub 只在用户主页放赞助入口，
     * 仓库地址后面加 `#sponsors` 是打不开的。所以这里写的是账号赞助页。</p>
     *
     * <p><b>当前界面上没有用到它</b>：该账号没开通赞助计划，未登录访客访问会被 302 回个人主页
     * （1.0.7 把支持页那一行去掉了）。等开通了再接回 `SupportScreen`，常量先留着。</p>
     */
    const val SPONSORS = "https://github.com/sponsors/xuanyuanluoxue"

    /** 爱发电：与 0.16 时期的赞助页用同一个收款页。 */
    const val AFDIAN = "https://afdian.com/a/chatxavier"

    fun openRepo(context: Context): Boolean = openUrl(context, GITHUB_REPO)

    fun openNewIssue(context: Context): Boolean = openUrl(context, GITHUB_NEW_ISSUE)

    fun openProfile(context: Context): Boolean = openUrl(context, GITHUB_PROFILE)

    /**
     * 用系统浏览器打开一个地址，返回是否成功。
     *
     * <p>失败不抛也不崩（没有浏览器 / 被策略限制都属正常），但结果要交给调用方：
     * 关于页的链接可以静默失败，赞助页不行——点了没反应会被当成「坏了」，
     * 那里会把地址放进 Snackbar，用户还能自己复制。</p>
     */
    internal fun openUrl(context: Context, url: String): Boolean = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}
