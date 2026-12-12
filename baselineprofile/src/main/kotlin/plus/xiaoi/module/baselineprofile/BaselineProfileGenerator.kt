/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

/**
 * 采集本 App 的 baseline profile。
 *
 * 只覆盖「用户一定会走」的旅程，越窄越好——profile 里每多一条冷路径，
 * 就多一类不必要的 AOT 编译，反而挤掉真正热的方法：
 *
 * 1. 冷启动 → 主页（`ModuleApplication` 里 NativeCore.load + 首屏三页组装）
 * 2. 一级页左右甩动两轮（Pager 切页、折叠顶栏、SegmentedListItem 布局）
 * 3. 进设置页并滚一遍（这一页首帧组合最重：卡片 + 状态行 + root 状态；
 *    实测未纳入时首次进入有一帧 ~40ms，纳入后要重新量）
 *
 * 不覆盖：日志页（要联网拉 8771）、二级页表单（低频）。
 */
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = TARGET) {
        pressHome()

        // —— 旅程 1：冷启动进主页 ——
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg(TARGET).depth(0)), TIMEOUT)

        // —— 旅程 2：一级页来回切两轮（Pager + 折叠顶栏 + 三页组装）——
        repeat(2) {
            device.swipe(W - 120, H / 2, 120, H / 2, STEPS)   // 主页 → 增强
            device.waitForIdle()
            device.swipe(W - 120, H / 2, 120, H / 2, STEPS)   // 增强 → 关于
            device.waitForIdle()
            device.swipe(120, H / 2, W - 120, H / 2, STEPS)   // 回到增强
            device.waitForIdle()
            device.swipe(120, H / 2, W - 120, H / 2, STEPS)   // 回到主页
            device.waitForIdle()
        }

        // —— 旅程 3：纵向滚动一次，让折叠顶栏的测量路径进 profile ——
        device.swipe(W / 2, H - 400, W / 2, H / 2, STEPS)
        device.waitForIdle()

        // —— 旅程 4：右上角「设置」→ 滚动 → 返回（退场动画也走一遍）——
        device.click(GEAR_X, GEAR_Y)
        device.waitForIdle()
        device.swipe(W / 2, H - 500, W / 2, H / 2, STEPS)
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }

    private companion object {
        const val TARGET = "plus.xiaoi.module"
        const val TIMEOUT = 5_000L
        const val STEPS = 20

        // 设备 1270×2772；写死常量是为了 profile 可复现（不依赖运行时读取）。
        const val W = 1270
        const val H = 2772

        // 顶栏右上角「设置」齿轮（一级页 flex 顶栏展开态下的实测位置）。
        const val GEAR_X = 1033
        const val GEAR_Y = 256
    }
}
