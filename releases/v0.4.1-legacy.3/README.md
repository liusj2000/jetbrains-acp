# AgentPort 0.4.1-legacy.3 · 预发布版

面向本地 OpenCode 2，支持中文流式会话、模型切换、取消、权限确认、IDEA 原生可编辑 Diff、逐段采用与还原、事后查看和 IDE 写入撤销。此版本省略在线 Agent 注册表。

| 选择对应 IDEA 的 ZIP，无需解压 | 运行时 |
| --- | --- |
| [IDEA 2021.3.x · 213](https://github.com/liusj2000/jetbrains-acp/raw/refs/heads/2021/releases/v0.4.1-legacy.3/AgentPort-IDEA-2021.3-jdk11-0.4.1-legacy.3.zip) | Java 11 |
| [IDEA 2023.3.x · 233](https://github.com/liusj2000/jetbrains-acp/raw/refs/heads/2021/releases/v0.4.1-legacy.3/AgentPort-IDEA-2023.3-jdk17-0.4.1-legacy.3.zip) | Java 17 |

下载后对照 [SHA256SUMS.txt](SHA256SUMS.txt)，在 IDEA 的 Plugins 中选择 Install Plugin from Disk，重启并在 AgentPort 窗口选择 OpenCode 2 可执行文件。先用临时项目验证。希望写入前弹出差异，请在 OpenCode 中将相应 edit 操作设为 ask。仅含结构化差异的权限请求能逐段审查。IDEA 写入改过的草稿后会拒绝原工具请求，故 OpenCode 可能报告本轮取消。新增、删除、清空仅可预览。

**验证范围**　两版真实 IDEA SDK 与 JDK 均构建成功。Linux 上两版插件分别与 OpenCode 2.4.2、2.7.0 联测，每组通过 18 项 ACP 和 8 项面板检查。测试使用本机模拟模型响应。IDEA 原生 Diff、文档撤销和面板挂载已通过无界面检查。Windows 7 SP1 x64、VxKex NEXT 1.2.3.2463_20261227_2020、完整 IDE 桌面交互和实际模型服务仍需实机验收。

[安装与配置](../../README.md) · [设计说明](../../docs/design.md) · [问题及解决措施](../../docs/issues.md) · [测试报告](../../docs/test-results.md) · [测试日志](../../docs/test-logs)
