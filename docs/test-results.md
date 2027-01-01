# AgentPort · OpenCode 2 ACP 测试报告

## 0.4.4-legacy.1 · 当前发布验收

2027-01-01 · [受测源码](https://github.com/liusj2000/jetbrains-acp/commit/b1adad95bdd40715f7e6d7586288ff7459ae4743) · [本次构建](https://github.com/liusj2000/jetbrains-acp/actions/runs/53071443522) · [四个完整桌面和前后源码](desktop-0.4.4.md) · [Win7 验收单](win7-acceptance.md)

按以下层次判断证据。编号沿用后文各版原始用例。不同环境执行同一用例按执行次数统计。

| 层次与入口 | 用例和通过判据 | 验证边界 |
| --- | --- | --- |
| 逻辑及临时文件 · [ReviewCheck](../src/legacyTest/java/com/agentport/jetbrains/ReviewCheck.java) | D01–10 验证快照、增删改、空行、末尾换行和大输入退化。P01–04 验证单次授权和草稿保护。G01–14 验证路径、编码、磁盘与编辑器冲突。M01–04 验证预检、重复路径、失败回滚和选择性提交 | 32 项。内存回滚无法证明多文件落盘原子性 |
| 模拟 ACP · [ProtocolCheck](../src/legacyTest/java/com/agentport/jetbrains/ProtocolCheck.java) | A01–05 检查启动命令、独立进程通信、会话与权限、超时退出、Swing 初始化 | 5 项，与前行合计 37。进程管道真实，对端为测试程序 |
| 平台 · [PlatformCheck](../src/platformTest/java/com/agentport/jetbrains/PlatformCheck.java) | I01 可编辑草稿与原文隔离，I02 写命令后 UndoManager 还原，I03 工厂把面板挂入 ContentManager | Ubuntu 无界面平台测试。I03 的 ToolWindow 使用代理对象，未模拟实际键盘撤销 |
| 真实 CLI · [LiveAcp](../src/legacyTest/java/com/agentport/jetbrains/LiveAcp.java) | L01–17 含 L08a，核对握手、UTF-8、多轮、模型、读取、拒绝与放行、完成差异、取消、重连和防重放 | 每版 CLI 18 项。L16 的 2000 是测试代码写入的本地草稿 |
| Swing 面板 · [PanelAcp](../src/legacyTest/java/com/agentport/jetbrains/PanelAcp.java) | S01–08 验证连接、流式输出、切换模型、工具、拒绝、允许、停止与断开 | 每版 CLI 8 项，审查决定由回调提供 |
| 系统剪贴板与会话 · [FeatureAcp](../src/legacyTest/java/com/agentport/jetbrains/FeatureAcp.java) | F01–27 覆盖下方 0.4.2 表。F13 需要接收端同时观察到模型 second 和 reasoning_effort=high，F16 需恢复两项 | 每版 CLI 27 项。验证参数传递，不评价模型思考质量 |
| 完整 IDEA · [Scenario](../scripts/desktop/Scenario.java) | W01–12 与 E01–03 用真实 IDE 进程、原生差异窗口、系统 Ctrl+V 与独立编译器验证临时项目 | 模型与桌面实测见[专页](desktop-0.4.4.md)。目标系统 Win7 另记 K01–14 |

L、S、F 使用 [test_opencode.py](../scripts/test_opencode.py) 在 127.0.0.1 提供确定性 SSE 响应。协议、进程、工具和临时文件操作由实际程序执行。只有桌面记录中标明的读图与编码步骤使用在线模型。

| 运行环境与目标包 | 基础 | 平台 | OpenCode 2.4.2 | OpenCode 2.7.0 | 该次发布工作流日志 |
| --- | --- | --- | --- | --- | --- |
| Ubuntu 24.04，213 / JDK 11 | 37 | 3 | 53 | 53 | [摘要](test-logs/legacy441/ubuntu-jdk11.txt) |
| Ubuntu 24.04，233 / JDK 17 | 37 | 3 | 53 | 53 | [摘要](test-logs/legacy441/ubuntu-jdk17.txt) |
| Windows Server 2025，213 / JDK 11 | 37 | 未执行 | 53 | 53 | [摘要](test-logs/legacy441/windows-jdk11.txt) |
| Windows Server 2025，233 / JDK 17 | 37 | 未执行 | 53 | 53 | [摘要](test-logs/legacy441/windows-jdk17.txt) |

四组基础检查共 148 次。真实 OpenCode 的 L、S、F 在两个操作系统、两套目标包、两个 CLI 版本共 8 组执行，合计 424 次。另有 6 次平台检查和 13 项发布、日志保护测试。每份日志是选取的原始行，首行指向对应任务。同次构建的两份 ZIP 各由一个 Windows 和一个 Linux 桌面任务加载。表中“平台”列只统计 I 组。完整桌面任务另计，日志见桌面专页。Windows 控制台的个别 G 组中文提示含转码损失。日志保留原始 PASS 编号和可读部分，具体验证条件以 ReviewCheck 的断言为准。[verify-ci.py](../scripts/verify-ci.py) 检查日志、插件描述符及字节码版本。

[预发布版](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.4-legacy.1) 标签指向上方受测提交。发布资产、Windows CLI 任务和四份桌面记录中的 ZIP 散列一致。以下清单按原格式计算的 SHA-256 与 GitHub 的 [SHA256SUMS.txt](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.4-legacy.1/SHA256SUMS.txt) 资产散列一致。

```text
e63301c44f7e2e203c615617dce29a0c8ae4a6a25565bbbcadc8258a3a48caae  AgentPort-IDEA-2021.3-jdk11-0.4.4-legacy.1.zip
fb05597878eff104ba792c827fc838b41ed803415620009535da59e98274b522  AgentPort-IDEA-2023.3-jdk17-0.4.4-legacy.1.zip
```

## 历史版本存档

以下“当前”“未测”“待验收”均指各节标题中的原始版本。旧日志和哈希不能用于校验新包。Win7 的当前用例改用 K 前缀，以区别旧表与桌面 W 组。

## 0.4.3-legacy.2 · 发布存档

2027-01-01 · [受测提交 12ce639](https://github.com/liusj2000/jetbrains-acp/commit/12ce639ae6455079765fbec2b5a12c663e7ff9e0) · [发布工作流](https://github.com/liusj2000/jetbrains-acp/actions/runs/53069055002) · [桌面证据和前后源码](windows-desktop-0.4.3-legacy.2.md) · [Win7 单独验收](win7-acceptance.md)

| 运行环境与目标包 | 基础 | 平台 | OpenCode 2.4.2 | OpenCode 2.7.0 | 该次发布工作流日志 |
| --- | --- | --- | --- | --- | --- |
| Ubuntu 24.04，213 / JDK 11 | 37 | 3 | 53 | 53 | [摘要](test-logs/legacy432/ubuntu-jdk11.txt) |
| Ubuntu 24.04，233 / JDK 17 | 37 | 3 | 53 | 53 | [摘要](test-logs/legacy432/ubuntu-jdk17.txt) |
| Windows Server 2025，213 / JDK 11 | 37 | 未执行 | 53 | 53 | [摘要](test-logs/legacy432/windows-jdk11.txt) |
| Windows Server 2025，233 / JDK 17 | 37 | 未执行 | 53 | 53 | [摘要](test-logs/legacy432/windows-jdk17.txt) |

四组基础检查共 148 次。真实 OpenCode 的 L、S、F 在两个操作系统、两套目标包、两个 CLI 版本共 8 组执行，合计 424 次。另有 6 次平台检查和 13 项发布、日志保护测试。每份日志是选取的原始行，首行指向对应任务。两份 ZIP 由同次 Linux 构建提供，Windows 任务再核对哈希与实际安装文件。[verify-ci.py](../scripts/verify-ci.py) 检查日志、插件描述符及字节码版本。

[预发布版](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.3-legacy.2) 的标签与受测提交一致。两份发布资产的 SHA-256 均匹配 Candidate SHA256 和桌面步骤的 TEST candidate。按以下内容重建清单得到的 SHA-256 也与 [SHA256SUMS.txt](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.3-legacy.2/SHA256SUMS.txt) 一致。

```text
152c541385f40f18c2333abc6d7bf1eabcd0ad724948cb22217e4f124aaa1b4f  AgentPort-IDEA-2021.3-jdk11-0.4.3-legacy.2.zip
e977ae6217cb830d5993ff15fe379b99d22b08041421c14e9907be0bec50a13f  AgentPort-IDEA-2023.3-jdk17-0.4.3-legacy.2.zip
```

## 0.4.3-legacy.1 · Windows 完整桌面与项目改码

2027-01-01 · [Windows 桌面任务、12 个用例和截图](windows-desktop-0.4.3.md) · [Actions 53067589714](https://github.com/liusj2000/jetbrains-acp/actions/runs/53067589714) · [预发布版](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.3-legacy.1)

四个测试任务和发布任务成功。修复 Ctrl+V 后，开发版和发布包各完成一次桌面任务。MiMo 从独立生成的两张图片读出 8704 和 4892，DeepSeek 经 OpenCode 发起 edit，IDEA 审查后写入 Radio.java。两次均先复现旧代码提前超时，再独立编译新代码并通过 5 个边界检查。

| 运行环境 | 基础 | IDEA 平台测试 | CLI 2.4.2 | CLI 2.7.0 | 实际 IDEA 桌面 | 日志 |
| --- | --- | --- | --- | --- | --- | --- |
| Windows Server 2025 / 2021.3 / JDK 11 | 37 | 未运行 | 53 | 53 | 未运行 | [摘要](test-logs/legacy431/windows-jdk11.txt) |
| Windows Server 2025 / 2023.3 / JDK 17 | 37 | 未运行 | 53 | 53 | W01–W12 通过 | [摘要](test-logs/legacy431/windows-jdk17.txt) |
| Ubuntu 24.04 / 2021.3 / JDK 11 | 37 | 3 | 53 | 53 | 未运行 | [摘要](test-logs/legacy431/ubuntu-jdk11.txt) |
| Ubuntu 24.04 / 2023.3 / JDK 17 | 37 | 3 | 53 | 53 | 未运行 | [摘要](test-logs/legacy431/ubuntu-jdk17.txt) |

CLI 列每组为 L 组 18 项、S 组 8 项、F 组 27 项，8 组累计 424 次检查。Ubuntu JDK 11 另通过发布规则 R01–R06 和日志校验 V01–V07。Windows 7 加指定 VxKex NEXT 的运行情况待实测。

发布标签指向 `df7c80c6963ddb1c50a969ebb6838437eabe5562`。以下两份 GitHub 发布资产的 SHA-256 均与 Windows 受测候选包一致。按下列内容重建校验清单，SHA-256 与发布的 SHA256SUMS.txt 相同。

```text
88a5e8e1e1070ed989d8857cb879ddc7cd33918398650ec14023c88dbcb1fbd0  AgentPort-IDEA-2021.3-jdk11-0.4.3-legacy.1.zip
e8996fa275adf258640ee5bd4721129327d0a2839749f7a2ffe1805721c75e4e  AgentPort-IDEA-2023.3-jdk17-0.4.3-legacy.1.zip
```

## 0.4.2-legacy.1 · 会话、图片与文件

2027-01-01。此前的 .5 未测试图片与附件发送。本次对每个运行系统、JDK 和 CLI 组合增加下列 27 项，保留 L 组 18 项及 S 组 8 项。代码见 [FeatureAcp](../src/legacyTest/java/com/agentport/jetbrains/FeatureAcp.java) 与 [本地模型端](../scripts/test_opencode.py)。

| 用例 | 操作及通过判据 |
| --- | --- |
| F01–F04 | 普通中文粘贴、截图粘贴、缩略图、中文多选、无父路径、单项移除。托管运行器必须使用系统剪贴板和 Swing 文件选择器，Linux 使用 Xvfb |
| F05–F08 | 目录、二进制、大文本拒绝，UTF-16 BOM 可读。坏批次保留原队列，能力匹配，带草稿不跳会话 |
| F09–F10 | 真实 CLI 送达回环模型服务。解析最后一条用户消息，两张 PNG 的宽高为 7×5 和 11×9，文本包含专用标记，PDF 测试字节逐一匹配。下一轮不重复附加 |
| F11–F13 | 收到 review 命令、切换 Plan / Build，在服务端同时收到 second 和 high |
| F14–F17 | 新建会话隔离，恢复多轮用户和助手消息、模型、思考档位并继续问答 |
| F18–F20 | 分叉并回放，只删除临时分叉。重启进程后再次恢复原会话 |
| F21–F24 | 排队后接续、撤回后保留草稿、纯附件可发、第九个文件拒绝 |
| F25–F27 | 复制的文件列表可贴入。停止和断开均保留待发草稿 |

### 发布与实测结果

[候选提交 cc01141](https://github.com/liusj2000/jetbrains-acp/commit/cc01141157cacd63438d94dfac39c61b48e21844) · [工作流 53002780928](https://github.com/liusj2000/jetbrains-acp/actions/runs/53002780928) · [预发布版](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.2-legacy.1)

四个测试任务及发布任务均成功。两个系统、两套 IDEA 与 JDK 组合、两个 OpenCode 2 版本共 8 组，每组 53 项，累计通过 424 次联测。其中本版新增的 27 项执行 216 次。表中各数字均为通过次数。

| 运行环境 | 基础 | IDEA 平台 | CLI 2.4.2 | CLI 2.7.0 | 日志 |
| --- | --- | --- | --- | --- | --- |
| Microsoft Windows Server 2025 / 2021.3 / JDK 11 | 37 | 未运行 | 53 | 53 | [摘要](test-logs/legacy421-windows-jdk11.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/53002780928/job/164113959312) |
| Microsoft Windows Server 2025 / 2023.3 / JDK 17 | 37 | 未运行 | 53 | 53 | [摘要](test-logs/legacy421-windows-jdk17.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/53002780928/job/164113959269) |
| Ubuntu 24.04 / 2021.3 / JDK 11 | 37 | 3 | 53 | 53 | [摘要](test-logs/legacy421-linux-jdk11.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/53002780928/job/164112888221) |
| Ubuntu 24.04 / 2023.3 / JDK 17 | 37 | 3 | 53 | 53 | [摘要](test-logs/legacy421-linux-jdk17.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/53002780928/job/164112888828) |

另外通过 6 项发布规则和 7 项缺失日志、错误版本等反向检查。Linux 本地另在两版 IDEA 平台验证选区、已打开文件和标签隔离。两组 JDK 分别配两版真实 CLI，验证并行会话及单独取消。见 [补测源码、复现步骤与日志](test-logs/legacy421-extra/README.md)。

发布任务从同一轮测试提取两份 ZIP。下列 SHA-256 来自 GitHub 发布资产，两个 ZIP 的摘要已与 Windows 实际加载的候选包核对。

| 文件 | SHA-256 |
| --- | --- |
| [AgentPort-IDEA-2021.3-jdk11-0.4.2-legacy.1.zip](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.2-legacy.1/AgentPort-IDEA-2021.3-jdk11-0.4.2-legacy.1.zip) | `d52e75df7f62d04c4a21e3737a062347e8bc0b3173784876b3be71cb4653701b` |
| [AgentPort-IDEA-2023.3-jdk17-0.4.2-legacy.1.zip](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.2-legacy.1/AgentPort-IDEA-2023.3-jdk17-0.4.2-legacy.1.zip) | `174a8b210d67e3a17c0e1c391e7274fcc38f0c563028e77b678632667e73362b` |
| [SHA256SUMS.txt](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.2-legacy.1/SHA256SUMS.txt) | `6ad626932b3a017b0260564166210257190f4f13c6e2383af2245ef231b04851` |

**测试边界**　模型端是独立的本地模拟服务，检查 OpenCode 2 发出的请求并返回可复现的 SSE。PDF 为传输测试数据。没有验证真实模型识图、PDF 理解、真实密钥登录或供应商限额。面板程序化驱动，未在完整 IDEA 桌面中人工操作。Windows 任务使用 Server 2025。完整 IDEA 的桌面快捷键路由、多标签并发修改同一文件、菜单布局、别名、计划展示、斜杠命令实际执行和 Win7 + VxKex NEXT 操作待实机验证。

## 0.4.1-legacy.5 · Windows 原生 OpenCode 2 联测

2026-12-31 · [提交 0a2c8eb](https://github.com/liusj2000/jetbrains-acp/commit/0a2c8eb7e5ada786ebe5226a25c3fc5b62012749) · [工作流 52993723459](https://github.com/liusj2000/jetbrains-acp/actions/runs/52993723459) · [发布任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52993723459/job/164084596626) · [预发布版](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.1-legacy.5)

**Windows 四组共 104 次联测全部通过**。每组 18 项核心协议检查和 8 项面板操作，与后文 L01–L17（含 L08a）、S01–S08 使用相同的判据。Windows 在各自 JDK 上另跑了 37 项基础回归。两份候选 ZIP 由 Linux 构建，通过首轮测试后直接交给 Windows 使用，发布时沿用同一份 ZIP。

| 平台与目标 | 基础 | IDEA 平台 | 真实 CLI 2.4.2 | 真实 CLI 2.7.0 | 证据 |
| --- | --- | --- | --- | --- | --- |
| Windows Server 2025 / IDEA 2021.3 / JDK 11 | 37/37 | 未运行 | 26/26 | 26/26 | [摘要](test-logs/legacy5-windows-jdk11.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52993723459/job/164083484076) |
| Windows Server 2025 / IDEA 2023.3 / JDK 17 | 37/37 | 未运行 | 26/26 | 26/26 | [摘要](test-logs/legacy5-windows-jdk17.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52993723459/job/164083484095) |
| Ubuntu 24.04 / IDEA 2021.3 / JDK 11 | 37/37 | 3/3 | 26/26 | 26/26 | [摘要](test-logs/legacy5-linux-jdk11.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52993723459/job/164082485768) |
| Ubuntu 24.04 / IDEA 2023.3 / JDK 17 | 37/37 | 3/3 | 26/26 | 26/26 | [摘要](test-logs/legacy5-linux-jdk17.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52993723459/job/164082486163) |

Linux JDK 11 另外通过 13 项发布保护测试。Windows 使用 [ci-windows.py](../scripts/ci-windows.py) 下载并校验官方 Windows x64 ZIP，启动其中的 opencode.exe。模型服务在本机按用例返回预设 SSE 消息。真实执行了会话、模型切换、工具调用、权限拒绝与允许、临时文件读写、取消和重连。窗口用 Swing 事件线程驱动，审查决定由测试回调提供。对于本地草稿用例，写入 2000 后拒绝 OpenCode 提议的 5000，后续对话后仍为 2000。

**实测虚拟机**　两台均为 Microsoft Windows Server 2025 Datacenter x64，10.0.26100.34034，镜像 windows-2025-vs2026 20261213.340.1。每台分配 4 个逻辑处理器，CPU 型号字符串为 AMD EPYC 9V74 80-Core Processor，内存 15.99 GiB。以下是编译前的逻辑卷快照，不能作为后续运行容量保证。

| 运行器 | C 盘总量 / 可用 GiB | D 盘总量 / 可用 GiB | 工作目录 |
| --- | --- | --- | --- |
| JDK 11 | 149.89 / 24.71 | 219.98 / 219.85 | D 盘 |
| JDK 17 | 149.89 / 24.76 | 219.98 / 219.85 | D 盘 |

**实测边界**　本次未覆盖 Win7 SP1、VxKex NEXT、全图形化 IDEA 窗口交互、实际模型推理或远程供应商鉴权。无需将 Win7 验收作为 Windows Server 联测的前提。第 7 节的 Win7 专项仍保留待测。

**发布核验**　两个安装包的发布摘要与 Windows 实际加载的候选 ZIP、本地独立构建 ZIP 三者一致。校验清单也已核对。

| 资产 | SHA-256 |
| --- | --- |
| [AgentPort-IDEA-2021.3-jdk11-0.4.1-legacy.5.zip](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.1-legacy.5/AgentPort-IDEA-2021.3-jdk11-0.4.1-legacy.5.zip) | `155a8db02a8d5a434a51451377a21e4b26230b5fe1332f921af0cf6fda72ccfb` |
| [AgentPort-IDEA-2023.3-jdk17-0.4.1-legacy.5.zip](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.1-legacy.5/AgentPort-IDEA-2023.3-jdk17-0.4.1-legacy.5.zip) | `8a1509e91eac4e3e414aa6a35cfb90f6d3b6b882b18b6dc974810fa80f319219` |
| [SHA256SUMS.txt](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.1-legacy.5/SHA256SUMS.txt) | `ec37fcd9500e599b7df539cc2169c8faaaf8d1b4c7c7dd0f8ac55c9638c7b4c3` |

## 0.4.1-legacy.4 自动构建与发布验证

### GitHub Actions 发布实测

2026-12-31，启用 Fork 工作流后，在 2021 分支通过提交 [c307791](https://github.com/liusj2000/jetbrains-acp/commit/c307791afb960a740cf4fefaf3e6e3e78eba5a75) 触发 [GitHub Actions 运行 52992575353](https://github.com/liusj2000/jetbrains-acp/actions/runs/52992575353)。四个测试任务均成功，随后发布任务成功，已生成 [v0.4.1-legacy.4 预发布版](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.1-legacy.4)。

| 环境 | 测试结果 | 证据 |
| --- | --- | --- |
| Windows 托管运行器 / Java 11 | 37/37，含真实 CMD 包装器启动 | [日志摘要](test-logs/legacy4-win11.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52992575353/job/164078627764) |
| Windows 托管运行器 / Java 17 | 37/37，含真实 CMD 包装器启动 | [日志摘要](test-logs/legacy4-win17.txt) · [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52992575353/job/164078628045) |
| Ubuntu 24.04 / Java 11 | 37 项基础、3 项平台、52 项 OpenCode 联测、13 项发布保护全部通过 | [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52992575353/job/164078627721) |
| Ubuntu 24.04 / Java 17 | 37 项基础、3 项平台、52 项 OpenCode 联测全部通过 | [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52992575353/job/164078627250) |
| 发布 | 两份 ZIP 校验通过，上传两个包和校验文件，已回读远程资产及版本 | [任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/52992575353/job/164079738832) |

发布资产的 SHA-256 与本地复测包及由其生成的校验清单全部一致。

| 文件 | SHA-256 |
| --- | --- |
| [AgentPort-IDEA-2021.3-jdk11-0.4.1-legacy.4.zip](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.1-legacy.4/AgentPort-IDEA-2021.3-jdk11-0.4.1-legacy.4.zip) | `b14faa0b117bc10cf42bfe9c66ede49dcd7ad7c2edf970fcaeef14abd1ea1956` |
| [AgentPort-IDEA-2023.3-jdk17-0.4.1-legacy.4.zip](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.1-legacy.4/AgentPort-IDEA-2023.3-jdk17-0.4.1-legacy.4.zip) | `717ea2ecaa21ca21f1b0d15f21c251a09d1c1d17d85c144fddf53c0ccba1cbd0` |
| [SHA256SUMS.txt](https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.1-legacy.4/SHA256SUMS.txt) | `b022c8055f5b8f784539cf6d8e8aadfc72338e709e4bd3bfa4d24d0069594a1e` |

Windows 上运行了基础协议与 CMD 测试。真实 OpenCode 2.4.2、2.7.0 联测在 Linux 上使用模拟模型响应。Windows 7 SP1、指定 VxKex NEXT、图形界面完整交互和真实推理服务仍需按第 7 节验收。

### 本地复测

2026-12-31，在 Linux x86-64 上运行 [CI 构建脚本](../scripts/ci-linux.sh)，使用已下载且校验过 SHA-256 的 SDK 与 OpenCode 压缩包，本机 Gradle 8.13 代替联网下载的包装器。插件以 [0a3afea](https://github.com/liusj2000/jetbrains-acp/commit/0a3afeab2c4ce4f8f4b8d7e813d2c01c7fbab140) 为准。除版本和构建方式外沿用下文 .3 的用例。以下是本地复测记录，GitHub 托管环境的运行结果请以 [Actions](https://github.com/liusj2000/jetbrains-acp/actions) 为准。

| 测试对象 | 基础 / 平台 | 真实 OpenCode 2.4.2 / 2.7.0 | 输出 |
| --- | --- | --- | --- |
| 2021.3 / JDK 11 | 37/37、3/3 | 26/26、26/26 | [本地日志](test-logs/legacy4-jdk11.txt) |
| 2023.3 / JDK 17 | 37/37、3/3 | 26/26、26/26 | [本地日志](test-logs/legacy4-jdk17.txt) |

每组联测从新生成的 ZIP 加载插件 JAR，连接真实 CLI 和回环地址上的模拟模型。两版都检查了包结构、CRC、版本、平台范围、工厂类、图标及字节码。平台测试中仍有 P20 所述非致命告警。没有在本地运行 Windows 托管任务或 Windows 7 实机。

| 编号 | 测试输入 | 期望和本地实测 |
| --- | --- | --- |
| R01、R02 | 缺少一个包或提供损坏 ZIP | 均中止 |
| R03 | PR 事件或 main 分支 | 均中止 |
| R04、R05 | 分支已有新提交或已有对应版本标签 | 跳过发布，未覆盖 |
| R06 | 两份完整模拟归档、当前提交、无同名标签 | 向模拟 CLI 发送 1 次创建请求，附两包与校验文件，预发布标志和提交正确 |
| V01 至 V05 | 缺项、重复、跳过、失败或错误编号 | 五种日志均被拦截 |
| V06、V07 | 给真实 JDK 11 包改成 17 版文件名或改版本名 | 检测到内部描述不匹配，两种均被拦截 |

[发布测试](../scripts/test-release.sh) 在无令牌的临时目录使用模拟 gh，不创建远程标签。[校验测试](../scripts/test-ci-gates.py) 检查拒绝路径。[13 项记录](test-logs/legacy4-release.txt) 均通过。工作流语法由 actionlint 1.7.7 校验。GitHub 的最终上传和授权不包含在模拟结果内。

## 0.4.1-legacy.3 原始测试记录

2026-12-31 · 分支 [2021](https://github.com/liusj2000/jetbrains-acp/tree/2021) · [受测代码 d13b0cc](https://github.com/liusj2000/jetbrains-acp/commit/d13b0cc4e4a5440730c3ba9bba498a3dbac7f6f6) · [设计](design.md) · [问题与措施](issues.md) · [安装说明](../README.md)

## 1. 结论和证据

Linux x86-64 上，两版插件各与两个真实 OpenCode CLI 版本完成联测。**每组 18 项 ACP 检查和 8 项面板检查通过，共 104 次通过，覆盖 26 个检查点。** 四组重复执行，不能按 104 种功能理解。原生差异与撤销另用两版 IDEA 无界面测试框架验证。Windows 7、VxKex、完整图形界面和生产模型服务保留实机验收项。

| IDEA Community SDK / 运行时 | OpenCode CLI | 协议与文件 | Swing 操作 |
| --- | --- | --- | --- |
| IC-213.5744.223 / Temurin 11.0.33.1 | 2.4.2 | [18/18](test-logs/jdk11-opencode-242.txt) | [8/8](test-logs/panel11-242.txt) |
| IC-213.5744.223 / Temurin 11.0.33.1 | 2.7.0 | [18/18](test-logs/jdk11-opencode-270.txt) | [8/8](test-logs/panel11-270.txt) |
| IC-233.11799.241 / Temurin 17.0.21.1 | 2.4.2 | [18/18](test-logs/jdk17-opencode-242.txt) | [8/8](test-logs/panel17-242.txt) |
| IC-233.11799.241 / Temurin 17.0.21.1 | 2.7.0 | [18/18](test-logs/jdk17-opencode-270.txt) | [8/8](test-logs/panel17-270.txt) |

| 独立检查 | 2021.3 / JDK 11 | 2023.3 / JDK 17 |
| --- | --- | --- |
| Gradle 8.13 buildPlugin 与 Java 回归 | [成功，37/37](test-logs/java11-target.txt) | [成功，37/37](test-logs/java17-target.txt) |
| IDEA BasePlatformTestCase，每版 1 个 JUnit 方法、3 个检查点 | [3/3](test-logs/platform-213.txt) | [3/3](test-logs/platform-233.txt) |
| ZIP 和内层 JAR 完整性、插件入口与图标、class 主版本 | 21 个类均为 55，范围 213 至 213.* | 21 个类均为 61，范围 233 至 233.* |

日志保留各检查点输出与构建或 JUnit 结论。平台运行时的非致命告警见 [P20](issues.md)。未将 Linux 构建计作 Windows CI。

**测试边界**　[启动脚本](../scripts/test_opencode.py) 为每轮创建独立目录、配置、数据库、Java 首选项和带空格的中文项目。插件通过标准管道启动真实的 `opencode acp`。模型端由 127.0.0.1 随机端口的确定性 SSE 服务返回分块文本或工具调用。没有连接个人账号、外部推理服务或真实大模型。会话历史、模型路由、权限请求、工具执行与磁盘结果由真实 CLI 和插件完成。仅在测试进程设置 `OPENCODE_FLAGS=-full_codemode` 以固定 read、edit、write 测试路径。默认模式下任意其他工具、多步自主规划和真实模型回答质量不在本轮结论内。

## 2. ACP 与 OpenCode 2 功能

[LiveAcp.java](../src/legacyTest/java/com/agentport/jetbrains/LiveAcp.java) 使用插件 JAR 建立会话，起始文件为 `Radio.txt`，内容为 `timeout=1000` 加换行。策略默认拒绝，允许读取，编辑需询问。表中实际结果在四组均成立。编号按测试目标分配，表格按执行次序排列。

| 编号 | 操作和预期 | 实际结果 |
| --- | --- | --- |
| L01 | 启动 CLI，执行 initialize 和 session/new，检查版本和会话 | 分别返回 OpenCode 2.4.2、2.7.0，sessionId 非空 |
| L02 | 读取两种测试模型 | 包含 test/first 和 test/second |
| L03 | 发送中文，检查分块拼接与 UTF-8 | 收到“你好，电台 🌊” |
| L04 | 在同一会话追问，让服务查找上轮回答 | 收到 HISTORY_OK |
| L05 | 用 session/set_config_option 切到 second，验证服务实际接到的模型 | ACP 当前值正确，服务返回 MODEL_OK |
| L06 | 切换到不存在的 test/missing，应报错并保留之前选择 | 请求失败，连接仍可用，下一轮仍使用 second |
| L07 | 请求 read 工具，要求模型端从工具结果读到原值 | 收到工具事件和 READ_OK |
| L08a | 发起编辑并拒绝，核对本轮停止原因 | stopReason 为 cancelled |
| L08 | 核实预览路径、原值 1000、新值 3000，拒绝一次后检查文件 | 匹配差异，文件仍为 1000 |
| L09 | 再次发起同一修改，选择 allow_once | 文件变为 3000 |
| L10 | 检查 completed 的 tool_call_update，验证事后快照 | 路径与修改前后完整文本均相符 |
| L15 | 发起新增 New.txt，检查新增标志并取消 | 收到新增差异，文件未创建 |
| L16 | 对 3000 → 5000 的请求，先校验，再用测试代码模拟本地写入 2000，拒绝原请求 | 文件保留 2000，原提案未覆盖 |
| L11 | 服务发 WAIT 后暂停 25 秒，收到首段后发 session/cancel | 15 秒内取得 cancelled |
| L12 | 在同一会话再次提问 | 收到 RESUMED |
| L17 | 再读 L16 的文件确认原请求未在后续回合重放 | 仍为 2000 |
| L13 | 关闭客户端，等待子进程 | 10 秒内退出 |
| L14 | 启动新进程和会话再提问 | 会话 ID 改变，收到 RESUMED |

L16 用临时文件写入模拟用户提交草稿。I01 和 I02 单独验证 IDEA 的原生文档路径。两者尚未通过同一次图形操作连起来。选择“IDEA 写入并拒绝原请求”后，OpenCode 显示取消并不表示本地改动已撤销，应核对文件内容。

## 3. 面板和原生差异

[PanelAcp.java](../src/legacyTest/java/com/agentport/jetbrains/PanelAcp.java) 在 Swing 事件线程操作实际 AgentPortPanel 控件，读取文本和按钮状态。脚本替代模态审查窗口作出决定，未验证显示器上的字形和鼠标操作。

| 编号 | 操作和预期 | 四组实际结果 |
| --- | --- | --- |
| S01 | 填写执行路径并点击连接 | 已建立会话，模型列表可见，允许发送 |
| S02 | 输入中文并发送 | 历史包含完整中文和表情，输入清空 |
| S03 | 下拉框选第二个模型并发送 | 供应商端确认收到 second |
| S04 | 请求读取 Radio.txt | 工具标题与 READ_OK 进入历史 |
| S05 | 回调拒绝第一次编辑 | 回调一次，文件保留 1000 |
| S06 | 允许一次，再点“变更” | 文件变为 3000，事后快照进入审查回调 |
| S07 | 流式生成中点停止 | 显示已取消，可再次发送，停止按钮禁用 |
| S08 | 点击断开 | 路径框可编辑，发送禁用 |

[PlatformCheck.java](../src/platformTest/java/com/agentport/jetbrains/PlatformCheck.java) 启动实际 IDEA 测试平台，使用临时项目，不加载已安装的第三方插件。

| 编号 | 操作和预期 | 两平台实际结果 |
| --- | --- | --- |
| I01 | 建立原生 DiffRequestPanel 和可编辑右侧，改草稿 | 组件存在，草稿可写，草稿改为 2000 时源文档仍为 1000 |
| I02 | 用 WriteCommandAction 写入，调用 UndoManager | 写入 2000，可撤销，恢复到 1000 |
| I03 | 将窗口工厂挂到真实 ContentManager，ToolWindow 由代理提供 | 恰好挂入一个 AgentPortPanel，释放成功 |

## 4. 异常与保护回归

[ReviewCheck](../src/legacyTest/java/com/agentport/jetbrains/ReviewCheck.java) 与 [ProtocolCheck](../src/legacyTest/java/com/agentport/jetbrains/ProtocolCheck.java) 随构建执行。以下各项两个目标均通过。A 组使用模拟协议对端，可注入故障和错误会话。

| 编号 | 输入或故障 | 预期及实际观察 |
| --- | --- | --- |
| D01、D02 | 中文路径、CRLF、新文件，缺字段、空字符、超长内容、换行路径 | 解析 2 份有效快照，跳过 4 份异常快照 |
| D03 至 D06 | 三段替换、删除、增加，分别全部采用、排除删除、全部还原、仅删除 | 四种结果逐字匹配 |
| D07、D08 | 相同文本、空文档及尾换行变化 | 相同文本无块，边界和尾换行正确 |
| D09、D10 | 两份各 1100 行的不同文本，种子 213233 随机生成 1000 对文本 | 大输入退为整块，随机样本全选和全拒均能重建目标 |
| P01 至 P04 | 选项乱序、手改草稿、缺拒绝选项、仅永久许可 | 按 kind 找允许一次，手改后禁止批准原案，无合适选项则取消，未自动永久授权 |
| M01 至 M04 | 内存文档中第二文件过期、第二次写失败、重复路径、两文件部分采用 | 分别零写入、回滚首文档、拒绝重复、按选段与草稿写入。未验证多文件磁盘原子性 |
| G01 至 G04 | UTF-8 BOM 与 CRLF、未保存、只读、编辑器变化 | 正常校验不碰磁盘，后三项分别拒绝 |
| G05 至 G07 | ASCII 无法保存中文，磁盘内容变化，事后快照 | 前两项拒绝，事后按新文本核对成功 |
| G08 至 G10 | 项目外路径、.git/config、数据流路径 | 三种目标均拒绝 |
| G11 至 G14 | 新增、清空、文件缺失、符号链接 | 新增与清空只预览，其余拒绝。两组均实际创建并测试了链接 |
| A01 | PATH 候选、显式覆盖、特殊字符和命令组装 | 解析与保护通过，Linux 未执行 Windows 的 CMD |
| A02、A03 | 独立进程交换中文、批量 stderr、会话和权限消息、取消与变更 | 双向通信通过，过滤无关会话，拒绝预览并接收完成通知，进程清理成功 |
| A04、A05 | 握手超时、退出、OpenCode 1.x、JSON-RPC 错误、无界面 Swing 生命周期 | 错误按预期报告，面板初始化和断开成功 |

## 5. 从最终 ZIP 运行 OpenCodeProbe

对两份交付 ZIP 解压得到的 JAR 分别搭配两版 CLI，在空临时目录禁用远程模型列表抓取。用 [README 诊断命令](../README.md) 的同一入口运行，不提交任何提示词。以下为独立检查，不计入 104 次联测。[八次进程输出摘要](test-logs/probes.txt) 中 242 表示 2.4.2，270 表示 2.7.0。

| 编号 | 前置条件和预期 | 四组实际结果 |
| --- | --- | --- |
| H01 | 空模型列表且无模型配置，应明确报告无法建会话 | 4 次均返回 No models are available，退出码 1，符合预期 |
| H02 | 在独立配置里声明一个 test/first 模型，应能建会话 | 4 次均报告 initialize + session/new OK、models=1，退出码 0 |

诊断仅验证启动、协议初始化和会话创建。H02 使用未提供推理的本地地址，握手成功不能证明模型鉴权或推理服务可用。

## 6. Linux 复现步骤

准备 Python 3、目标 JDK、对应 IDEA Community 完整 SDK（含测试框架与 JNA）、两个版本独立的 OpenCode 原生执行文件。以下命令在仓库根目录执行。版本 17 对应 233，修改下方四个变量即可复测。已安装 Gradle 8.13 时亦可用其替换包装器。

```bash
export JAVA_HOME=/path/to/jdk-11
export PATH="$JAVA_HOME/bin:$PATH"
IDEA_HOME=/path/to/idea-2021.3
V=11
BUILD=213
./gradlew buildPlugin "-PtargetJava=$V" "-Pidea${BUILD}Home=$IDEA_HOME"
CP="build/jdk$V/libs/*:build/jdk$V/classes/java/test:$IDEA_HOME/lib/*"
for OC in /path/to/2.4.2/opencode /path/to/2.7.0/opencode
do
  python3 scripts/test_opencode.py "$JAVA_HOME/bin/java" "$OC" "$CP" core
  python3 scripts/test_opencode.py "$JAVA_HOME/bin/java" "$OC" "$CP" panel
done
bash scripts/test_platform.sh "$V" "$IDEA_HOME"
```

若 Gradle 或任一进程退出失败，应先保留首个异常和 stderr。每个版本逐项核对上表编号，缺项要记为未执行。脚本会清理临时工作区，切勿将 LiveAcp 或 PanelAcp 直接指向工作项目。

| 交付文件 | SHA-256 |
| --- | --- |
| AgentPort-IDEA-2021.3-jdk11-0.4.1-legacy.3.zip | `dda6bab6ca9c141cc852a549c5a3fa7d321beb0a142a4fae5f2dfd073780c533` |
| AgentPort-IDEA-2023.3-jdk17-0.4.1-legacy.3.zip | `32062848e152a043f9d8b972b381bca3808a6a6787b996005b10967ade4b131f` |

以上校验值对应这次实际测试的归档。重新打包可能改变时间戳。已对再次构建的两个包逐项解压比对，内层各条目的内容相同。

## 7. Windows 7 实机验收单

限定 Windows 7 SP1 x64 和 [VxKex NEXT 1.2.3.2463_20261227_2020](https://github.com/liusj2000/VxKex-NEXT/releases/tag/KexSetup_Release_1.2.3.2463_20261227_2020)。该次 0.4.1-legacy.3 测试机为 Linux，以下各项未执行。使用一次性项目，配置 edit 询问且禁止额外命令。记录 IDEA Build、运行时、OpenCode 版本、模型、时间和脱敏的异常摘要。

| 编号 | 场景及判据 | 213 | 233 |
| --- | --- | --- | --- |
| W01 | 核对 ZIP 和 VxKex 校验值，启动 IDE 和真实 EXE，确认 --version 为 2.x | 待测 | 待测 |
| W02 | 中文带空格的路径依次试 EXE、npm CMD，Probe 能建会话，无缺失 API 提示 | 待测 | 待测 |
| W03 | 从磁盘安装 ZIP，重启打开工具窗口，显示正常，手选路径重连可复用 | 待测 | 待测 |
| W04 | 实际模型发送中文、切换模型、停止长回答，再次发送，确认鉴权和流式显示 | 待测 | 待测 |
| W05 | 请求更改 Radio.txt 的三处值，关闭授权框，原文件不变。再允许一次，点“变更”查看事后差异 | 待测 | 待测 |
| W06 | 在新请求中逐段采用和还原，右侧手改 2000，确认 IDEA 写入并拒绝原案。追问核对磁盘，再在编辑器 Ctrl+Z | 待测 | 待测 |
| W07 | 双文件切换保留草稿，审查中外部改第二份文件。再次提交应报告冲突且首份文件不变 | 待测 | 待测 |
| W08 | 测试 CRLF、带 BOM 和本地编码，验证中文往返、不可表示字符被拦截 | 待测 | 待测 |
| W09 | 请求新增、删除、清空，确认本地只预览。检查无结构化 diff 时的普通权限框 | 待测 | 待测 |
| W10 | 连接中关项目、授权中断开，检查无自动放行、无残留子进程。重新打开后可再次连接 | 待测 | 待测 |
