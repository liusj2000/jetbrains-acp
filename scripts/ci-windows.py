"""Windows runner. Exercise the exact candidate ZIP previously tested on Linux."""
import hashlib
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile

from test_opencode import main as exercise

CHECK = runpy.run_path(str(Path(__file__).with_name("verify-ci.py")))
WINDOWS_X64 = {
    "2.4.2": "a8ab3034ca5b3ec8476e9ee73b1dc334b6d8e93edaaf224b3d2a5205e2cbfb99",
    "2.7.0": "f4c6984bf4c2a1992ddaba521ffb6d2010928257b625a73c503f7f793c0dd7fa",
}


def download(cli, folder):
    url = f"https://github.com/anomalyco/opencode/releases/download/v{cli}/opencode-windows-x64.zip"
    archive = folder / f"opencode-{cli}.zip"
    subprocess.run(["curl.exe", "-fsSL", "--retry", "3", "--max-time", "300",
                    "-o", str(archive), url], check=True)
    sha = hashlib.sha256()
    with archive.open("rb") as src:
        for block in iter(lambda: src.read(1024 * 1024), b""):
            sha.update(block)
    digest = sha.hexdigest()
    if digest != WINDOWS_X64[cli]:
        raise RuntimeError(f"OpenCode {cli} archive checksum mismatch")
    print("OpenCode", cli, "windows-x64 SHA256", digest, flush=True)
    exe = folder / ("OpenCode " + cli) / "opencode.exe"
    exe.parent.mkdir()
    with zipfile.ZipFile(archive) as z:
        entry, = [name for name in z.namelist() if Path(name).name.lower() == "opencode.exe"]
        with z.open(entry) as src, exe.open("wb") as dest:
            shutil.copyfileobj(src, dest)
    return exe


def run(java):
    if os.name != "nt":
        raise SystemExit("Windows is required")
    target = {11: 213, 17: 233}[java]
    logs = Path(f"build/evidence/windows-jdk{java}")
    logs.mkdir(parents=True, exist_ok=True)
    out = Path(f"build/jdk{java}")
    sdk = out / f"idea{target}" / "lib"
    if not any(sdk.glob("*.jar")):
        raise SystemExit(f"Missing IDEA SDK in {sdk}")
    jvm = Path(os.environ["JAVA_HOME"]) / "bin" / "java.exe"
    version = ET.parse("src/main/resources/META-INF/plugin.xml").findtext("version")
    archive, = Path("build/candidate").glob("*.zip")
    CHECK["verify_zip"](archive, java, version)
    print("Candidate SHA256", hashlib.sha256(archive.read_bytes()).hexdigest(), flush=True)
    failed = []
    with tempfile.TemporaryDirectory(prefix="AgentPort ") as tmp:
        root = Path(tmp)
        jar = root / "plugin.jar"
        with zipfile.ZipFile(archive) as z:
            entry, = [n for n in z.namelist() if n.endswith(".jar")]
            jar.write_bytes(z.read(entry))
        cp = os.pathsep.join(map(str, (jar, out / "classes/java/test", sdk / "*")))
        for cli in WINDOWS_X64:
            exe = download(cli, root)
            for mode in ("core", "panel", "features"):
                print(f"Windows JDK {java} OpenCode {cli} {mode}", flush=True)
                try:
                    exercise(jvm, exe, cp, mode, logs / f"{cli}-{mode}.log")
                except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
                    print(error, file=sys.stderr)
                    failed.append((cli, mode))
    if failed:
        raise SystemExit(f"Failed OpenCode checks: {failed}")
    CHECK["verify_live"](logs)


if __name__ == "__main__":
    run(int(sys.argv[1]))
