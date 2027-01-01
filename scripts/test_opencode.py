"""Real OpenCode ACP smoke tests using a loopback-only deterministic SSE model.
Usage: python scripts/test_opencode.py JAVA_EXE OPENCODE_EXE CLASSPATH [core|panel|features]
"""
from contextlib import contextmanager
import base64
import json
import struct
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


class Model(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        messages = request["messages"]
        prompt = json.dumps(messages, ensure_ascii=False)
        cases = re.findall("ACP_CASE_([A-Z]+)", prompt)
        case = cases[-1] if cases else "OTHER"
        last = messages[-1]["role"]
        text = "done"
        tool = None
        if case in ("RADIO","PATCH") and hasattr(self.server, "scenario"):
            text, tool = self.server.scenario(case, messages)
        elif case == "HELLO":
            text = "你好，电台 🌊"
        elif case == "FILES":
            current = json.dumps(messages[-1], ensure_ascii=False)
            png = re.findall(r"data:image/png;base64,([A-Za-z0-9+/=]+)", current)
            pdf = base64.b64encode(b"%PDF-1.4\n%fixture\n%%EOF").decode()
            def size(data):
                decoded = base64.b64decode(data, validate=True)
                return decoded.startswith(b"\x89PNG\r\n\x1a\n") and struct.unpack(">II", decoded[16:24])
            good = (sorted(size(p) for p in png) == [(7, 5), (11, 9)]
                    and "data:application/pdf;base64," + pdf in current
                    and "RADIO_数据_782" in current and "attachment:///" in current and "project/" not in current)
            text = "FILES_OK" if good else "INVALID_FILES"
        elif case == "EFFORT":
            text = "EFFORT_OK" if request.get("reasoning_effort") == "high" and request["model"] == "second" else "WRONG_EFFORT"
        elif case == "QUEUE":
            text = "QUEUED_OK" if messages[-2]["role"] == "assistant" else "OUT_OF_ORDER"
        elif case == "SINGLE":
            text = "SINGLE_OK" if "attachment:///only.txt" in json.dumps(messages[-1]) else "MISSING"
        elif case == "CLEAN":
            current = json.dumps(messages[-1], ensure_ascii=False)
            text = "CLEAN_OK" if "data:" not in current and "RADIO_数据_782" not in current else "REPEATED"
        elif case == "MEMORY":
            text = "HISTORY_OK" if "你好，电台" in prompt else "NO_HISTORY"
        elif case == "MODEL":
            text = "MODEL_OK" if request["model"] == "second" else "WRONG_MODEL"
        elif case == "CANCEL":
            text = "WAIT"
        elif case == "RESUME":
            text = "RESUMED"
        elif case in ("READ", "DENY", "APPROVE", "ADD", "MANUAL"):
            if last == "tool":
                text = "READ_OK" if "timeout=1000" in json.dumps(messages[-1]) else "DONE"
            elif last == "user":
                path = str(self.server.sample)
                if case == "ADD":
                    tool = ("write", {"path": str(self.server.sample.with_name("New.txt")), "content": "new content\n"})
                elif case == "MANUAL":
                    tool = ("edit", {"path": path, "oldString": "timeout=3000", "newString": "timeout=5000"})
                elif case == "READ":
                    tool = ("read", {"path": path})
                else:
                    tool = ("edit", {"path": path, "oldString": "timeout=1000", "newString": "timeout=3000"})
        print("local model", case, last, request.get("model"), tool[0] if tool else "text", file=sys.stderr)
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.end_headers()

        def chunk(delta, finish=None):
            self.wfile.write(("data: " + json.dumps(
                {"choices": [{"delta": delta, "finish_reason": finish, "index": 0}], "usage": None},
                ensure_ascii=False) + "\n\n").encode())
            self.wfile.flush()

        try:
            chunk({"role": "assistant"})
            if tool:
                chunk({"tool_calls": [{"index": 0, "id": "call_" + case, "type": "function",
                                       "function": {"name": tool[0], "arguments": json.dumps(tool[1])}}]})
                chunk({}, "tool_calls")
            else:
                chunk({"content": text[:4]})
                if case == "CANCEL":
                    time.sleep(25)
                chunk({"content": text[4:]})
                chunk({}, "stop")
            self.wfile.write(b'data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":2,"total_tokens":12}}\n\ndata: [DONE]\n\n')
        except (BrokenPipeError, ConnectionResetError):
            pass


@contextmanager
def fixture_directory():
    folder = tempfile.TemporaryDirectory(prefix="agentport-")
    try:
        yield folder.name
    finally:
        # Windows can briefly keep a Bun runtime DLL mapped after process exit.
        # Never suppress persistent errors or retry outside this test directory.
        for attempt in range(6):
            try:
                folder.cleanup()
                break
            except PermissionError as exc:
                if os.name != "nt" or getattr(exc, "winerror", None) not in (5, 32) or attempt == 5:
                    raise
                time.sleep(0.2 * (attempt + 1))


def main(java, opencode, classpath, mode="core", log=None):
    test = {"core": "LiveAcp", "panel": "PanelAcp", "features": "FeatureAcp"}[mode]
    java, opencode = str(Path(java).resolve()), str(Path(opencode).resolve())
    cp = os.pathsep.join(os.path.abspath(part) for part in classpath.split(os.pathsep))
    with fixture_directory() as directory, ThreadingHTTPServer(("127.0.0.1", 0), Model) as http:
        root = Path(directory)
        cwd = root / "中文 project"
        config = root / "config"
        cwd.mkdir()
        config.mkdir()
        (cwd / ".agentport-fixture").touch()
        http.sample = cwd / "Radio.txt"
        models = {name: {"name": name, "capabilities": {"tools": True, "input": ["text", "image", "pdf"], "output": ["text"]},
                         "cost": {"input": 0, "output": 0}, "limit": {"context": 100000, "output": 10000}}
                  for name in ("first", "second")}
        models["second"]["variants"] = [{"id": k, "body": {"reasoning_effort": k}} for k in ("low", "high")]
        provider = {"name": "Test", "package": "aisdk:@ai-sdk/openai-compatible", "models": models,
                    "settings": {"apiKey": "test-key", "baseURL": "http://127.0.0.1:%d/v1" % http.server_port}}
        policy = [{"action": "*", "resource": "*", "effect": "deny"},
                  {"action": "read", "resource": "*", "effect": "allow"},
                  {"action": "edit", "resource": "*", "effect": "ask"}]
        (config / "opencode.json").write_text(json.dumps({"update": "disable", "model": "test/first",
                "permissions": policy, "providers": {"test": provider}}), encoding="utf-8")
        (root / "models.json").write_text("{}", encoding="utf-8")
        env = {k: v for k, v in os.environ.items() if k.upper() in
               ("SYSTEMROOT", "COMSPEC", "WINDIR", "PATH", "PATHEXT", "LANG", "TEMP", "TMP")}
        desktop = mode == "features" and os.environ.get("GITHUB_ACTIONS") == "true" and os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted"
        if desktop:
            env.update({k: os.environ[k] for k in ("DISPLAY", "XAUTHORITY") if k in os.environ})
        env.update(HOME=directory, USERPROFILE=directory, OPENCODE_TEST_HOME=directory,
                   OPENCODE_CONFIG_DIR=str(config), OPENCODE_DB=str(root / "opencode.db"),
                   OPENCODE_DISABLE_AUTOUPDATE="true", OPENCODE_DISABLE_FILEWATCHER="true",
                   OPENCODE_DISABLE_MODELS_FETCH="true", OPENCODE_MODELS_PATH=str(root / "models.json"),
                   OPENCODE_FLAGS="-full_codemode", XDG_CONFIG_HOME=str(root / "xdg"), XDG_DATA_HOME=str(root / "data"),
                   XDG_STATE_HOME=str(root / "state"), XDG_CACHE_HOME=str(root / "cache"))
        if os.name == "nt":
            # Shell special folders expand %USERPROFILE%. Swing's Windows file
            # chooser requires both to exist even when selecting another directory.
            for folder in ("Desktop", "Documents", "Downloads", "Pictures", "Music", "Videos", "Favorites"):
                (root / folder).mkdir()
            for name in ("APPDATA", "LOCALAPPDATA", "TEMP", "TMP"):
                location = root / name
                location.mkdir()
                env[name] = str(location)
        threading.Thread(target=http.serve_forever, daemon=True).start()
        try:
            command = [str(java), "-Dfile.encoding=UTF-8", "-Djava.awt.headless=" + str(not desktop).lower(),
                            "-Djava.util.prefs.PreferencesFactory=com.agentport.jetbrains.TestPreferences",
                            "-Djava.util.prefs.userRoot=" + str(root / "prefs"), "-cp", cp,
                            "com.agentport.jetbrains." + test, str(opencode)]
            if log is None:
                subprocess.run(command, check=True, timeout=200, cwd=cwd, env=env)
            else:
                with log.open("wb") as stream:
                    try:
                        subprocess.run(command, check=True, timeout=200, cwd=cwd, env=env, stdout=stream)
                    finally:
                        stream.flush()
                        print(log.read_text(encoding="utf-8", errors="replace"), flush=True)
        finally:
            http.shutdown()


if __name__ == "__main__":
    main(*sys.argv[1:])
