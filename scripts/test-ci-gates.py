"""Negative tests for the log and package gates. Run after the Linux JDK 11 build."""
from pathlib import Path
import runpy
import tempfile

gates = runpy.run_path(str(Path(__file__).with_name("verify-ci.py")))


def must_fail(case, function, *args):
    try:
        function(*args)
    except SystemExit as error:
        if not error.code:
            raise
        print("PASS", case)
        return
    raise AssertionError(case)


with tempfile.TemporaryDirectory() as tmp:
    sample = Path(tmp) / "sample"
    for case, log in [
        ("V01 missing ID", "PASS L01 one"),
        ("V02 duplicate ID", "PASS L01 one\nPASS L01 twice"),
        ("V03 skip", "PASS L01 one\nPASS L02 two\nSKIP optional"),
        ("V04 unexpected failure", "PASS L01 one\nPASS L02 two\nFAIL other"),
        ("V05 wrong ID", "PASS L01 one\nPASS L03 wrong"),
    ]:
        sample.write_text(log, encoding="utf-8")
        must_fail(case, gates["checks"], sample, {"L01", "L02"})
    archive, = Path("build/jdk11/distributions").glob("*.zip")
    version = archive.name.split("-jdk11-")[1][:-4]
    for case, java, ide, expected in [
        ("V06 wrong IDE", 17, "2023.3", version),
        ("V07 wrong version", 11, "2021.3", version + ".0"),
    ]:
        dest = Path(tmp) / f"AgentPort-IDEA-{ide}-jdk{java}-{expected}.zip"
        dest.write_bytes(archive.read_bytes())
        must_fail(case, gates["verify_zip"], dest, java, expected)
