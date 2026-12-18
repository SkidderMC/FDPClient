# FDPClient - Lunar compatibility by opZywl
# https://github.com/SkidderMC/FDPClient/
# Reference: https://lucas-lima.xyz

"""Exercise the existing Forge development launcher in an isolated offline game directory."""
import argparse
import json
import os
import re
from pathlib import Path
import signal
import subprocess
import shutil
import time
import uuid
import zipfile

def stop_process(process):
    if process.poll() is not None:
        return
    if os.name == "nt":
        subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"], capture_output=True)
    else:
        try:
            os.killpg(os.getpgid(process.pid), signal.SIGTERM)
        except ProcessLookupError:
            return
    try:
        process.wait(timeout=30)
    except subprocess.TimeoutExpired:
        if os.name != "nt":
            os.killpg(os.getpgid(process.pid), signal.SIGKILL)
        process.wait(timeout=30)

def read_trace(path):
    records = []
    line_number = 0
    try:
        with path.open(encoding="utf-8") as trace:
            for line_number, line in enumerate(trace, 1):
                if line.strip():
                    records.append(json.loads(line))
    except OSError as error:
        return [], f"cannot read {path.name}: {error.strerror}"
    except (json.JSONDecodeError, UnicodeDecodeError) as error:
        return [], f"line {line_number}: {error}"
    return records, None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--javac", type=Path, help="javac used to compile the Java 8 smoke agent; defaults to --jdk/bin/javac")
    parser.add_argument("--runtime-java", type=Path, help="Java 8 executable for Forge LaunchWrapper; build uses --jdk")
    parser.add_argument("--browser", action="store_true", help="Also verify NextGen's native browser texture")
    parser.add_argument("--browser-assets-from", type=Path, help="Reuse a previous smoke profile's browser cache")
    parser.add_argument("--scenario", choices=("startup", "scaffold-sprint"), default="startup")
    parser.add_argument("--probe-property", action="append", default=[], metavar="NAME=VALUE",
                        help="Set a fdp.smoke.* property for a targeted runtime probe")
    args = parser.parse_args()
    runtime_java = args.runtime_java or (args.jdk / "bin" / ("java.exe" if os.name == "nt" else "java"))
    root = Path(__file__).resolve().parents[1]
    sandbox = root / "build/forge-smoke" / uuid.uuid4().hex
    game, home, classes = (sandbox / name for name in ("game", "home", "agent-classes"))
    for folder in (game, home, classes):
        folder.mkdir(parents=True)
    if args.browser_assets_from:
        from run_lunar_smoke import copy_browser_assets
        copy_browser_assets(args.browser_assets_from, game)
    (game / "options.txt").write_text("lang:en_US\npauseOnLostFocus:false\nguiScale:2\nrenderDistance:4\nsoundCategory_master:0.0\n", encoding="utf-8")
    javac = args.javac or (args.jdk / "bin" / ("javac.exe" if os.name == "nt" else "javac"))
    classpath = os.pathsep.join([
        str(root / "build/classes/kotlin/main"), str(root / "build/classes/java/main"),
        (root / "build/smoke-classpath.txt").read_text(encoding="utf-8").strip(),
    ])
    sources = [root / "verification/smoke/LunarSmokeAgent.java", root / "verification/smoke/ForgeApiProbe.java"]
    if args.scenario == "scaffold-sprint":
        sources.append(root / "verification/smoke/ScaffoldSprintProbe.java")
    subprocess.run([str(javac), "-proc:none", "-source", "8", "-target", "8", "-cp", classpath,
                    "-d", str(classes), *map(str, sources)], check=True)
    agent = sandbox / "smoke-agent.jar"
    with zipfile.ZipFile(agent, "w") as archive:
        archive.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\nPremain-Class: LunarSmokeAgent\n\n")
        for path in classes.rglob("*.class"):
            archive.write(path, path.relative_to(classes).as_posix())
    report = sandbox / "report.txt"
    # runClient asks shadowJar for MCP development names. Preserve the tested SRG artifact.
    properties = (root / "gradle.properties").read_text(encoding="utf-8")
    version = re.search(r"(?m)^[ \t]*mod_version[ \t]*=[ \t]*(\S+)", properties)
    if version is None:
        raise SystemExit("Set mod_version in gradle.properties before running the Forge smoke test")
    artifact = root / "build/libs" / f"FDPClient-{version.group(1)}.jar"
    snapshot = sandbox / "FDPClient-production.jar"
    shutil.copy2(artifact, snapshot)
    from verify_lunar_artifact import utf8_constants
    with zipfile.ZipFile(snapshot) as archive:
        if "func_146119_b" not in utf8_constants(archive.read("net/ccbluex/liquidbounce/injection/lunar/ClientSlider.class")):
            raise SystemExit("Build the production JAR with gradlew.bat build before this test")
    init = sandbox / "smoke.init.gradle"
    quoted = lambda path: "'" + str(path).replace("\\", "/").replace("'", "\\'") + "'"
    probe_args = [quoted("-Dfdp.smoke." + setting) for setting in args.probe_property]
    init.write_text("""allprojects {
    afterEvaluate { p ->
        if (p.tasks.findByName('runClient') != null) {
            p.minecraft.runDir = %s
            p.minecraft.clientJvmArgs.removeAll { it.startsWith('-Dspotify.') }
            p.minecraft.clientJvmArgs += [
                '-javaagent:' + %s,
                '-Dfdp.smoke.forge=true',
                '-Dfdp.smoke.browser=%s',
                '-Dfdp.smoke.scenario=' + %s,
                '-Dfdp.smoke.trace=' + %s,
                '-Dfdp.smoke.report=' + %s,
                '-Dfdp.smoke.probeJar=' + %s,
                '-Duser.home=' + %s
            ]
            p.minecraft.clientJvmArgs += [%s]
            p.tasks.runClient.workingDir = p.file(%s)
            p.tasks.runClient.executable = %s
        }
    }
}
""" % (quoted(game), quoted(agent), str(args.browser).lower(), quoted(args.scenario), quoted(sandbox / "trace.jsonl"), quoted(report), quoted(agent), quoted(home), ", ".join(probe_args), quoted(game), quoted(runtime_java)), encoding="utf-8")
    launcher = root / ("gradlew.bat" if os.name == "nt" else "gradlew")
    command = [str(launcher), "runClient", "--no-daemon", "--console", "plain", "--init-script", str(init)]
    print(f"Sandbox: {sandbox}", flush=True)
    with (sandbox / "stdout.txt").open("wb") as output:
        process = subprocess.Popen(command, cwd=root, stdout=output, stderr=subprocess.STDOUT,
                                   env=dict(os.environ, JAVA_HOME=str(args.jdk)),
                                   creationflags=0x08000200 if os.name == "nt" else 0,
                                   start_new_session=os.name != "nt")
    deadline = time.monotonic() + args.timeout
    try:
        while process.poll() is None and time.monotonic() < deadline:
            if report.exists() and "FAIL" in report.read_text(encoding="utf-8"):
                break
            if any((game / "crash-reports").glob("*.txt")):
                break
            time.sleep(0.5)
    finally:
        if process.poll() is None:
            # The process group belongs to this test launch; no existing game is targeted.
            stop_process(process)
        shutil.copy2(snapshot, artifact)
    text = report.read_text(encoding="utf-8") if report.exists() else "No test report"
    output = (sandbox / "stdout.txt").read_text(encoding="utf-8", errors="replace")
    fatal = [marker for marker in ('Exception in thread "Client thread"', "StackOverflowError",
                                  "java.lang.instrument ASSERTION FAILED") if marker in output]
    trace = sandbox / "trace.jsonl"
    # Startup has no trace producer. Still validate a trace if one was supplied.
    if args.scenario == "startup" and not trace.exists():
        records, trace_error = [], None
    else:
        records, trace_error = read_trace(trace)
    case_results = [record for record in records if record.get("type") == "end"]
    sprint_owner_probe = "probe=sprint-owner" in args.probe_property
    scenario_pass = args.scenario == "startup" or (
        "END PASS" in text and bool(case_results) and all(record.get("ok") is True for record in case_results)
        and any(record.get("type") == "move" for record in records)
        and any(record.get("type") == "action" for record in records)
        and (sprint_owner_probe or any(record.get("type") == "block" for record in records))
    )
    pass_marker = "PASS Forge startup" if args.scenario == "startup" else "PASS Forge scaffold runtime"
    summary = {"exit_code": process.returncode, "pass": process.returncode == 0 and pass_marker in text and scenario_pass and not fatal and trace_error is None,
               "scenario_pass": scenario_pass, "trace_records": len(records), "cases": case_results,
               "trace_error": trace_error,
               "fatal_diagnostics": fatal, "report": text, "sandbox": str(sandbox)}
    (sandbox / "summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))
    return 0 if summary["pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
