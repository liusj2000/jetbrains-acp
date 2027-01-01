# AgentPort · OpenCode 2 ACP 兼容版

[下载 0.4.4-legacy.1](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.4-legacy.1) · [Windows 与 Linux 桌面实测](docs/desktop-0.4.4.md) · [设计说明](docs/design.md) · [问题与措施](docs/issues.md) · [测试用例与实测结果](docs/test-results.md)

本分支 `2021` 面向 Windows 7 SP1 x64 和 [VxKex NEXT 1.2.3.2463_20261227_2020](https://github.com/liusj2000/VxKex-NEXT/releases/tag/KexSetup_Release_1.2.3.2463_20261227_2020)。插件使用 IDEA 自带的 Swing 和 Gson，直接启动本地 OpenCode 2，以 UTF-8 通过标准输入、标准输出交换 ACP JSON-RPC 消息。无需 JetBrains AI 订阅、JCEF 或交互式控制台。

| IDEA 版本 | 平台构建号 | 编译目标 | 当前源代码构建文件名 |
| --- | --- | --- | --- |
| 2021.3.x | 213.* | Java 11，class 55 | AgentPort-IDEA-2021.3-jdk11-0.4.4-legacy.1.zip |
| 2023.3.x | 233.* | Java 17，class 61 | AgentPort-IDEA-2023.3-jdk17-0.4.4-legacy.1.zip |

两个包使用相同插件 ID。每套 IDEA 只安装对应的一个。插件运行使用 IDE 的运行时，编译时才需要完整 JDK。IDEA、其 JVM 和 OpenCode 需要事先能在该机器上启动。未在 Windows 7 实机上验证这两套组合。

**0.4.4-legacy.1 验证范围**　Ubuntu 24.04 和 Windows Server 2025 的两个 Community 版本均从截图识别参数，经 OpenCode 2.7.0 发起编辑，使用原生差异窗口写入，复编后各通过 5 个边界检查。真实 CLI 的批量联测使用本机模型替身，桌面读图与改码使用在线模型。目标环境另见 [Win7 实机验收单](docs/win7-acceptance.md)。

## 安装和连接

1. 在 Windows 7 上使用上述 VxKex NEXT 发行版。若需校验安装包，可在 CMD 执行以下命令，正确的 SHA-256 为 `FA93BBE1F736AC98A914EDD21C813B71D392D3983F431E9C0E7ED0D68D7524F2`。插件不安装或修改系统兼容层。
2. Windows 用 `where opencode2` 和 `where opencode` 找到程序。Linux 用 `command -v opencode2` 或 `command -v opencode` 确认可执行文件，使用其绝对路径。仅 Windows 7 需要给实际运行的 EXE 启用 VxKex。npm 的 CMD 包装器可能还会启动 Node 和原生程序。执行完整路径加 `--version` 核对 2.x，先完成模型和供应商配置。
3. 在 IDEA 的 **Settings → Plugins → ⚙ → Install Plugin from Disk** 选择对应 ZIP，重启后打开可信项目，选择 **View → Tool Windows → AgentPort**。
4. 点击 **…** 选择可执行文件，例如 `D:\Tools\OpenCode\opencode.exe`。只填写文件路径，插件自动附加 `acp`。留空时按 PATH 自动查找，优先查找 opencode2，然后查找 opencode。支持 EXE、CMD 和 BAT，使用 EXE 可减少中间进程。批处理路径包含 shell 特殊字符时请改用直接 EXE。
5. 点击 **连接**。成功后面板显示协商的 ACP 版本和服务端返回的程序信息，并记住路径。确认显示 OpenCode 2.x。若同时装了 1.x 和 2.x，建议明确指定 2.x 的文件。协议版本 1 与应用版本 2.x 含义不同。
6. 输入“只回复你好，不调用工具”，按 **Ctrl+Enter** 发送。Enter 换行。**停止** 通知 Agent 取消当前请求，**断开** 结束子进程，**清屏** 保留会话。可取消勾选附加文件路径。

```bat
certutil -hashfile KexSetup_Release_1.2.3.2463_20261227_2020.exe SHA256
```

## 会话和附件

- **新建** 开始空白对话。会话下拉框按当前项目列出 OpenCode 保存的历史，选择后回放并继续。**更多** 可刷新、加载更早的记录、分叉、设置本机别名、删除其他会话或查看连接能力。删除会影响 OpenCode 的记录，请确认两次并避开其他标签正在使用的会话。切换前先处理未发草稿。
- **更多 → 并行新标签** 在同一项目再启动一个独立 OpenCode 进程。不同标签可同时回复，避免同时改同一文件。工具窗口标签显示运行和待确认状态。回复过程中可输入下一条纯文本，点 **排队**，本轮正常结束后会自动发送。点击 **撤回排队** 可取消。停止或断开时保留待发文本。
- **模型 / 模式 / 思考深度** 直接使用 OpenCode 返回的列表，包括 Build、Plan 及模型实际提供的档位。未提供时显示不可用。若看不到期望的档位，请检查所选模型在 OpenCode 中的 [variants 配置](https://github.com/anomalyco/opencode/blob/v2.7.0/services/site/src/docs/content/models.mdx)。输入单个 `/` 或用 **插入** 选择命令。斜杠命令前不会自动加文件路径。
- **Ctrl+V** 在输入框粘贴截图或复制的文件。**附件…** 支持多选，显示缩略图或名称，点击 **移除** 可撤回。可以只发附件。**插入** 可引用编辑器选区、已打开文件的路径或指定文件路径。路径引用只添加文字，附件会发送内容。插件不会替你过滤文件内的密码等敏感信息。
- 每条最多 8 个附件，单个 8 MiB，合计 12 MiB，文本单个 512 KiB。支持 PNG、JPEG、GIF、可由运行时 ImageIO 转换的图片、PDF、UTF-8 或带 BOM 的 UTF-16 文本及源码。图片不超过 1600 万像素，单边最多 16384。目录、符号链接和未知二进制请先转换。请选支持相应输入的模型。附件会随对话交给 OpenCode，可能进入模型服务和会话历史。

## Windows 与 Linux 桌面验收

0.4.4 修复了 Linux IDEA 2023.3 在还原和重新采用差异段后可能无法确认保存的问题。权限审查改由 IDEA 在非模态状态下调度。发布时，两套 Linux 和两套 Windows 桌面都必须用相应候选包复现旧值、识别图片、验证差异和重新编译。

Ctrl+V 快捷键仅在 AgentPort 输入框中注册。在 2021 分支手动运行 AgentPort compatibility 或推送提交消息带有 `[desktop]` 标记时，Windows 和 Linux 的两版 IDE 会分别安装对应的候选 ZIP，执行桌面回归。若桌面回归失败，发布会跳过。桌面任务只在一次性托管机运行，使用合成项目和免费模型。请勿在真实项目上运行该测试驱动。

## 审查 OpenCode 的修改

希望编辑前弹出权限请求时，按 [OpenCode 2 的权限规则](https://github.com/anomalyco/opencode/blob/v2.7.0/services/site/src/docs/content/permissions.mdx) 在现有 opencode.jsonc 的 permissions 数组里合并下面一项。保留现有的限制规则，并注意最后一条匹配规则生效，不要覆盖本来要拒绝的路径。此配置针对 edit、write、patch 等编辑动作，无法拦截任意 shell 命令。

```json
{ "action": "edit", "resource": "*", "effect": "ask" }
```

- **写入前审查**　收到带 diff 的权限请求时，左侧是原文，右侧是可编辑草稿。可以按原文行号逐段采用、还原，也可以直接编辑右侧。切换文件会保留本窗口内的草稿。手工修改后若重新分段，将先要求确认。
- **原样允许 OpenCode 执行一次**　让 Agent 执行整次工具调用，包括未在预览中列出的行为。出现手工修改或未解析的差异时禁止原样放行。此操作不进入 IDEA 的撤销栈。
- **IDEA 写入并拒绝原请求**　只写入已浏览、通过校验且内容有变化的已存在文本文件。确认前会列出实际路径。插件拒绝原工具调用，因此 OpenCode 可能报告本轮取消。以编辑器和磁盘的结果为准，可以重新提问让 Agent 读取现状。在编辑器中按 Ctrl+Z 撤销 IDE 写入。
- **事后审查**　工具已经执行并提供完成差异时，点击“变更”检查最近 16 个快照。要撤回部分修改，先还原对应段，再选择“IDEA 应用审查结果”。关闭窗口不撤销已经发生的操作。清屏会清除这份变更列表。
- **边界**　新增、删除、清空提案仅预览，交给 OpenCode 整次执行或拒绝。缺少结构化 diff 时无法逐段审查。文件存在未保存编辑、基线冲突、只读或路径越界时，IDEA 拒绝写入。多文件保存不具备磁盘级原子性。

## 离线编译和实机检查

在仓库根目录运行。下面的路径均为示例。脚本使用本机的 JDK、Windows PowerShell 和 IDEA 安装目录下的 lib，不下载依赖。第三个参数可选，指定后会在打包完成后启动实际 OpenCode 2，执行初始化和新建会话，不提交提示词。请从可信目录运行。

```bat
set "JAVA_HOME=D:\Java\jdk-11"
build-local.cmd 11 "D:\JetBrains\IntelliJ IDEA 2021.3" "D:\Tools\OpenCode\opencode.exe"

set "JAVA_HOME=D:\Java\jdk-17"
build-local.cmd 17 "D:\JetBrains\IntelliJ IDEA 2023.3" "D:\Tools\OpenCode\opencode.exe"
```

离线脚本输出到 `build\`。如仅检查握手，将对应 ZIP 解压到临时目录，用对应的运行时执行以下命令，IDEA 安装目录的 lib 提供 Gson。期望看到 `ACP initialize + session/new OK, OpenCode 2.x` 和可选模型数量。测试将创建一个空会话，权限请求一律取消。若出现 No models are available，请先检查该 EXE 读取的 OpenCode 配置中是否有可用模型。探针不会向模型发请求，真实推理仍需用一次对话确认。

```bat
set "IDE=D:\JetBrains\IntelliJ IDEA 2023.3"
set "UNPACK=D:\Temp\AgentPort-test"
"%JAVA_HOME%\bin\java.exe" -cp "%UNPACK%\AgentPort\lib\*;%IDE%\lib\*" com.agentport.jetbrains.OpenCodeProbe "D:\Tools\OpenCode\opencode.exe"
```

## Gradle 构建

使用 JDK 17 可交叉编译两版，单独编译 Java 11 版也可用 JDK 11。首次构建默认下载对应 IDEA Community SDK 和测试依赖。可加 `-Pidea213Home=...` 或 `-Pidea233Home=...` 指向已有的 IDEA 安装目录。ZIP 在 `build/jdk11/distributions` 或 `build/jdk17/distributions`。

```bat
gradlew.bat buildPlugin -PtargetJava=11
gradlew.bat buildPlugin -PtargetJava=17
gradlew.bat probeOpenCode -PtargetJava=17 "-Popencode=D:\Tools\OpenCode\opencode.exe"
```

## GitHub Actions 自动预发布

[工作流](.github/workflows/build.yml) 在 2021 分支收到推送及指向该分支的 PR 时运行。第一次使用 Fork 时，请在 [Actions](https://github.com/liusj2000/jetbrains-acp/actions) 核对是否已启用。启用后需推送新提交才能触发。无需在仓库保存个人访问令牌。

仓库的 Workflow permissions 可保持默认只读。只有发布任务单独声明 `contents: write`。此流程不创建或审批 PR，无需为它开启该选项。外部贡献者的 PR 审批策略可以保留。若推送后未见任何任务，先以仓库所有者身份在 Actions 选项卡确认已启用此 Fork 的工作流，再检查 Actions → General 中是否允许使用官方 actions/* 组件。

- Windows 托管运行器分别使用 Temurin 11 和 17 编译并执行协议与 CMD 启动测试。随后下载同次 Linux 任务生成的候选 ZIP，加载包内 JAR，运行 [Windows 联测脚本](scripts/ci-windows.py)。每版需通过真实 Windows x64 OpenCode 2.4.2 和 2.7.0 各 18 项 ACP、8 项基础面板、27 项新增功能检查，模型端使用回环地址模拟。Windows 托管运行器不代表 Windows 7。
- Linux 分别用对应 SDK 和 JDK 构建，校验下载的 SDK 和两版 CLI。使用 ZIP 内的 JAR 测试 OpenCode 2.4.2、2.7.0，单独验证 IDEA 平台。每个 JDK 必须完整通过 37 项基础、3 项平台和两组各 53 项联测。[校验程序](scripts/verify-ci.py) 遇到缺项、跳过、版本错配或字节码不符会报错。
- 发布需在 2021 分支手动触发主工作流，或在推送的最后一次提交信息中包含 `[desktop]`。仅六个任务都成功且分支仍指向该提交时可发布。其他推送和 PR 仅测试。发布任务只取同一次运行中经过联测的两份 ZIP，生成 SHA256SUMS.txt，创建指向该提交的 GitHub Pre-release。已有版本标签会跳过，不覆盖旧包。只有发布任务拥有 contents: write。
- 升版时同步修改 build.gradle.kts、plugin.xml 和 build-local.cmd。测试记录以该次 Actions 日志为准。[各版本实测报告](docs/test-results.md) 记录本地测试与原校验值。工作流脚本见 [Linux 测试](scripts/ci-linux.sh) 和 [发布](scripts/publish-preview.sh)。

## 协议范围和验收

- 对照 OpenCode [v2.7.0 ACP 服务](https://github.com/anomalyco/opencode/blob/v2.7.0/packages/cli/src/acp/service.ts) 和 [配置选项](https://github.com/anomalyco/opencode/blob/v2.7.0/packages/cli/src/acp/config-option.ts)。支持 initialize、session/new、session/list、session/load、session/fork、session/delete、session/prompt、session/update、session/request_permission、session/cancel 和 session/set_config_option 模型、模式和思考深度选择。只支持 OpenCode 2.x。
- 新建会话使用当前项目的绝对路径。支持中文流式文本、工具标题和思考状态。确认权限时显示工具详情和原始选项，默认取消，关闭对话框也取消。未向代理声明 IDE 端的文件和终端能力。OpenCode 自身可按其权限策略直接操作磁盘、运行命令。仅在受信任的项目中运行，编辑前保存文件并做好版本管理。
- 兼容版代码位于 [src/legacy/java](src/legacy/java)，测试位于 [src/legacyTest/java](src/legacyTest/java)。保留上游 Kotlin 源码供后续移植，当前两个包聚焦本地 OpenCode 2，提供 IDEA 原生可编辑差异窗口，不包含在线注册表和其他代理预设。原版见 [main](https://github.com/liusj2000/jetbrains-acp/tree/main)。
- 自动测试使用独立 Java 子进程模拟 ACP，覆盖启动参数、含空格和中文的路径、双向 UTF-8、标准错误大量输出、模型配置、权限允许和取消、会话隔离、取消后再发、错误、超时、退出清理和 Swing 初始化。只有 Windows 运行测试时才实际执行 CMD 包装器。
- 实机验收建议分别在两版 IDEA 中验证一次握手、中文问答、模型切换、拒绝一次编辑、停止并再次发送。最后关闭项目确认没有残留的 OpenCode 进程。若握手失败，检查面板的启动路径、退出码和标准错误尾部，必要时查看 `%LOCALAPPDATA%\VxKex\Logs`。日志可能含本地路径或其他敏感信息，分享前请脱敏。
