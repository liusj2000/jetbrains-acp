# 0.4.2-legacy.1 的本地补充测试

2027-01-01 · Linux x64 · [结果摘要](results.txt)。E 组在 GitHub Actions 同期执行，未计入每组 53 项的统计。此目录中的 Java 文件只用于复现，不属于插件源集。

- E01 在真实 IDEA 平台测试夹具中打开 Radio.txt，选中 timeout，检查工具窗口获取的选区和已打开文件列表。
- E02 以 ToolWindow 代理连接 IDEA ContentManager，创建第二个标签，检查焦点、历史和附件隔离，再关闭标签。此用例使用不存在的 EXE 路径，仅检查 UI 生命周期。
- E03 同一临时项目内两个面板分别连接真实 OpenCode，A 的长回复未结束时 B 收到中文回复，两个历史互不串入。
- E04 停止 A 后 B 能接续上一轮上下文，未被 A 的停止打断。

IDEA 2021.3 使用 JDK 11，2023.3 使用 JDK 17。两次平台测试均执行 I01、I02、E01、E02、I03，JUnit 正常结束。普通 JDK 17 下日志存在非致命字体扩展方法与本地库警告。E03 和 E04 覆盖每个 JDK × 两版 CLI，模型服务仍在回环地址模拟。不涵盖两个 Agent 同时写入同一文件的冲突处理。

## 复现

从对应版本干净检出，在仓库根目录操作。先按主文档构建，保留对应 SDK、构建输出、CLI。设置 JAVA_HOME、SDK（完整解压目录）、V（11 或 17）和 OC（OpenCode 2 可执行文件路径）。将两段测试分别对相应版本重跑。以下命令仅在临时目录调整测试入口。

```bash
set -eu
extra=docs/test-logs/legacy421-extra
work=$(mktemp -d)
sed "s|src/platformTest/java/com/agentport/jetbrains/PlatformCheck.java|$extra/PlatformCheck.java|" scripts/test_platform.sh > "$work/platform.sh"
bash "$work/platform.sh" "$V" "$SDK"
cp="$work:build/jdk$V/libs/*:build/jdk$V/classes/java/test:$SDK/lib/*"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -proc:none -cp "$cp" -d "$work" "$extra/ParallelAcp.java"
sed 's/"FeatureAcp"/"ParallelAcp"/' scripts/test_opencode.py > "$work/parallel.py"
python3 "$work/parallel.py" "$JAVA_HOME/bin/java" "$OC" "$cp" features
```
