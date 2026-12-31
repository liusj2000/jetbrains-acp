#!/usr/bin/env bash
# Linux. Invoke from the repository root after buildPlugin, with a full, unpacked IDEA SDK.
set -euo pipefail
v="${1:?target Java (11 or 17)}"
D="$(realpath "${2:?path to unpacked IDEA}")"
T="$PWD/build/jdk$v/platform-check"
mkdir -p "$T"
cp="$D/lib/*:$T:build/jdk$v/libs/*"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -proc:none -cp "$cp" -d "$T" src/platformTest/java/com/agentport/jetbrains/PlatformCheck.java
python3 - "$D" <<'PY' > "$T/options"
import sys,json,pathlib
p=pathlib.Path(sys.argv[1])/'product-info.json'
if p.exists():
 for item in json.loads(p.read_text())['launch']:
  if item['os']=='Linux':
   for line in item.get('additionalJvmArguments',[]):
    if line.startswith('--add-'): print(line)
   break
PY
timeout 150 "$JAVA_HOME/bin/java" -Xmx1400m -Djna.boot.library.path="$D/lib/jna/amd64" @"$T/options" -Djava.awt.headless=true \
  -Didea.home.path="$D" -Didea.config.path="$T/config" -Didea.system.path="$T/system" -Didea.plugins.path="$T/plugins" \
  -Didea.platform.prefix=Idea -Didea.is.unit.test=true -Didea.log.path="$T/log" \
  -Djava.system.class.loader=com.intellij.util.lang.PathClassLoader -Didea.force.use.core.classloader=true \
  -Didea.load.plugins=false -cp "$cp" org.junit.runner.JUnitCore com.agentport.jetbrains.PlatformCheck
