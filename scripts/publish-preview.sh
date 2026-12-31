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

新增截图粘贴、多文件附件、历史会话回放、分叉、并行标签、模型与思考深度选择、Build / Plan 模式、斜杠命令和文本排队。选择支持图片或 PDF 的模型后再发送对应附件。

两份 ZIP 均在 Windows 与 Linux 上通过真实 OpenCode 2.4.2 和 2.7.0 联测，每组 53 项，覆盖 ACP、Swing 面板、系统剪贴板和文件选择器。使用本地模拟模型响应。另通过 Windows 编译和 CMD 检查、Linux IDEA 无界面平台测试。Windows 7 SP1、VxKex NEXT 1.2.3.2463_20261227_2020 和真实模型仍需实机验收。

[安装说明]($url/blob/$GITHUB_SHA/README.md) · [本次构建与测试日志]($url/actions/runs/$GITHUB_RUN_ID) · [测试用例]($url/blob/$GITHUB_SHA/docs/test-results.md)
EOF
gh release create "$tag" "${files[@]}" SHA256SUMS.txt --repo "$repo" \
  --target "$GITHUB_SHA" --prerelease --latest=false --title "AgentPort $version" --notes-file notes.md
gh release view "$tag" --repo "$repo" --json url,isPrerelease,assets --jq '{url, isPrerelease, files: [.assets[].name]}'
