/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import java.util.Locale

/**
 * 数字显示：把大数换成可读单位。
 *
 * <p>token 的量级跨得很开（一次对话几十到几万，累计能到亿），直接印全数字既占地方
 * 又数不清位数。按 1000 进制递进，保留一位小数；不到 1000 的原样显示。</p>
 *
 * <p>用 K/M/B 而不是「千/万/兆」：token 是技术指标，和客户端的 `1234 tokens` 口径一致，
 * 混用中文单位反而要换算。金额单独走 {@link money}。</p>
 */
internal object Numbers {

    /** token 数：1_234 → "1.2K"；12_345_678 → "12.3M"。 */
    fun tokens(n: Long): String = when {
        n >= 1_000_000_000L -> one(n / 1_000_000_000.0) + "B"
        n >= 1_000_000L -> one(n / 1_000_000.0) + "M"
        n >= 1_000L -> one(n / 1_000.0) + "K"
        else -> n.toString()
    }

    /** 调用次数同理，但整数就够了（别显示 "1.0 次调用" 这种）。 */
    fun calls(n: Long): String = when {
        n >= 1_000_000L -> one(n / 1_000_000.0) + "M"
        n >= 1_000L -> one(n / 1_000.0) + "K"
        else -> n.toString()
    }

    /** 金额：留 4 位（中转站账本是元、单价常在 0.001 量级）。 */
    fun money(v: Double): String = String.format(Locale.ROOT, "%.4f 元", v)

    /** 一位小数，但整数不补 .0（"2M" 比 "2.0M" 干净）。 */
    private fun one(v: Double): String {
        val rounded = Math.round(v * 10.0) / 10.0
        return if (rounded == Math.floor(rounded)) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.1f", rounded)
        }
    }
}
