"""Dedicated hosted desktop runner only. No personal accounts, keys or project files."""
import hashlib
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess as sp
import sys
import tempfile
import time
import zipfile

import platform
import signal

windows = os.name == "nt"
if (not windows and sys.platform != "linux") or os.getenv("RUNNER_ENVIRONMENT") != "github-hosted" or os.getenv("GITHUB_ACTIONS") != "true":
    raise SystemExit("Use a disposable hosted Windows or Linux runner")
scripts = Path(__file__).resolve().parent
sys.path.insert(0, str(scripts.parent))
def tool(name):
    return name+".exe" if windows else name
out = Path("build/desktop-evidence").resolve()
out.mkdir(parents=True, exist_ok=True)
root = Path(tempfile.mkdtemp(prefix="radio-", dir=os.environ["RUNNER_TEMP"]))
project = root / "Radio"
config = root / "config"
plugins = root / "plugins"
home = root / "profile"
for path in (project / ".idea", config / "options", plugins, home / "oc", home / "Desktop", home / "Documents"):
    path.mkdir(parents=True)
jdk = Path(os.environ["JAVA_HOME"]) / "bin"
java = sp.check_output([jdk/tool("javac"), "-version"], stderr=sp.STDOUT, text=True).strip()
print("TEST compiler", java)
level = java.split()[1].split(".")[0]
build = {"11":"213", "17":"233"}[level]
print("HOST", platform.platform(), "Java", jdk)

def fetch(url, name, sha=None):
    dest = root / name
    sp.run([tool("curl"), "-fsSL", "--retry", "2", "--max-time", "300", "-o", str(dest), url], check=True)
    if sha:
        digest = hashlib.sha256()
        with dest.open("rb") as src:
            for chunk in iter(lambda: src.read(2097152), b""):
                digest.update(chunk)
        print("SHA256", name, digest.hexdigest())
        if digest.hexdigest() != sha.lower():
            raise ValueError("checksum mismatch " + name)
    return dest

if windows:
    oc = runpy.run_path(str(scripts.parent / "ci-windows.py"))["download"]("2.7.0", root)
else:
    tarball = fetch("https://github.com/anomalyco/opencode/releases/download/v2.7.0/opencode-linux-x64.tar.gz",
                    "opencode.tar.gz","da3079ad0a80fa2c4c751ac5a14e1d6f7877f2529cbc417a039fe563e7171c60")
    sp.run(["tar","-xzf",tarball,"-C",root,"opencode"],check=True)
    oc = root / "opencode"
print("TEST OpenCode",sp.check_output([oc,"--version"],text=True,cwd=project,timeout=30).strip())
env = {k:v for k,v in os.environ.items() if k.upper() in (
    "SYSTEMROOT","COMSPEC","WINDIR","PATH","PATHEXT","TEMP","TMP","JAVA_HOME","SYSTEMDRIVE",
    "PROGRAMDATA","PROGRAMFILES","PROGRAMFILES(X86)","PROCESSOR_ARCHITECTURE","NUMBER_OF_PROCESSORS",
    "DISPLAY","XAUTHORITY","LANG","LC_ALL","USER","PUBLIC","COMMONPROGRAMFILES","COMPUTERNAME","USERNAME","LOCALAPPDATA","APPDATA","USERPROFILE")}
env.update(HOME=str(home), OPENCODE_TEST_HOME=str(home), OPENCODE_CONFIG_DIR=str(home / "oc"),
           OPENCODE_DB=str(home / "opencode.db"), OPENCODE_FLAGS="-full_codemode",
           OPENCODE_DISABLE_AUTOUPDATE="true", OPENCODE_DISABLE_FILEWATCHER="true",
           XDG_CONFIG_HOME=str(home/"xdg"), XDG_DATA_HOME=str(home/"data"),
           XDG_STATE_HOME=str(home/"state"), XDG_CACHE_HOME=str(home/"cache"))
def configure(model, providers=None):
    config_data = {"update":"disable","model":model, "permissions":[
        {"action":"*","resource":"*","effect":"deny"},
        {"action":"read","resource":"*","effect":"allow"},
        {"action":"edit","resource":"*","effect":"ask"}]}
    if providers:
        config_data["providers"] = providers
    (home / "oc" / "opencode.json").write_text(json.dumps(config_data), encoding="utf-8")

zen = "opencode/nemotron-3.5-super-vl-free"
configure(zen)
try:
    models = sp.run([oc,"models","--standalone"],cwd=project,env=env,timeout=45,capture_output=True,encoding="utf-8",errors="replace")
    print("MODEL catalog",models.returncode,[m[:130] for m in models.stdout.splitlines() if "free" in m][:20],models.stderr[:300])
except sp.TimeoutExpired:
    print("MODEL catalog timeout")

# A Java console program and its independent checks. No build scripts from the model.
source = 'public class Radio {\n    static final int TIMEOUT_MS = 1000;\n    static boolean expired(int elapsed) { return elapsed >= TIMEOUT_MS; }\n}\n'
(project / "Radio.java").write_bytes(source.encode("utf-8"))
(project / ".idea" / "misc.xml").write_text('<project version="4"/>')
def compile_test(ms):
    work = root / "validation"
    work.mkdir(exist_ok=True)
    shutil.copyfile(project / "Radio.java", work / "Radio.java")
    (work / "Check.java").write_text('''class Check {
    public static void main(String[] args) {
        int ms = Integer.parseInt(args[0]);
        for (int elapsed : new int[]{0, 1000, ms - 1, ms, ms + 1}) {
            if (Radio.expired(elapsed) != (elapsed >= ms)) throw new AssertionError("elapsed=" + elapsed);
        }
        System.out.println("PASS five timer checks at " + ms);
    }
}
''')
    sp.run([jdk/tool("javac"),"-proc:none","Radio.java","Check.java"],cwd=work,env=env,check=True)
    tested = sp.run([jdk/tool("java"),"Check",str(ms)],cwd=work,env=env,stderr=sp.PIPE)
    if tested.returncode and b'AssertionError: elapsed=1000' not in tested.stderr:
        raise RuntimeError(tested.stderr)
    return tested.returncode

if compile_test(3000) != 1:
    raise RuntimeError("expected regression not reproduced")
print("PASS original timeout reproduced")
if not windows:
    version = {"11":"2021.3", "17":"2023.3"}[level]
    url = f"https://download.jetbrains.com/idea/ideaIC-{version}.tar.gz"
    digest = {"11":"de44097f00f4f9c48cf5abc2fab58c6436a4345f00f83ae7a75734af177e3077",
              "17":"822dae9284a9432e110ee36a217d1da508061bf1fc17e38fb59c6912a9c8aef7"}[level]
    archive = fetch(url,"idea.tar.gz",digest)
    (root/"IDE").mkdir()
    sp.run(["tar","-xzf",archive,"-C",root/"IDE","--strip-components=1"],check=True)
elif level == "11":
    url = "https://download.jetbrains.com/idea/ideaIC-2021.3.win.zip"
    sha = "5fa3d55f858d8d62a9d23c1395bcf576ecfd0411551dbaa140f6e702aac96d0b"
    ide_zip = fetch(url, "idea.zip", sha)
else:
    url = "https://download.jetbrains.com/idea/ideaIC-2023.3.win.zip"
    try:
        sha = "2cae225b26a5d1f44b1c5c5ba0fbeb3703ae57eac867389017e1fc34c169be74"
        ide_zip = fetch(url,"idea.zip",sha)
    except sp.CalledProcessError:
        ide_zip = fetch("https://www.jetbrains.com/intellij-repository/releases/com/jetbrains/intellij/idea/ideaIC/2023.3/ideaIC-2023.3.zip",
                        "idea.zip","eb9993202e137a3cbea81fcd42235ed5519055ab1aa58c3b0b724fb68c22f6d3")
if windows:
    with zipfile.ZipFile(ide_zip) as z:
        z.extractall(root/"IDE")
ide = next((root/"IDE").rglob("product-info.json")).parent
print("IDE", ide, (ide/"build.txt").read_text(), "bundled JBR", (ide/"jbr").exists())
if len(sys.argv) > 1:
    candidate=Path(sys.argv[1])
    if f"-jdk{level}-" not in candidate.name:
        raise ValueError("candidate differs from compiler")
    print("TEST candidate",candidate.name, hashlib.sha256(candidate.read_bytes()).hexdigest())
    with zipfile.ZipFile(candidate) as z:
        z.extractall(plugins)
else:
    compiled = root / "development"
    meta = compiled / "META-INF"
    meta.mkdir(parents=True)
    src = Path("src/main/resources")
    (meta / "plugin.xml").write_text((src/"META-INF/plugin.xml").read_text().replace("@BUILD@", build))
    shutil.copytree(src/"icons", compiled/"icons")
    jar = plugins/"AgentPort/lib/development.jar"
    jar.parent.mkdir(parents=True)
    sp.run([jdk/tool("javac"),"--release",level,"-encoding","UTF-8","-proc:none","-cp",str(ide/"lib/*"),
            "-d",compiled,*Path("src/legacy/java").rglob("*.java")],check=True)
    sp.run([jdk/tool("jar"),"cf",jar,"-C",compiled,"."],check=True)
    print("TEST compiled development sources")
classes = root / "classes"
(classes/"META-INF").mkdir(parents=True)
(classes/"META-INF/plugin.xml").write_text(f'''<idea-plugin>
<id>dev.agentport.scenario</id><name>Radio QA</name><version>1.0</version><vendor>Tests</vendor>
<idea-version since-build="{build}" until-build="{build}.*"/>
<depends>com.intellij.modules.platform</depends><depends>com.agentport.jetbrains-acp</depends>
<extensions defaultExtensionNs="com.intellij"><postStartupActivity implementation="qa.Scenario"/></extensions>
</idea-plugin>''')
driver = plugins / "RadioQA/lib/scenario.jar"
driver.parent.mkdir(parents=True)
sp.run([jdk/tool("javac"),"-proc:none","-encoding","UTF-8","-cp",str(ide/"lib/*"),"-d",classes,scripts/"Scenario.java"],check=True)
sp.run([jdk/tool("jar"),"cf",driver,"-C",classes,"."], check=True)
(config/"options"/"other.xml").write_text('<application><component name="GeneralSettings"><option name="showTipsOnStartup" value="false" /></component></application>')
env.update(RADIO_BUILD=build, RADIO_JAVA=level, RADIO_EXE=str(oc), RADIO_PROJECT=str(project), RADIO_EVIDENCE=str(out))
# JetBrains intellij-ui-test-robot IdeLauncher defaults, only for this disposable UI test.
opts = ["-Djb.privacy.policy.text=<!--999.999-->", "-Didea.config.path="+config.as_posix(), "-Didea.system.path="+(root/"system").as_posix(),
        "-Didea.plugins.path="+plugins.as_posix(), "-Didea.log.path="+(root/"log").as_posix(),
        "-Didea.initially.ask.config=false", "-Dide.show.tips.on.startup.default.value=false",
        "-Didea.is.integration.test=true", "-Didea.trust.all.projects=true", "-Djb.consents.confirmation.enabled=false",
        "-Didea.no.platform.update=true", "-Didea.auto.reload.plugins=false", "-Dide.no.platform.update=true",
        "-Dide.mac.message.dialogs.as.sheets=false", "-Dide.ui.scale=1.0", "-Dfile.encoding=UTF-8"]
runtime = ide / "jbr/bin" / tool("java")
if not runtime.exists():
    runtime = jdk / tool("java")
product = json.loads((ide/"product-info.json").read_text(encoding="utf-8-sig"))
launch = next(x for x in product["launch"] if x["os"] == ("Windows" if windows else "Linux"))
vm = [arg.replace("%IDE_HOME%",str(ide)).replace("$IDE_HOME", str(ide)).replace("$IDEA_HOME", str(ide)) for arg in launch.get("additionalJvmArguments", [])]
vm = [arg for arg in vm if not arg.startswith("-Djava.system.class.loader=")]
jars = launch.get("bootClassPathJarNames")
cp = os.pathsep.join(str(ide/"lib"/x) for x in jars) if jars else str(ide/"lib/*")
if level == "11":
    vm.extend(["-Didea.platform.prefix=Idea", "-Didea.paths.selector=IdeaIC2021.3"])
if not windows:
    vm.extend(["-Didea.home.path="+str(ide), "-Djava.awt.headless=false",
               "-Djna.boot.library.path="+str(ide/"lib/jna/amd64")])

import threading
from test_opencode import Model, ThreadingHTTPServer
import base64

def pdf_fixture():
    body = b"BT /F1 18 Tf 20 280 Td (Radio timer in milliseconds. Use the display.) Tj ET"
    parts = [b"<< /Type /Catalog /Pages 2 0 R >>", b"<< /Type /Pages /Count 1 /Kids [3 0 R] >>",
             b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 580 360] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
             b"<< /Length %d >>\nstream\n" % len(body) + body + b"\nendstream",
             b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"]
    pdf = b"%PDF-1.4\n"
    offsets = []
    for i,part in enumerate(parts,1):
        offsets.append(len(pdf))
        pdf += b"%d 0 obj\n" % i + part + b"\nendobj\n"
    start = len(pdf)
    pdf += b"xref\n0 6\n0000000000 65535 f \n" + b"".join(b"%010d 00000 n \n"%o for o in offsets)
    return pdf + b"trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n"%start

spec = pdf_fixture()
(project/"spec.pdf").write_bytes(spec)
(project/"故障记录.txt").write_text("TIMER_R17 故障记录：收到确认前提前超时。",encoding="utf-8")
lab = ThreadingHTTPServer(("127.0.0.1",0),Model)
lab.sample = project / "Radio.java"
def scenario(case, messages):
    current=json.dumps(messages[-1], ensure_ascii=False)
    if case=="RADIO":
        png = base64.b64encode((project/"trace.png").read_bytes()).decode()
        data = base64.b64encode(spec).decode()
        good = ("TIMER_R17" in current and "static final int TIMEOUT_MS" in current
                and data in current and png in current and current.count("data:image/png;base64,")==1)
        return ("FILES_OK" if good else "FILES_MISSING"), None
    if case=="PATCH" and messages[-1]["role"]=="user" and "Reply with only the title" not in current:
        ms=int((out/"target.txt").read_text())
        return "", ("edit", {"path":str(lab.sample), "oldString":"TIMEOUT_MS = 1000","newString":f"TIMEOUT_MS = {ms}"})
    return "DONE",None
lab.scenario=scenario
threading.Thread(target=lab.serve_forever,daemon=True).start()
def provider(port):
    return {"name":"Radio QA", "package":"aisdk:@ai-sdk/openai-compatible",
        "models":{"replay":{"name":"Replay","capabilities":{"tools":True,"input":["text","image","pdf"],"output":["text"]},
                           "cost":{"input":0,"output":0},"limit":{"context":65536,"output":2048}}},
        "settings":{"apiKey":"local-only","baseURL":"http://127.0.0.1:%d/v1"%port}}
providers={"lab":provider(lab.server_port)}
providers["lab"]["models"]["second"] = dict(providers["lab"]["models"]["replay"], name="Second",
        variants=[{"id": k, "body":{"reasoning_effort":k}} for k in ("low","high")])
providers["opencode"]={"models":{name:{"capabilities":{"input":["text","image"],"output":["text"]}}
                                      for name in ("mimo-v2.6-flash-free","nemotron-3.5-super-vl-free")}}

def start_qwen():
    base = "https://huggingface.co/Qwen/Qwen3-VL-2B-Instruct-GGUF/resolve/main/"
    engine = fetch("https://github.com/ggml-org/llama.cpp/releases/download/b8500/llama-b8500-bin-win-cpu-x64.zip",
                   "llama.zip","a23f493d8dd06de7032af0630f609b0356e7505c6597aa0bcfa06a632f6c2777")
    with zipfile.ZipFile(engine) as z:
        z.extractall(root/"llama")
    exe = next((root/"llama").rglob("llama-server.exe"))
    model = fetch(base+"Qwen3VL-2B-Instruct-Q4_K_M.gguf","model.gguf",
                  "089d75c52f4b7ffc56ba998ffc50aae89fcafc755f9e7208aacca281dca6c2ae")
    vision = fetch(base+"mmproj-Qwen3VL-2B-Instruct-F16.gguf","mmproj.gguf",
                   "c3d5afbef5287953acd57b4043d2269456e5761a4eaccb3b71b062996970aea5")
    import urllib.request
    import atexit
    log = root/"llama.txt"
    with log.open("wb") as fp:
        llm = sp.Popen([exe,"-m",model,"--mmproj",vision,"--alias","qwen3-vl","--host","127.0.0.1","--port","18546",
                        "-c","16384","-np","1","-t","4","--temp","0","--jinja"], cwd=exe.parent, env=env,
                        stdout=fp,stderr=sp.STDOUT)
    atexit.register(llm.kill)
    for _ in range(100):
        if llm.poll() is not None:
            break
        try:
            with urllib.request.urlopen("http://127.0.0.1:18546/health",timeout=2) as r:
                if r.status == 200:
                    print("MODEL real Qwen3-VL-2B local llama.cpp b8500 ready")
                    return
        except OSError:
            time.sleep(1)
    raise RuntimeError(log.read_text(errors="replace")[-1200:])
def optional_cpu():
    try:
        start_qwen()
        (out/"cpu-ready.txt").write_text("ready")
    except Exception as exc:
        print("MODEL optional local fallback failed",exc)
        (out/"cpu-failed.txt").write_text("failed")
if windows:
    threading.Thread(target=optional_cpu,daemon=True).start()
    providers["cpu"]=provider(18546)
    providers["cpu"]["name"]="Qwen CPU"
    m=providers["cpu"]["models"].pop("replay")
    m.update(name="Qwen3-VL-2B-Instruct",limit={"context":16384,"output":256})
    m["capabilities"]["input"]=["text","image"]
    providers["cpu"]["models"]["qwen3-vl"]=m

configure("lab/replay",providers)
env["RADIO_MODEL"]=zen

cmd = [runtime, "-Xmx2200m", "-Djava.system.class.loader=com.intellij.util.lang.PathClassLoader",
       *vm, *opts, "-cp", cp, "com.intellij.idea.Main", project]
print("IDE launch",runtime, launch.get("arch"))
log = root/"stdout.txt"
with log.open("wb") as stream:
    proc = sp.Popen(cmd,cwd=ide/"bin",env=env,stdout=stream,stderr=sp.STDOUT,start_new_session=not windows)
try:
    pos = 0
    for i in range(780):
        time.sleep(1)
        if (out/"events.txt").exists():
            lines = (out/"events.txt").read_text(encoding="utf-8",errors="replace")
            if len(lines)>pos:
                print(lines[pos:].rstrip())
                pos = len(lines)
        elif windows and i == 55:
            sp.run(["powershell","-NoProfile","-Command","Get-Process -Id "+str(proc.pid)+" | Select-Object MainWindowTitle,Responding"])
        if (out/"result.txt").exists() or proc.poll() is not None or (i>115 and not pos):
            break
finally:
    if proc.poll() is None:
        if windows:
            sp.run([tool("taskkill"),"/PID",str(proc.pid),"/T","/F"],capture_output=True)
        else:
            os.killpg(proc.pid, signal.SIGTERM)
            try:
                proc.wait(10)
            except sp.TimeoutExpired:
                os.killpg(proc.pid, signal.SIGKILL)
                proc.wait()
    if not (out/"result.txt").exists() or (out/"result.txt").read_text().strip() != "OK":
        print(log.read_text(encoding="utf-8", errors="replace")[-2100:])
        idea_log=root/"log/idea.log"
        if idea_log.exists():
            lines=idea_log.read_text(encoding="utf-8",errors="replace").splitlines()
            print("\n".join(x[:350] for x in lines if any(k in x for k in ("ERROR","WARN","Radio QA","AgentPort","Exception")))[-3900:])
            print("\n".join(lines[-8:])[-1200:])
            issue=next((i for i,l in enumerate(lines) if "Write-unsafe context!" in l), None)
            if issue is not None:
                print("\n".join(lines[issue:issue+27])[:3900])
        raise SystemExit("IDE scenario failed")

idea_log = root/"log/idea.log"
if not idea_log.is_file():
    raise SystemExit("Missing IDE log")
if idea_log.is_file():
    report = idea_log.read_text(encoding="utf-8",errors="replace")
    if "Write-unsafe context!" in report:
        at=report.index("Write-unsafe context!")
        print(report[at:at+4500])
        raise SystemExit("IDE reported write-unsafe context")
    print("PASS no write-unsafe context in IDE log")
ms = int((out/"target.txt").read_text())
if not 3200 <= ms < 8900:
    raise AssertionError("unexpected target")
updated = (project/"Radio.java").read_text(encoding="utf-8")
if updated != source.replace("TIMEOUT_MS = 1000",f"TIMEOUT_MS = {ms}"):
    raise AssertionError("Unexpected changes; do not compile unverified model output")
if compile_test(ms):
    raise AssertionError("regression")
(out/"before.java.txt").write_text(source)
(out/"after.java.txt").write_text(updated)
print("PASS pre-fix test failed, post-fix compiled independently and passed")
