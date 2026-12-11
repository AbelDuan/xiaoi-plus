/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme

/**
 * 主题入口：Google 原味 M3 Expressive。
 *
 * <p>三条约定：</p>
 * <ul>
 *   <li><b>动态取色优先</b>：Android 12+ 跟随壁纸；取不到时用品牌色静态回退</li>
 *   <li><b>动效走 Expressive</b>：`MotionScheme.expressive()` 让组件展开/收起
 *       带弹性，而不是默认的线性过渡</li>
 *   <li><b>只换颜色，不改布局</b>：深浅两套仅 ColorScheme 不同</li>
 * </ul>
 *
 * <p>为什么不用自绘色板：M3 的语义色（primary / surfaceContainer / errorContainer …）
 * 已经被所有组件消费，自定义色板会让组件和行为脱节。这里只在
 * <b>动态取色不可用</b>时才给一组种子色。</p>
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun XiaoiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** 关闭动态取色时使用品牌种子色；测试或截图时可固定配色。 */
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkFallback
        else -> LightFallback
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

// ---------------------------------------------------------------- 静态回退
//
// 只在动态取色不可用时生效（API < 31 或显式关闭）。种子色取深蓝，
// 与「系统调优工具」的气质一致，不用高饱和强调色。

private val Brand = Color(0xFF2F4A6B)
private val BrandContainer = Color(0xFFD6E3F7)

private val LightFallback: ColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = BrandContainer,
    onPrimaryContainer = Color(0xFF001C38),
    secondary = Color(0xFF54626F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7E4F2),
    onSecondaryContainer = Color(0xFF111D28),
    surface = Color(0xFFF8F9FC),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFDFE2EB),
    onSurfaceVariant = Color(0xFF43474E),
    outline = Color(0xFF73777F),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkFallback: ColorScheme = darkColorScheme(
    primary = Color(0xFFA6C8FF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF00497D),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFBBC8D9),
    onSecondary = Color(0xFF253140),
    secondaryContainer = Color(0xFF3B4858),
    onSecondaryContainer = Color(0xFFD7E4F2),
    surface = Color(0xFF111418),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC3C7CF),
    outline = Color(0xFF8D9199),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)
