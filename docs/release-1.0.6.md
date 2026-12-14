# 1.0.6-20261214

> **已被 [1.0.7](release-1.0.7.md) 取代**：本版支持页里的 GitHub Sponsors 那一行到不了付款页
> （账号没开通赞助计划，未登录访客被 302 回个人主页），1.0.7 已删掉，其余内容原样保留。
>
> 本版：APK `versionName=1.0.6-20261214` / `versionCode=13` · SDK 0.6.0 · 内核 0.2.0
> 与 1.0.5 系列同一把签名钥匙，可直接 `install -r` 覆盖；0.16.x（`CN=XiaoAi Plus`）证书不同，仍需先卸载。
> 产物 `artifacts/xiaoi-plus-1.0.6-20261214.apk`（10,163,089 字节），SHA-256
> `FDA0D839FE8DC166BFF0A04C67262BE28ADB34996428EECB2F8F31D79B9BCADC`。

本版只加了一个页面：**关于页底部的「支持」二级页**。协议、内核、MCP 工具、写闸门一行没动。

## 一、关于页新增「支持」

关于页底部多一行「支持小爱plus」，点进去是三条渠道：

| 渠道 | 形态 | 地址 / 资源 |
|---|---|---|
| GitHub Sponsors | 跳系统浏览器 | `https://github.com/sponsors/xuanyuanluoxue` |
| 爱发电 | 跳系统浏览器 | `https://afdian.com/a/chatxavier` |
| 微信收款码 | **页内直接铺图**，不跳转、不用先存图 | `res/drawable-nodpi/sponsor_wechat.png` |

为什么单开一页、不在关于页塞三行：赞助是「用户主动想给」的行为，进来的人愿意多看一眼说明；
三行常驻会把版本、数据这些常用信息挤下去。收款码直接铺在页内，是因为「另一台设备对着屏幕扫码」
比「先存图再翻相册」少三步。

页面用现成的积木拼（`InfoBanner` / `SectionLabel` / `RowGroup` + `EntryCard` / `SectionCard`），
没有新增第 6 个 pattern。

## 二、支撑它的三处改动

1. **`Links.openUrl` 返回布尔**。以前跳转失败是彻底静默的（关于页的仓库 / Issue 链接这样处理没问题），
   但赞助页点了没反应会被当成「坏了」，所以失败时 Snackbar 给出原地址，用户还能自己复制到浏览器。
2. **`Detail.needsConfig`**。设置页与支持页只读常量，不碰模块配置，模块没加载时也要能进去；
   二级页的显示条件从「`prefs != null || detail == Settings`」改成读这个标记。
3. **`XiaoiIcons` 新增三个 Symbol**：`volunteer_activism`（关于页入口）、`favorite`（GitHub 赞助）、
   `bolt`（爱发电）。路径数据仍抄自 `google/material-design-icons` 的 `materialsymbolsoutlined`，
   坐标按 `viewBox="0 -960 960 960"` → `0..960` 的约定整体 y+960；`favorite` / `bolt` 的原路径以相对
   `m` 开头，前面补一个 `M 0 960` 把隐含起点摆到偏移后的原点，否则整枚图标会画到视口上方。

## 三、验证

- `:app:assembleRelease` BUILD SUCCESSFUL；产物 `versionCode=13` / `versionName=1.0.6-20261214`（装后 `dumpsys package` 复核）。
- `bash tests/run.sh` **467 通过 / 0 失败** + `examples/sdk-demo` OK。本版没改协议 / 客户端，跑一遍确认没有连带。
- `cargo test` **本版未重跑**：`rust/` 一行没动。
- 真机（M332BF · Android 17 · 520dpi）安装后实操：关于页滚到底能看到「支持」分组 → 点进支持页 →
  三个渠道都在；收款码按原图比例显示（宽 260dp 封顶，居中），滚动到底能看到完整的收款海报与「不解锁功能」说明。
  截图只本地留存（`artifacts/` 不入库），不随 Release 发布。
- 在收款码区域做一次 1100px 的拖拽复测：拖完前台仍是 `plus.xiaoi.module`，没有误触发外链
  （`input swipe` 后 `dumpsys window` 复核），滚动不会把行当成点击。
- 两个外链在真机上确实唤起了浏览器（意外点开过两次，落到了 GitHub 主页与爱发电页）——跳转链路是通的。
- 图标不是目测通过：三个新图标的路径字符串与「从官方 SVG 重新转换一次」的结果**逐字符比对一致**，
  点位包围盒分别落在 `40..880 × 80..900`、`0..960`、`0..960` 内，没有画到视口外。

## 四、已知

- `github.com/sponsors/xuanyuanluoxue` 对**未登录**访客会 302 跳到个人主页（对照：`github.com/sponsors/tj`
  同样 302），所以从外部无法确认这个账号是否已开通 GitHub Sponsors。若没开通，这一行点进去只有主页，
  届时去掉这一行或换成仓库主页即可（改 `Links.SPONSORS` 一处）。
- 微信收款海报（1325×1806）原样进包，APK 因此从 10,028,209 涨到 10,163,089（+134,880 字节 ≈ 132 KB）。
  这份图 0.16 时期就随公开仓库发布过。
- 赞助与功能无关：页面底部明写「赞助纯属自愿，也不解锁任何功能」。
- **未实测**：① 浅色主题（真机只跑了深色；页面全部走语义 token，理论无差异，但没截图）；
  ② `Links.openUrl` 返回 false 时的 Snackbar（这台机上浏览器一定打得开）；
  ③ `prefs == null`（模块未加载）时从关于页进支持页（路径改好了，没造这个状态验证）。
