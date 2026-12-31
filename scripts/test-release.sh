#!/usr/bin/env bash
# Run the release entry point in an isolated fixture with no token or network.
set -euo pipefail
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
cp scripts/publish-preview.sh "$temp/"
mkdir -p "$temp/src/main/resources/META-INF" "$temp/build/release" "$temp/bin"
cp src/main/resources/META-INF/plugin.xml "$temp/src/main/resources/META-INF/"
cd "$temp"
unset GH_TOKEN GITHUB_TOKEN
export PATH="$temp/bin:$PATH"
export GITHUB_REPOSITORY=liusj2000/jetbrains-acp GITHUB_REF=refs/heads/2021
export GITHUB_EVENT_NAME=push GITHUB_RUN_ID=1
export GITHUB_SHA=1111111111111111111111111111111111111111
export TEST_TAG="v$(python3 -c 'import xml.etree.ElementTree as ET; print(ET.parse("src/main/resources/META-INF/plugin.xml").findtext("version"))')"
cat > bin/git <<'GIT'
#!/usr/bin/env bash
[[ "$*" == 'rev-parse HEAD' ]] || exit 2
echo "$GITHUB_SHA"
GIT
cat > bin/gh <<'GH'
#!/usr/bin/env bash
set -eu
case "$1 $2" in
  'api repos/liusj2000/jetbrains-acp/branches/2021') echo "${TEST_HEAD:-$GITHUB_SHA}" ;;
  "api repos/liusj2000/jetbrains-acp/git/matching-refs/tags/$TEST_TAG")
    echo "${EXISTING_REF:-}" ;;
  'release create')
    [[ "$3" == "$TEST_TAG" && "$4" == *-jdk11-*.zip && "$5" == *-jdk17-*.zip && "$6" == SHA256SUMS.txt ]]
    [[ "$*" == *"--target $GITHUB_SHA --prerelease --latest=false"* ]]
    sha256sum -c SHA256SUMS.txt
    echo "$3" >> created ;;
  'release view') [[ "$3" == "$TEST_TAG" ]] ;;
  *) exit 2 ;;
esac
GH
chmod +x bin/git bin/gh
add_archive() {
  python3 - "$1" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], 'w') as output:
    output.writestr('test', b'test')
PY
}
one="build/release/AgentPort-IDEA-2021.3-jdk11-${TEST_TAG#v}.zip"
two="build/release/AgentPort-IDEA-2023.3-jdk17-${TEST_TAG#v}.zip"
add_archive "$one"
if bash publish-preview.sh; then exit 1; fi
echo 'PASS R01 missing archive blocked'
echo damaged > "$two"
if bash publish-preview.sh >/dev/null; then exit 1; fi
echo 'PASS R02 invalid archive blocked'
add_archive "$two"
if GITHUB_EVENT_NAME=pull_request bash publish-preview.sh; then exit 1; fi
if GITHUB_REF=refs/heads/main bash publish-preview.sh; then exit 1; fi
echo 'PASS R03 PR and wrong branch blocked'
TEST_HEAD=2222222222222222222222222222222222222222 bash publish-preview.sh
echo 'PASS R04 stale commit skipped'
EXISTING_REF="refs/tags/$TEST_TAG" bash publish-preview.sh
[[ ! -e build/release/created ]]
echo 'PASS R05 existing tag skipped'
bash publish-preview.sh
[[ "$(cat build/release/created)" == "$TEST_TAG" ]]
echo 'PASS R06 paired ZIPs, checksums, tag and target sent once to mock CLI'
