# Windows 桌面开发任务实测 · AgentPort 0.4.3-legacy.1

2027-01-01 · [候选提交](https://github.com/liusj2000/jetbrains-acp/commit/df7c80c6963ddb1c50a969ebb6838437eabe5562) · [Actions](https://github.com/liusj2000/jetbrains-acp/actions/runs/53067589714) · [预发布版](https://github.com/liusj2000/jetbrains-acp/releases/tag/v0.4.3-legacy.1)

## 任务与判据

模拟电台收到确认前就触发超时的缺陷。Radio.java 写死 1000 ms，要求按设备画面上的新值修改，保留原有“大于等于阈值即超时”的规则。画面是测试程序生成的四位数图片，未使用真实设备数据或个人代码。每次运行随机生成目标值，范围为 3200 至 8899。视觉模型的提示词不含答案。驱动核对四位数完全一致后，将识别值放入另一个会话的改码指令。编码模型只负责指定的单行修改。

IDEA Community 2023.3、OpenCode 2.7.0 在 GitHub 托管的 Windows 桌面运行。驱动使用 Windows 剪贴板、鼠标定位和 Robot 发送 Ctrl+V。其他操作通过 IDEA 和 Swing 的控件与事件线程执行，包含文件选择、下拉框、菜单、按钮和确认框。校验组合了屏幕截图、界面状态、模型请求与磁盘文件。IDEA 主程序、插件、ACP 和 OpenCode CLI 均实际运行。

| 编号 | 操作 | 通过判据 |
| --- | --- | --- |
| W01 | 在独立目录用 JDK 17 编译原版，先用 3000 ms 作基准 | 程序在 elapsed=1000 触发预期断言，排除编译错误等无关失败 |
| W02 | 打开临时 Radio 工程与 AgentPort，连接 OpenCode，Ctrl+V 粘贴合成截图 | 主窗口与插件可见，输入框有焦点，剪贴板图像加入附件 |
| W03 | 一次添加 trace.png、Radio.java、故障记录.txt、spec.pdf | 合计 5 个附件、2 张缩略图。移除最初的截图后剩 4 个 |
| W04 | 从插件发送附件到本地可核验的接收端 | 最后一条用户消息中恰有一张 PNG，PNG 与 PDF 的 Base64 均匹配，Java 和中文日志标记存在，发送后清空附件 |
| W05 | 本地命名 Radio-QA，分叉，创建空白会话，切回原会话 | 分叉 ID 改变且含前一轮记录，新会话不含旧回复，原会话恢复内容和别名 |
| W06 | 二次确认只删除测试分叉，断开并重连 OpenCode | 原会话、别名和记录仍在，已删分叉不再出现 |
| W07 | 打开并行标签，A 持续输出，B 发起问答，停止 A，继续 B | A 未结束时 B 收到中文回复，B 中没有 A 的等待标记或取消消息，B 追问能恢复自己的历史 |
| W08 | 新会话通过 Ctrl+V 粘贴随机图片并请求四位数字 | 只接受与测试值完全一致的四位数字。见下方真实模型和截图 |
| W09 | 本地测试服务发出 edit 调用，在 IDEA 差异窗口拒绝本次 | 询问前后文件一致，保留 1000 |
| W10 | 在新会话选择 DeepSeek，要求使用 edit 修改 Radio.java | 原生审查窗口出现，写入前仍为 1000，唯一目标为 Radio.java，预览全文与预期一致 |
| W11 | 选择“IDEA 写入并拒绝原请求”并二次确认 | 由 IDE 写入已审查内容，阻止工具再写一次。读取磁盘全文校验，按文本比较并统一换行 |
| W12 | 关闭测试 IDE，用独立 javac 和 java 重新编译运行 | 分别测试 0、1000、新值减一、新值、新值加一，预期为未超时、未超时、未超时、超时、超时 |

## 实测结果

**两次均通过 W01–W12**。在线读图使用 `opencode/mimo-v2.6-flash-free`，在线改码使用 `opencode/deepseek-v4.1-flash-free`。两轮均由 MiMo 首次给出正确答案，没有使用备用模型的识别结果。

| 运行 | 画面与回答 | Radio.java 变化 | 复编与运行 |
| --- | --- | --- | --- |
| [开发版源码构建](https://github.com/liusj2000/jetbrains-acp/actions/runs/53067291392) | 8704 → 8704 | [1000 → 8704](test-logs/legacy431/development-after.java.txt) | [5/5 通过](test-logs/legacy431/development-events.txt) |
| [发布 ZIP](https://github.com/liusj2000/jetbrains-acp/actions/runs/53067589714/job/164328025325) | 4892 → 4892 | [修改前](test-logs/legacy431/before.java.txt) → [修改后](test-logs/legacy431/after.java.txt) | [5/5 通过](test-logs/legacy431/windows-jdk17.txt) |

发布包在 Windows Server 2025 Datacenter 10.0.26100.34034、4 vCPU、15.99 GiB 内存、1024×768 桌面上运行。IDE 构建为 IC-233.11799.241，使用自带 JBR。用例 W12 的 0、1000、4891 ms 都未超时，4892、4893 ms 均超时。独立检查器使用外部 JDK 17。临时工程未配置 Project SDK，未使用 IDEA 的 Build 菜单。

```diff
-    static final int TIMEOUT_MS = 1000;
+    static final int TIMEOUT_MS = 4892;
```

### 桌面证据

[事件记录](test-logs/legacy431/events.txt) · [粘贴后](test-logs/legacy431/02-clipboard-1.png) · [多选附件](test-logs/legacy431/04-attachments.png) · [别名](test-logs/legacy431/05-alias.png) · [并行标签](test-logs/legacy431/06-parallel.png) · [拒绝前](test-logs/legacy431/08-reject.png)

下图为测试驱动生成的原始输入，随后是模型在插件内的回复。

![生成的随机图片](test-logs/legacy431/challenge.png)

![MiMo 识别结果](test-logs/legacy431/03-reply-1.png)

左侧是磁盘原文，右侧是 OpenCode 请求修改的内容。IDEA 显示一处差异。

![原生差异审查](test-logs/legacy431/09-approve.png)

保存截图中的“已取消”对应被拒绝的原始工具请求。IDEA 已经按审查结果保存，独立检查器随后读取了磁盘文件。

![保存后的编辑器](test-logs/legacy431/10-saved.png)

### 范围与复现

- 本地 `lab/replay` 接收端负责附件逐项核对、历史与并行对话、拒绝路径。真实 OpenCode 进程处理各次 ACP 请求。PDF 检查覆盖内容送达，未验证在线模型理解 PDF。视觉测试只覆盖合成图片上的四位数，未验证复杂电路图或多页材料。
- 测试驱动使用临时项目和独立 OpenCode 配置。仅允许读取，编辑必须询问，其他工具默认拒绝。未在 Windows 7 或 VxKex NEXT 环境实测，2021.3 没有运行这套完整桌面任务。
- [运行脚本](../scripts/desktop/run.py) 负责生成工程、安装插件和外部编译。[场景驱动](../scripts/desktop/Scenario.java) 负责界面操作与断言。[工作流](../.github/workflows/build.yml) 对带 `[desktop]` 的推送额外执行本场景。独立开发工作流此时跳过，桌面结果见主工作流 Windows JDK 17 步骤。免费服务可用性会变化，复跑应核对实际模型名称和识别结果。
- 详见[问题记录](issues.md)、[完整矩阵和校验值](test-results.md)。
