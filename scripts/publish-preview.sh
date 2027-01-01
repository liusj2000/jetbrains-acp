#!/usr/bin/env bash
# Publish only the artifacts from this run, never an archive checked into the repo.
set -euo pipefail
repo=liusj2000/jetbrains-acp
[[ "$GITHUB_REPOSITORY" == "$repo" && "$GITHUB_REF" == refs/heads/2021 ]]
[[ "$GITHUB_EVENT_NAME" == push || "$GITHUB_EVENT_NAME" == workflow_dispatch ]]
[[ "$GITHUB_SHA" =~ ^[a-f0-9]{40}$ && "$(git rev-parse HEAD)" == "$GITHUB_SHA" ]]
version=$(python3 - <<'PY'
import re
import xml.etree.ElementTree as ET
version = ET.parse('src/main/resources/META-INF/plugin.xml').findtext('version')
if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+-legacy\.[0-9]+', version):
    raise SystemExit('Not a legacy preview version')
print(version)
PY
)
tag="v$version"
cd build/release
files=("AgentPort-IDEA-2021.3-jdk11-$version.zip" "AgentPort-IDEA-2023.3-jdk17-$version.zip")
for file in "${files[@]}"; do
  [[ -s "$file" && ! -L "$file" ]]
  unzip -tq "$file"
done
sha256sum "${files[@]}" > SHA256SUMS.txt
sha256sum -c SHA256SUMS.txt
latest=$(gh api "repos/$repo/branches/2021" --jq .commit.sha)
if [[ "$latest" != "$GITHUB_SHA" ]]; then
  echo "A newer commit superseded this run. Skipping publication."
  exit 0
fi
tags=$(gh api "repos/$repo/git/matching-refs/tags/$tag" --jq '.[].ref')
if grep -Fxq "refs/tags/$tag" <<< "$tags"; then
  echo "$tag already exists. No existing tag or asset was changed."
  exit 0
fi
url="https://github.com/$repo"
cat > notes.md <<EOF
适用于本地 OpenCode 2 ACP。IDEA 2021.3 选 jdk11，2023.3 选 jdk17。用 Install Plugin from Disk 安装 ZIP。

本次增加 IDEA 2021.3 社区版的 Windows 桌面验收，核对 IDE 实际 Java 版本。两个版本均验证 Ctrl+V 图片、文件、会话与并行标签，以及拒绝和确认差异写入。

安装包在 Windows 与 Linux 上用 OpenCode 2.4.2 和 2.7.0 联测。常规回归使用本地模拟响应。Windows 上分别启动 IDEA Community 2021.3（Java 11）、2023.3（Java 17） 和 OpenCode 2.7.0，用真实视觉模型识别随机截图参数，用免费编程模型修改临时 Radio.java，并通过 IDEA 差异窗口写入和独立编译测试。Windows 7 SP1 和 VxKex NEXT 仍需实机验收。

[安装说明]($url/blob/$GITHUB_SHA/README.md) · [本次构建与测试日志]($url/actions/runs/$GITHUB_RUN_ID) · [桌面用例]($url/blob/$GITHUB_SHA/scripts/desktop/Scenario.java) · [最新测试档案]($url/blob/2021/docs/test-results.md)
EOF
gh release create "$tag" "${files[@]}" SHA256SUMS.txt --repo "$repo" \
  --target "$GITHUB_SHA" --prerelease --latest=false --title "AgentPort $version" --notes-file notes.md
gh release view "$tag" --repo "$repo" --json url,isPrerelease,assets --jq '{url, isPrerelease, files: [.assets[].name]}'
