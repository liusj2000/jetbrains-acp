# Windows 实测 · 两版 IDEA Community 上经 ACP 改写 Radio.java

[受测版本 0.4.3-legacy.2](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.3-legacy.2) · [2027-01-01 发布工作流](https://github.com/liusj2000/jetbrains-acp/actions/runs/53069055002) · [测试分层和哈希](test-results.md)

两台 Windows Server 2025 托管虚拟机各自启动完整 IDEA 和 OpenCode 2.7.0。原工程超时值为 1000 ms。先在独立目录用 3000 ms 作为回归基准运行，确认在 elapsed=1000 提前超时。再由测试驱动生成一张随机的四位数图片，模拟从设备画面读取新参数。未向外部模型发送真实项目数据。

| 组合 | IDE 进程的实际版本 | 独立编译器 | 识别和保存 | 复编后输入值，单位 ms |
| --- | --- | --- | --- | --- |
| [2021.3](test-logs/legacy432/windows-jdk11.txt) | IC-213.5744.223，JBR 11.0.13+7-b1751.19 | javac 11.0.33.1 | 1000 → 5697 | 0、1000、5696 未超时，5697、5698 超时 |
| [2023.3](test-logs/legacy432/windows-jdk17.txt) | IC-233.11799.241，JBR 17.0.9+7-b1087.7 | javac 17.0.21.1 | 1000 → 8814 | 0、1000、8813 未超时，8814、8815 超时 |

开发阶段的 [Java 11 源码构建](test-logs/legacy432/dev-jdk11.txt) 首次识别 6214，5 项均通过。表中两行为另外两次独立的候选 ZIP 测试。两个发布 ZIP 都完成了下列用例。

| 用例 | 操作与判据 | 213 | 233 |
| --- | --- | --- | --- |
| W01–02 | 复现旧值提前超时，打开项目、AgentPort 和真实 CLI，使用系统剪贴板与 Robot 组合键粘贴 | 通过 | 通过 |
| W03–04 | 多选 PNG、Java、中文日志和 PDF，检查总数 5 和两张缩略图。移除多余截图，接收端核对唯一 PNG、PDF 字节以及源码与日志标记 | 通过 | 通过 |
| W05–06 | 本地命名 Radio-QA，分叉，新建空白会话，切回并恢复。只删除分叉，重启 OpenCode 后核对原会话、历史及别名 | 通过 | 通过 |
| W07 | A 保持流式输出时 B 回答中文，停止 A 后 B 可以按自己的上下文追问 | 通过 | 通过 |
| W08 | 通过插件粘贴随机图片，提示词不含答案。MiMo V2.6 Flash Free 首次即精确返回四位数 | 通过 | 通过 |
| W09 | 本地服务触发 edit 请求，打开真实差异窗口，拒绝后原文件内容不变 | 通过 | 通过 |
| W10–11 | 在新会话将实际读数交给 DeepSeek V4.1 Flash Free，要求用 edit 更改一行。核对唯一文件、草稿全文、批准前磁盘原文。点击 IDEA 写入并拒绝原请求，再次确认，核对保存文本 | 通过 | 通过 |
| W12 | IDE 退出后按文本全文比对，拒绝编译非预期修改。用独立 JDK 复编并执行上表 5 个断言 | 5/5 | 5/5 |

## 可追溯证据

- 213 · [事件](test-logs/legacy432/jdk11/events.txt) · [修改前](test-logs/legacy432/jdk11/before.java.txt) · [修改后](test-logs/legacy432/jdk11/after.java.txt) · [任务日志](https://github.com/liusj2000/jetbrains-acp/actions/runs/53069055002/job/164332664200)
- 233 · [事件](test-logs/legacy432/jdk17/events.txt) · [修改前](test-logs/legacy432/jdk17/before.java.txt) · [修改后](test-logs/legacy432/jdk17/after.java.txt) · [任务日志](https://github.com/liusj2000/jetbrains-acp/actions/runs/53069055002/job/164332664218)
- 截图位于同轮 Actions 的 idea-release-desktop-jdk11 和 idea-release-desktop-jdk17，工作流设置保留 14 天。长期记录采用上方文本和日志。测试脚本以 [12ce639](https://github.com/liusj2000/jetbrains-acp/tree/12ce639ae6455079765fbec2b5a12c663e7ff9e0/scripts/desktop) 为准。

除读图和最终代码编辑请求外，附件、历史对话、并行和拒绝路径使用本地确定性服务。文件选择和按钮通过 Swing 控件与事件线程操作。只验证 PDF 送达，没有评价在线 PDF 理解能力。编译由独立 JDK 执行。Windows 桌面未操作 Ctrl+Z，也未测试 Win7 或 VxKex NEXT。
