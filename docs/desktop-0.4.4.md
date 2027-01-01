# AgentPort 0.4.4-legacy.1 · 四个 IDEA 桌面实测

[受测源码](https://github.com/liusj2000/jetbrains-acp/tree/b1adad95bdd40715f7e6d7586288ff7459ae4743/scripts/desktop) · [工作流](https://github.com/liusj2000/jetbrains-acp/actions/runs/53071443522) · [发布校验与其他测试](test-results.md) · [修复前的失败记录](test-logs/legacy441/linux-before-fix.txt)

## 场景与结果

模拟电台在等待确认时提前超时。测试创建临时工程，Radio.java 的初始阈值为 1000 毫秒。先以 3000 毫秒为参考值复现旧代码在 1000 毫秒处断言失败。随后生成带有随机新参数的合成图片。通过插件让视觉模型只返回图片中的四位数，提示词没有提供答案。驱动核对结果后，把识别值发给新会话的编码模型，明确要求只修改该常量。

Windows Server 2025 和 Ubuntu 24.04 均由 GitHub 托管。Linux 使用 Xvfb 和 Openbox 提供 1440×1000 的图形桌面，启动 Linux 版 IDEA 以及发行版自带的 Java。Windows 使用托管的 1024×768 桌面。下表的 JBR 来自运行中的 IDE 进程，javac 来自独立编译器。

| 运行任务 | IDEA 与 JBR | javac | 截图读数与保存结果 | 未超时的输入 | 已超时的输入 |
| --- | --- | --- | --- | --- | --- |
| [Ubuntu 2021.3](https://github.com/liusj2000/jetbrains-acp/actions/runs/53071443522/job/164340385320) | IC-213.5744.223 Java 11.0.13+7-b1751.19  | 11.0.33.1 | 1000 → 5478 | 0、1000、5477 | 5478、5479 |
| [Ubuntu 2023.3](https://github.com/liusj2000/jetbrains-acp/actions/runs/53071443522/job/164340385258) | IC-233.11799.241 Java 17.0.9+7-b1087.7  | 17.0.21.1 | 1000 → 7340 | 0、1000、7339 | 7340、7341 |
| [Windows 2021.3](https://github.com/liusj2000/jetbrains-acp/actions/runs/53071443522/job/164340385259) | IC-213.5744.223 Java 11.0.13+7-b1751.19  | 11.0.33.1 | 1000 → 8645 | 0、1000、8644 | 8645、8646 |
| [Windows 2023.3](https://github.com/liusj2000/jetbrains-acp/actions/runs/53071443522/job/164340385302) | IC-233.11799.241 Java 17.0.9+7-b1087.7  | 17.0.21.1 | 1000 → 7754 | 0、1000、7753 | 7754、7755 |

值均为毫秒。每行各 5 项。用例 W12 校验文本全文，统一换行后仅允许修改 TIMEOUT_MS，随后在独立目录用 javac -proc:none 编译，并用 java 执行检查器。未配置 IDEA 工程 SDK，未使用 Build 菜单。

## 用例与判据

| 编号 | 关键操作与判据 | 证据层次 |
| --- | --- | --- |
| W01–02 | 复现原错。校验 IC 构建号和实际 JVM 主版本，打开 Radio.java，显示 AgentPort，连接实际 OpenCode 2.7.0。用系统剪贴板放入合成图，聚焦输入框并发送 Ctrl+V | IDE 窗口、进程和 Robot |
| W03–04 | 多选 PNG、Java 源码、中文日志和 PDF，加上截图为 5 项且有 2 张预览。移除一张，核对唯一 PNG 与 PDF 的内容以及源码和日志标记，发送后队列清空 | 真实 CLI 和可检查请求的本机接收端 |
| W05–06 | 设置本机别名，分叉后检查回放，新建空白会话并切回，只删临时分叉，重启 CLI 恢复原会话和别名 | 真实会话和测试应答 |
| W07 | A 长时间回复时 B 收到中文，停止 A 后 B 追问仍保持独立历史 | 两个标签与本机服务 |
| E01 | 切到 Plan，再切回 Build。选择 lab/second 与 High，检查服务端收到 second 和 high。新建并切回会话，核对选项恢复 | 模型配置经过真实 ACP，未衡量推理质量 |
| E02 | 生成中排队，检查锁定会话切换和后续请求顺序。第二次排队并撤回，确认未发送且保留文本 | 面板和本机服务 |
| W08 | 新会话粘贴随机图片，要求返回四位数，逐字符比对 | 在线视觉模型，实际模型名见各任务 |
| W09 | 触发一次可重复的 edit 请求，在原生差异窗口拒绝，检查文件仍为 1000 | 本机服务指定工具调用，真实 CLI 请求授权 |
| W10–11 | 在线编码模型通过 OpenCode 请求 edit，只接受单个 Radio.java 和精确草稿。原生鼠标点击“还原此段”和“采用此段”，每步核对右侧。预览时磁盘仍未改变。点击“IDEA 写入并拒绝原请求”后检查确认框含正确文件，再二次确认 | 真实 IDEA 差异编辑器与实际文件 |
| E03、W12 | 保存后调用 UndoManager 恢复原文，再重做新值并保存。核对 idea.log 无 Write-unsafe context!，随后复编和运行 5 个边界值 | 真实 IDE 撤销管理器、日志和外部 JDK |

## 证据索引

- Ubuntu 2021.3 · [事件](test-logs/legacy441/linux-jdk11/events.txt) · [原始源码](test-logs/legacy441/linux-jdk11/before.java.txt) · [保存结果](test-logs/legacy441/linux-jdk11/after.java.txt) · [日志摘要](test-logs/legacy441/linux-desktop-jdk11.txt) · opencode/mimo-v2.6-flash-free / opencode/deepseek-v4.1-flash-free
- Ubuntu 2023.3 · [事件](test-logs/legacy441/linux-jdk17/events.txt) · [原始源码](test-logs/legacy441/linux-jdk17/before.java.txt) · [保存结果](test-logs/legacy441/linux-jdk17/after.java.txt) · [日志摘要](test-logs/legacy441/linux-desktop-jdk17.txt) · opencode/mimo-v2.6-flash-free / opencode/deepseek-v4.1-flash-free
- Windows 2021.3 · [事件](test-logs/legacy441/jdk11/events.txt) · [原始源码](test-logs/legacy441/jdk11/before.java.txt) · [保存结果](test-logs/legacy441/jdk11/after.java.txt) · [日志摘要](test-logs/legacy441/windows-jdk11.txt) · opencode/mimo-v2.6-flash-free / opencode/deepseek-v4.1-flash-free
- Windows 2023.3 · [事件](test-logs/legacy441/jdk17/events.txt) · [原始源码](test-logs/legacy441/jdk17/before.java.txt) · [保存结果](test-logs/legacy441/jdk17/after.java.txt) · [日志摘要](test-logs/legacy441/windows-jdk17.txt) · opencode/mimo-v2.6-flash-free / opencode/deepseek-v4.1-flash-free

## 限制

- 这是自动化桌面验证。组合键和差异段操作使用 Robot，文件选择、菜单和部分按钮由 Swing 事件线程驱动。撤销与重做通过 API 操作，没有测试物理键盘快捷键。
- 图片仅验证随机数字，未评估复杂图纸和多页 PDF 理解。附件接收端比对的是传输内容。在线服务仅接触合成任务。免费端点的可用性可能变化。
- 单个 Java 文件的整段还原、再次采用、写入、撤销和重做已测。任意手工改写、多文件同时落盘失败、所有桌面主题和操作路径未穷举。保护逻辑和内存回滚另见 D、G、M 组。Windows 7 与指定 VxKex NEXT 仍须[独立验收](win7-acceptance.md)。
- 桌面截图由同次 Actions 任务作为限时产物保留 14 天。仓库长期记录为事件文本、摘要和前后源码。用工作流运行号与发布 SHA-256 关联证据。
