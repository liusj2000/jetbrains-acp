"""Dedicated hosted Windows runner only. No personal accounts, keys or project files."""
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

if os.name != "nt" or os.getenv("RUNNER_ENVIRONMENT") != "github-hosted" or os.getenv("GITHUB_ACTIONS") != "true":
    raise SystemExit("Use a disposable hosted Windows runner")
scripts = Path(__file__).resolve().parent
sys.path.insert(0, str(scripts.parent))
oc_download = runpy.run_path(str(scripts.parent / "ci-windows.py"))["download"]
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
print("HOST", sys.getwindowsversion(), "Java", jdk)

def fetch(url, name, sha=None):
    dest = root / name
    sp.run(["curl.exe", "-fsSL", "--retry", "2", "--max-time", "300", "-o", str(dest), url], check=True)
    if sha:
        digest = hashlib.sha256()
        with dest.open("rb") as src:
            for chunk in iter(lambda: src.read(2097152), b""):
                digest.update(chunk)
        print("SHA256", name, digest.hexdigest())
        if digest.hexdigest() != sha.lower():
            raise ValueError("checksum mismatch " + name)
    return dest

oc = oc_download("2.7.0", root)
env = {k:v for k,v in os.environ.items() if k.upper() in (
    "SYSTEMROOT","COMSPEC","WINDIR","PATH","PATHEXT","TEMP","TMP","JAVA_HOME","SYSTEMDRIVE",
    "PROGRAMDATA","PROGRAMFILES","PROGRAMFILES(X86)","PROCESSOR_ARCHITECTURE","NUMBER_OF_PROCESSORS",
    "PUBLIC","COMMONPROGRAMFILES","COMPUTERNAME","USERNAME","LOCALAPPDATA","APPDATA","USERPROFILE")}
env.update(HOME=str(home), OPENCODE_TEST_HOME=str(home), OPENCODE_CONFIG_DIR=str(home / "oc"),
           OPENCODE_DB=str(home / "opencode.db"), OPENCODE_FLAGS="-full_codemode",
           OPENCODE_DISABLE_AUTOUPDATE="true", OPENCODE_DISABLE_FILEWATCHER="true",
           XDG_CONFIG_HOME=str(home/"xdg"), XDG_DATA_HOME=str(home/"data"),
           XDG_STATE_HOME=str(home/"state"), XDG_CACHE_HOME=str(home/"cache"))
def configure(model, providers=None):
    config_data = {"update":"disable","model":model, "permissions":[
        {"action":"*","resource":"*","effect":"deny"},
        {"action":"read","resource":str(project / "Radio.java"),"effect":"allow"},
        {"action":"edit","resource":"*","effect":"ask"}]}
    if providers:
        config_data["providers"] = providers
    (home / "oc" / "opencode.json").write_text(json.dumps(config_data), encoding="utf-8")

zen = "opencode/nemotron-3.5-super-vl-free"
configure(zen)
try:
    models = sp.run([oc,"models","opencode"],cwd=project,env=env,timeout=45,capture_output=True,encoding="utf-8",errors="replace")
    print("MODEL catalog",models.returncode,models.stdout[:1100],models.stderr[:300])
except sp.TimeoutExpired:
    print("MODEL catalog timeout")

# A Java console program and its independent checks. No build scripts from the model.
source = 'public class Radio {\n    static final int TIMEOUT_MS = 1000;\n    static boolean expired(int elapsed) { return elapsed >= TIMEOUT_MS; }\n}\n'
(project / "Radio.java").write_text(source, encoding="utf-8")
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
    sp.run([jdk/"javac.exe","-proc:none","Radio.java","Check.java"],cwd=work,env=env,check=True)
    return sp.run([jdk/"java.exe","Check",str(ms)],cwd=work,env=env).returncode

if compile_test(3000) != 1:
    raise RuntimeError("expected regression not reproduced")
print("PASS original timeout reproduced")
plugin = "AgentPort-IDEA-2023.3-jdk17-0.4.2-legacy.1.zip"
archive = fetch("https://github.com/liusj2000/jetbrains-acp/releases/download/v0.4.2-legacy.1/"+plugin,
                plugin,"174a8b210d67e3a17c0e1c391e7274fcc38f0c563028e77b678632667e73362b")
with zipfile.ZipFile(archive) as z:
    z.extractall(plugins)

url = "https://download.jetbrains.com/idea/ideaIC-2023.3.win.zip"
try:
    sha = fetch(url+".sha256","idea.sha256").read_text().split()[0]
    ide_zip = fetch(url,"idea.zip",sha)
except sp.CalledProcessError:
    ide_zip = fetch("https://www.jetbrains.com/intellij-repository/releases/com/jetbrains/intellij/idea/ideaIC/2023.3/ideaIC-2023.3.zip",
                    "idea.zip","eb9993202e137a3cbea81fcd42235ed5519055ab1aa58c3b0b724fb68c22f6d3")
with zipfile.ZipFile(ide_zip) as z:
    z.extractall(root/"IDE")
ide = next((root/"IDE").rglob("product-info.json")).parent
print("IDE", ide, (ide/"build.txt").read_text(), "bundled JBR", (ide/"jbr").exists())
classes = root / "classes"
(classes/"META-INF").mkdir(parents=True)
(classes/"META-INF/plugin.xml").write_text('''<idea-plugin>
<id>dev.agentport.scenario</id><name>Radio QA</name><version>1.0</version><vendor>Tests</vendor>
<idea-version since-build="233" until-build="233.*"/>
<depends>com.intellij.modules.platform</depends><depends>com.agentport.jetbrains-acp</depends>
<extensions defaultExtensionNs="com.intellij"><postStartupActivity implementation="qa.Scenario"/></extensions>
</idea-plugin>''')
driver = plugins / "RadioQA/lib/scenario.jar"
driver.parent.mkdir(parents=True)
sp.run([jdk/"javac.exe","-proc:none","-encoding","UTF-8","-cp",str(ide/"lib/*"),"-d",classes,scripts/"Scenario.java"],check=True)
sp.run([jdk/"jar.exe","cf",driver,"-C",classes,"."], check=True)
(config/"options"/"other.xml").write_text('<application><component name="GeneralSettings"><option name="showTipsOnStartup" value="false" /></component></application>')
env.update(RADIO_EXE=str(oc), RADIO_PROJECT=str(project), RADIO_EVIDENCE=str(out))
opts = ["-Didea.config.path="+config.as_posix(), "-Didea.system.path="+(root/"system").as_posix(),
        "-Didea.plugins.path="+plugins.as_posix(), "-Didea.log.path="+(root/"log").as_posix(),
        "-Didea.initially.ask.config=false", "-Dide.show.tips.on.startup.default.value=false",
        "-Didea.is.integration.test=true", "-Didea.trust.all.projects=true", "-Djb.consents.confirmation.enabled=false",
        "-Didea.no.platform.update=true", "-Didea.auto.reload.plugins=false", "-Dide.no.platform.update=true",
        "-Dide.mac.message.dialogs.as.sheets=false", "-Dide.ui.scale=1.0", "-Dfile.encoding=UTF-8"]
runtime = ide / "jbr/bin/java.exe"
if not runtime.exists():
    runtime = jdk / "java.exe"
product = json.loads((ide/"product-info.json").read_text(encoding="utf-8-sig"))
launch = next(x for x in product["launch"] if x["os"] == "Windows")
vm = [arg.replace("%IDE_HOME%",str(ide)).replace("$IDE_HOME", str(ide)) for arg in launch["additionalJvmArguments"]]
vm = [arg for arg in vm if not arg.startswith("-Djava.system.class.loader=")]
cp = os.pathsep.join(str(ide/"lib"/x) for x in launch["bootClassPathJarNames"])
cmd = [runtime, "-Xmx2200m", "-Djava.system.class.loader=com.intellij.util.lang.PathClassLoader",
       *vm, *opts, "-cp", cp, "com.intellij.idea.Main", project]
print("IDE launch",runtime, launch.get("arch"))
log = root/"stdout.txt"
with log.open("wb") as stream:
    proc = sp.Popen(cmd,cwd=ide/"bin",env=env,stdout=stream,stderr=sp.STDOUT)
try:
    pos = 0
    for i in range(480):
        time.sleep(1)
        if (out/"events.txt").exists():
            lines = (out/"events.txt").read_text(encoding="utf-8",errors="replace")
            if len(lines)>pos:
                print(lines[pos:].rstrip())
                pos = len(lines)
        elif i == 55:
            sp.run(["powershell","-NoProfile","-Command","Get-Process -Id "+str(proc.pid)+" | Select-Object MainWindowTitle,Responding"])
        if (out/"result.txt").exists() or proc.poll() is not None or (i>115 and not pos):
            break
finally:
    if proc.poll() is None:
        sp.run(["taskkill.exe","/PID",str(proc.pid),"/T","/F"],capture_output=True)
    if not (out/"result.txt").exists() or (out/"result.txt").read_text().strip() != "OK":
        print(log.read_text(encoding="utf-8", errors="replace")[-2100:])
        idea_log=root/"log/idea.log"
        if idea_log.exists():
            lines=idea_log.read_text(encoding="utf-8",errors="replace").splitlines()
            print("\n".join(x[:350] for x in lines if any(k in x for k in ("ERROR","WARN","Radio QA","AgentPort","Exception")))[-3900:])
            print("\n".join(lines[-8:])[-1200:])
        raise SystemExit("IDE scenario failed")
