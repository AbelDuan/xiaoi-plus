/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 贡献人员一行：头像 + 名字 + 角色，整行可点（跳到个人主页）。
 *
 * <p><b>头像用本地首字母圆标，不联网。</b>理由：</p>
 * <ul>
 *   <li>GitHub 头像要额外一次网络请求，还得自己缓存；离线/被墙时就是一片空白；</li>
 *   <li>加 Coil/Glide 只为一个头像，会让 APK 涨几百 KB——这个项目一直坚持零图片库；</li>
 *   <li>首字母圆标用主题色画，深浅色模式都自然，也不会因为头像换图而对不上。</li>
 * </ul>
 *
 * <p>以后要真头像可以在这个 Box 里换成缓存的 Bitmap，接口不用变。</p>
 */
@Composable
fun ContributorRow(
    index: Int,
    count: Int,
    name: String,
    role: String,
    url: String,
    onClick: () -> Unit,
) {
    SegmentedRow(
        index = index,
        count = count,
        onClick = onClick,
        leading = { Avatar(name) },
        headline = {
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        supporting = { Text(role, style = MaterialTheme.typography.bodyMedium) },
        trailing = { Text(url.substringAfter("github.com/"), style = MaterialTheme.typography.labelSmall) },
    )
}

/** 首字母圆标：取名字第一个字，用 primaryContainer 作底。 */
@Composable
private fun Avatar(name: String) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.take(1),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
