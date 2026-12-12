# 文档索引

| 文档 | 内容 |
|---|---|
| [ROADMAP.md](ROADMAP.md) | 路线图：v0.3 / v0.4 现状、后续计划、已知风险 |
| [architecture.md](architecture.md) | 分层架构（L0 契约 / L1 内核 / L2 翻译 / L3 传输 / L4 治理 …）与能力矩阵 |
| [ui.md](ui.md) | 界面三页、数据来源、Material 3 Expressive 约束 |
| [release-1.0.0.md](release-1.0.0.md) | 1.0.0 发布说明：内容、安装、校验和、密钥与限制 |
| [release-1.0.1.md](release-1.0.1.md) | 1.0.1：8.2.90 适配、手动安装、数据导出、降级入口 |
| [sdk.md](sdk.md) | SDK 使用手册：坐标、API、错误码、兼容约定 |
| [bridge.md](bridge.md) | 能力桥（8771）：档位、工具、写闸门、注册机制、限制 |
| [rust-integration.md](rust-integration.md) | Rust 内核集成：结构、JNI 坑、工具链安装 |
| [v0.1-verification.md](v0.1-verification.md) | v0.1 真机验收记录与复现步骤 |
| [v0.2-verification.md](v0.2-verification.md) | v0.2 能力、槽位核对、构建与测试证据 |
| [v0.3-verification.md](v0.3-verification.md) | v0.3 提示词占位符与能力桥真机证据 |
| [v0.4-verification.md](v0.4-verification.md) | v0.4 配置写入探针、profile 隔离、记忆读写证据 |

## 写作约定

- **只写现在是什么样**，版本沿革交给 git log
- 每个「已验证」的结论必须附证据（日志行、命令输出、文件路径）
- 未验证的写进「未验证」或「待确认」，不写成肯定句
- 涉及设备行为的，注明机型 / 小爱版本 / 框架版本
