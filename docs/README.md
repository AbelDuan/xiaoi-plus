# 文档索引

> 写作约定：**只写现在是什么样**，版本沿革交给 git log；
> 每个「已验证」必须附图/日志/命令输出，未验证的写进「未验证」，不写成肯定句。
> 涉及设备行为的注明机型 / 小爱版本 / 框架版本。

## 现在（1.0.x 线）

| 文档 | 内容 |
|---|---|
| [v1.0.md](v1.0.md) | **当前实现总览 + 真机证据 + 限制清单**，先看这份 |
| [architecture.md](architecture.md) | 模块分层与依赖方向、能力矩阵、扩展点 |
| [bridge.md](bridge.md) | 能力桥（8771）：启动条件、档位、8 个工具、写闸门、注册、限制 |
| [ui.md](ui.md) | 页面结构、数据来源、M3 Expressive 约束、已知待收口 |
| [ROADMAP.md](ROADMAP.md) | 路线图、优先级、已知风险 |

## SDK（对外契约，Apache-2.0）

| 文档 | 内容 |
|---|---|
| [sdk.md](sdk.md) | SDK 使用手册：坐标、API、错误码、兼容约定 |
| [sdk-xiaoi.md](sdk-xiaoi.md) | 小爱能力 SDK 设计：单文件配置、安装协商、Rust/Java 分工 |
| [sdk-integration.md](sdk-integration.md) | 集成指南：拿哪些坐标、怎么起工具服务端、写操作两步确认 |
| [rust-integration.md](rust-integration.md) | Rust 内核结构、JNI 映射、工具链安装 |

## 发布说明（按版本，历史）

| 文档 | 内容 |
|---|---|
| [release-1.0.0.md](release-1.0.0.md) | 1.0.0：首个 modern API 版本 |
| [release-1.0.1.md](release-1.0.1.md) | 1.0.1：8.2.90 适配、未适配版本手动安装、数据导出 |
| [release-1.0.2.md](release-1.0.2.md) | 1.0.2：配置落单文件（relay 删除）、类名指纹版本判定 |
| [release-1.0.3.md](release-1.0.3.md) | 1.0.3：Rust 内核抽成 `sdk-native`（AAR） |
| [release-1.0.4.md](release-1.0.4.md) | 1.0.4：`sdk-server` 抽出、安装协商、集成指南与示例 |
| [release-1.0.5.md](release-1.0.5.md) | 1.0.5：界面改读桥、token 消耗计数、内核加载目录修复 |

## 早期验收记录（历史，**不代表当前行为**）

| 文档 | 内容 |
|---|---|
| [v0.1-verification.md](v0.1-verification.md) | v0.1：hook 是否真的改写 |
| [v0.2-verification.md](v0.2-verification.md) | v0.2：视觉 / 标识 / 提示词与槽位核对 |
| [v0.3-verification.md](v0.3-verification.md) | v0.3：提示词占位符、能力桥首次真机 |
| [v0.4-verification.md](v0.4-verification.md) | v0.4：配置写入探针、profile 隔离、记忆读写 |
| [v0.5-verification.md](v0.5-verification.md) | v0.5：配置落单文件、relay 删除、类名指纹判定 |

这几份保留原文，是为了不丢当时的日志与结论；里面的类名、端口、工具数量可能已经变了。
