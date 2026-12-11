#!/usr/bin/env python3
"""Build (trimmed copy) + compile + run the offline Grim trace replay.

Consumes the client runtime trace.jsonl contract and replays it through
Grim's real MovementCheckRunner/PredictionEngineNormal. Case JSON includes
checkViolations: nonzero violations from every actual CheckManager.checks
instance triggered by the replay event path; --expect-clean fails on any of
them. Checks needing unsynthesized C08, transaction, break/use/combat/chat/
vehicle, or entity events remain unexercised despite a zero snapshot.
Supports --self-test negative controls.

Classpath resolution (fail-closed, provenance printed):
  * --classpath-file FILE: explicit classpath. Text form: one jar/class-dir
    per line ('#' comments allowed). JSON form: {"entries": [{"path": ...,
    "sha256": "..."}]} — every entry's existence is verified and sha256
    checked when present; a mismatch or missing file aborts the run.
  * otherwise: jars resolved from --deps-dir (a local Maven-layout file
    repo) plus the Gradle cache, by pinned artifact names. Missing
    required jars abort the run. Grim :common classes come from the
    trimmed-copy build under --workdir (or --grim-classes when given).
    The packetevents netty-backend classes compiled from
    --packetevents-src (default /tmp/fdp-packetevents) are compiled into
    the workdir by this runner when sources are present.

The Grim checkout itself is NEVER built in place: it is copied to the
workdir, trimmed to :common only, and built there. The checkout must be
at PINNED_GRIM_REV and clean unless --allow-dirty.

Exit codes (java side): 0 ok, 2 --expect-clean found flags,
3 bad-end/unchecked case, 4 malformed trace, 5 --case not present.
"""
import argparse
import glob as globmod
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile

PINNED_GRIM_REV = "078259b1302250793d2ebc2520627818eee664b3"
DEFAULT_JDK21 = "/data/software/android-toolchain/jdk/jdk-21.0.12.1+1"
DEFAULT_GRIM = "/tmp/grim-current"
DEFAULT_WORKDIR = "/tmp/fdp-grim-replay-work"
DEFAULT_DEPS_DIR = "/tmp/fdp-grim-replay-maven"
DEFAULT_PE_SRC = "/tmp/fdp-packetevents"
GRADLE_CACHE = os.path.expanduser("~/.gradle/caches/modules-2/files-2.1")

REQUIRED_JARS = [
    "packetevents-api-*.jar",
    "netty-common-*.jar", "netty-buffer-*.jar", "netty-transport-*.jar",
    "netty-codec-*.jar", "netty-handler-*.jar", "netty-resolver-*.jar",
    "adventure-api-*.jar", "adventure-key-*.jar", "adventure-nbt-*.jar",
    "adventure-text-minimessage-*.jar",
    "examination-api-*.jar",
    "fastutil-*.jar", "gson-*.jar", "guava-*.jar",
    "GrimAPI-1.6.0.14.jar", "grim-internal-1.6.0.14.jar",
    "grim-internal-shims-1.6.0.14.jar",
    "annotations-2*.jar", "configuralize-1.4.1-slim.jar",
    "snakeyaml-2.2.jar", "slf4j-api-*.jar",
    "failureaccess-*.jar", "jspecify-*.jar", "checker-qual-*.jar",
    "error_prone_annotations-*.jar", "j2objc-annotations-*.jar",
]


def run(cmd, cwd=None, env=None, check=True):
    print("+ " + " ".join(cmd), flush=True)
    r = subprocess.run(cmd, cwd=cwd, env=env, text=True,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    if r.stdout:
        print(r.stdout[-8000:], flush=True)
    if check and r.returncode != 0:
        raise SystemExit(f"command failed ({r.returncode}): {' '.join(cmd)}")
    return r


def sha256_of(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def load_classpath_file(path):
    """Return (entries, provenance_lines). Fails loudly on any problem."""
    entries, provenance = [], []
    with open(path) as f:
        text = f.read()
    items = None
    stripped = text.strip()
    if stripped.startswith("{"):
        try:
            doc = json.loads(stripped)
        except json.JSONDecodeError as e:
            raise SystemExit(f"--classpath-file {path}: invalid JSON: {e}")
        items = [(e.get("path"), e.get("sha256")) for e in doc.get("entries", [])]
        provenance.append(f"manifest {path}: {doc.get('generatedBy', '?')}")
    else:
        items = [(ln.strip(), None) for ln in text.splitlines()
                 if ln.strip() and not ln.strip().startswith("#")]
    for p, digest in items:
        if not p:
            raise SystemExit(f"--classpath-file {path}: entry without path")
        if not os.path.exists(p):
            raise SystemExit(f"--classpath-file {path}: missing entry: {p}")
        label = p
        if digest:
            actual = sha256_of(p) if os.path.isfile(p) else None
            if actual != digest:
                raise SystemExit(
                    f"--classpath-file {path}: sha256 mismatch for {p}: "
                    f"expected {digest} got {actual}")
            label += f"  sha256={digest[:12]}…"
        entries.append(p)
        provenance.append("  " + label)
    return entries, provenance


def find_jar(name, roots):
    hits = []
    for root in roots:
        hits += globmod.glob(os.path.join(root, "**", name), recursive=True)
    hits = [h for h in hits if "sources" not in os.path.basename(h)
            and "javadoc" not in os.path.basename(h)]
    return sorted(set(hits))


def resolve_default_classpath(deps_dir, grim_classes, pe_netty_classes):
    roots = [x for x in (deps_dir, GRADLE_CACHE) if x and os.path.isdir(x)]
    parts = [x for x in (grim_classes, pe_netty_classes) if x and os.path.isdir(x)]
    missing = []
    for name in REQUIRED_JARS:
        hits = find_jar(name, roots)
        if not hits:
            missing.append(name)
            continue
        # Highest version wins deterministically (last sorted path).
        parts.append(hits[-1])
    if missing:
        raise SystemExit(
            "missing required jars: " + ", ".join(missing) +
            "\nroots searched: " + ", ".join(roots) +
            "\nSupply --classpath-file or populate --deps-dir.")
    return parts


def compile_pe_netty(jdk21, pe_src, outdir, deps_dir):
    """Compile packetevents netty backend (NettyManagerImpl et al.) only."""
    backend = os.path.join(pe_src, "netty-common/src/main/java",
                           "io", "github", "retrooper", "packetevents",
                           "impl", "netty", "NettyManagerImpl.java")
    if not os.path.isfile(backend):
        raise SystemExit(
            f"packetevents netty backend source missing: {backend}\n"
            "Pass --packetevents-src or supply --classpath-file.")
    roots = [x for x in (deps_dir, GRADLE_CACHE) if x and os.path.isdir(x)]
    jars = []
    for name in ("packetevents-api-*.jar", "netty-common-*.jar",
                 "netty-buffer-*.jar", "netty-transport-*.jar",
                 "netty-codec-*.jar", "annotations-*.jar"):
        hits = find_jar(name, roots)
        if hits:
            jars.append(hits[-1])
    os.makedirs(outdir, exist_ok=True)
    javac = os.path.join(jdk21, "bin/javac")
    src_root = os.path.join(
        pe_src, "netty-common/src/main/java/io/github/retrooper/packetevents/impl/netty")
    srcs = globmod.glob(os.path.join(src_root, "**/*.java"), recursive=True)
    run([javac, "-cp", ":".join(jars), "-d", outdir] + sorted(srcs))


def build_trimmed_grim(checkout, workdir, jdk21, deps_dir):
    """Copy checkout -> workdir/grim, trim to :common, build there."""
    dest = os.path.join(workdir, "grim")
    if os.path.isdir(dest):
        shutil.rmtree(dest)
    shutil.copytree(checkout, dest,
                    ignore=shutil.ignore_patterns(".git", "build", ".gradle"))
    settings = os.path.join(dest, "settings.gradle.kts")
    with open(settings) as f:
        lines = f.readlines()
    # Simpler deterministic trim: keep everything up to the first include(
    # line's block, then append the single include.
    head, seen_include = [], False
    for ln in lines:
        if ln.strip().startswith("include("):
            if not seen_include:
                seen_include = True
                head.append('include("common")\n')
            continue
        if not seen_include:
            head.append(ln)
    with open(settings, "w") as f:
        f.writelines(head)
    # Local file repo first (packetevents snapshot lives there), cache fallback.
    init = os.path.join(workdir, "bridge-init.gradle.kts")
    with open(init, "w") as f:
        f.write("allprojects {\n    repositories {\n"
                f'        maven {{ url = uri("file://{os.path.abspath(deps_dir)}/") }}\n'
                "    }\n}\n")
    env = dict(os.environ, JAVA_HOME=jdk21)
    run(["./gradlew", ":common:compileJava", "--console=plain",
         f"--init-script={init}"], cwd=dest, env=env)
    return dest


def compile_replay(jdk21, cp, outdir):
    javac = os.path.join(jdk21, "bin/javac")
    src = os.path.join(os.path.dirname(os.path.abspath(__file__)), "GrimTraceReplay.java")
    os.makedirs(outdir, exist_ok=True)
    run([javac, "-cp", ":".join(cp), "-d", outdir, src])


def run_replay(jdk21, cp, trace, revision, max_frames=None, expect_clean=False,
               diagnostics=False, case=None):
    java = os.path.join(jdk21, "bin/java")
    cmd = [java, "-DGrimPlatformOverride=bukkit", "-cp", ":".join(cp),
           "ac.grim.grimac.replay.GrimTraceReplay",
           "--trace", trace, "--grim-revision", revision]
    if max_frames:
        cmd += ["--max-frames", str(max_frames)]
    if case:
        cmd += ["--case", case]
    if expect_clean:
        cmd += ["--expect-clean"]
    if diagnostics:
        cmd += ["--diagnostics"]
    r = subprocess.run(cmd, text=True, stdout=subprocess.PIPE,
                       stderr=subprocess.STDOUT)
    print(r.stdout, flush=True)
    return r.returncode, r.stdout


def parse_cases(out):
    cases = []
    for line in out.splitlines():
        line = line.strip()
        if line.startswith('{"type":"case"'):
            try:
                cases.append(json.loads(line))
            except json.JSONDecodeError:
                pass
    return cases


def self_test(jdk21, cp, scratch):
    print(f"self-test scratch: {scratch}")
    rev = PINNED_GRIM_REV
    platform = [[x, 64, z, "stone"] for x in range(-2, 3) for z in range(-2, 3)]

    os.makedirs(scratch, exist_ok=True)

    def write(name, records):
        p = os.path.join(scratch, name)
        with open(p, "w") as f:
            for r in records:
                f.write(json.dumps(r) + "\n")
        return p

    def begin(case, x=0.5, y=65.0, z=0.5):
        return {"type": "begin", "case": case, "x": x, "y": y, "z": z,
                "yaw": 0.0, "pitch": 0.0, "ground": True, "sprint": False,
                "motionX": 0.0, "motionY": -0.0784000015258789, "motionZ": 0.0,
                "blocks": platform}

    def move(case, x, y, z, ground=True, moving=True, rotating=False):
        return {"type": "move", "case": case, "x": x, "y": y, "z": z,
                "yaw": 0.0, "pitch": 0.0, "ground": ground,
                "moving": moving, "rotating": rotating}

    def end(case, ticks=20):
        return {"type": "end", "case": case, "ticks": ticks, "ok": True,
                "assert": {"placedServerBlocks": 0}}

    results = {}

    # (a) stationary on platform: identical ground moves -> expect clean, frames>0
    recs = [begin("stationary")]
    for _ in range(20):
        recs.append(move("stationary", 0.5, 65.0, 0.5))
    recs.append(end("stationary"))
    p = write("stationary.jsonl", recs)
    code, out = run_replay(jdk21, cp, p, rev, expect_clean=True)
    cases = parse_cases(out)
    ok = code == 0 and cases and cases[0]["checkedFrames"] > 0 and cases[0]["simulationViolations"] == 0
    results["stationary_clean"] = (ok, cases[0] if cases else {"raw_exit": code})

    # (b) duplicate sprint: START x4 -> BadPacketsF must flag (exempt absorbs first dup)
    recs = [begin("dup-sprint")]
    for _i in range(4):
        recs.append({"type": "action", "case": "dup-sprint", "sprint": True})
        recs.append(move("dup-sprint", 0.5, 65.0, 0.5))
    recs.append(end("dup-sprint", 5))
    p = write("dup-sprint.jsonl", recs)
    code, out = run_replay(jdk21, cp, p, rev)
    cases = parse_cases(out)
    f = cases[0]["badPacketsFViolations"] if cases else 0
    ok = f > 0
    results["duplicate_sprint_flags"] = (ok, cases[0] if cases else {"raw_exit": code})

    # (c) injected teleport: normal moves then +0.5 x -> PredictionEngine offset must flag Simulation
    recs = [begin("teleport")]
    for _ in range(10):
        recs.append(move("teleport", 0.5, 65.0, 0.5))
    recs.append(move("teleport", 1.0, 65.0, 0.5))  # +0.5 in one tick
    for _ in range(5):
        recs.append(move("teleport", 1.0, 65.0, 0.5))
    recs.append(end("teleport", 16))
    p = write("teleport.jsonl", recs)
    code, out = run_replay(jdk21, cp, p, rev)
    cases = parse_cases(out)
    s = cases[0]["simulationViolations"] if cases else 0
    ok = s > 0
    results["displacement_flags"] = (ok, cases[0] if cases else {"raw_exit": code})

    code, out = run_replay(jdk21, cp, p, rev, max_frames=5, expect_clean=True)
    cases = parse_cases(out)
    ok = code == 0 and cases and cases[0]["frames"] == 5 and cases[0]["checkedFrames"] == 5
    results["frame_limit_stops_prediction"] = (ok, cases[0] if cases else {"raw_exit": code})
    p = write("freecam-suppress.jsonl", [begin("freecam-suppress"), end("freecam-suppress", 0)])
    code, out = run_replay(jdk21, cp, p, rev, expect_clean=True, case="freecam-suppress")
    cases = parse_cases(out)
    ok = code == 0 and cases and cases[0]["checkedFrames"] == 0 and cases[0]["endOk"] is True
    results["allowed_unchecked_freecam"] = (ok, cases[0] if cases else {"raw_exit": code})

    p = write("unchecked.jsonl", [begin("unchecked"), end("unchecked", 0)])
    code, out = run_replay(jdk21, cp, p, rev, case="unchecked")
    cases = parse_cases(out)
    ok = code == 3 and cases and cases[0]["checkedFrames"] == 0
    results["disallowed_unchecked_case_fails"] = (ok, cases[0] if cases else {"raw_exit": code})

    print("\n=== self-test summary ===")
    all_ok = True
    for name, (ok, info) in results.items():
        print(f"{name}: {'PASS' if ok else 'FAIL'}  {info}")
        all_ok = all_ok and ok
    print("SELF-TEST:", "PASS" if all_ok else "FAIL")
    return 0 if all_ok else 1


def main():
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--trace", help="trace.jsonl to replay")
    ap.add_argument("--grim-checkout", default=DEFAULT_GRIM,
                    help="Grim source checkout (pinned rev, clean; built only in a trimmed copy)")
    ap.add_argument("--classpath-file",
                    help="explicit classpath: text (one entry/line) or JSON manifest with sha256")
    ap.add_argument("--deps-dir", default=DEFAULT_DEPS_DIR,
                    help="local Maven-layout repo for default jar resolution")
    ap.add_argument("--grim-classes",
                    help="prebuilt Grim :common classes+resources dir; skips Grim build with --skip-build")
    ap.add_argument("--packetevents-src", default=DEFAULT_PE_SRC,
                    help="packetevents source tree for the netty backend compile")
    ap.add_argument("--jdk21", default=DEFAULT_JDK21)
    ap.add_argument("--workdir", default=DEFAULT_WORKDIR,
                    help="scratch root for trimmed Grim copy + pe-netty classes")
    ap.add_argument("--max-frames", type=int, default=None)
    ap.add_argument("--case", default=None,
                    help="replay only this case (default: all); exit 5 if absent")
    ap.add_argument("--expect-clean", action="store_true",
                    help="exit 2 when any triggered check violation fires")
    ap.add_argument("--diagnostics", action="store_true",
                    help="per-frame actual/predicted diagnostics JSON")
    ap.add_argument("--self-test", action="store_true")
    ap.add_argument("--allow-dirty", action="store_true",
                    help="warn instead of failing on dirty/mismatched Grim checkout")
    ap.add_argument("--skip-build", action="store_true",
                    help="skip Grim compile; requires --classpath-file or --grim-classes")
    ap.add_argument("--keep-workdir", action="store_true",
                    help="retain the per-invocation temp dir (javac out + self-test scratch)")
    args = ap.parse_args()

    revision = "unknown"
    git = shutil.which("git")
    if git and os.path.isdir(os.path.join(args.grim_checkout, ".git")):
        r = subprocess.run([git, "-C", args.grim_checkout, "rev-parse", "HEAD"],
                           capture_output=True, text=True)
        revision = r.stdout.strip() or "unknown"
        dirty = subprocess.run([git, "-C", args.grim_checkout, "status", "--porcelain"],
                               capture_output=True, text=True).stdout.strip()
        if revision != PINNED_GRIM_REV or dirty:
            msg = (f"WARNING: Grim checkout revision={revision} "
                   f"pinned={PINNED_GRIM_REV} dirty={bool(dirty)}")
            print(msg)
            if not args.allow_dirty:
                raise SystemExit(msg + "\nPass --allow-dirty to proceed, or fix the checkout.")
    print(f"Grim revision: {revision}")

    with tempfile.TemporaryDirectory(prefix="fdp-grim-replay-") as tmp:
        java_out = os.path.join(tmp, "replay-classes")

        if args.classpath_file:
            cp, provenance = load_classpath_file(args.classpath_file)
            print("classpath provenance (--classpath-file):")
            for ln in provenance:
                print(ln)
        else:
            grim_classes = None
            if not args.skip_build:
                copy_root = build_trimmed_grim(args.grim_checkout, args.workdir, args.jdk21, args.deps_dir)
                grim_classes = os.path.join(copy_root, "common/build/classes/java/main")
                grim_res = os.path.join(copy_root, "common/build/resources/main")
            else:
                grim_classes = args.grim_classes or os.path.join(
                    args.workdir, "grim/common/build/classes/java/main")
                grim_res = os.path.join(os.path.dirname(grim_classes),
                                        "../resources/main")
            pe_classes = os.path.join(tmp, "pe-netty/classes")
            compile_pe_netty(args.jdk21, args.packetevents_src, pe_classes, args.deps_dir)
            cp = resolve_default_classpath(args.deps_dir, grim_classes, pe_classes)
            if grim_res and os.path.isdir(grim_res):
                cp.insert(1, os.path.normpath(grim_res))
            print("classpath entries (default resolution):")
            for p in cp:
                print("  " + p)

        compile_replay(args.jdk21, cp, java_out)
        cp_run = [java_out] + cp

        if args.self_test:
            code = self_test(args.jdk21, cp_run, os.path.join(tmp, "selftest"))
        else:
            if not args.trace:
                ap.error("--trace is required unless --self-test")
            code, _out = run_replay(args.jdk21, cp_run, args.trace, revision,
                                    max_frames=args.max_frames,
                                    expect_clean=args.expect_clean,
                                    diagnostics=args.diagnostics, case=args.case)
        if args.keep_workdir:
            keep = os.path.join(args.workdir, "last-run")
            if os.path.isdir(keep):
                shutil.rmtree(keep)
            shutil.copytree(tmp, keep)
            print(f"workdir retained at {keep} (delete manually)")
        raise SystemExit(code)


if __name__ == "__main__":
    main()
