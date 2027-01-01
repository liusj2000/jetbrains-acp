# 开发问题、原因及解决措施记录

**日期**　2027-01-01　**分支**　2021　**当前版本**　0.4.4-legacy.1

本记录把实际执行、源码审查和环境限制分开。下文的“模拟通过”指独立进程按 ACP 交换真实管道数据，不能代替 OpenCode 2、IDEA 或 Windows 7 的实机验收。背景参见 [设计说明](design.md)。

## 0.4.4-legacy.1 · 差异窗口、测试驱动与进程清理

| 编号 | 复现、原因和处理 | 可核对的证据 |
| --- | --- | --- |
| P31 | 旧版在 Linux IDEA 2023.3 中能显示差异和切换草稿，选择 IDEA 写入后没有出现第二次确认。日志出现 `Write-unsafe context!`。普通 Swing 回调可以运行在事件线程，却不能保证模态窗口具备 IDEA 所需的写入上下文。将权限审查入口移交给 IDEA 在 NON_MODAL 状态调度，执行前检查项目、连接代号和客户端。保留原文件预检，未绕开权限确认 | [第一次在 Swing 按钮调用复现](https://github.com/liusj2000/jetbrains-acp/actions/runs/53070017972/job/164335077039) 与[原生鼠标复现](https://github.com/liusj2000/jetbrains-acp/actions/runs/53070380197/job/164336230662)。分别读出 6536 和 7417，都停在确认步骤，不能计入改码通过 |
| P32 | 驱动改用 IDEA 调度撤销时，213 SDK 编译报告找不到 nonModal()。改用两个 SDK 的公共常量 ModalityState.NON_MODAL | [失败任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/53070380197/job/164336231029)。属于测试驱动编译失败。此前同一 213 发布 ZIP 的[首轮测试](https://github.com/liusj2000/jetbrains-acp/actions/runs/53070017972/job/164335076841) 已验证 7872 和 5 个边界点 |
| P33 | 旧用例只核对差异后确认保存，未把“还原此段 → 采用此段”和 IDE 日志作为发布条件。补充原生鼠标点击、确认、撤销、重做、落盘复编和日志核对，并让两版 Linux 桌面与两版 Windows 桌面共同参与发布 | [失败与首轮通过摘要](test-logs/legacy441/linux-before-fix.txt) · [四桌面复测](desktop-0.4.4.md) |
| P34 | 修复 P31 后，2023.3 已通过。2021.3 虽完成保存和重做，日志检查发现测试驱动 Scenario.activate 直接在 Swing 队列调用 FileEditorManager.openFile。将打开文件、激活窗口和切换标签等操作放到 IDEA 的 NON_MODAL 队列。继续从 Swing 队列观察模态对话框，避免等待窗口关闭才能读取控件 | [213 日志检查失败](https://github.com/liusj2000/jetbrains-acp/actions/runs/53070733882/job/164338032928) · [233 通过](https://github.com/liusj2000/jetbrains-acp/actions/runs/53070733882/job/164338032993)。出现日志错误的 213 本轮未复编，不能按成功统计。最终要求 idea.log 存在且不含写入上下文错误 |
| P35 | Windows JDK 17 在 L14 成功后清理临时目录时，删除 TMP 下的 Bun DLL 返回 WinError 5。首个进程退出有等待，重连进程依靠异步清理。日志不能确定哪一进程仍持有文件。LiveAcp 现在等待第二个进程退出，10 秒超时即令测试失败。仅 Windows 清理临时目录遇到 WinError 5 或 32 时额外重试最多 5 次，累计最多等待 3 秒，持续失败仍报错 | [原任务](https://github.com/liusj2000/jetbrains-acp/actions/runs/53070733882/job/164338032902) · [另一次 Windows 清理失败](https://github.com/liusj2000/jetbrains-acp/actions/runs/53071186123/job/164339530329) · [本机临时目录与模拟清理结果](test-logs/legacy441/cleanup.txt)。发布联测输出另核对重连进程已退出，未人为锁定 Windows DLL |

分诊时区分三类结果。没有二次确认且日志出现写入上下文错误，检查 P31。已确认并显示“已保存”后工具返回取消，核对磁盘及 P27。若提示外部变更、文件只读或未保存，先保留现有编辑，再生成新提案。不要通过自动放行原始工具绕开冲突。

## 0.4.3-legacy.2 排查记录

2027-01-01 按 [受测源码](https://github.com/liusj2000/jetbrains-acp/tree/12ce639ae6455079765fbec2b5a12c663e7ff9e0) 复核。版本号以下方各节标题为准，旧记录的“待测”仅描述当时状态。新出现的问题先确认所装 ZIP、IDEA 的 Help → About 和 OpenCode 可执行文件，再按下表选择验证步骤。

| 编号与现象 | 原因和判断依据 | 措施与判据 |
| --- | --- | --- |
| P25　Java 11 旧版没有完整桌面证据 | 原驱动固定使用 233、Java 17 的模式匹配和 Stream.toList，原工作流只在 JDK 17 上运行桌面步骤。这是测试覆盖缺口 | 改用兼容 Java 11 的类型转换与 Collectors.toList。分别在 IDE 内校验构建和 Java 主版本。[首轮 213 开发版](test-logs/legacy432/dev-jdk11.txt) 读出 6214，写回后 5 项通过 |
| P26　213 缺少启动元数据 | 2021.3 Windows 发行版的启动描述没有 233 使用的 bootClassPathJarNames 或 additionalJvmArguments。直接索引这些字段存在失败风险 | [启动器](../scripts/desktop/run.py) 兼容缺失字段，使用发行版 lib 和自带 JBR。固定安装包校验值。验证见[双版本桌面报告](windows-desktop-0.4.3-legacy.2.md) |
| P27　IDEA 显示已保存，OpenCode 又显示取消 | 本地写入后必须拒绝整次工具请求。若原请求再次执行，会覆盖用户草稿 | 按磁盘内容、是否仍有未保存文档、后续轮次和编译结果判定。L08a 确认停止原因，L16/L17 检查后续对话，W09–W12 验证实际按钮与保存 |
| P28　手动改过右侧后不能原样允许 | 原工具仍持有旧建议，授权响应只携带所选 optionId | 使用 IDEA 接管路径。确认清单只含已查看且有变更的可写文件。P02 检查禁用条件，M01–M04 检查内存回滚。完整桌面仅自动确认单文件精确替换，手改和多文件冲突仍需专项验收 |
| P29　后续不能将普通测试误作桌面发布 | 原自动发布条件与可选桌面步骤不同，单看绿色工作流无法确认该步骤实际执行 | 主工作流让桌面与发布共用触发条件，发布依赖两个系统的四个任务。检查每个 Windows 任务里的 IDE runtime、TEST candidate 和 PASS five timer checks，并与发布资产比对 |
| P30　Win7 兼容性待定 | 托管 Windows 使用 Server 2025，无法证明目标系统、VxKex、JBR 或 OpenCode 的启动和控制台兼容性 | 记录最低失败层次。先验证 IDE 与 EXE 各自启动，再验证 Probe、面板、写入和进程退出。参见[实机记录单](win7-acceptance.md) |

0.4.3-legacy.2 调整测试驱动、工作流和打包版本。首轮 213 通过，无证据表明需要改动插件业务逻辑。P14–P16 的原始缺口现已有 Windows 实际差异窗口的补充证据，Windows 人工 Ctrl+Z、多文件保存中断及 Win7 仍无通过记录。

## 0.4.3-legacy.1 Windows 桌面验证

| 现象和记录 | 原因 | 处理及复验 |
| --- | --- | --- |
| [启动后未进入项目](https://github.com/liusj2000/jetbrains-acp/actions/runs/53065435963) | 新配置触发首次启动对话框 | 使用专用 UI 测试启动参数和临时配置，检查项目、主窗口和插件面板均已显示 |
| [输入焦点不稳定](https://github.com/liusj2000/jetbrains-acp/actions/runs/53065892895) | 窗口显示后焦点可能仍在编辑器 | 通过鼠标点击输入框，按键前核验焦点 |
| [系统 Ctrl+V 无缩略图](https://github.com/liusj2000/jetbrains-acp/actions/runs/53066247235) | 有焦点时直接调用 paste 可用，真实组合键却未到达组件的 Swing 粘贴处理，单测遗漏了 IDEA 快捷键分派 | [在输入框注册局部快捷键](https://github.com/liusj2000/jetbrains-acp/commit/4124c23ef96426b32d0b0a11acf2ea09fd59b761)，以实际 Ctrl+V 和接收端内容为判据，移除测试中的直接调用兜底 |
| [免费视觉服务不可用](https://github.com/liusj2000/jetbrains-acp/actions/runs/53066552269) | 模型列表可选无法保证本次端点可用或成功读图，失败后未发草稿也会阻止切换 | 每次尝试记录模型及返回值，首选 MiMo，备用 Nemotron 或本地 Qwen3-VL。严格要求四位数正确。编码步骤另行要求真实 DeepSeek 请求 |
| [布局未就绪](https://github.com/liusj2000/jetbrains-acp/actions/runs/53067037818) | 控件尚未显示时获取屏幕坐标会抛出 IllegalComponentStateException | 等待组件可见且有尺寸后再定位，保留超时与失败截图 |

[复验步骤、结果与限制](windows-desktop-0.4.3.md)

## 0.4.2-legacy.1 会话、附件与操作面板

| 问题 | 原因 | 措施及验证 |
| --- | --- | --- |
| 原输入框只能贴文本，附加路径未携带内容 | 旧 prompt 只有 text 块 | 接管图片、文件列表，普通文本仍交 Swing。F01–F10 核对请求中两张图的尺寸、PDF 字节和文本标记 |
| 任意二进制可能丢失 | 探针发送 application/octet-stream，模型请求中没有对应内容 | 限定图片、文本和 PDF，禁止静默降级。F05–F06 拒绝无效附件 |
| 恢复时旧过滤器漏掉消息 | OpenCode 在 load 返回之前已发出 user_message_chunk 和 agent_message_chunk | 提前切换通知目标，缓冲回放。F15–F20 验证历史、配置及重启 |
| 2.4.2 初测找不到模型 | 2.7.0 使用供应商显示名，2.4.2 使用 ID，测试写死了显示格式 | 统一按 test/second 标识选择。F13 在服务端同时校验模型和 reasoning_effort |
| 排队消息可能错发 | 当前任务可被取消，待发期间还可能断开或切换编辑器 | 固定排队时的路径，只在正常完成时自动出队。F21–F22、F26–F27 验证 |
| Windows 选择器超时 | [首次运行](https://github.com/liusj2000/jetbrains-acp/actions/runs/53001058650) 两个 JDK 均通过 F01/F02，临时 USERPROFILE 没有 Desktop、Documents，Win32ShellFolder2.getDesktop() 返回 null，事件线程异常后模态窗口未关闭 | 补齐隔离配置目录，自动操作异常时关闭弹窗并传递原始异常，另设 15 秒弹窗看门狗。保留实际剪贴板、文件选择器及全部发布条件。[复测](https://github.com/liusj2000/jetbrains-acp/actions/runs/53002780928) 四组 Windows F03 均通过，两版安装包已发布 |

## 0.4.1-legacy.5 Windows 联测

| 编号 | 现象 | 原因 | 措施 | 证据 |
| --- | --- | --- | --- | --- |
| P23 | 旧版 Windows 仅执行基础检查 | 面板脚本限定 Linux，Windows 的 Java Preferences 默认会访问注册表 | 测试 JVM 使用内存首选项，隔离临时目录、模型配置和数据库，保留一次性目录校验 | [双版本 Windows 结果](test-results.md)，每台 89 项通过 |
| P24 | 无法从 Windows 编译成功判断发布 ZIP 的真实协议行为 | 原 Windows 任务没有启动真实 Agent，发布 ZIP 由 Linux 构建 | Windows 直接取同次 Linux 候选包，分别运行经 SHA-256 校验的官方 2.4.2 和 2.7.0 EXE。任一任务失败均阻止发布 | [Actions 52993723459](https://github.com/liusj2000/jetbrains-acp/actions/runs/52993723459) 两份 ZIP 校验与发布资产一致 |

## 0.4.1-legacy.3 新增问题及复测结论

本版已恢复 SDK 下载，重新用两个真实 JDK、两版 IDEA SDK 和两个 OpenCode 2 版本执行构建及联调。以 [本版测试报告](test-results.md) 和 [日志](test-logs) 为准。下方 0.3.0 的环境限制及校验值仅作历史记录。

| 编号 | 现象 | 原因 | 处理 | 复测 |
| --- | --- | --- | --- | --- |
| P14 | 上游显示差异后立即写文件 | 异步打开窗口后直接调用 applyContent，未等待审查决定 | 原生可编辑草稿，单独确认目标清单，用 IDE 写命令应用 | I01、I02 验证隔离与撤销。真实窗口按钮待人工验证 |
| P15 | 逐段修改后如果批准原工具会再写一遍 | ACP 只传递整次授权，不能回传修改后的补丁 | 本地写入后拒绝原请求 | L16、L17 真实 CLI 保留 2000，未被 5000 覆盖 |
| P16 | 过期预览可能覆盖新编辑 | 事前与事后基线不同，审查期间磁盘也可变化 | 事前比原文、事后比结果，整批二次检查后才写 | G02 至 G07、M01 至 M04 |
| P17 | 早期只能用接口签名编译 | 当时 Gradle 和 SDK 下载不可用，精简 JDK 缺少 ct.sym | 恢复下载后使用 Temurin 11、17 和实际 IDEA Community SDK。测试改用对应的 IDE 自带 Gson | 两套 Gradle buildPlugin 成功，已替代 P02、P04、P12 的初步验证 |
| P18 | 首次真实工具读取返回参数错误 | 本地测试模型生成 filePath，OpenCode 2 工具的 schema 要求 path | 按真实工具声明调整 read、edit、write 参数 | L07、L08、L09、L15 全部通过 |
| P19 | 拒绝授权后原测试期望 end_turn，实际为 cancelled | Agent 把拒绝操作视为该回合取消 | 分开检查停止原因、磁盘结果与后续会话是否可用 | L08a、L08、L09、L12 |
| P20 | 平台测试出现 JNA、字体等运行时告警 | 仅解压 JAR 时缺少平台动态库，普通 Temurin 与 JetBrains Runtime 的字体扩展不同 | 提取对应 JNA 动态库并配置路径。保留 Linux 字体和可选 libe2p 告警记录 | 两版 JUnit 均成功，渲染效果仍需在真实 IDE 确认 |
| P21 | 测试面板的连接设置可能写入个人首选项 | 面板使用 Java Preferences | Linux 面板测试指定临时首选项目录、用户目录和独立数据库，限定临时文件 | S01 至 S08 及隔离测试脚本 |
| P22 | 探针提示 No models are available | 隔离测试中禁用了远程模型列表且没有配置可用模型，OpenCode 在会话建立时返回错误 | 检查正在运行的 EXE 读取的模型配置，配置至少一个可用模型后重连，再单独验收真实推理 | [H01、H02](test-logs/probes.txt) 四组均复现并通过复测 |

## 1. 历史开发记录（0.3.0-legacy.1）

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

## 2. 历史验证（0.3.0-legacy.1）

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

目标为 Windows 7 SP1 x64、VxKex NEXT 1.2.3.2463_20261227_2020。下表保留原有验收范围，最新执行表见 [Win7 验收单](win7-acceptance.md)。程序可以启动不等于 ACP 握手、权限和模型调用均已验证。请使用 [构建及诊断命令](../README.md)，保留脱敏后的日志。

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
