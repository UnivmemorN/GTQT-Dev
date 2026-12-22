"""Non-shipped Cleanroom 0.6.13-alpha L3 acceptance runner for Thermal & Pressure Phase 2D-1.

Compiles `probe/Phase2D1ThermalPressureProbe.java` into an ephemeral JAR injected ONLY into isolated server/client
runtime directories (never into staged `pack/`), runs loopback server + 1280x720 hidden-desktop client
(`client.hidden_client`), enforces FML startup recipe/material/asset log hygiene checks, verifies MTE 841
(External Heat Exchange Module) & MTE 842 (External Cold Exchange Module) registrations, survival crafting recipes,
inset non-coverable housing, default-off & deterministic 1:1 exclusive controller lease (`CONFLICT`), live EBF
temperature-weighted sensible preheat rebate (zero coil temperature inflation, zero credit on blocked muffler or
disable), live VacuumFreezer & laser-powered MegaVacuumFreezer closed 1:1 L2 refrigerant exchange (`HOT_OUTPUT_FULL`
cutoff, `OUTPUT_BLOCKED` -> `VOID_FLUIDS` recovery, `WRONG_MAP` veto on non-vacuum maps), and 3 native 1280x720 FBO
`.png` MUI2 screenshots.
"""

from __future__ import annotations

import argparse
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
import threading
import time
from zipfile import ZIP_DEFLATED, ZipFile

HERE = Path(__file__).resolve().parent
DEV = HERE.parents[1]
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

from client import OFFLINE_ID, USER, hidden_client, materialize, valid
import smoke_cleanroom_pack as smoke
import stage_cleanroom_pack as stg
import verify_batch as batch

JAVA_HOME = Path(r"C:\Program Files\Java\jdk-25.0.3")
JAVA_EXE = JAVA_HOME / "bin/java.exe"
JAVAC_EXE = JAVA_HOME / "bin/javac.exe"
LOADER = DEV / "work/without-pollution/cleanroom-013/instance/cleanroom-0.6.13-alpha.jar"
CLIENT_VERSION_JSON = DEV / (
    "work/full-pack-upstream-refresh/cleanroom-client/0.6.13-alpha/cli-runtime/versions/"
    "1.12.2-Cleanroom-0.6.13-alpha/1.12.2-Cleanroom-0.6.13-alpha.json"
)
ASSET_CACHE = DEV / "work/pack19-client/runtime"
PROBE_SOURCE = HERE / "probe/Phase2D1ThermalPressureProbe.java"
PROBE_JAR_NAME = "gtqt-phase2d1-thermal-pressure-probe.jar"

DEFAULT_PACK = DEV / "work/tp-phase2d1-l3/pack"
DEFAULT_RESULTS = DEV / "work/tp-phase2d1-l3/verification"
DEFAULT_RIG = DEV / "work/tp-phase2d1-l3/rig"
RIG_MARKER_FILE = ".gtqt-phase2d1-rig.json"
RIG_MARKER_KIND = "gtqt-phase2d1-ephemeral-rig"
WORLD = "cleanroom-phase2d1"
PACK_DIRS = ("mods", "config", "groovy", "scripts", "resources", "pollution", "resourcepacks")

EXPECTED_SCREENSHOTS = (
    "01_external_heat_exchange_ebf_active_mui2.png",
    "02_external_cold_exchange_mega_vf_active_mui2.png",
    "03_external_cold_exchange_hot_full_mui2.png",
)

EXPECTED_SERVER_MARKERS = (
    "GTQT_PHASE2D1_REGISTRY_RECIPES_OK ",
    "GTQT_PHASE2D1_RIG_BUILT ",
    "GTQT_PHASE2D1_EBF_HEAT_EXCHANGE_OK ",
    "GTQT_PHASE2D1_VF_COLD_EXCHANGE_OK ",
    "GTQT_PHASE2D1_MEGA_VF_LASER_EXCHANGE_OK ",
    "GTQT_PHASE2D1_SERVER_RIG_OK ",
)

EXPECTED_CLIENT_MARKERS = (
    "GTQT_PHASE2D1_SCREENSHOT_OK file=01_external_heat_exchange_ebf_active_mui2.png ",
    "GTQT_PHASE2D1_SCREENSHOT_OK file=02_external_cold_exchange_mega_vf_active_mui2.png ",
    "GTQT_PHASE2D1_SCREENSHOT_OK file=03_external_cold_exchange_hot_full_mui2.png ",
    "GTQT_PACK_CLIENT_OK phase=phase2d1 user=" + USER,
    "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
    "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
)

BANNED_STARTUP_RECIPE_SUBSTRINGS = (
    "Invalid recipe for recipe map",
    "Found at least one invalid recipe",
    "Ignoring invalid recipes and continuing loading",
    "Tried to register recipe",
    "Recipe duplicate or conflict",
)

NEW_TOKEN_RE = re.compile(
    r"(?:external_heat_exchange_module|external_cold_exchange_module|external_thermal_exchange)",
    re.IGNORECASE,
)
ASSET_ERROR_CONTEXT_RE = re.compile(
    r"(?:Exception loading model|ModelLoaderRegistry|FileNotFoundException|Using missing texture|"
    r"unable to load|Unable to resolve|missingno|missing texture|Missing model|/WARN\]|/ERROR\])",
    re.IGNORECASE,
)
VINTAGEFIX_METAITEM_BLOCKSTATE_PROBE_RE = re.compile(
    r"FastFileNotFoundException:\s+[a-z0-9_]+:blockstates/metaitems/",
    re.IGNORECASE,
)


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


def compile_probe_jar(work_dir: Path, classpath: list[Path]) -> Path:
    if not PROBE_SOURCE.is_file():
        raise FileNotFoundError(f"Missing probe source: {PROBE_SOURCE}")
    classes_dir = work_dir / "probe-classes"
    if classes_dir.exists():
        shutil.rmtree(classes_dir)
    classes_dir.mkdir(parents=True)
    subprocess.run(
        [
            str(JAVAC_EXE),
            "--release",
            "8",
            "-proc:none",
            "-encoding",
            "UTF-8",
            "-cp",
            os.pathsep.join(map(str, classpath)),
            "-d",
            str(classes_dir),
            str(PROBE_SOURCE),
        ],
        check=True,
    )
    probe_jar = work_dir / PROBE_JAR_NAME
    if probe_jar.exists():
        probe_jar.unlink()
    class_files = sorted(classes_dir.rglob("*.class"))
    if not class_files:
        raise RuntimeError("javac produced zero .class files for Phase2D1ThermalPressureProbe.java")
    with ZipFile(probe_jar, "x", compression=ZIP_DEFLATED) as archive:
        for cls_file in class_files:
            archive.write(cls_file, cls_file.relative_to(classes_dir).as_posix())
    return probe_jar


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


def audit_fml_startup_hygiene(log_sources: list[tuple[str, Path]]) -> dict:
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
            if NEW_TOKEN_RE.search(line) and "GTQT_PHASE2D1_" not in line:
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


def wait_server_ready_fail_fast(events: queue.Queue, timeout: float) -> str:
    deadline = time.monotonic() + timeout
    last = ""
    while time.monotonic() < deadline:
        try:
            line = events.get(timeout=min(2.0, max(0.01, deadline - time.monotonic())))
        except queue.Empty:
            continue
        if line is None:
            raise RuntimeError(f"Cleanroom server exited before ready. Last line: {last.strip()}")
        last = line
        stripped = line.strip()
        if "[minecraft/MinecraftServer]: This crash report has been saved to:" in stripped:
            raise RuntimeError(stripped)
        for token in BANNED_STARTUP_RECIPE_SUBSTRINGS:
            if token in stripped:
                raise RuntimeError(f"FML startup recipe hygiene failure ({token}): {stripped}")
        if "For help, type" in stripped:
            return stripped
    raise TimeoutError(f"Cleanroom server timed out waiting for ready. Last line: {last.strip()}")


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
    resolved_results = stg.validate_non_repo_target(
        results_root, "--results-root", extra_protected=extra_protected, dev_root=dev_root
    )
    runtime_protected = (
        LOADER.parent,
        ASSET_CACHE,
        CLIENT_VERSION_JSON.parents[3],
        *extra_protected,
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


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=DEFAULT_PACK, help="staged Cleanroom pack directory")
    parser.add_argument("--results-root", type=Path, default=DEFAULT_RESULTS, help="verification output root")
    parser.add_argument("--rig-dir", type=Path, default=DEFAULT_RIG, help="ephemeral dedicated-server working dir")
    parser.add_argument("--label", default="phase2d1-thermal-pressure", help="verification directory label")
    parser.add_argument("--width", type=int, default=1280, help="hidden-desktop client framebuffer width")
    parser.add_argument("--height", type=int, default=720, help="hidden-desktop client framebuffer height")
    parser.add_argument("--memory-mb", type=int, default=6144, help="client JVM max heap in MiB")
    parser.add_argument("--timeout", type=int, default=600, help="client hidden-desktop timeout in seconds")
    parser.add_argument("--prepare-only", action="store_true", help="dry-compile probe JAR without launching JVMs")
    return parser.parse_args(argv)


def main(argv=None) -> None:
    args = parse_args(argv)
    if args.prepare_only:
        results_root = stg.validate_non_repo_target(args.results_root, "--results-root")
    else:
        pack_dir, rig_dir, results_root = validate_runtime_dirs(args.pack, args.rig_dir, args.results_root)
    results_root.mkdir(parents=True, exist_ok=True)
    result = results_root / (f"{args.label}-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f"))
    result.mkdir(parents=True, exist_ok=False)

    client_dir = result / "client"
    client_dir.mkdir(parents=True)
    classpath, native_dir, version = load_cleanroom_client_runtime(client_dir, CLIENT_VERSION_JSON.resolve(strict=True))
    probe_jar = compile_probe_jar(result, classpath)
    probe_sha = hashlib.sha256(probe_jar.read_bytes()).hexdigest()

    if args.prepare_only:
        summary = {
            "prepareOnly": True,
            "versionId": version["id"],
            "libraryCount": len(classpath),
            "probeJar": str(probe_jar),
            "probeJarSha256": probe_sha,
            "viewport": f"{args.width}x{args.height}",
        }
        (result / "prepare-result.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
        print(f"PREPARE_OK probe={probe_jar} sha256={probe_sha} libs={len(classpath)}")
        return

    pack_dir = pack_dir.resolve(strict=True)
    if not LOADER.is_file():
        raise FileNotFoundError(f"Missing Cleanroom loader: {LOADER}")
    server_src = pack_dir / "server"
    client_src = pack_dir / "client"
    if (server_src / "mods" / PROBE_JAR_NAME).exists() or (client_src / "mods" / PROBE_JAR_NAME).exists():
        raise RuntimeError(f"Shipped staged pack must never contain {PROBE_JAR_NAME}: {pack_dir}")

    if rig_dir.exists():
        shutil.rmtree(rig_dir)
    rig_dir.mkdir(parents=True)
    stg.write_directory_marker(rig_dir, RIG_MARKER_FILE, RIG_MARKER_KIND)
    (rig_dir / "eula.txt").write_text("eula=true\n", encoding="ascii")
    batch.verify.stage(server_src, rig_dir)
    for extra in ("pollution", "patchouli_books", "touhou-little-maid-server-pack"):
        if (server_src / extra).is_dir():
            shutil.copytree(server_src / extra, rig_dir / extra)
    shutil.copyfile(probe_jar, rig_dir / "mods" / PROBE_JAR_NAME)

    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]

    (rig_dir / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nlevel-name={WORLD}\n"
        "level-type=FLAT\ngenerate-structures=false\nmax-tick-time=-1\nview-distance=6\n"
        "difficulty=0\ngamemode=1\nspawn-monsters=false\nspawn-animals=false\n"
        "online-mode=false\nwhite-list=true\nmax-players=1\nenable-query=false\n"
        "enable-rcon=false\nallow-nether=false\n",
        encoding="ascii",
    )
    batch.write_json(rig_dir / "whitelist.json", [{"name": USER, "uuid": str(OFFLINE_ID)}])

    game_dir = client_dir / "game"
    game_dir.mkdir(parents=True)
    for name in PACK_DIRS:
        if (client_src / name).is_dir():
            shutil.copytree(client_src / name, game_dir / name)
    (game_dir / "mods").mkdir(exist_ok=True)
    shutil.copyfile(probe_jar, game_dir / "mods" / PROBE_JAR_NAME)

    screenshots_dir = result / "screenshots"
    screenshots_dir.mkdir(parents=True)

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
    mc_args = [values.get(arg[2:-1], arg) if arg.startswith("${") else arg for arg in shlex.split(version["minecraftArguments"])]
    client_args = [
        "-Xms512m",
        f"-Xmx{args.memory_mb}m",
        "-Dfile.encoding=UTF-8",
        "--enable-native-access=ALL-UNNAMED",
        f"-Djava.library.path={native_dir}",
        f"-Dorg.lwjgl.librarypath={native_dir}",
        f"-Dnet.java.games.input.librarypath={native_dir}",
        "-Dgtqt.phase2d1.probe=true",
        f"-Dgtqt.probe.port={port}",
        f"-Dgtqt.phase2d1.screenshots={screenshots_dir}",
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

    server_console_log = result / "console.log"
    server_log = result / "server.log"
    client_console_log = client_dir / "client-console.log"
    client_latest_log = result / "client-latest.log"
    events: queue.Queue = queue.Queue()
    server_cmd = [
        str(JAVA_EXE),
        "-Xms1g",
        "-Xmx6g",
        "-Dfile.encoding=UTF-8",
        "-Dterminal.jline=false",
        "-Dterminal.ansi=false",
        "-Dgtqt.phase2d1.probe=true",
        "-jar",
        str(LOADER),
        "nogui",
    ]

    record: dict = {
        "loader": "0.6.13-alpha",
        "packDir": str(pack_dir),
        "probeJarSha256": probe_sha,
        "viewport": f"{args.width}x{args.height}",
        "port": port,
        "nothiriumStagingAudit": stg.audit_nothirium_stack_isolation(server_src / "mods", client_src / "mods"),
        "passed": False,
    }
    run_error: Exception | None = None

    with server_console_log.open("w", encoding="utf-8") as srv_out:
        proc = subprocess.Popen(
            server_cmd,
            cwd=rig_dir,
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
        reader = threading.Thread(target=batch.pump_log, args=(proc, srv_out, events), daemon=True)
        reader.start()
        try:
            ready = wait_server_ready_fail_fast(events, 600)
            record["ready"] = ready
            print("SERVER READY:", ready, flush=True)

            client_rc = hidden_client([str(JAVA_EXE), "@" + str(argfile)], game_dir, client_console_log, args.timeout)
            record["clientExit"] = client_rc
            if client_rc != 0:
                raise RuntimeError(f"Hidden-desktop client exited with code {client_rc}; see {client_console_log}")

            record["joined"] = batch.wait_line(events, USER + " joined the game", 60)
            record["left"] = batch.wait_line(events, USER + " left the game", 60)

            batch.console(proc, "save-all flush")
            record["saved"] = batch.wait_line(events, "Saved the world", 180)
            batch.console(proc, "stop")
            srv_rc = proc.wait(timeout=90)
            record["serverExit"] = srv_rc
            if srv_rc != 0:
                raise RuntimeError(f"Cleanroom server exited with code {srv_rc}")
        except Exception as err:
            record["error"] = str(err)
            run_error = err
        finally:
            if proc.poll() is None:
                try:
                    batch.console(proc, "stop")
                    proc.wait(timeout=20)
                except Exception:
                    proc.kill()
                    proc.wait()
            if "serverExit" not in record and proc.poll() is not None:
                record["serverExit"] = proc.returncode
            reader.join(timeout=10)
            proc.stdout.close()
            proc.stdin.close()
            for sub in ("crash-reports", "logs"):
                if (rig_dir / sub).is_dir():
                    shutil.copytree(rig_dir / sub, result / ("server-" + sub), dirs_exist_ok=True)
            if (result / "server-logs" / "latest.log").is_file():
                shutil.copyfile(result / "server-logs" / "latest.log", server_log)
            elif server_console_log.is_file():
                shutil.copyfile(server_console_log, server_log)
            if (game_dir / "logs" / "latest.log").is_file():
                shutil.copyfile(game_dir / "logs" / "latest.log", client_latest_log)
            elif client_console_log.is_file():
                shutil.copyfile(client_console_log, client_latest_log)

            srv_text = "\n".join(
                p.read_text(encoding="utf-8", errors="replace")
                for p in (server_console_log, server_log)
                if p.is_file()
            )
            cli_text = "\n".join(
                p.read_text(encoding="utf-8", errors="replace")
                for p in (client_console_log, client_latest_log)
                if p.is_file()
            )

            record["missingServerMarkers"] = [m for m in EXPECTED_SERVER_MARKERS if m not in srv_text]
            record["missingClientMarkers"] = [m for m in EXPECTED_CLIENT_MARKERS if m not in cli_text]
            record["serverPhase2D1Receipts"] = list(
                dict.fromkeys(line.strip() for line in srv_text.splitlines() if "GTQT_PHASE2D1_" in line)
            )
            record["clientPhase2D1Receipts"] = list(
                dict.fromkeys(
                    line.strip()
                    for line in cli_text.splitlines()
                    if "GTQT_PHASE2D1_" in line or "GTQT_PACK_CLIENT_" in line
                )
            )
            screenshots_audit = {name: inspect_png(screenshots_dir / name) for name in EXPECTED_SCREENSHOTS}
            record["screenshots"] = screenshots_audit

            server_groovy_log = result / "server-logs" / "groovy_server.log"
            client_groovy_log = game_dir / "logs" / "groovy.log"
            record["groovyServerErrors"] = smoke.count_groovy_errors(server_groovy_log)
            record["groovyClientErrors"] = smoke.count_groovy_errors(client_groovy_log)
            record["groovyServerWarnings"] = smoke.count_groovy_warnings(server_groovy_log)
            record["groovyClientWarnings"] = smoke.count_groovy_warnings(client_groovy_log)
            record["serverCrashReports"] = smoke.collect_crash_reports(result / "server-crash-reports", result)
            record["clientCrashReports"] = smoke.collect_crash_reports(game_dir / "crash-reports", result)

            hygiene_sources = [
                ("server.log", server_log),
                ("console.log", server_console_log),
                ("server-logs/latest.log", result / "server-logs" / "latest.log"),
                ("server-logs/debug.log", result / "server-logs" / "debug.log"),
                ("server-logs/cleanmix.log", result / "server-logs" / "cleanmix.log"),
                ("client-latest.log", client_latest_log),
                ("client-console.log", client_console_log),
                ("client/game/logs/latest.log", game_dir / "logs" / "latest.log"),
                ("client/game/logs/debug.log", game_dir / "logs" / "debug.log"),
                ("client/game/logs/cleanmix.log", game_dir / "logs" / "cleanmix.log"),
            ]
            record.update(smoke.audit_runtime_log_errors(hygiene_sources))
            record.update(audit_fml_startup_hygiene(hygiene_sources))

            failures: list[str] = []
            if record.get("error"):
                failures.append(f"runtime error: {record['error']}")
            if record.get("serverExit") != 0:
                failures.append(f"serverExit={record.get('serverExit')}")
            if record.get("clientExit") != 0:
                failures.append(f"clientExit={record.get('clientExit')}")
            if record["missingServerMarkers"]:
                failures.append(f"missingServerMarkers={record['missingServerMarkers']}")
            if record["missingClientMarkers"]:
                failures.append(f"missingClientMarkers={record['missingClientMarkers']}")
            if "GTQT_PHASE2D1_SERVER_RIG_FAILED" in srv_text:
                failures.append("GTQT_PHASE2D1_SERVER_RIG_FAILED present in server logs")
            if "GTQT_PHASE2D1_SCREENSHOT_FAILED" in cli_text:
                failures.append("GTQT_PHASE2D1_SCREENSHOT_FAILED present in client logs")
            for name, info in screenshots_audit.items():
                if not info.get("validPng"):
                    failures.append(f"invalid or missing screenshot {name}: {info}")
                elif info.get("width") != args.width or info.get("height") != args.height:
                    failures.append(
                        f"screenshot {name} dimensions {info.get('width')}x{info.get('height')} != {args.width}x{args.height}"
                    )
            for field in (
                "serverCrashReports",
                "clientCrashReports",
                "invalidRecipeMapErrors",
                "duplicateRecipeKeyErrors",
                "mixinInjectionErrors",
                "startupRecipeHygieneErrors",
                "newFeatureRegistryAssetErrors",
            ):
                if record.get(field):
                    failures.append(f"{field}={record[field][:2]}")
            for gfield in ("groovyServerErrors", "groovyClientErrors", "groovyServerWarnings", "groovyClientWarnings"):
                if record.get(gfield) not in (0, None):
                    failures.append(f"{gfield}={record.get(gfield)}")
            if (server_src / "mods" / PROBE_JAR_NAME).exists() or (client_src / "mods" / PROBE_JAR_NAME).exists():
                failures.append("shipped staged pack contaminated with probe JAR")

            record["failures"] = failures
            record["passed"] = len(failures) == 0
            batch.write_json(result / "result.json", record)

    if run_error is not None:
        raise run_error
    if not record["passed"]:
        raise RuntimeError("Phase 2D-1 L3 thermal-pressure verification failed: " + "; ".join(record["failures"]))
    print("PASS", result / "result.json", flush=True)


if __name__ == "__main__":
    main()
