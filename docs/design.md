# AgentPort 旧版 IDEA 插件设计说明

| 项目 | 约定 |
| --- | --- |
| 维护分支 | [2021](https://github.com/liusj2000/jetbrains-acp/tree/2021)，起点 [8742472](https://github.com/liusj2000/jetbrains-acp/commit/874247279b6bf5a8abb17002f02f03832e3a831f) |
| 版本 | 0.4.4-legacy.1，2027-01-01 |
| 目标环境 | Windows 7 SP1 x64，VxKex NEXT [KexSetup_Release_1.2.3.2463_20261227_2020](https://github.com/liusj2000/VxKex-NEXT/releases/tag/KexSetup_Release_1.2.3.2463_20261227_2020) |
| 上层应用 | IntelliJ IDEA 2021.3.x 和 2023.3.x，使用各自的运行时 |
| 协议基线 | OpenCode 2，[v2.7.0 服务实现](https://github.com/anomalyco/opencode/blob/v2.7.0/packages/cli/src/acp/service.ts)，ACP protocolVersion 1 |
| 相关文件 | [安装与编译](../README.md) · [问题、措施与实测边界](issues.md) |

本文按 [b1adad9](https://github.com/liusj2000/jetbrains-acp/commit/b1adad95bdd40715f7e6d7586288ff7459ae4743) 核对。插件版本带有打包后缀，ACP 的 clientInfo.version 为 0.4.4，protocolVersion 为 1，目标程序为 OpenCode 2.x。这四个版本字段各有含义。IDEA 的 Java 版本与项目所配置的 SDK 也应分别记录。[本次实测](test-results.md) 按模拟对端、真实 CLI、平台组件、完整 IDE 和目标机器分层列出。

## 1. 设计目标与取舍

使开发者留在现有 IDEA 内完成 OpenCode 2 会话。Windows 7 上只需插件与 Agent 的标准输入输出管道。模型地址、API 密钥、授权和工具策略由 OpenCode 维护。插件不托管模型，不需要开启本机 HTTP 监听端口。

原版依赖 Java 21、Kotlin 协程和新版 IntelliJ 平台。分支采用独立 Java 源集，保留原 Kotlin 代码以便比对和后续移植。两套产物使用同一份 Java 源码和插件 ID，各自限制 IDEA 构建号。这样可以在编译时发现对应 SDK 的接口变化，并阻止 213 误装 Java 17 包。

| 产物 | SDK | Java 目标 | class 主版本 | plugin.xml 的 since / until |
| --- | --- | --- | --- | --- |
| jdk11 | IDEA 2021.3 | 11 | 55 | 213 / 213.* |
| jdk17 | IDEA 2023.3 | 17 | 61 | 233 / 233.* |

本分支只支持本地 OpenCode 2.x。模型、模式及思考深度按服务端提供的选项切换。用户不需要在线注册表，不引入其他 Agent 预设。

## 2. 模块和边界

```mermaid
flowchart TD
    A["IDEA 工具窗口"] --> B["AgentPortWindowFactory"]
    B --> C["AgentPortPanel · Swing"]
    C --> D["AgentCommand · 解析和启动"]
    D --> E["OpenCode 2 子进程"]
    C <--> F["AcpClient · 会话与请求"]
    C --> I["ReviewDialog · 原生 Diff 编辑器"]
    I --> J["ReviewTransaction · 校验和写命令"]
    F <-->|"UTF-8 JSON-RPC"| E
    E --> G["OpenCode 配置的模型服务"]
    E --> H["工作目录和本地工具"]
```

| 模块 | 职责与约束 |
| --- | --- |
| [AgentPortWindowFactory](../src/legacy/java/com/agentport/jetbrains/AgentPortWindowFactory.java) | 工具窗口适配层。取得项目根目录和当前文件路径，通过 ContentManager.getFactory 创建内容，注册释放回调。 |
| [AgentPortPanel](../src/legacy/java/com/agentport/jetbrains/AgentPortPanel.java) | 显示中文界面、流式输出、工具标题与权限选项。用连接代号过滤已断开的旧回调。将成功连接的路径与可选的会话别名写到用户 Java Preferences。 |
| [AgentCommand](../src/legacy/java/com/agentport/jetbrains/AgentCommand.java) | 解析绝对路径和 PATH，将当前项目设为工作目录，创建独立的标准输入、输出和错误管道。 |
| [AcpClient](../src/legacy/java/com/agentport/jetbrains/AcpClient.java) | 管理一个进程、一个活动会话和多个在途请求。通过请求 ID 匹配响应、通过会话 ID 过滤通知。 |
| [OpenCodeProbe](../src/legacy/java/com/agentport/jetbrains/OpenCodeProbe.java) | 使用相同的启动器和协议实现，只建立会话并报告 Agent 和模型数量。无需打开 IDE，依赖 IDEA lib 中的 Gson。 |
| [AttachmentBar](../src/legacy/java/com/agentport/jetbrains/AttachmentBar.java) 和 [Attachment](../src/legacy/java/com/agentport/jetbrains/Attachment.java) | 选择、粘贴、缩略图和内容快照。最多 8 项，每项不超过 8 MiB，文本不超过 512 KiB，合计不超过 12 MiB。 |
| [ProtocolCheck](../src/legacyTest/java/com/agentport/jetbrains/ProtocolCheck.java) | 在独立 JVM 中模拟协议对端，通过真实进程管道验证通信。测试类不进入插件发行包。 |

## 3. 连接和会话流程

```mermaid
sequenceDiagram
    participant UI as IDEA 面板
    participant C as AcpClient
    participant O as OpenCode 2
    UI->>O: 在项目根目录启动 exe acp
    UI->>C: 绑定进程管道
    C->>O: initialize
    O-->>C: protocolVersion、agentInfo
    C->>O: session/new
    O-->>C: sessionId、configOptions
    C-->>UI: 允许发送和选择模型
    UI->>C: 用户输入
    C->>O: session/prompt
    loop 流式输出
        O-->>C: session/update
        C-->>UI: 增量显示
    end
    opt Agent 请求授权
        O->>C: session/request_permission
        C->>UI: 展示选项
        UI-->>C: 选中或取消
        C-->>O: 对原请求 ID 返回 outcome
    end
    opt 用户停止
        C->>O: session/cancel 通知
    end
    O-->>C: 对 prompt 返回 stopReason
    C-->>UI: 恢复输入
```

每条消息占一行，使用 UTF-8，文本内部的换行由 JSON 编码。协议和进程诊断分别从 stdout 与 stderr 读取。以下示例省略换行符，ID 仅用于说明。

```json
{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":1,"clientCapabilities":{},"clientInfo":{"name":"AgentPort","version":"0.4.4"}}}
```

```json
{"jsonrpc":"2.0","id":2,"method":"session/new","params":{"cwd":"D:\\work\\radio","mcpServers":[]}}
```

```json
{"jsonrpc":"2.0","id":3,"method":"session/prompt","params":{"sessionId":"s1","prompt":[{"type":"text","text":"请解释当前文件"}]}}
```

| 消息 | 处理规则 |
| --- | --- |
| initialize | 要求协议版本 1。如果 agentInfo 明确报告 OpenCode 1.x，则终止并提示选择 2.x。没有有效版本信息时，用户仍需用 --version 核实。 |
| session/new | 项目根目录必须有效，返回非空 sessionId 后进入就绪状态。项目路径缺失时拒绝在用户主目录启动。 |
| session/list、session/load | 列表按标准化 cwd 过滤，使用游标翻页。load 发出前先切换通知目标，失败恢复先前 ID。历史工具事件只回放，不能直接作为新变更保存。 |
| session/fork、session/delete | 分叉获得新 ID 后再 load。客户端禁止删除当前会话，面板二次确认其他会话的删除。 |
| session/prompt | 先提交文本块，再提交已选择的附件。服务端返回 end_turn 后才记录成功使用的图片或嵌入上下文能力。这不能证明模型理解了内容。 |
| session/update | 处理 agent_message_chunk、agent_thought_chunk、tool_call、tool_call_update 和 config_option_update。未知通知忽略。 |
| session/request_permission | 保留原始请求 ID 和 optionId，默认取消，关闭窗口也取消。未知会话不会获准。未实现的方法返回 -32601。 |
| session/set_config_option | 根据 [OpenCode 模型选项](https://github.com/anomalyco/opencode/blob/v2.7.0/packages/cli/src/acp/config-option.ts) 发送 configId 和 value。兼容旧 models 字段及 session/set_model。 |
| session/cancel | 不带 ID。停止按钮等待原 prompt 结束。对端一直无响应时可断开，再创建新会话。 |

## 4. 线程、超时和资源

- Swing 事件线程更新控件并处理差异审查，确认时还会同步校验目标和保存文档。进程创建在后台进行。stdout 读取、stderr 排空和串行写入各用独立线程，避免写入交错或错误管道阻塞。权限对话框还需要 IDEA 允许写入的上下文。在生产环境，窗口工厂传入调度器，使用 Application.invokeLater 与 ModalityState.NON_MODAL。普通流式输出仍走 Swing 事件线程。独立面板测试的默认构造方法使用 Swing 调度。
- 面板构造客户端时为除 session/prompt 外的请求设置 45 秒超时。模型推理没有固定的总时限。检查程序最多等待两次握手共 95 秒。启动失败、解析异常、对端关闭管道时解除挂起的请求。
- 同一面板一次只发送一个 prompt。清屏只清本地文本。断开和项目释放时结束进程及可识别的后代进程，并忽略旧连接返回的数据。进程树清理依赖运行时和操作系统支持，批处理启动的后代需实机检查。
- 插件只保留最近 2048 个 stderr 字符供诊断。聊天记录保存在面板内存，长会话可用清屏减少显示开销。关闭后 OpenCode 自身的会话持久化由其配置决定。

## 5. Windows 7 与权限设计

1. 优先指定已经启用 VxKex 的真正 EXE，参数列表只有路径和 acp。无需 ConPTY、交互式 TUI、PowerShell 或 WebView2。离线打包脚本会用 Windows PowerShell 处理 XML，插件启动不调用它。
2. 未指定时仅从绝对 PATH 项解析候选程序。没有自动添加项目路径。批处理包装器使用 SystemRoot 下的 cmd.exe /d /v:off /c，限制特殊字符，不拼接模型输出或提示词。安装位置含括号等字符时建议直接指定 EXE。
3. 不把插件授权视作系统沙箱。客户端未声明 fs 或 terminal 能力，OpenCode 可在其自身策略允许范围内执行本地工具。未保存编辑器内容不会自动注入，勾选文件上下文时仅附带路径。应在可信项目中运行。
4. VxKex 安装和 EXE 兼容设置由使用者控制。本分支不改注册表中的 VxKex 配置，也不替换模型设置。安装包校验方式见 README。

## 6. 构建和验收门槛

正式构建用目标 IDEA 的 lib 编译，Gradle 参数为 -PtargetJava=11 或 17，离线入口为 build-local.cmd。检查 ZIP 顶层 AgentPort/lib、JAR 中的 META-INF/plugin.xml、图标、工厂类和所有 class 主版本。不得把 IntelliJ 编译接口、测试夹具或另一份 Gson 打进主包。

实机验收要分别记录操作系统、VxKex 完整构建号、IDE Build、IDE Runtime、OpenCode --version 和可执行文件路径。依次运行握手检查、打开工具窗口、发送中文、切换模型、拒绝一次权限、取消长任务、再次发送、关闭项目检查残留。各项证据和风险见 [问题记录](issues.md)。

## 7. 差异编辑与撤销

实现对应 [OpenCode 权限和完成差异](https://github.com/anomalyco/opencode/blob/v2.7.0/packages/cli/src/acp/permission.ts)。ACP 的权限响应表达对工具调用的选择，无法携带用户改写后的补丁。因此区分完整授权和 IDE 接管。

```mermaid
flowchart TD
    A["带 diff 的权限请求"] --> B["只读原文和可编辑草稿"]
    B --> C{"审查结果"}
    C -->|"整次放行"| D["allow_once，由 OpenCode 执行"]
    C -->|"拒绝或关闭"| E["reject_once 或 cancelled"]
    C -->|"采用部分或手改"| F["确认路径，二次核对基线"]
    F -->|"冲突"| B
    F -->|"通过"| G["IDEA 写命令并保存"]
    G --> H["拒绝原始工具调用，防止重放"]
    D --> I["收到完成差异后进入变更列表"]
    I --> J["按已执行后的内容重新校验"]
    J --> K["通过 IDEA 还原选段或手改"]
```

### 接口与数据流

- [ReviewChange](../src/legacy/java/com/agentport/jetbrains/ReviewChange.java) 提取 toolCall.content 或状态为 completed 的 tool_call.content、tool_call_update.content 中的 diff。解析 path、oldText 和 newText。缺少原文按新增预览处理，结果为空可能代表删除，均禁止插件自行创建或删除。单个快照限制为前后合计 1,048,576 个 UTF-16 单元，单次请求最多 64 个且合计不超过 4,194,304 单元。超限记录跳过并禁用整次授权。
- [LineEdits](../src/legacy/java/com/agentport/jetbrains/LineEdits.java) 按保留换行符的行计算最长公共子序列。相邻修改合为一个块，块使用原文偏移，勾选状态由 BitSet 保存。去除公共前后缀后，比较区域超过一百万个单元时退化成一个可手改的大块。总换行数超过四万也使用整篇草稿。
- [ReviewDialog](../src/legacy/java/com/agentport/jetbrains/ReviewDialog.java) 使用 IDEA DialogWrapper、DiffManager.createRequestPanel 和 DiffContentFactory.createEditable。右侧是临时 Document，确认前不会绑定真实文件。原文只读。可切换文件、核对完整工具请求、定位原文行。手工编辑后重新按原始分段生成会提示，防止静默丢失草稿。
- 事前使用 oldText 作为基线，事后使用 newText。IDEA 写入要求文件位于项目内，禁止 .git、符号链接、网络路径和数据流。比较原编码解码后的磁盘文本与 Document，处理 BOM 及换行。文件脏、只读、过大、无法保存为原编码或内容变化时阻止写入。
- [ReviewTransaction](../src/legacy/java/com/agentport/jetbrains/ReviewTransaction.java) 在同一 WriteCommandAction 中先校验全部目标，再批量改动。替换中断时尽量恢复刚改的文档。保存由 FileDocumentManager 逐个执行，磁盘保存失败需检查未保存的编辑器，不能保证多文件磁盘事务。IDE 写操作进入撤销栈。回滚只尝试恢复仍等于本批次替换结果的文档，避免覆盖其他新修改。
- 确认后若由 IDEA 写入，向 ACP 返回 reject_once，选项缺失时取消。OpenCode 2.4.2 和 2.7.0 实测会在拒绝编辑时返回 cancelled。拒绝工具调用不意味着 IDEA 的写入也回滚。只有原样采用才允许让 Agent 自己执行。没有可解析差异且没有被跳过的 diff 时使用普通权限窗口，列出对端提供的选项。结构化审查只提供单次允许或拒绝，不把这一限制外推到普通权限窗口。
- 面板串行处理权限请求。完成的差异最多保留 16 个，清屏后清除。调用窗口失效时不再批准请求。操作系统或其他进程在最后一次检查后仍可能写入同一个文件，本设计不提供跨进程锁。

[测试用例与结果](test-results.md) 覆盖协议、文件保护、模型切换、取消、真实 CLI、Swing 事件以及 IDEA 平台。

## 0.4.2 功能设计与参考范围

参考 [ACP Patchbay 功能说明](https://github.com/solutionsunity/acp-patchbay#what-patchbay-adds)。本版使用原生 Swing 和 IntelliJ 平台。配置及凭据沿用当前本地 OpenCode 2。下表同时列出差异。

| 场景 | 本版实现 | 范围 |
| --- | --- | --- |
| 会话历史 | 调用 session/list，按项目路径过滤，保留 nextCursor。新建、回放、分叉、删除非当前记录。别名按会话 ID 生成本机键 | 不另存对话，别名不同步到其他机器。原始会话由 OpenCode 保存 |
| 并行工作 | 每个 IDEA 标签独立进程、事件监听器、队列及审查状态。关闭标签释放进程。状态在标签显示 | 同一标签串行，可排队一条文本。没有系统通知、提示音、独立弹窗或跨 Agent 编排 |
| 配置与能力 | 解析 configOptions，包括分组值，按 configId 提交。切换或恢复后整组更新。连接能力区分已声明与已完成请求 | 不推测模型能否看图或实际消耗的思考量。仅在返回统计时展示 Token |
| 编辑器上下文 | 可手动插入选区、已打开的文件路径、@ 路径、服务端命令。显示计划、工具及完成差异。权限和原生审查沿用原设计 | 未做全项目 @ 自动补全、诊断采集、MCP 服务器管理或终端托管。MCP 配置交给 OpenCode |
| 附件 | AttachmentBar 在事件线程接收粘贴或文件选择，后台读取并编码一批不可变快照。整批校验成功才加入草稿 | 发送时附上内容。图片使用 ACP image，文本与 PDF 用 resource.text 或 resource.blob。历史回放用占位符表示非文本块 |

### 请求顺序和隔离

1. session/load 回复前即可收到回放通知。客户端先设置目标 ID，界面把文本写到独立缓冲。成功后替换历史并清空旧差异。失败时恢复旧 ID 和命令表。历史工具事件不会变成可写的差异。分叉完成后主动 load 新 ID。
2. 切换期间禁止提交。正在回复时，排队动作锁定文本并记录当时的路径。仅在 end_turn 后继续。断开使先前代号的回调失效，撤回排队、取消和错误均不自动继续。删除记录需要二次确认。
3. 附件使用 attachment:///文件名 表示，避免在资源 URI 携带父目录。当前文件路径复选框独立生效。按文件数量、字节数、解码前图片宽高及像素数限制资源。JVM 解码器支持范围依运行时变化。外部模型可能拒收不支持的媒体，连接能力只代表 ACP 请求成功。

## 0.4.3 桌面快捷键与验证设计

IDEA 按键分派早于 Swing 的组件键位映射。在聊天输入框上注册局部 DumbAwareAction 和 Ctrl+V 快捷键，沿用输入框的粘贴分流，不修改 IDE 全局键位。测试通过系统剪贴板放入图片，实际聚焦输入框后使用 Robot 发送组合键，检查缩略图与下游请求。

[Windows 桌面用例](windows-desktop-0.4.3.md)借助独立的测试插件观察 IDEA 工具窗口和原生差异编辑器。它安装在一次性配置目录中，未打入发布包。普通矩阵通过本地服务核验真实 CLI 发出的请求。带 `[desktop]` 的 2021 分支发布提交及手动触发的主工作流在两台 Windows 运行器上分别安装对应的候选 ZIP，使用合成图片、临时项目和免费模型验证读图与修改。0.4.4 起，同一发布流程另在 Linux 验证这两份安装包。

测试在用户界面执行两条审查路径。拒绝时要求磁盘内容不变。批准时先核对唯一目标文件与差异编辑器全文，再由 IDEA 写入并拒绝原始工具请求，防止第二次写入。测试驱动在 IDE 退出后重新比对源码，只编译与预期变更一致的样例。自动确认仅存在于隔离的测试驱动，正常安装仍由用户决定。

### 双版本桌面运行方式

[run.py](../scripts/desktop/run.py) 根据 javac 主版本选择已固定 SHA-256 的 Community ZIP。213 的 product-info.json 未列出启动 JAR 和额外 JVM 参数，运行器使用发行版 lib 目录、Idea 前缀与独立配置路径。233 延用发行版启动元数据。[Scenario.java](../scripts/desktop/Scenario.java) 在 IDE 进程内读取 ApplicationInfo 和 Runtime.version，实际 IC 构建号与运行时主版本必须同时匹配。

[主工作流](../.github/workflows/build.yml) 在 2021 分支手动运行或推送最后一次提交带 `[desktop]` 时启动四个桌面任务。两份 ZIP 经 Linux 构建并完成初次联测后分发到对应版本的 Linux 和 Windows。Windows 还会先做一次真实 CLI 联测。发布任务仅消费同轮产物，检查分支头和现有标签。常规推送只回归，PR 不发布。独立 Windows 开发工作流运行源码构建的 Java 11 桌面，独立 Linux 工作流下载已发布的 ZIP。两者都不能代替发布前的四次候选包桌面验收。

## 0.4.4 权限窗口与桌面回归

[AgentPortPanel](../src/legacy/java/com/agentport/jetbrains/AgentPortPanel.java) 从读取线程收到权限请求后，将界面操作交给 [AgentPortWindowFactory](../src/legacy/java/com/agentport/jetbrains/AgentPortWindowFactory.java) 提供的调度器。项目释放后不再打开窗口。回调开始时核对连接代号和客户端是否仍可用，再将任务放入串行审查队列。其他模态窗口未关闭时可能延后显示。对话框打开后仍需核对连接状态，确认后重新校验全部目标，任何一项授权都不会因改用 IDEA 调度而自动批准。

在 Linux 的 Xvfb 与 Openbox 桌面中，两套 IDE 使用各自发行版的 JBR。Windows 与 Linux 共用场景驱动。还原和采用差异段时用 Robot 点击，等待右侧草稿内容与原文、预期结果分别一致，再次检查磁盘。写入后用 IDE UndoManager 撤销、重做并保存，最后用独立 JDK 复编。驱动要求 idea.log 存在，并检查是否出现 `Write-unsafe context!`。详情见[用例和实测限制](desktop-0.4.4.md)。
