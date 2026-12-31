"""Reject missing checks, skips, wrong bytecode and mismatched IDE descriptors."""
import io
import re
import struct
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def ids(group, count):
    return {f"{group}{n:02d}" for n in range(1, count + 1)}


def checks(path, expected):
    log = path.read_text(encoding="utf-8", errors="replace")
    passed = re.findall(r"^PASS (\w+)\b", log, re.MULTILINE)
    require(len(passed) == len(expected) and set(passed) == expected
            and not re.search(r"^(SKIP|FAIL) ", log, re.MULTILINE),
            f"{path}: missing {expected - set(passed)}, unexpected {set(passed) - expected}, duplicates or skips")
    print(path, len(passed), "checks verified")
    return log


def verify_zip(path, java, version):
    ide, build = {11: ("2021.3", "213"), 17: ("2023.3", "233")}[java]
    require(path.name == f"AgentPort-IDEA-{ide}-jdk{java}-{version}.zip", str(path))
    with zipfile.ZipFile(path) as z:
        files = [f for f in z.namelist() if not f.endswith("/")]
        require(len(files) == 1 and files[0].startswith("AgentPort/lib/") and files[0].endswith(".jar"),
                "unexpected ZIP layout")
        jar = z.read(files[0])
    with zipfile.ZipFile(io.BytesIO(jar)) as z:
        require(z.testzip() is None, "corrupt JAR")
        xml = ET.fromstring(z.read("META-INF/plugin.xml"))
        require(xml.findtext("id") == "com.agentport.jetbrains-acp" and xml.findtext("version") == version,
                "plugin id or version mismatch")
        require(xml.find("idea-version").attrib == {"since-build": build, "until-build": build + ".*"},
                "wrong IDEA target")
        tool = xml.find("extensions/toolWindow")
        z.getinfo(tool.attrib["factoryClass"].replace(".", "/") + ".class")
        z.getinfo(tool.attrib["icon"].lstrip("/"))
        for name in z.namelist():
            if name.endswith(".class"):
                require(name.startswith("com/agentport/jetbrains/") and
                        not any(t in name for t in ("Check", "LiveAcp", "PanelAcp", "FeatureAcp", "TestPreferences")), name)
                require(struct.unpack(">H", z.read(name)[6:8])[0] == java + 44, name)
    print("Verified", path)


def verify_live(logs):
    for cli in ("2.4.2", "2.7.0"):
        output = checks(logs / f"{cli}-core.log", ids("L", 17) | {"L08a"})
        require(f"PASS L01 OpenCode {cli} " in output, "unexpected OpenCode version")
        checks(logs / f"{cli}-panel.log", ids("S", 8))
        output = checks(logs / f"{cli}-features.log", ids("F", 20))
        require("PASS F01 system clipboard" in output, "hosted runner must use native clipboard")


def run(java):
    logs = Path(f"build/evidence/jdk{java}")
    checks(logs / "build.log", ids("D", 10) | ids("P", 4) | ids("G", 14) | ids("M", 4) | ids("A", 5))
    checks(logs / "platform.log", ids("I", 3))
    verify_live(logs)
    version = ET.parse("src/main/resources/META-INF/plugin.xml").findtext("version")
    require(re.fullmatch(r"\d+\.\d+\.\d+-legacy\.\d+", version), "invalid version")
    archives = list(Path(f"build/jdk{java}/distributions").glob("*.zip"))
    require(len(archives) == 1, "expected one plugin ZIP")
    verify_zip(archives[0], java, version)


if __name__ == "__main__":
    run(int(sys.argv[1]))
