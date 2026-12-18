"""Run Cleanroom 0.6.13-alpha dedicated server + real client loopback smoke test."""

import argparse
from datetime import datetime
from pathlib import Path
import queue
import re
import shutil
import socket
import subprocess
import sys
import threading
import time

HERE = Path(__file__).resolve().parent
DEV = HERE.parents[1]
JAVA = Path(r"C:\Program Files\Java\jdk-25.0.3\bin\java.exe")
LOADER = DEV / "work/without-pollution/cleanroom-013/instance/cleanroom-0.6.13-alpha.jar"
CLIENT_LAUNCHER = DEV / "work/full-pack-upstream-refresh/cleanroom-client/launch_client.py"
CLIENT_VERSION_JSON = DEV / (
    "work/full-pack-upstream-refresh/cleanroom-client/0.6.13-alpha/cli-runtime/versions/"
    "1.12.2-Cleanroom-0.6.13-alpha/1.12.2-Cleanroom-0.6.13-alpha.json"
)
PACK = DEV / "work/step3-cleanroom-fullpack/pack"
RESULTS_ROOT = DEV / "work/step3-cleanroom-fullpack/verification"
RIG = DEV / "work/step3-cleanroom-fullpack/rig"
WORLD = "cleanroom-step3"

if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))
import stage_cleanroom_pack as stg
import verify_batch as batch

VALID_MODES = ("empty", "fixtures", "no-groovy")

GROOVY_ERROR_RE = re.compile(r"\[(?:SERVER|CLIENT)/(?:ERROR|FATAL)\]")
GROOVY_WARN_RE = re.compile(r"\[(?:SERVER|CLIENT)/WARN\]")
MC_FORMATTING_RE = re.compile(r"\u00a7[0-9a-fk-orA-FK-OR]")
NUMBER_TOKEN_RE = re.compile(r"[+-]?\d+(?:\.\d+)?")
FML_REGISTRY_HEADER_RE = re.compile(r"Registry Name\s*:\s*(\S+)")
FML_REGISTRY_ENTRY_RE = re.compile(r"Registry:\s+\d+\s+([a-z0-9_.-]+:[a-z0-9_./-]+)\s+([^\s@]+)")
INVALID_RECIPE_MAP_RE = re.compile(r"Invalid recipe for recipe map\b")
DUPLICATE_RECIPE_KEY_RE = re.compile(r"Tried to register recipe, .*, with duplicate key")
HARD_MIXIN_CLASS_TARGETS = (
    r"MixinModelManager|ChunkRenderPassMixin|AdvancedIngredientGridMixin|LocaleMixin|"
    r"IngredientGridWithNavigationMixin|IngredientGridPagedMixin|"
    r"IngredientListBatchRendererMixin|IngredientGridAccessor"
)
HARD_MIXIN_MOD_TARGETS = r"Nothirium|RenderLib|Naughthirium"
MIXIN_FAILURE_KEYWORDS = (
    r"Mixin apply .*? failed|cannot inject|InvalidInjectionException|"
    r"MixinApplyError|MixinTransformerError|InjectionError|"
    r"Critical injection failure|MixinPrepareError|InvalidMixinException"
)
HARD_MIXIN_ERROR_RE = re.compile(
    rf"(?:{HARD_MIXIN_CLASS_TARGETS}).*?(?:failed|{MIXIN_FAILURE_KEYWORDS})"
    rf"|(?:{HARD_MIXIN_MOD_TARGETS}).*?(?:{MIXIN_FAILURE_KEYWORDS}|mixin[^\r\n]*failed)"
    rf"|(?:{MIXIN_FAILURE_KEYWORDS}).*?(?:{HARD_MIXIN_CLASS_TARGETS}|{HARD_MIXIN_MOD_TARGETS})",
    re.IGNORECASE,
)
GT_NOTHIRIUM_MIXIN_RE = re.compile(
    r"(?:Adding \[mixins\.gregtech\.nothirium\.json\]|Preparing config mixins\.gregtech\.nothirium\.json|"
    r"APPLY mixins\.gregtech\.nothirium\.json:ChunkRenderPassMixin)"
)
PACK_LANG_OVERLAY_RE = re.compile(
    r"\[PackLangOverlay\]\s+Reapplied\s+([1-9]\d*)\s+lang entries from domain 'gtqtpackcompat'"
)
POLLUTION_MISSING_LOOT_TABLE_RE = re.compile(
    r"Couldn't find resource table pollution:entities/"
)

EXPECTED_FIXTURE_FILES = (
    "postInit/Example01AddCrafting.groovy",
    "postInit/Example02OverridePackCrafting.groovy",
    "postInit/Example03GtRecipemap.groovy",
    "postInit/Example04GtqtCustomRecipemap.groovy",
    "postInit/Example05MagicAndFoodProperties.groovy",
    "postInit/Example06TconstructOverride.groovy",
    "postInit/Example07JeiUnhideOverride.groovy",
    "postInit/Example08CustomTooltip.groovy",
)

SERVER_FIXTURE_MARKERS = (
    "GrSFixture01: added vanilla shaped recipe OK",
    "GrSFixture02: replaced gtqtpackcompat recipe OK",
    "GrSFixture03: GTCEu assembler recipe OK",
    "GrSFixture04: GTQTCore custom builder OK",
    "GrSFixture05: Pollution+DrTech custom builders OK",
    "GrSFixture06: TConstruct override OK",
)

CLIENT_FIXTURE_MARKERS = SERVER_FIXTURE_MARKERS + (
    "GrSFixture07: HEI unhide forestry:apatite VERIFIED",
    "GrSFixture08: client tooltip listener registered OK",
)

# 21 Forestry + 2 Extra Bees late-registered recipes (FMLInitializationEvent) that must be DummyRecipe.
BANNED_LATE_RECIPES = (
    "extrabees:ruby_shard_gem",
    "extrabees:sapphire_shard_gem",
    "forestry:apatite_block",
    "forestry:block_to_apatite",
    "forestry:block_to_bronze",
    "forestry:block_to_copper",
    "forestry:block_to_tin",
    "forestry:bottler",
    "forestry:bronze_block",
    "forestry:bronze_ingot",
    "forestry:bronze_pickaxe",
    "forestry:bronze_shovel",
    "forestry:centrifuge",
    "forestry:copper_block",
    "forestry:fermenter",
    "forestry:gear_bronze",
    "forestry:gear_copper",
    "forestry:gear_tin",
    "forestry:greenhouse_gearbox",
    "forestry:pickaxe_kit",
    "forestry:shovel_kit",
    "forestry:squeezer",
    "forestry:tin_block",
)


def count_groovy_matches(log_path: Path, pattern: re.Pattern):
    if not log_path.is_file():
        return None
    lines = log_path.read_text(encoding="utf-8", errors="replace").splitlines()
    return sum(1 for line in lines if pattern.search(line))


def count_groovy_errors(log_path: Path):
    return count_groovy_matches(log_path, GROOVY_ERROR_RE)


def count_groovy_warnings(log_path: Path):
    return count_groovy_matches(log_path, GROOVY_WARN_RE)


def is_wallet_audit_line(line: str, op: str, user: str, expected_new: int) -> bool:
    clean = MC_FORMATTING_RE.sub("", line)
    pattern = re.compile(
        rf"\[WalletAudit\]\s+actor=Server\s+op={re.escape(op)}\s+"
        rf"target={re.escape(user)}(?:\([^)]*\))?\s+.*?\bnew=([+-]?\d+(?:\.\d+)?)(?=\s|$)"
    )
    match = pattern.search(clean)
    if not match:
        return False
    token = match.group(1)
    if "." in token:
        return False
    return int(token) == int(expected_new)


def is_wallet_get_line(line: str, user: str, expected_balance) -> bool:
    clean = MC_FORMATTING_RE.sub("", line)
    if "[WalletAudit]" in clean:
        return False
    prefix = f"[QuantumHue] {user} "
    idx = clean.find(prefix)
    if idx < 0:
        return False
    tail = clean[idx + len(prefix):]
    tokens = NUMBER_TOKEN_RE.findall(tail)
    if len(tokens) != 1 or "." in tokens[0]:
        return False
    return int(tokens[0]) == int(expected_balance)


def list_groovy_scripts(side_dir: Path) -> list:
    groovy_dir = side_dir / "groovy"
    if not groovy_dir.is_dir():
        return []
    return sorted(p.relative_to(groovy_dir).as_posix() for p in groovy_dir.rglob("*.groovy") if p.is_file())


def list_groovy_jars(side_dir: Path) -> list:
    mods_dir = side_dir / "mods"
    if not mods_dir.is_dir():
        return []
    return sorted(
        p.name for p in mods_dir.glob("*.jar")
        if p.is_file() and p.name.casefold().startswith("groovyscript")
    )


def find_missing_markers(log_paths: list, markers: tuple) -> list:
    combined = "\n".join(
        p.read_text(encoding="utf-8", errors="replace")
        for p in log_paths
        if p.is_file()
    )
    return [marker for marker in markers if marker not in combined]


def parse_final_fml_recipes_dump(debug_log: Path) -> dict:
    """Return recipe_id -> class_name from the final FML `minecraft:recipes` dump in debug.log."""
    if not debug_log.is_file():
        return {}
    final_dump = {}
    current_dump = None
    for line in debug_log.read_text(encoding="utf-8", errors="replace").splitlines():
        header = FML_REGISTRY_HEADER_RE.search(line)
        if header:
            if current_dump is not None:
                final_dump = current_dump
            current_dump = {} if header.group(1) == "minecraft:recipes" else None
            continue
        if current_dump is not None:
            entry = FML_REGISTRY_ENTRY_RE.search(line)
            if entry:
                current_dump[entry.group(1)] = entry.group(2)
    if current_dump is not None:
        final_dump = current_dump
    return final_dump


def audit_banned_late_recipes(debug_log: Path) -> dict:
    present = debug_log.is_file()
    recipes = parse_final_fml_recipes_dump(debug_log) if present else {}
    active = {}
    if recipes:
        for recipe_id in BANNED_LATE_RECIPES:
            cls = recipes.get(recipe_id)
            if cls is None:
                active[recipe_id] = "<MISSING>"
            elif not cls.endswith("DummyRecipe"):
                active[recipe_id] = cls
    return {
        "clientDebugLogPresent": present,
        "fmlRecipeDumpCount": len(recipes),
        "bannedLateRecipesChecked": len(BANNED_LATE_RECIPES),
        "activeBannedLateRecipes": active,
    }


def wait_predicate(events: queue.Queue, predicate, description: str, timeout: float) -> str:
    deadline = time.monotonic() + timeout
    last = ""
    while time.monotonic() < deadline:
        try:
            line = events.get(timeout=min(2, max(0.01, deadline - time.monotonic())))
        except queue.Empty:
            continue
        if line is None:
            raise RuntimeError(f"Cleanroom server exited waiting for {description}. Last line: {last.strip()}")
        last = line
        if "[minecraft/MinecraftServer]: This crash report has been saved to:" in line:
            raise RuntimeError(line.strip())
        if predicate(line):
            return line.strip()
    raise TimeoutError(f"Cleanroom server timed out waiting for {description}. Last line: {last.strip()}")


def collect_crash_reports(directory: Path, root: Path) -> list:
    if not directory.is_dir():
        return []
    return [p.relative_to(root).as_posix() for p in sorted(directory.rglob("crash-*.txt")) if p.is_file()]


def audit_runtime_log_errors(log_sources: list[tuple[str, Path]]) -> dict:
    """Scan server and client runtime logs for hard-failure recipe and mixin errors."""
    invalid_recipe_maps = []
    duplicate_recipe_keys = []
    mixin_injection_errors = []
    seen = set()

    for label, path in log_sources:
        if not path.is_file():
            continue
        for raw_line in path.read_text(encoding="utf-8", errors="replace").splitlines():
            line = raw_line.strip()
            if not line:
                continue
            if INVALID_RECIPE_MAP_RE.search(line):
                key = ("invalid_recipe_map", label, line)
                if key not in seen:
                    seen.add(key)
                    invalid_recipe_maps.append({"log": label, "line": line})
            if DUPLICATE_RECIPE_KEY_RE.search(line):
                key = ("duplicate_recipe_key", label, line)
                if key not in seen:
                    seen.add(key)
                    duplicate_recipe_keys.append({"log": label, "line": line})
            if HARD_MIXIN_ERROR_RE.search(line):
                key = ("mixin_injection_error", label, line)
                if key not in seen:
                    seen.add(key)
                    mixin_injection_errors.append({"log": label, "line": line})

    return {
        "invalidRecipeMapErrors": invalid_recipe_maps,
        "duplicateRecipeKeyErrors": duplicate_recipe_keys,
        "mixinInjectionErrors": mixin_injection_errors,
    }


def audit_client_runtime_markers(client_logs_dir: Path) -> dict:
    """Verify positive client runtime markers and 0 Pollution entity loot-table warnings."""
    combined_parts = []
    latest_log = client_logs_dir / "latest.log"
    latest_log_present = latest_log.is_file()
    latest_text = ""
    for fname in ("latest.log", "debug.log", "cleanmix.log"):
        path = client_logs_dir / fname
        if path.is_file():
            text = path.read_text(encoding="utf-8", errors="replace")
            combined_parts.append(text)
            if fname == "latest.log":
                latest_text = text
    combined = "\n".join(combined_parts)

    loaded_mods = {}
    missing_mods = []
    for spec in stg.CLIENT_ONLY_RENDERER_SPECS:
        modid = spec["modid"]
        jar_name = spec["filename"]
        # Match FML @Mod enablement/loading or CleanMix early/late mixin config activation
        # (naughthirium 3.0.0 is a pure FMLCorePlugin + MixinBooter loader with no @Mod class).
        mod_re = re.compile(
            rf"(?:\[FML\]:\s+Enabling mod {re.escape(modid)}\b|"
            rf"\[FML\]:\s+{re.escape(modid)}\([^)]*\):\s*{re.escape(jar_name)}\b|"
            rf"\[FML\]:\s+Identified a mod[^\r\n]*\b{re.escape(modid)}\b|"
            rf"\[CleanMix\]:\s+Adding \[mixins\.{re.escape(modid)}(?:\.late)?\.json\] mixin configuration\.)",
            re.IGNORECASE,
        )
        m = mod_re.search(combined)
        loaded_mods[modid] = m.group(0).strip() if m else None
        if not m:
            missing_mods.append(modid)

    gt_nothi_match = GT_NOTHIRIUM_MIXIN_RE.search(combined)
    overlay_matches = [int(m.group(1)) for m in PACK_LANG_OVERLAY_RE.finditer(combined)]
    pollution_loot_warnings = [
        line.strip()
        for line in latest_text.splitlines()
        if line.strip() and POLLUTION_MISSING_LOOT_TABLE_RE.search(line)
    ]

    return {
        "clientLoadedNothiriumMods": loaded_mods,
        "missingClientNothiriumMods": missing_mods,
        "gtNothiriumMixinMarker": gt_nothi_match.group(0) if gt_nothi_match else None,
        "packLangOverlayAppliedCounts": overlay_matches,
        "clientLatestLogPresent": latest_log_present,
        "pollutionMissingLootTableWarnings": pollution_loot_warnings,
    }


def evaluate_failures(record: dict, mode: str = None) -> list:
    resolved_mode = mode if mode is not None else record.get("mode", "empty")
    failures = []
    if resolved_mode not in VALID_MODES:
        failures.append(f"invalid mode={resolved_mode!r}")
    if record.get("error"):
        failures.append(f"runtime error: {record['error']}")
    if record.get("serverExit") != 0:
        failures.append(f"serverExit={record.get('serverExit')}")
    if record.get("clientLauncherExit") != 0:
        failures.append(f"clientLauncherExit={record.get('clientLauncherExit')}")
    if record.get("zsCount") != 0:
        failures.append(f"zsCount={record.get('zsCount')}")

    server_groovy_jars = record.get("serverGroovyJars")
    client_groovy_jars = record.get("clientGroovyJars")
    server_groovy_scripts = record.get("serverGroovyScripts")
    client_groovy_scripts = record.get("clientGroovyScripts")

    if resolved_mode == "no-groovy":
        if server_groovy_jars is None or len(server_groovy_jars) != 0:
            failures.append(f"no-groovy mode requires 0 server groovyscript JARs, got {server_groovy_jars}")
        if client_groovy_jars is None or len(client_groovy_jars) != 0:
            failures.append(f"no-groovy mode requires 0 client groovyscript JARs, got {client_groovy_jars}")
        if record.get("serverGroovyLog"):
            failures.append(f"unexpected serverGroovyLog in no-groovy mode: {record['serverGroovyLog']}")
        if record.get("clientGroovyLog"):
            failures.append(f"unexpected clientGroovyLog in no-groovy mode: {record['clientGroovyLog']}")
        for field in ("groovyServerErrors", "groovyClientErrors", "groovyServerWarnings", "groovyClientWarnings"):
            if record.get(field) is not None:
                failures.append(f"unexpected {field}={record.get(field)} in no-groovy mode")
    else:
        if not server_groovy_jars:
            failures.append(f"{resolved_mode} mode requires server groovyscript JAR")
        if not client_groovy_jars:
            failures.append(f"{resolved_mode} mode requires client groovyscript JAR")
        if not record.get("serverGroovyLog"):
            failures.append("missing serverGroovyLog")
        if not record.get("clientGroovyLog"):
            failures.append("missing clientGroovyLog")
        if record.get("groovyServerErrors") != 0:
            failures.append(f"groovyServerErrors={record.get('groovyServerErrors')}")
        if record.get("groovyClientErrors") != 0:
            failures.append(f"groovyClientErrors={record.get('groovyClientErrors')}")
        if record.get("groovyServerWarnings") != 0:
            failures.append(f"groovyServerWarnings={record.get('groovyServerWarnings')}")
        if record.get("groovyClientWarnings") != 0:
            failures.append(f"groovyClientWarnings={record.get('groovyClientWarnings')}")

        if resolved_mode == "empty":
            if server_groovy_scripts is None or len(server_groovy_scripts) != 0:
                failures.append(f"empty mode forbids staged server .groovy files, got {server_groovy_scripts}")
            if client_groovy_scripts is None or len(client_groovy_scripts) != 0:
                failures.append(f"empty mode forbids staged client .groovy files, got {client_groovy_scripts}")
        elif resolved_mode == "fixtures":
            expected_set = set(EXPECTED_FIXTURE_FILES)
            srv_set = set(server_groovy_scripts or ())
            cli_set = set(client_groovy_scripts or ())
            missing_srv_files = sorted(expected_set - srv_set)
            missing_cli_files = sorted(expected_set - cli_set)
            if missing_srv_files:
                failures.append(f"fixtures mode missing staged server scripts: {missing_srv_files}")
            if missing_cli_files:
                failures.append(f"fixtures mode missing staged client scripts: {missing_cli_files}")
            missing_srv_markers = record.get("missingServerFixtureMarkers")
            missing_cli_markers = record.get("missingClientFixtureMarkers")
            if missing_srv_markers is None or len(missing_srv_markers) != 0:
                failures.append(f"fixtures mode missing server markers: {missing_srv_markers}")
            if missing_cli_markers is None or len(missing_cli_markers) != 0:
                failures.append(f"fixtures mode missing client markers: {missing_cli_markers}")

    if record.get("serverCraftTweakerLogPresent"):
        failures.append("unexpected server crafttweaker.log present")
    if record.get("clientCraftTweakerLogPresent"):
        failures.append("unexpected client crafttweaker.log present")
    if record.get("serverCrashReports"):
        failures.append(f"serverCrashReports={record['serverCrashReports']}")
    if record.get("clientCrashReports"):
        failures.append(f"clientCrashReports={record['clientCrashReports']}")

    user = record.get("walletUser") or batch.client.USER
    if not record.get("walletDatExists"):
        failures.append("walletDatExists=False")
    wallet_set = record.get("walletSetAudit") or ""
    if not is_wallet_audit_line(wallet_set, "set", user, 1000):
        failures.append(f"invalid walletSetAudit={wallet_set!r}")
    wallet_add = record.get("walletAddAudit") or ""
    if not is_wallet_audit_line(wallet_add, "add", user, 1250):
        failures.append(f"invalid walletAddAudit={wallet_add!r}")
    wallet_get = record.get("walletGetLine") or ""
    if not is_wallet_get_line(wallet_get, user, 1250):
        failures.append(f"invalid walletGetLine={wallet_get!r}")

    if not record.get("clientDebugLogPresent"):
        failures.append("missing client/game/logs/debug.log")
    if (record.get("fmlRecipeDumpCount") or 0) == 0:
        failures.append("missing FML minecraft:recipes dump in client debug.log")
    active_banned = record.get("activeBannedLateRecipes")
    if active_banned is None:
        failures.append("missing activeBannedLateRecipes audit")
    elif len(active_banned) != 0:
        failures.append(f"activeBannedLateRecipes ({len(active_banned)}): {sorted(active_banned.items())}")

    for field, label in (
        ("invalidRecipeMapErrors", "invalidRecipeMapErrors"),
        ("duplicateRecipeKeyErrors", "duplicateRecipeKeyErrors"),
        ("mixinInjectionErrors", "mixinInjectionErrors"),
    ):
        hits = record.get(field)
        if hits is None:
            failures.append(f"missing {label} audit")
        elif len(hits) != 0:
            sample = hits[0].get("line", str(hits[0])) if isinstance(hits[0], dict) else str(hits[0])
            failures.append(f"{label} ({len(hits)}): {sample}")

    nothi_staging = record.get("nothiriumStagingAudit")
    if not isinstance(nothi_staging, dict):
        failures.append("missing nothiriumStagingAudit")
    else:
        if nothi_staging.get("serverLeaks"):
            failures.append(f"nothirium server leaks: {nothi_staging['serverLeaks']}")
        if nothi_staging.get("clientIssues"):
            failures.append(f"nothirium client staging issues: {nothi_staging['clientIssues']}")

    missing_nothi_mods = record.get("missingClientNothiriumMods")
    if missing_nothi_mods is None:
        failures.append("missing client Nothirium/RenderLib/Naughthirium load audit")
    elif len(missing_nothi_mods) != 0:
        failures.append(f"client failed to load required Nothirium stack mods: {missing_nothi_mods}")

    if not record.get("gtNothiriumMixinMarker"):
        failures.append("missing GregTech mixins.gregtech.nothirium.json / ChunkRenderPassMixin client load marker")

    overlay_counts = record.get("packLangOverlayAppliedCounts")
    if not overlay_counts or max(overlay_counts) <= 0:
        failures.append(f"missing positive PackLangOverlay client reload marker: {overlay_counts}")

    if not record.get("clientLatestLogPresent"):
        failures.append("missing client/game/logs/latest.log")
    pollution_loot_warnings = record.get("pollutionMissingLootTableWarnings")
    if pollution_loot_warnings is None:
        failures.append("missing pollutionMissingLootTableWarnings audit")
    elif len(pollution_loot_warnings) != 0:
        failures.append(
            f"pollutionMissingLootTableWarnings ({len(pollution_loot_warnings)}): {pollution_loot_warnings[0]}"
        )

    return failures


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=PACK, help="staged pack directory containing server/ and client/")
    parser.add_argument("--label", default="clr-step3", help="result directory prefix")
    parser.add_argument(
        "--mode",
        choices=VALID_MODES,
        default="empty",
        help="acceptance mode: empty (clean official GrS), fixtures (8 user GrS overrides), or no-groovy (control boot)",
    )
    return parser.parse_args(argv)


def main(argv=None) -> None:
    args = parse_args(argv)
    pack_dir = args.pack.resolve(strict=True)
    if not LOADER.is_file():
        raise FileNotFoundError(f"Missing Cleanroom loader: {LOADER}")
    if RIG.exists():
        shutil.rmtree(RIG)
    RIG.mkdir(parents=True)
    (RIG / "eula.txt").write_text("eula=true\n", encoding="ascii")

    server_src = pack_dir / "server"
    client_src = pack_dir / "client"
    batch.verify.stage(server_src, RIG)
    for extra in ("pollution", "patchouli_books", "touhou-little-maid-server-pack"):
        if (server_src / extra).is_dir():
            shutil.copytree(server_src / extra, RIG / extra)

    RESULTS_ROOT.mkdir(parents=True, exist_ok=True)
    result = RESULTS_ROOT / (f"{args.label}-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f"))
    result.mkdir(parents=True)

    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]

    (RIG / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nlevel-name={WORLD}\n"
        "level-type=FLAT\ngenerate-structures=false\nmax-tick-time=-1\nview-distance=3\n"
        "online-mode=false\nwhite-list=true\nmax-players=1\nenable-query=false\n"
        "enable-rcon=false\nallow-nether=false\n",
        encoding="ascii",
    )
    batch.write_json(RIG / "whitelist.json", [{"name": batch.client.USER, "uuid": str(batch.client.OFFLINE_ID)}])

    log = result / "console.log"
    events = queue.Queue()
    cmd = [
        str(JAVA), "-Xms1g", "-Xmx6g", "-Dfile.encoding=UTF-8",
        "-Dterminal.jline=false", "-Dterminal.ansi=false",
        "-jar", str(LOADER), "nogui",
    ]
    server_mod_count = len(list((server_src / "mods").glob("*.jar")))
    client_mod_count = len(list((client_src / "mods").glob("*.jar")))
    zs_count = sum(1 for side_dir in (server_src, client_src) for _ in side_dir.rglob("*.zs"))
    server_groovy_jars = list_groovy_jars(server_src)
    client_groovy_jars = list_groovy_jars(client_src)
    server_groovy_scripts = list_groovy_scripts(server_src)
    client_groovy_scripts = list_groovy_scripts(client_src)
    nothirium_staging_audit = stg.audit_nothirium_stack_isolation(server_src / "mods", client_src / "mods")

    print("EVIDENCE", result, flush=True)
    record = {
        "loader": "0.6.13-alpha",
        "mode": args.mode,
        "packDir": str(pack_dir),
        "port": port,
        "walletUser": batch.client.USER,
        "serverModCount": server_mod_count,
        "clientModCount": client_mod_count,
        "zsCount": zs_count,
        "serverGroovyJars": server_groovy_jars,
        "clientGroovyJars": client_groovy_jars,
        "serverGroovyScripts": server_groovy_scripts,
        "clientGroovyScripts": client_groovy_scripts,
        "nothiriumStagingAudit": nothirium_staging_audit,
        "passed": False,
    }
    run_error = None

    with log.open("w", encoding="utf-8") as output:
        proc = subprocess.Popen(
            cmd, cwd=RIG, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace",
        )
        reader = threading.Thread(target=batch.pump_log, args=(proc, output, events), daemon=True)
        reader.start()
        try:
            ready = batch.wait_line(events, "For help, type", 600)
            record["ready"] = ready
            print("SERVER READY:", ready, flush=True)

            client_dir = result / "client"
            cli_cmd = [
                sys.executable, "-B", str(CLIENT_LAUNCHER),
                "--result", str(client_dir),
                "--instance", str(client_src),
                "--version-json", str(CLIENT_VERSION_JSON),
                "--port", str(port),
                "--memory-mb", "6144",
                "--timeout", "600",
            ]
            cli_proc = subprocess.run(cli_cmd, check=False)
            record["clientLauncherExit"] = cli_proc.returncode
            if cli_proc.returncode != 0:
                raise RuntimeError(f"Cleanroom client exited with code {cli_proc.returncode}")

            user = batch.client.USER
            joined = batch.wait_line(events, user + " joined the game", 60)
            left = batch.wait_line(events, user + " left the game", 60)
            record["joined"] = joined
            record["left"] = left

            # Exercise built-in QuantumHue wallet commands live on server, matching exact signed integers
            batch.console(proc, f"qh money set {user} 1000")
            record["walletSetAudit"] = wait_predicate(
                events,
                lambda line: is_wallet_audit_line(line, "set", user, 1000),
                "qh money set audit (1000)",
                30,
            )
            batch.console(proc, f"qh money add {user} 250")
            record["walletAddAudit"] = wait_predicate(
                events,
                lambda line: is_wallet_audit_line(line, "add", user, 1250),
                "qh money add audit (1250)",
                30,
            )
            batch.console(proc, f"qh money get {user}")
            record["walletGetLine"] = wait_predicate(
                events,
                lambda line: is_wallet_get_line(line, user, 1250),
                "qh money get reply (1250)",
                30,
            )

            batch.console(proc, "save-all flush")
            saved = batch.wait_line(events, "Saved the world", 180)
            record["saved"] = saved
            wallet_dat = RIG / WORLD / "data" / "quantumhue_wallet.dat"
            record["walletDatExists"] = wallet_dat.is_file()
            record["walletDatBytes"] = wallet_dat.stat().st_size if wallet_dat.is_file() else 0
            stock_dat = RIG / WORLD / "data" / "quantumhue_stock.dat"
            record["legacyStockDatExists"] = stock_dat.is_file()
            batch.console(proc, "stop")
            rc = proc.wait(timeout=90)
            record["serverExit"] = rc
            if rc != 0:
                raise RuntimeError(f"Cleanroom server exited with code {rc}")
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
            # Copy server crash-reports & logs (preserving server-logs/groovy_server.log);
            # client/game/logs/groovy.log is already under result / "client".
            for sub in ("crash-reports", "logs"):
                if (RIG / sub).is_dir():
                    shutil.copytree(RIG / sub, result / ("server-" + sub), dirs_exist_ok=True)
            ct_server_log = RIG / "crafttweaker.log"
            ct_client_log = result / "client" / "game" / "crafttweaker.log"
            if ct_server_log.is_file():
                shutil.copyfile(ct_server_log, result / "server-crafttweaker.log")
            server_groovy_log = result / "server-logs" / "groovy_server.log"
            client_groovy_log = result / "client" / "game" / "logs" / "groovy.log"
            record["serverGroovyLog"] = "server-logs/groovy_server.log" if server_groovy_log.is_file() else None
            record["clientGroovyLog"] = "client/game/logs/groovy.log" if client_groovy_log.is_file() else None
            record["groovyServerErrors"] = count_groovy_errors(server_groovy_log)
            record["groovyClientErrors"] = count_groovy_errors(client_groovy_log)
            record["groovyServerWarnings"] = count_groovy_warnings(server_groovy_log)
            record["groovyClientWarnings"] = count_groovy_warnings(client_groovy_log)
            record["serverCraftTweakerLogPresent"] = ct_server_log.is_file()
            record["clientCraftTweakerLogPresent"] = ct_client_log.is_file()
            record["serverCrashReports"] = collect_crash_reports(result / "server-crash-reports", result)
            record["clientCrashReports"] = collect_crash_reports(result / "client" / "game" / "crash-reports", result)
            if args.mode == "fixtures":
                record["missingServerFixtureMarkers"] = find_missing_markers(
                    [server_groovy_log, result / "server-logs" / "latest.log"],
                    SERVER_FIXTURE_MARKERS,
                )
                record["missingClientFixtureMarkers"] = find_missing_markers(
                    [client_groovy_log, result / "client" / "game" / "logs" / "latest.log"],
                    CLIENT_FIXTURE_MARKERS,
                )
            record.update(audit_banned_late_recipes(result / "client" / "game" / "logs" / "debug.log"))
            record.update(
                audit_runtime_log_errors(
                    [
                        ("console.log", log),
                        ("server-logs/latest.log", result / "server-logs" / "latest.log"),
                        ("server-logs/cleanmix.log", result / "server-logs" / "cleanmix.log"),
                        ("server-logs/debug.log", result / "server-logs" / "debug.log"),
                        ("client/game/logs/latest.log", result / "client" / "game" / "logs" / "latest.log"),
                        ("client/game/logs/cleanmix.log", result / "client" / "game" / "logs" / "cleanmix.log"),
                        ("client/game/logs/debug.log", result / "client" / "game" / "logs" / "debug.log"),
                    ]
                )
            )
            record.update(audit_client_runtime_markers(result / "client" / "game" / "logs"))
            failures = evaluate_failures(record, mode=args.mode)
            record["failures"] = failures
            record["passed"] = len(failures) == 0
            batch.write_json(result / "result.json", record)

    print(
        f"SUMMARY mode={args.mode} mods=({server_mod_count}S/{client_mod_count}C) zs={zs_count} "
        f"groovyErrors=({record['groovyServerErrors']}S/{record['groovyClientErrors']}C) "
        f"groovyWarnings=({record['groovyServerWarnings']}S/{record['groovyClientWarnings']}C) "
        f"activeBannedLate={len(record.get('activeBannedLateRecipes') or {})} "
        f"invalidRecipeMaps={len(record.get('invalidRecipeMapErrors') or ())} "
        f"dupRecipeKeys={len(record.get('duplicateRecipeKeyErrors') or ())} "
        f"mixinErrors={len(record.get('mixinInjectionErrors') or ())} "
        f"pollutionLootWarnings={len(record.get('pollutionMissingLootTableWarnings') or ())} "
        f"passed={record['passed']}",
        flush=True,
    )
    if run_error is not None:
        raise run_error
    if not record["passed"]:
        raise RuntimeError("Cleanroom smoke checks failed: " + "; ".join(record["failures"]))
    print("PASS", result / "result.json", flush=True)


if __name__ == "__main__":
    main()
