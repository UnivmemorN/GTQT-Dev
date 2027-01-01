"""Shared isolated Cleanroom 0.6.13-alpha L3 runner. Phase scripts call run_l3_probe(config).

The probe receives -Dgtqt.<phase>.probe=true on both sides, plus gtqt.probe.port
and gtqt.<phase>.screenshots on the client. Only the isolated copies receive the probe.
"""

from __future__ import annotations

import argparse
from collections.abc import Mapping, Sequence
from dataclasses import dataclass, field
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shlex
import shutil
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time
from zipfile import ZIP_DEFLATED, ZipFile

HERE = Path(__file__).resolve().parent
DEV = HERE.parents[1]
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import client
from client import OFFLINE_ID, USER, materialize, valid
import smoke_cleanroom_pack as smoke
import stage_cleanroom_pack as stg
import verify_batch as batch

JAVA_HOME = Path(r"C:\Program Files\Java\jdk-25.0.3")
JAVA_EXE = JAVA_HOME / "bin/java.exe"
JAVAC_EXE = JAVA_HOME / "bin/javac.exe"
JAVAP_EXE = JAVA_HOME / "bin/javap.exe"
LOADER = DEV / "work/without-pollution/cleanroom-013/instance/cleanroom-0.6.13-alpha.jar"
CLIENT_VERSION_JSON = DEV / (
    "work/full-pack-upstream-refresh/cleanroom-client/0.6.13-alpha/cli-runtime/versions/"
    "1.12.2-Cleanroom-0.6.13-alpha/1.12.2-Cleanroom-0.6.13-alpha.json"
)
ASSET_CACHE = DEV / "work/pack19-client/runtime"
PROBE_COMMON = HERE / "probe/ProbeCommon.java"
RIG_MARKER_FILE = ".gtqt-l3-rig.json"
RIG_MARKER_KIND = "gtqt-l3-ephemeral-rig"
PACK_DIRS = ("mods", "config", "groovy", "scripts", "resources", "pollution", "resourcepacks")
CRASH_MARKER = "This crash report has been saved to:"
BANNED_STARTUP_RECIPE_SUBSTRINGS = (
    "Invalid recipe for recipe map",
    "Found at least one invalid recipe",
    "Ignoring invalid recipes and continuing loading",
    "Tried to register recipe",
    "Recipe duplicate or conflict",
)
ASSET_ERROR_CONTEXT_RE = re.compile(
    r"(?:Exception loading model|ModelLoaderRegistry|FileNotFoundException|Using missing texture|"
    r"unable to load|Unable to resolve|missingno|missing texture|Missing model|/WARN\]|/ERROR\])",
    re.IGNORECASE,
)
VINTAGEFIX_METAITEM_BLOCKSTATE_PROBE_RE = re.compile(
    r"FastFileNotFoundException:\s+[a-z0-9_]+:blockstates/(?:metaitems|material_sets)/",
    re.IGNORECASE,
)


@dataclass(frozen=True)
class L3ProbeConfig:
    """Use a simple phase identifier such as phase2d1.

    Set preflight_ok_marker to gate the client on a successful server probe. A
    preflight_failed_marker is fatal even if observed before the server ready line.
    A packless dry run can compile reflection-only probes. Typed probes need staged
    mods or explicit compile_only_jars.
    """

    phase: str
    probe_source: Path
    default_pack: Path
    default_rig: Path
    default_results: Path
    expected_server_markers: tuple[str, ...] = ()
    expected_client_markers: tuple[str, ...] = ()
    expected_screenshots: tuple[str, ...] = ()
    server_fatal_markers: tuple[str, ...] = ("_SERVER_RIG_FAILED",)
    client_fatal_markers: tuple[str, ...] = ("_SCREENSHOT_FAILED", "GTQT_PACK_CLIENT_FAILED")
    preflight_ok_marker: str | None = None
    preflight_failed_marker: str | None = None
    mod_symbols: Mapping[str, Sequence[str]] = field(default_factory=dict)
    srg_symbols: tuple[str, ...] = ()
    feature_token_re: re.Pattern | None = None
    compile_only_jars: tuple[Path, ...] = ()
    include_common: bool = True


def windows_x64(entry: dict) -> bool:
    if entry["name"].endswith((":natives-windows-arm64", ":natives-windows-x86")):
        return False
    allowed = not entry.get("rules")
    for rule in entry.get("rules", []):
        os_rule = rule.get("os", {})
        if os_rule.get("name", "windows") == "windows" and os_rule.get("arch", "x64") in ("x64", "amd64", "x86_64"):
            allowed = rule["action"] == "allow"
    return allowed


def maven_path(coordinate: str, classifier: str | None = None) -> Path:
    group, artifact, release, *suffix = coordinate.split(":")
    if suffix:
        classifier = suffix[0]
    filename = f"{artifact}-{release}" + (f"-{classifier}" if classifier else "") + ".jar"
    return Path(group.replace(".", "/")) / artifact / release / filename


def load_cleanroom_client_runtime(work_dir: Path, version_file: Path) -> tuple[list[Path], Path, dict]:
    version = json.loads(version_file.read_bytes())
    classpath: list[Path] = []
    libraries = version_file.parents[2] / "libraries"
    native_dir = work_dir / "natives"
    native_dir.mkdir(parents=True, exist_ok=True)
    for lib in version["libraries"]:
        if not windows_x64(lib):
            continue
        downloads = lib["downloads"]
        artifact = downloads.get("artifact")
        if artifact:
            path = libraries / (artifact.get("path") or maven_path(lib["name"]))
            classpath.append(materialize(path, artifact))
        classifier = lib.get("natives", {}).get("windows")
        if classifier:
            native = downloads["classifiers"][classifier]
            archive = materialize(libraries / (native.get("path") or maven_path(lib["name"], classifier)), native)
            with ZipFile(archive) as jar:
                for entry in jar.namelist():
                    if entry.lower().endswith(".dll"):
                        (native_dir / Path(entry).name).write_bytes(jar.read(entry))
    vanilla = version["downloads"]["client"]
    vanilla_dir = version_file.parent.parent / "1.12.2"
    classpath.append(
        materialize(
            version_file.with_suffix(".jar"),
            vanilla,
            (vanilla_dir / "1.12.2.jar", ASSET_CACHE / "vanilla-1.12.2.jar"),
        )
    )
    if not valid(ASSET_CACHE / "assets/indexes" / (version["assets"] + ".json"), version["assetIndex"]):
        raise ValueError("Minecraft asset cache does not match Cleanroom version metadata")
    return classpath, native_dir, version


def compile_probe_jar(
    work_dir: Path, classpath: Sequence[Path], sources: Sequence[Path], jar_name: str,
    compile_only_jars: Sequence[Path] = (),
) -> Path:
    """Compile only the supplied sources. Never append mod JARs to the launcher classpath."""
    if not sources or Path(jar_name).name != jar_name or not jar_name.endswith(".jar"):
        raise ValueError("Supply probe sources and a simple .jar filename")
    for path in (*sources, *compile_only_jars):
        if not path.is_file():
            raise FileNotFoundError(path)
    probe_jar = work_dir / jar_name
    with tempfile.TemporaryDirectory(dir=work_dir, prefix="probe-classes-") as tmp:
        classes = Path(tmp)
        subprocess.run([
            str(JAVAC_EXE), "--release", "8", "-proc:none", "-encoding", "UTF-8",
            "-cp", os.pathsep.join(map(str, (*classpath, *compile_only_jars))),
            "-d", str(classes), *map(str, sources),
        ], check=True)
        outputs = sorted(classes.rglob("*.class"))
        if not outputs:
            raise RuntimeError("javac produced zero probe classes")
        with ZipFile(probe_jar, "x", compression=ZIP_DEFLATED) as archive:
            for path in outputs:
                archive.write(path, path.relative_to(classes).as_posix())
    return probe_jar


def _javap_members(output: str) -> dict[str, set[str]]:
    """Pair each javap declaration with its following descriptor, including overloads."""
    members = {}
    owner = None
    previous = ""
    for line in output.splitlines():
        line = line.strip()
        if line.endswith("{"):
            match = re.search(r"\b(?:class|interface|enum)\s+([^\s<{]+)", line)
            if match:
                owner = match.group(1)
                members[owner] = set()
        elif line == "}":
            owner = None
        elif owner and line.startswith("descriptor:") and previous != "static {};":
            name = previous.partition("(")[0].rstrip(";").split()[-1]
            descriptor = line.split()[-1]
            members[owner].update((name, f"{name}:{descriptor}"))
        previous = line
    return members


def verify_probe_symbols(
    mod_symbols: Mapping[str, Sequence[str]], srg_symbols: Sequence[str], *,
    mods_dir: Path | None = None, jars: Sequence[Path] = (), cleanroom_jar: Path = LOADER,
) -> None:
    """Use declaring binary class names and members like 'getStatus', 'fill:(...Z)I' or 'amount:I'.

    javap checks declared members, including private members used reflectively. TSRG checks
    mapped MC member names only. Neither check predicts runtime transformations or behavior.
    """
    missing = []
    if mod_symbols:
        paths = ([mods_dir / "*"] if mods_dir is not None else []) + list(jars)
        if not paths:
            raise ValueError("Mod symbol checks require mods_dir or explicit jars")
        result = subprocess.run(
            [str(JAVAP_EXE), "-p", "-s", "-classpath", os.pathsep.join(map(str, paths)), *mod_symbols],
            text=True, capture_output=True, errors="replace",
        )
        members = _javap_members(result.stdout)
        for owner, required in mod_symbols.items():
            if owner not in members:
                missing.append(owner)
            for symbol in ((required,) if isinstance(required, str) else required):
                if symbol not in members.get(owner, ()):
                    missing.append(f"{owner}.{symbol}")
        if result.returncode:
            missing.append(f"javap exited {result.returncode}: {result.stderr.strip()}")
    if srg_symbols:
        with ZipFile(cleanroom_jar) as archive:
            mappings = archive.read("deobf_data-1.12.2.tsrg").decode("utf-8")
        names = {line.split()[-1] for line in mappings.splitlines() if line[:1].isspace() and line.strip()}
        missing.extend(symbol for symbol in srg_symbols if symbol not in names)
    if missing:
        raise ValueError("Missing probe symbols: " + ", ".join(missing))


def inspect_png(path: Path) -> dict:
    if not path.is_file():
        return {"exists": False}
    raw = path.read_bytes()
    if len(raw) < 24 or raw[:8] != b"\x89PNG\r\n\x1a\n" or raw[12:16] != b"IHDR":
        return {"exists": True, "validPng": False, "bytes": len(raw)}
    width, height = struct.unpack(">II", raw[16:24])
    return {
        "exists": True,
        "validPng": True,
        "width": width,
        "height": height,
        "bytes": len(raw),
        "sha256": hashlib.sha256(raw).hexdigest(),
    }


def audit_fml_startup_hygiene(
    log_sources: list[tuple[str, Path]], feature_token_re: re.Pattern | None = None,
) -> dict:
    recipe_hygiene_errors: list[dict] = []
    new_feature_asset_errors: list[dict] = []
    seen: set[tuple[str, str, str]] = set()

    for label, path in log_sources:
        if not path.is_file():
            continue
        lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
        for idx, raw_line in enumerate(lines):
            line = raw_line.strip()
            if not line:
                continue
            for token in BANNED_STARTUP_RECIPE_SUBSTRINGS:
                if token in line:
                    key = ("recipe", label, line)
                    if key not in seen:
                        seen.add(key)
                        recipe_hygiene_errors.append({"log": label, "token": token, "line": line})
                    break
            if feature_token_re and feature_token_re.search(line) and not re.search(r"\bGTQT_\w+_(OK|FAILED)\b", line):
                if "duplicate material names across registries" in line or "Skipping UU recipe for material" in line:
                    key = ("media_dup", label, line)
                    if key not in seen:
                        seen.add(key)
                        new_feature_asset_errors.append({"log": label, "line": line})
                    continue
                prev_line = lines[idx - 1].strip() if idx > 0 else ""
                next_line = lines[idx + 1].strip() if idx + 1 < len(lines) else ""
                is_vintagefix_debug_blockstate_probe = (
                    label.endswith("debug.log")
                    and "/ERROR]" not in line
                    and "/WARN]" not in line
                    and "/DEBUG] [VintageFix]: Error loading model block definition" in prev_line
                    and VINTAGEFIX_METAITEM_BLOCKSTATE_PROBE_RE.search(line) is not None
                )
                if is_vintagefix_debug_blockstate_probe:
                    continue
                window = f"{prev_line}\n{line}\n{next_line}"
                if ASSET_ERROR_CONTEXT_RE.search(window):
                    key = ("asset_err", label, line)
                    if key not in seen:
                        seen.add(key)
                        new_feature_asset_errors.append({"log": label, "line": line})

    return {
        "startupRecipeHygieneErrors": recipe_hygiene_errors,
        "newFeatureRegistryAssetErrors": new_feature_asset_errors,
    }


class _ServerWatch:
    """The log pump is the sole writer. The client can check without taking queue entries."""

    def __init__(self, fatal_markers: Sequence[str]):
        self.markers = (CRASH_MARKER, *fatal_markers)
        self.reason = None

    def __call__(self, line: str | None) -> None:
        if self.reason is None:
            if line is None:
                self.reason = "Cleanroom server console closed unexpectedly"
            elif any(marker in line for marker in self.markers):
                self.reason = line.strip()


class _LogTail:
    """Scan only new bytes, retaining enough of the previous read for split markers."""

    def __init__(self, path: Path, markers: Sequence[str]):
        self.path = path
        self.markers = tuple(marker.encode("utf-8") for marker in markers)
        self.overlap = max(map(len, self.markers), default=1) - 1
        self.offset = 0
        self.pending = b""

    def check(self) -> str | None:
        if not self.markers:
            return None
        try:
            with self.path.open("rb") as stream:
                if stream.seek(0, os.SEEK_END) < self.offset:
                    self.offset = 0
                    self.pending = b""
                stream.seek(self.offset)
                data = self.pending + stream.read()
                self.offset = stream.tell()
        except FileNotFoundError:
            return None
        self.pending = data[-self.overlap:] if self.overlap else b""
        for marker in self.markers:
            index = data.find(marker)
            if index >= 0:
                reason = data[index:].split(b"\n", 1)[0].decode("utf-8", errors="replace").strip()
                return f"{self.path.name}: {reason}"
        return None


def wait_server_ready_fail_fast(
    events: queue.Queue, timeout: float, *, preflight_ok_marker: str | None = None,
    preflight_failed_marker: str | None = None, server_fatal_markers: Sequence[str] = (),
) -> str:
    deadline = time.monotonic() + timeout
    last = ""
    ready = None
    preflight_ok = not preflight_ok_marker
    while (remaining := deadline - time.monotonic()) > 0:
        try:
            line = events.get(timeout=remaining)
        except queue.Empty:
            break
        if line is None:
            raise RuntimeError(f"Cleanroom server exited before ready. Last line: {last}")
        last = line.strip()
        if (preflight_failed_marker and preflight_failed_marker in line) or any(
            token in line for token in (CRASH_MARKER, *server_fatal_markers, *BANNED_STARTUP_RECIPE_SUBSTRINGS)
        ):
            raise RuntimeError(last)
        if "For help, type" in line:
            ready = last
        if preflight_ok_marker and preflight_ok_marker in line:
            preflight_ok = True
        if ready and preflight_ok:
            return ready
    waiting = "server ready" if not ready else preflight_ok_marker
    raise TimeoutError(f"Cleanroom server timed out waiting for {waiting}. Last line: {last}")


def validate_runtime_dirs(
    pack_dir: Path,
    rig_dir: Path,
    results_root: Path,
    extra_protected: tuple[Path, ...] = (),
    dev_root: Path = DEV,
) -> tuple[Path, Path, Path]:
    if rig_dir.is_symlink():
        raise ValueError(f"Refusing symlink --rig-dir: {rig_dir}")
    resolved_pack = pack_dir.resolve()
    runtime_protected = (
        LOADER.parent,
        ASSET_CACHE,
        CLIENT_VERSION_JSON.parents[3],
        *extra_protected,
    )
    resolved_results = stg.validate_non_repo_target(
        results_root, "--results-root", extra_protected=runtime_protected, dev_root=dev_root
    )
    resolved_rig = stg.validate_non_repo_target(
        rig_dir, "--rig-dir", extra_protected=runtime_protected, dev_root=dev_root
    )
    if stg.paths_overlap(resolved_rig, resolved_pack):
        raise ValueError(f"Refusing --rig-dir ({resolved_rig}) overlapping --pack ({resolved_pack})")
    if stg.paths_overlap(resolved_rig, resolved_results):
        raise ValueError(f"Refusing --rig-dir ({resolved_rig}) overlapping --results-root ({resolved_results})")
    if stg.paths_overlap(resolved_pack, resolved_results):
        raise ValueError(f"Refusing --results-root ({resolved_results}) overlapping --pack ({resolved_pack})")
    if resolved_rig.exists():
        if not resolved_rig.is_dir():
            raise ValueError(f"--rig-dir exists and is not a directory: {resolved_rig}")
        entries = list(resolved_rig.iterdir())
        if entries and not stg.has_directory_marker(resolved_rig, RIG_MARKER_FILE, RIG_MARKER_KIND):
            raise RuntimeError(
                f"Refusing to delete existing non-empty --rig-dir without {RIG_MARKER_FILE}: {resolved_rig}"
            )
    return resolved_pack, resolved_rig, resolved_results


def _parse_args(config: L3ProbeConfig, argv):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=config.default_pack, help="staged Cleanroom pack directory")
    parser.add_argument("--results-root", type=Path, default=config.default_results, help="verification output root")
    parser.add_argument("--rig-dir", type=Path, default=config.default_rig, help="ephemeral dedicated-server working dir")
    parser.add_argument("--label", default=config.phase, help="verification directory label")
    parser.add_argument("--width", type=int, default=1280, help="hidden-desktop client framebuffer width")
    parser.add_argument("--height", type=int, default=720, help="hidden-desktop client framebuffer height")
    parser.add_argument("--memory-mb", type=int, default=6144, help="client JVM max heap in MiB")
    parser.add_argument("--timeout", type=int, default=600, help="timeout in seconds for each of startup and client")
    parser.add_argument("--prepare-only", action="store_true", help="compile and check probe symbols without launching the game")
    args = parser.parse_args(argv)
    for name in (config.phase, args.label):
        if not re.fullmatch(r"[a-zA-Z0-9_.-]+", name):
            parser.error("Use simple names for phase and label")
    return args


def _prepare_probe(config: L3ProbeConfig, result: Path, pack: Path, classpath: list[Path]) -> Path:
    mods = pack / "server/mods"
    if pack.exists() and not mods.is_dir():
        raise FileNotFoundError(f"Missing staged server mods: {mods}")
    staged = [jar for prefix in ("gregtech", "gtqtcore", "modularui")
              for jar in sorted(mods.glob(prefix + "*.jar"))]
    have_mods = mods.is_dir() or bool(config.compile_only_jars)
    verify_probe_symbols(config.mod_symbols if have_mods else {}, config.srg_symbols,
                         mods_dir=mods if mods.is_dir() else None, jars=config.compile_only_jars)
    sources = [config.probe_source]
    if config.include_common and have_mods:
        sources.insert(0, PROBE_COMMON)
    return compile_probe_jar(result, classpath, sources, f"gtqt-{config.phase}-probe.jar",
                             compile_only_jars=(*staged, *config.compile_only_jars))


def _stage_rig(pack_dir: Path, rig_dir: Path, probe_jar: Path, port: int, phase: str) -> None:
    server_src = pack_dir / "server"
    if rig_dir.exists():
        shutil.rmtree(rig_dir)
    rig_dir.mkdir(parents=True)
    stg.write_directory_marker(rig_dir, RIG_MARKER_FILE, RIG_MARKER_KIND)
    (rig_dir / "eula.txt").write_text("eula=true\n", encoding="ascii")
    batch.verify.stage(server_src, rig_dir)
    for extra in ("pollution", "patchouli_books", "touhou-little-maid-server-pack"):
        if (server_src / extra).is_dir():
            shutil.copytree(server_src / extra, rig_dir / extra)
    shutil.copyfile(probe_jar, rig_dir / "mods" / probe_jar.name)

    (rig_dir / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nlevel-name=cleanroom-{phase}\n"
        "level-type=FLAT\ngenerate-structures=false\nmax-tick-time=-1\nview-distance=6\n"
        "difficulty=0\ngamemode=1\nspawn-monsters=false\nspawn-animals=false\n"
        "online-mode=false\nwhite-list=true\nmax-players=1\nenable-query=false\n"
        "enable-rcon=false\nallow-nether=false\n",
        encoding="ascii",
    )
    batch.write_json(rig_dir / "whitelist.json", [{"name": USER, "uuid": str(OFFLINE_ID)}])


def _client_command(config: L3ProbeConfig, args, port: int, game_dir: Path, probe_jar: Path,
                    classpath: list[Path], native_dir: Path, version: dict) -> list[str]:
    client_src = args.pack / "client"
    client_dir = game_dir.parent
    screenshots_dir = client_dir.parent / "screenshots"
    game_dir.mkdir(parents=True)
    for name in PACK_DIRS:
        if (client_src / name).is_dir():
            shutil.copytree(client_src / name, game_dir / name)
    (game_dir / "mods").mkdir(exist_ok=True)
    shutil.copyfile(probe_jar, game_dir / "mods" / probe_jar.name)
    values = {
        "auth_player_name": USER,
        "version_name": version["id"],
        "game_directory": str(game_dir),
        "assets_root": str(ASSET_CACHE / "assets"),
        "assets_index_name": version["assets"],
        "auth_uuid": OFFLINE_ID.hex,
        "auth_access_token": "offline",
        "user_type": "legacy",
    }
    mc_args = [values.get(arg[2:-1], arg) if arg.startswith("${") else arg
               for arg in shlex.split(version["minecraftArguments"])]
    client_args = [
        "-Xms512m",
        f"-Xmx{args.memory_mb}m",
        "-Dfile.encoding=UTF-8",
        "--enable-native-access=ALL-UNNAMED",
        f"-Djava.library.path={native_dir}",
        f"-Dorg.lwjgl.librarypath={native_dir}",
        f"-Dnet.java.games.input.librarypath={native_dir}",
        f"-Dgtqt.{config.phase}.probe=true",
        f"-Dgtqt.probe.port={port}",
        f"-Dgtqt.{config.phase}.screenshots={screenshots_dir}",
        "-cp",
        os.pathsep.join(map(str, classpath)),
        version["mainClass"],
        *mc_args,
        "--userProperties",
        "{}",
        "--width",
        str(args.width),
        "--height",
        str(args.height),
    ]
    argfile = client_dir / "client.args"
    argfile.write_text("\n".join(json.dumps(a, ensure_ascii=False) for a in client_args) + "\n", encoding="utf-8")
    return [str(JAVA_EXE), "@" + str(argfile)]


def _run_pair(config: L3ProbeConfig, args, result: Path, command: list[str], record: dict) -> None:
    game = result / "client/game"
    client_log = result / "client/client-console.log"
    tails = [_LogTail(path, config.client_fatal_markers) for path in (client_log, game / "logs/latest.log")]
    events = queue.Queue()
    fatal = config.server_fatal_markers
    if config.preflight_failed_marker:
        fatal = (*fatal, config.preflight_failed_marker)
    watch = _ServerWatch(fatal)
    server_cmd = [
        str(JAVA_EXE),
        "-Xms1g",
        "-Xmx6g",
        "-Dfile.encoding=UTF-8",
        "-Dterminal.jline=false",
        "-Dterminal.ansi=false",
        f"-Dgtqt.{config.phase}.probe=true",
        "-jar",
        str(LOADER),
        "nogui",
    ]

    with (result / "console.log").open("w", encoding="utf-8") as srv_out:
        proc = subprocess.Popen(
            server_cmd, cwd=args.rig_dir, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace",
        )
        reader = threading.Thread(target=batch.pump_log, args=(proc, srv_out, events, watch), daemon=True)
        reader.start()

        def abort_check():
            if watch.reason:
                return watch.reason
            if proc.poll() is not None:
                return f"Cleanroom server exited early with code {proc.returncode}"
            for tail in tails:
                reason = tail.check()
                if reason:
                    return reason
            return None

        try:
            record["ready"] = wait_server_ready_fail_fast(
                events, args.timeout, preflight_ok_marker=config.preflight_ok_marker,
                preflight_failed_marker=config.preflight_failed_marker, server_fatal_markers=config.server_fatal_markers,
            )
            print("SERVER READY:", record["ready"], flush=True)
            if reason := abort_check():
                raise RuntimeError(reason)
            record["clientExit"] = client.hidden_client(command, game, client_log, args.timeout, abort_check=abort_check)
            # A client can exit between polls, including immediately after logging a fatal marker.
            if reason := abort_check():
                raise RuntimeError(reason)
            if record["clientExit"] != 0:
                raise RuntimeError(f"Client exited with code {record['clientExit']}; see {client_log}")
            record["joined"] = batch.wait_line(events, USER + " joined the game", 60)
            record["left"] = batch.wait_line(events, USER + " left the game", 60)
            batch.console(proc, "save-all flush")
            record["saved"] = batch.wait_line(events, "Saved the world", 180)
            batch.console(proc, "stop")
            proc.wait(timeout=90)
        finally:
            if proc.poll() is None:
                try:
                    batch.console(proc, "stop")
                    proc.wait(timeout=20)
                except (OSError, subprocess.TimeoutExpired):
                    proc.kill()
                    proc.wait()
            record["serverExit"] = proc.returncode
            reader.join(timeout=10)
            proc.stdout.close()
            try:
                proc.stdin.close()
            except BrokenPipeError:
                pass


def _collect_evidence(config: L3ProbeConfig, args, result: Path, record: dict) -> None:
    for name in ("crash-reports", "logs"):
        source = args.rig_dir / name
        if source.is_dir():
            shutil.copytree(source, result / ("server-" + name))
    game = result / "client/game"
    failures = []
    if any((args.pack / side / "mods" / Path(record["probeJar"]).name).exists() for side in ("server", "client")):
        failures.append("Staged pack contaminated with the temporary probe JAR")
    if record.get("error"):
        failures.append(record["error"])
    sources = []
    for side, console, logs, crashes, expected, fatal, groovy in (
        ("server", result / "console.log", result / "server-logs", result / "server-crash-reports",
         config.expected_server_markers, config.server_fatal_markers, "groovy_server.log"),
        ("client", result / "client/client-console.log", game / "logs", game / "crash-reports",
         config.expected_client_markers, config.client_fatal_markers, "groovy.log"),
    ):
        if side == "server" and config.preflight_failed_marker:
            fatal = (*fatal, config.preflight_failed_marker)
        if record.get(side + "Exit") != 0:
            failures.append(f"{side}Exit={record.get(side + 'Exit')}")
        sources.extend((path.relative_to(result).as_posix(), path)
                       for path in (console, logs / "latest.log", logs / "debug.log", logs / "cleanmix.log"))
        text = "\n".join(path.read_text(encoding="utf-8", errors="replace")
                         for path in (console, logs / "latest.log") if path.is_file())
        record[side + "Receipts"] = list(dict.fromkeys(line.strip() for line in text.splitlines() if "GTQT_" in line))
        for marker in expected:
            if marker not in text:
                failures.append(f"Missing {side} marker: {marker}")
        for marker in fatal:
            if marker in text:
                failures.append(f"Fatal {side} marker: {marker}")
        record[side + "CrashReports"] = smoke.collect_crash_reports(crashes, result)
        record[side + "GroovyErrors"] = smoke.count_groovy_errors(logs / groovy)
        record[side + "GroovyWarnings"] = smoke.count_groovy_warnings(logs / groovy)
        for suffix in ("CrashReports", "GroovyErrors", "GroovyWarnings"):
            if record[side + suffix]:
                failures.append(side + suffix)

    record["screenshots"] = {}
    for name in config.expected_screenshots:
        info = inspect_png(result / "screenshots" / name)
        record["screenshots"][name] = info
        if not info.get("validPng") or (info["width"], info["height"]) != (args.width, args.height):
            failures.append(f"Invalid or missing screenshot {name}: {info}")
    audits = smoke.audit_runtime_log_errors(sources)
    audits.update(audit_fml_startup_hygiene(sources, config.feature_token_re))
    record.update(audits)
    failures.extend(f"{key}={items[:2]}" for key, items in audits.items() if items)
    record["failures"] = failures
    record["passed"] = not failures
    batch.write_json(result / "result.json", record)


def run_l3_probe(config: L3ProbeConfig, argv=None) -> Path:
    """Run the phase CLI, returning the path to prepare-result.json or result.json."""
    args = _parse_args(config, argv)
    args.pack, args.rig_dir, args.results_root = validate_runtime_dirs(args.pack, args.rig_dir, args.results_root)
    if not args.prepare_only and not args.pack.is_dir():
        raise FileNotFoundError(args.pack)
    result = args.results_root / (args.label + "-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f"))
    result.mkdir(parents=True, exist_ok=False)
    classpath, native_dir, version = load_cleanroom_client_runtime(result / "client", CLIENT_VERSION_JSON)
    probe_jar = _prepare_probe(config, result, args.pack, classpath)
    record = {
        "phase": config.phase, "prepareOnly": args.prepare_only, "versionId": version["id"],
        "libraryCount": len(classpath), "probeJar": str(probe_jar), "packDir": str(args.pack),
        "modSymbolsChecked": bool(config.mod_symbols and (args.pack.exists() or config.compile_only_jars)),
        "srgSymbolsChecked": list(config.srg_symbols),
        "probeJarSha256": hashlib.sha256(probe_jar.read_bytes()).hexdigest(),
        "viewport": f"{args.width}x{args.height}",
    }
    if args.prepare_only:
        receipt = result / "prepare-result.json"
        batch.write_json(receipt, record)
        print("PREPARE_OK", receipt, flush=True)
        return receipt

    if not LOADER.is_file():
        raise FileNotFoundError(f"Missing Cleanroom loader: {LOADER}")
    server_mods, client_mods = (args.pack / side / "mods" for side in ("server", "client"))
    if any((mods / probe_jar.name).exists() for mods in (server_mods, client_mods)):
        raise RuntimeError(f"Staged pack already contains {probe_jar.name}")
    record["nothiriumStagingAudit"] = stg.audit_nothirium_stack_isolation(server_mods, client_mods)
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    record["port"] = port
    _stage_rig(args.pack, args.rig_dir, probe_jar, port, config.phase)
    (result / "screenshots").mkdir()
    command = _client_command(config, args, port, result / "client/game", probe_jar, classpath, native_dir, version)
    try:
        _run_pair(config, args, result, command, record)
    except Exception as error:
        record["error"] = str(error)
        raise
    finally:
        _collect_evidence(config, args, result, record)
    if not record["passed"]:
        raise RuntimeError(f"{config.phase} L3 failed: " + "; ".join(record["failures"]))
    print("PASS", result / "result.json", flush=True)
    return result / "result.json"
