#!/usr/bin/env bash
# Run at the repository root with the target Temurin JDK on PATH.
set -euo pipefail
v="${1:?expected Java 11 or 17}"
case "$v" in
  11) ide=2021.3; build=213; sha=7dea1bc8473974d8c49412b7c2c79cb4360025a9114b59145aef957afefe1111 ;;
  17) ide=2023.3; build=233; sha=eb9993202e137a3cbea81fcd42235ed5519055ab1aa58c3b0b724fb68c22f6d3 ;;
  *) exit 2 ;;
esac
cache="${RUNNER_TEMP:-$PWD/.gradle}/agentport-$v"
mkdir -p "$cache"
fetch() {
  local url=$1 file=$2 hash=$3
  if [[ ! -f "$file" ]]; then
    curl --fail --location --silent --show-error --retry 3 --max-time 600 "$url" -o "$file.part"
    mv "$file.part" "$file"
  fi
  printf '%s  %s\n' "$hash" "$file" | sha256sum --check -
}
fetch "https://www.jetbrains.com/intellij-repository/releases/com/jetbrains/intellij/idea/ideaIC/$ide/ideaIC-$ide.zip" "$cache/idea.zip" "$sha"
sdk="$cache/idea"
unzip -oq "$cache/idea.zip" -d "$sdk"
out="build/jdk$v"
logs="build/evidence/jdk$v"
mkdir -p "$logs"
"${GRADLE_BIN:-./gradlew}" --no-daemon --console=plain --max-workers=3 clean buildPlugin "-PtargetJava=$v" "-Pidea${build}Home=$sdk" | tee "$logs/build.log"
bash scripts/test_platform.sh "$v" "$sdk" > "$logs/platform.log" 2>&1 || { tail -80 "$logs/platform.log"; exit 1; }
grep -E '^PASS I|^OK ' "$logs/platform.log"
zips=("$out"/distributions/*.zip)
[[ ${#zips[@]} == 1 && -s "${zips[0]}" ]]
unzip -oq "${zips[0]}" -d "$out/installed"
cp="$out/installed/AgentPort/lib/*:$out/classes/java/test:$sdk/lib/*"
for ver in 2.4.2 2.7.0; do
  case "$ver" in
    2.4.2) digest=452912288f934d1771bd5bd0d8611ba3a6adc3db3ac3333c37facf373770ba66 ;;
    2.7.0) digest=da3079ad0a80fa2c4c751ac5a14e1d6f7877f2529cbc417a039fe563e7171c60 ;;
  esac
  fetch "https://github.com/anomalyco/opencode/releases/download/v$ver/opencode-linux-x64.tar.gz" "$cache/$ver.tar.gz" "$digest"
  mkdir -p "$cache/$ver"
  tar -xzf "$cache/$ver.tar.gz" -C "$cache/$ver" opencode
  for suite in core panel; do
    python3 scripts/test_opencode.py "$JAVA_HOME/bin/java" "$cache/$ver/opencode" "$cp" "$suite" | tee "$logs/$ver-$suite.log"
  done
  xvfb-run -a python3 scripts/test_opencode.py "$JAVA_HOME/bin/java" "$cache/$ver/opencode" "$cp" features | tee "$logs/$ver-features.log"
done
python3 scripts/verify-ci.py "$v"
