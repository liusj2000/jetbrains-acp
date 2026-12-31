# 开发问题、原因及解决措施记录

**日期**　2026-12-31　**分支**　2021　**版本**　0.3.0-legacy.1

本记录把实际执行、源码审查和环境限制分开。下文的“模拟通过”指独立进程按 ACP 交换真实管道数据，不能代替 OpenCode 2、IDEA 或 Windows 7 的实机验收。背景参见 [设计说明](design.md)。

## 1. 开发过程

| 编号与来源 | 现象或风险 | 原因和依据 | 解决措施 | 结果与剩余工作 |
| --- | --- | --- | --- | --- |
| P01 · 实际遇到 | GitHub 创建分支返回 403 | 初始连接没有可访问的 GitHub App 安装记录。账号的仓库权限与应用的授权范围不同。 | 经仓库所有者授权后，从 main 的 8742472 创建 2021，采用预期父提交校验更新分支。 | 已回读远端分支和提交。未修改 main。 |
| P02 · 源码审查 | 两版旧 IDEA 无法按上游构建设置加载 | 上游指定 Java 21、IDEA 2024.3 和 sinceBuild 242。降兼容号仍会保留高版本字节码与依赖。 | 独立 Java 源集，两个构建分别绑定 213 和 233。复用 IDE 的 Gson，不引入现代 Kotlin 协程运行库。 | 已查验所有插件 class 主版本为 55 或 61。完整 SDK、对应 JVM 和实际插件加载尚待验证。 |
| P03 · 源码审查 | 上游 ACP 客户端无法直接沿用 | 原 AcpClient.kt 存在两条 import 连在一起的文本。旧平台还需处理 SDK、协程和标准库版本耦合。 | 保留 Kotlin 作为上游参考。Java 版使用独立的 stdio JSON-RPC 客户端，编译时仅启用兼容源集。 | Java 客户端已编译并完成模拟会话，原 Kotlin 版本未作为本分支构建目标。 |
| P04 · 源码审查 | 旧版工具窗口工厂入口不同 | 213 的 ContentFactory 单例入口位于 SERVICE，233 提供静态 getInstance。 | 两版均改用 ContentManager.getFactory，通过 Content.setDisposer 绑定释放。 | 已核对 [213 接口](https://github.com/JetBrains/intellij-community/blob/idea/213.5744.223/platform/ide-core/src/com/intellij/ui/content/ContentManager.java) 和 [233 接口](https://github.com/JetBrains/intellij-community/blob/idea/233.11799.241/platform/ide-core/src/com/intellij/ui/content/ContentManager.java)。待实机验证工具窗口创建及释放。 |
| P05 · 源码审查 | 自定义路径已保存仍显示未安装 | 上游 reconnect 仅检查检测列表，再使用预置命令。配置路径未进入进程启动参数。 | 在工具窗口直接选择文件。显式绝对路径优先，成功后保存。空路径才查 PATH，兼顾 opencode2 与 opencode。 | 已测路径覆盖、中文及空格、带引号路径、相对路径拒绝和候选优先级。 |
| P06 · 源码审查 | Win7 的 EXE 和 npm 包装器启动方式不同 | 旧逻辑对无分隔符的命令套 cmd，却可能直接执行绝对路径的 CMD 文件。额外 shell 还会解释特殊字符。 | EXE 使用独立参数启动。CMD 和 BAT 走系统 cmd，禁用 AutoRun 与延迟扩展，拒绝危险路径字符。优先使用已经启用指定 VxKex 的 EXE。 | 命令列表测试通过。仅 Windows 测试会执行实际 CMD 包装器。未在 Win7 执行。 |
| P07 · 源码审查和模拟 | Agent 输出大量诊断时可能卡住，中文可能因系统默认编码错误 | 原始启动器为 stderr 创建管道，但 ACP 只读取 stdout。错误管道写满会阻塞 Agent。 | 单独排空 stderr，仅保留末尾 2048 字符。ACP 读写指定 UTF-8，按行刷新，避免合流。 | 两个目标均通过 128 KiB 错误输出、中文、换行、表情和 CRLF 测试。 |
| P08 · 源码审查和模拟 | 关闭权限框可能误选最后一项 | 上游 PermissionHandler 用最后一个选项代替关闭动作，选项顺序由 Agent 决定。 | 默认取消，关闭也返回 cancelled。用户明确选择才传回原始 optionId。非当前会话无权请求确认。 | 通过字符串、数字 ID，取消、允许一次和未实现方法返回 -32601 的测试。真实弹窗还需人工核对。 |
| P09 · 对照协议实现 | 把 OpenCode 2 与 ACP 协议版本混为一谈，或模型列表为空 | OpenCode 2.7.0 实现使用 protocolVersion 1。模型通过 configOptions 提供，单用旧式 models 不足。 | 核对 agentInfo，拒绝明确报告 OpenCode 1.x 的程序。优先使用 session/set_config_option，保留旧式回退。 | 模拟拒绝 1.x、读取模型并发送配置成功。真实模型、供应商鉴权和旧式回退仍需单独验证。 |
| P10 · 源码审查和模拟 | 断线、超时或重复连接后有过期事件，长任务无法停止 | 需区分连接、会话、请求 ID，并区分取消通知和完整断开。 | 连接代号过滤过期回调，按 sessionId 过滤通知。取消使用无 ID 的 session/cancel，关闭时结束子进程并释放待处理请求。 | 通过错误会话隔离、取消后复用、异常退出、握手超时、错误响应和单进程清理。Windows 后代进程清理待测。 |
| P11 · 实际遇到 | 原仓库执行 ./gradlew 提示 Permission denied | gradlew 的 Git 文件模式为 100644。 | 改为可执行的 100755，Windows 继续保留 gradlew.bat。 | 包装器开始请求 Gradle 8.13，后续受 P12 限制。 |
| P12 · 实际遇到 | Gradle 下载报告 Network is unreachable，本机 --release 11 和 17 也不可用 | 当前环境没有 Gradle 缓存和 IDEA SDK，JDK 21 的精简安装缺少 ct.sym。 | 核对两版 IntelliJ 源码接口，使用临时编译接口和真实 Gson 2.8.9。以 -source/-target 分别生成测试包。另提供完整 JDK 配合真实 IDEA 的离线构建脚本，以及双版本 Windows CI。 | 本地构建未验证完整 JDK API 基线。临时接口和 Gson 均未打入 ZIP，正式构建须用实际 SDK 再验收。 |
| P13 · 实际遇到 | 推送分支后未看到 Actions 运行记录 | 查询该分支时运行数为 0。仅凭此不能确定是 fork 的 Actions 开关、权限还是其他配置。原工作流仅对 main 上传产物。 | 已提交 Windows JDK 11、17 矩阵工作流，目标为 2021。保留本机离线编译与测试路径。 | 工作流已提交，未取得 CI 成功记录。可在仓库 Actions 页面检查启用状态。 |

## 2. 已执行的验证

| 检查 | Java 11 目标 | Java 17 目标 | 范围 |
| --- | --- | --- | --- |
| 编译 Java 源集 | 通过 | 通过 | Linux 上的 JDK 21 编译器，使用已核对的 IntelliJ API 签名 |
| ProtocolCheck 进程测试 | 通过 | 通过 | 同一台 Linux 机器的 Java 21 JVM，独立子进程和真实管道 |
| Swing 无界面初始化和释放 | 通过 | 通过 | 不含真实 IDEA 窗口、系统主题和权限对话框交互 |
| 检查 ZIP、JAR 和 XML | 通过 | 通过 | CRC、插件入口、图标、构建范围、class 主版本，无 com.intellij、Gson 或测试类副本 |
| 从打包后的 JAR 运行 OpenCodeProbe | 通过 | 通过 | 路径含空格的独立模拟 Agent，返回 OpenCode 2.7.0-fixture 和 1 个模型 |
| 真实 SDK 编译、IDE 加载、Win7 + VxKex + OpenCode 2 联调 | 待验收 | 待验收 | 尚无上述环境的实机运行数据 |

本次测试 ZIP 的 SHA-256 如下。重新构建时工具版本和归档时间戳可能导致校验值不同。

| 安装包 | SHA-256 |
| --- | --- |
| AgentPort-IDEA-2021.3-jdk11-0.3.0-legacy.1.zip | `52893915b0579fc78b7e5d0e299fee36406b568a7d259c5b3995412e83567c72` |
| AgentPort-IDEA-2023.3-jdk17-0.3.0-legacy.1.zip | `209b0add681619932d4ef366b07d9ff1fe13b05f4503b29fcbef495fc9b5f9df` |

## 3. Win7 实机回归表

目标为 Windows 7 SP1 x64、VxKex NEXT 1.2.3.2463_20261227_2020。该发行版说明包含此前的 OpenCode 启动修复。程序可以启动不等于 ACP 握手、权限和模型调用均已验证。请使用 [构建及诊断命令](../README.md)，保留脱敏后的日志。

| 步骤 | 预期结果 | 213 / Java 11 | 233 / Java 17 |
| --- | --- | --- | --- |
| 记录 IDE Build、Runtime、OpenCode --version、VxKex 安装包校验值 | 版本与目标一致，EXE 路径明确 | 待测 | 待测 |
| 使用 build-local.cmd 对真实 IDEA lib 编译 | 编译、模拟进程测试、Windows CMD 测试成功 | 待测 | 待测 |
| 在可信空目录运行 OpenCodeProbe | 显示 ACP 初始化、新会话成功及 2.x 版本 | 待测 | 待测 |
| 安装对应 ZIP，重启并打开含中文和空格路径的项目 | 能打开 AgentPort，无链接错误和空面板 | 待测 | 待测 |
| 连接并切换可见模型，发送中文提示词 | 会话建立，模型切换确认，增量文本正确 | 待测 | 待测 |
| 在一次性测试项目让配置为询问的 Agent 编辑临时文件 | 关闭或拒绝时文件不变，允许一次后才执行相应操作 | 待测 | 待测 |
| 停止长任务，再次提问，关闭项目 | 可再次交互，未残留该会话的 Agent 进程 | 待测 | 待测 |

### 后续问题记录模板

每个新问题追加编号、日期、对应提交、环境版本、最小复现步骤、预期与实际结果、已确认原因或待查假设、解决措施、回归证据以及剩余风险。日志先移除令牌、内部地址和项目机密。
