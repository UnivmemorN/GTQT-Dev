"""Stage the trimmed Step 3 Cleanroom 0.6.13-alpha + AE2 Supergiant + 12-16 2.0.0 full pack (CT-free)."""

from fnmatch import fnmatchcase
import hashlib
import json
from pathlib import Path
import shutil

DEV = Path(__file__).resolve().parents[2]
BASE = DEV / "work/full-pack-upstream-refresh/pack-supergiant"
PACK_GROOVY = Path(r"D:\GTQT-Pack\overrides\groovy")
PACK_CONFIG_ROOT = Path(r"D:\GTQT-Pack\overrides\config")
PACK_POLLUTION_CFG = PACK_CONFIG_ROOT / "pollution.cfg"
PACK_JEIINTEGRATION_CFG = PACK_CONFIG_ROOT / "jeiintegration.cfg"
PACK_MOREFURNACES_CFG = PACK_CONFIG_ROOT / "morefurnaces.cfg"
PACK_GALAXYSPACE_CORE_CONF = PACK_CONFIG_ROOT / "GalaxySpace/core.conf"
GREGTECH_BUILD_JAR = DEV / "work/circuit-name-gt/GregTech/build/libs/gregtech-meowmel-1.12.2-2.0.0.jar"
GREGTECH_GTQT19_MIRROR_JAR = DEV / "work/gtqt19/server/mods/gregtech-meowmel-1.12.2-2.0.0.jar"
OUT = DEV / "work/step3-cleanroom-fullpack/pack"

PACK_CONFIG_SPECS = (
    (
        PACK_POLLUTION_CFG,
        "config/pollution.cfg",
        ("B:enablePackMagicCompat=true",),
    ),
    (
        PACK_JEIINTEGRATION_CFG,
        "config/jeiintegration.cfg",
        (
            "S:burnTimeTooltipMode=enabled",
            "S:oreDictEntriesTooltipMode=onShift",
            "S:metadataTooltipMode=onDebug",
            "S:durabilityTooltipMode=disabled",
        ),
    ),
    (
        PACK_MOREFURNACES_CFG,
        "config/morefurnaces.cfg",
        (
            "I:obsidianFurnaceSpeed=40",
            "D:obsidianFurnaceConsumptionRate=8.0",
        ),
    ),
    (
        PACK_GALAXYSPACE_CORE_CONF,
        "config/GalaxySpace/core.conf",
        ("B:enablePlateOreDict=false",),
    ),
)

RETIRED_CT_JARS = {
    "CraftTweaker2-1.12-4.1.20.709.jar",
    "modtweaker-4.0.20.11.jar",
    "MTLib-3.0.7.jar",
}

REMOVE_BOTH = {
    # CraftTweaker / ModTweaker / MTLib (retired; migrated to GroovyScript)
    *RETIRED_CT_JARS,
    # Merged/archived GTQT mods
    "gtsteam-1.9.0.jar",
    "gregtechfoodoption-gtqt-1.12.2-1.9.0.jar",
    # Ender IO family
    "EnderIO-1.12.2-5.3.72.jar",
    "EnderIO-endergy-1.12.2-5.3.72.jar",
    "EnderCore-1.12.2-0.5.78.jar",
    "avaritiaio-1.4.jar",
    # FTB Quests / Money replaced by BestQuesting + QuantumHue built-in wallet
    "FTBMoney-1.2.0.47.jar",
    "FTBQuests-1202.9.0.15.jar",
    "ItemFilters-1.0.4.2.jar",
    # 0-consumer orphan libraries
    "FlameLib-1.12.2-0.0.7.jar",
    "SilentLib-1.12.2-3.0.14+168.jar",
    "llibrary-1.7.20-1.12.2.jar",
    "geckolib-forge-1.12.2-3.0.31.jar",
    "collective-1.12.2-3.0.jar",
    # Libraries whose sole consumers (FancyMenu / InGameInfoXML) are removed
    "konkrete_forge_1.6.1_MC_1.12-1.12.2.jar",
    "LunatriusCore-1.12.2-1.2.0.42-universal.jar",
    # Old Storage Drawers + its sole dependency Chameleon (replaced by Meowmel-Storage + Functional Storage Legacy)
    "MeowmelDrawers-1.12.2-5.6.0.jar",
    "Chameleon-1.12-4.1.3.jar",
    # Old GTQT JARs being replaced with 12-16 builds
    "gregtech-gtqt-1.12.2-1.9.0.jar",
    "gtqtcore-1.9.0.jar",
    "drtech-1.8.9.jar",
    "Pollution-1.9.0.jar",
    "quantumhue-1.1.0.jar",
    "gtqtgalaxy-1.9.0.jar",
    # Retired HeCharacters + old JeCharacters 3.7.2 (replaced on client by JeCharacters 3.7.4 native HEI search plugin)
    "hecharacters-1.12.2-1.4.1.jar",
    "jecharacters-1.12.0-3.7.2.jar",
    # Old BogoSorter 1.6.2 (upgraded to 1.6.4 on both sides)
    "bogosorter-1.6.2.jar",
}

REMOVE_SERVER_ONLY = {
    # Client-only HUD/audio/render mods and their client-only library dependency
    "Durability101-forge-1.12-0.0.5.jar",
    "soundphysics-1.1.17.jar",
    "ctm-267602-2915363.jar",
    "OreLib-1.12.2-3.6.0.1.jar",
}

REMOVE_CLIENT_ONLY = {
    # Note: hecharacters 1.4.1 and jecharacters 3.7.2 are removed in REMOVE_BOTH; jecharacters 3.7.4 is staged via ADD_CLIENT_ONLY_JARS
    # Superseded by QuantumHue 1.1.2 built-in modules & TimeHistory Cleanroom fix
    "modernsplash-1.4.0.jar",
    "fancymenu_forge_2.14.9_MC_1.12-1.12.2.jar",
    "betterchat-1.4.jar",
    "InGameInfoXML-1.12.2-2.8.2.94-universal.jar",
    "IGIExtended-1.12.2-1.1.jar",
    "IGI-Thaumcraft-1.0a.jar",
    "IGI-BloodMagic-1.2.jar",
    "gtqt-cleanroom-quantumhue-timer-1.0.0.jar",
}

# Unify 7 identical-SHA-256 server JAR filenames to match client canonical slug names
CANONICAL_MOD_NAMES = {
    "Baubles-1.12-1.5.2.jar": "baubles-227083-2518667.jar",
    "BloodMagic-1.12.2-2.4.3-105.jar": "blood-magic-224791-2822288.jar",
    "Botania r1.10-364.4.jar": "botania-225643-3330934.jar",
    "ExtraBotany-r1.1-60-beta-hotfix.jar": "extrabotany-299086-3112313.jar",
    "Guide-API-1.12-2.1.8-63.jar": "guide-api-228832-2645992.jar",
    "Thaumcraft-1.12.2-6.1.BETA26.jar": "thaumcraft-223628-2629023.jar",
    "astralsorcery-1.12.2-1.10.27.jar": "astral-sorcery-241721-3044416.jar",
}

REPLACE_JARS = {
    "gregtech-meowmel-1.12.2-2.0.0.jar": GREGTECH_BUILD_JAR,
    "gtqtcore-2.0.0.jar": Path(r"D:\GTQT-Core-1.12.2\build\libs\gtqtcore-2.0.0.jar"),
    "drtech-1.8.9.jar": Path(r"D:\GTQT-DrTech-1.12.2\build\libs\drtech-1.8.9.jar"),
    "Pollution-1.9.0.jar": Path(r"D:\GTQT-Pollution-1.12.2\build\libs\Pollution-1.9.0.jar"),
    "quantumhue-1.1.2.jar": DEV / "work/nov-pristine-audit/quantumhue-original/build/libs/quantumhue-1.1.2.jar",
    "gtqtgalaxy-1.9.0.jar": DEV / "work/gtqt19/server/mods/gtqtgalaxy-1.9.0.jar",
    "bogosorter-1.6.4.jar": DEV / "work/pack19-manifest/downloads/bogosorter-1.6.4.jar",
}

ADD_JARS = {
    "mwstorage-1.0.0.jar": DEV / "work/storage-mods/artifacts/mwstorage-1.0.0.jar",
    "functionalstoragelegacy-1.1.3-ae2s.jar": DEV / "work/storage-mods/artifacts/functionalstoragelegacy-1.1.3-ae2s.jar",
    "gtqtpackcompat-1.0.0.jar": Path(r"D:\GTQT-PackCompat-1.12.2\build\libs\gtqtpackcompat-1.0.0.jar"),
}

ADD_CLIENT_ONLY_JARS = {
    "jecharacters-1.12.0-3.7.4.jar": DEV / "work/step3-cleanroom-fullpack/downloads/jecharacters-1.12.0-3.7.4.jar",
}

PINNED_DOWNLOAD_SHA256 = {
    "bogosorter-1.6.4.jar": "08286ce5971766c02e7ae522357b5ef4aa35b15bf9ee226053932c34582a8a53",
    "jecharacters-1.12.0-3.7.4.jar": "45953ad7ac999e43755c4c79b39d314a1c57bf7ce07be735cbfaa5491ac04cdf",
}

RETIRED_MOD_JARS = {
    "hecharacters-1.12.2-1.4.1.jar",
    "jecharacters-1.12.0-3.7.2.jar",
    "bogosorter-1.6.2.jar",
    "gtqt-cleanroom-quantumhue-timer-1.0.0.jar",
}

REQUIRED_STAGED_MODS = (
    "jei-4.35.1.jar",
    "modularui-3.1.6.jar",
    "MoreFurnaces-Nomifactory-Edition-1.12.2-1.11.0.jar",
    "galaxy-space-addon-for-galacticraft-238770-7005609.jar",
    "galacticraft-legacy-564236-6364107.jar",
    "gregtech-meowmel-1.12.2-2.0.0.jar",
    "gtqtcore-2.0.0.jar",
    "drtech-1.8.9.jar",
    "Pollution-1.9.0.jar",
    "gtqtpackcompat-1.0.0.jar",
    "bogosorter-1.6.4.jar",
)

REQUIRED_STAGED_MOD_PATTERNS = (
    "AppliedEnergistics2-Supergiant-*.jar",
)

REQUIRED_CLIENT_ONLY_MODS = (
    "jecharacters-1.12.0-3.7.4.jar",
)

OMIT_REL_PATHS = {
    "config/enderio",
    "config/endercore",
    "config/farmers_future_delight/workstations/_example_workstations.zs",
    "config/farmers_future_delight/workstations/_example_workstations_simple.zs",
    "config/ftbquests",
    "config/fancymenu",
    "config/gregtechfoodoption.cfg",
    "config/InGameInfo.xml",
    "config/InGameInfoXML.cfg",
    "config/quantumhue/igi.json",
    "config/storagedrawers.cfg",
}

# groovy/ is staged directly from PACK_GROOVY; scripts/ is retired and never staged.
DATA_DIRS = ("config", "patchouli_books", "resources", "touhou-little-maid-server-pack")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def clean_configs(side_dir: Path) -> None:
    bounties = side_dir / "config/bountiful/bounties.json"
    if bounties.is_file():
        text = bounties.read_text(encoding="utf-8")
        for old, new in (
            ("gtsteam:gts_meta_item_1:1", "gtqtcore:gtqt_meta_item_1:600"),
            ("gtsteam:gts_meta_item_1:2", "gtqtcore:gtqt_meta_item_1:601"),
            ("gtsteam:gts_meta_item_1:3", "gtqtcore:gtqt_meta_item_1:603"),
        ):
            text = text.replace(old, new)
        if "gtsteam" in text:
            raise ValueError(f"Unresolved gtsteam reference in {bounties}")
        bounties.write_text(text, encoding="utf-8", newline="\n")


def verify_config_lines(path: Path, required_lines: tuple[str, ...]) -> None:
    if not path.is_file():
        raise FileNotFoundError(f"Missing required pack config: {path}")
    lines = {line.strip() for line in path.read_text(encoding="utf-8").splitlines()}
    missing = [req for req in required_lines if req not in lines]
    if missing:
        raise RuntimeError(f"Config invariant failed for {path}: missing {missing}")


def sync_pack_configs(dst: Path) -> None:
    for src_path, rel_dst, required_lines in PACK_CONFIG_SPECS:
        verify_config_lines(src_path, required_lines)
        cfg_dst = dst / rel_dst
        cfg_dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src_path, cfg_dst)


def verify_gregtech_sync() -> None:
    if not GREGTECH_BUILD_JAR.is_file():
        raise FileNotFoundError(f"Missing GregTech build JAR: {GREGTECH_BUILD_JAR}")
    if GREGTECH_GTQT19_MIRROR_JAR.is_file():
        build_sha = sha256(GREGTECH_BUILD_JAR)
        mirror_sha = sha256(GREGTECH_GTQT19_MIRROR_JAR)
        if build_sha != mirror_sha:
            raise RuntimeError(
                "GregTech JAR drift detected: "
                f"{GREGTECH_BUILD_JAR} ({build_sha}) != {GREGTECH_GTQT19_MIRROR_JAR} ({mirror_sha}). "
                "Sync work/gtqt19/server/mods/gregtech-meowmel-1.12.2-2.0.0.jar before staging."
            )


def validate_base_pack(base_root: Path = BASE) -> dict[str, dict[str, str]]:
    lock_path = base_root / "runtime-lock.json"
    if not lock_path.is_file():
        raise FileNotFoundError(f"Missing base pack runtime-lock.json: {lock_path}")
    base_lock = json.loads(lock_path.read_text(encoding="utf-8"))
    if not isinstance(base_lock, dict) or set(base_lock) != {"server", "client"}:
        raise RuntimeError(f"Invalid base runtime-lock.json schema at {lock_path}")

    errors: list[str] = []
    for side in ("server", "client"):
        mods_dir = base_root / side / "mods"
        config_dir = base_root / side / "config"
        if not mods_dir.is_dir():
            raise FileNotFoundError(f"Missing base pack mods directory: {mods_dir}")
        if not config_dir.is_dir():
            raise FileNotFoundError(f"Missing base pack config directory: {config_dir}")
        expected = base_lock[side]
        if not isinstance(expected, dict) or not expected:
            raise RuntimeError(f"Empty or invalid base lock entries for {side} in {lock_path}")
        actual_jars = {p.name: p for p in sorted(mods_dir.glob("*.jar")) if p.is_file()}
        for name, expected_sha in sorted(expected.items()):
            jar_path = actual_jars.get(name)
            if jar_path is None:
                errors.append(f"{side}: missing base mod {name}")
                continue
            actual_sha = sha256(jar_path)
            if actual_sha != expected_sha:
                errors.append(
                    f"{side}: SHA-256 mismatch for base mod {name} "
                    f"(expected {expected_sha}, got {actual_sha})"
                )
        extra = sorted(actual_jars.keys() - expected.keys())
        if extra:
            errors.append(f"{side}: unexpected extra base mods not in runtime-lock.json: {extra}")
    if errors:
        raise RuntimeError(f"Base pack integrity check failed for {base_root}:\n  " + "\n  ".join(errors))
    return base_lock


def verify_required_staged_mods(lock: dict[str, dict[str, str]]) -> None:
    for side in ("server", "client"):
        side_mods = lock[side]
        missing = [name for name in REQUIRED_STAGED_MODS if name not in side_mods]
        if missing:
            raise RuntimeError(f"Required staged mods missing from {side}: {missing}")
        for pattern in REQUIRED_STAGED_MOD_PATTERNS:
            matches = sorted(name for name in side_mods if fnmatchcase(name, pattern))
            if len(matches) != 1:
                raise RuntimeError(
                    f"Expected exactly 1 staged mod matching {pattern!r} on {side}, found {matches}"
                )
    for name in REQUIRED_CLIENT_ONLY_MODS:
        if name in lock["server"]:
            raise RuntimeError(f"Required client-only mod leaked into server: {name}")
        if name not in lock["client"]:
            raise RuntimeError(f"Required client-only mod missing from client: {name}")


def swap_staged_root(candidate_root: Path, out_root: Path, backup_root: Path) -> None:
    if backup_root.exists():
        raise RuntimeError(
            f"Leftover backup directory exists at {backup_root}; inspect or clean it before staging"
        )
    had_existing = out_root.exists()
    if had_existing:
        out_root.rename(backup_root)
    try:
        candidate_root.rename(out_root)
    except BaseException:
        if had_existing and backup_root.exists() and not out_root.exists():
            backup_root.rename(out_root)
        raise
    if had_existing and backup_root.exists():
        shutil.rmtree(backup_root)


def stage_side(side: str, out_root: Path = OUT) -> dict:
    src = BASE / side
    dst = out_root / side
    (dst / "mods").mkdir(parents=True)

    skip_abs = {(src / rel).resolve() for rel in OMIT_REL_PATHS}

    def ignore(directory, names):
        base = Path(directory).resolve()
        return [n for n in names if (base / n) in skip_abs]

    for d in DATA_DIRS:
        if (src / d).is_dir():
            shutil.copytree(src / d, dst / d, ignore=ignore)

    if not PACK_GROOVY.is_dir():
        raise FileNotFoundError(f"Missing GroovyScript source directory: {PACK_GROOVY}")
    shutil.copytree(PACK_GROOVY, dst / "groovy")

    sync_pack_configs(dst)

    if (src / "eula.txt").is_file():
        shutil.copyfile(src / "eula.txt", dst / "eula.txt")

    omitted = set(REMOVE_BOTH) | (REMOVE_SERVER_ONLY if side == "server" else REMOVE_CLIENT_ONLY)
    for jar in sorted((src / "mods").glob("*.jar")):
        if jar.name in omitted:
            continue
        dst_name = CANONICAL_MOD_NAMES.get(jar.name, jar.name)
        shutil.copyfile(jar, dst / "mods" / dst_name)

    staged_jars = [*REPLACE_JARS.items(), *ADD_JARS.items()]
    if side == "client":
        staged_jars.extend(ADD_CLIENT_ONLY_JARS.items())
    for name, jar_path in staged_jars:
        if not jar_path.is_file():
            raise FileNotFoundError(f"Missing staged JAR: {jar_path}")
        expected_sha = PINNED_DOWNLOAD_SHA256.get(name)
        if expected_sha is not None:
            actual_sha = sha256(jar_path)
            if actual_sha != expected_sha:
                raise RuntimeError(
                    f"SHA-256 mismatch for {name} ({jar_path}): expected {expected_sha}, got {actual_sha}"
                )
        shutil.copyfile(jar_path, dst / "mods" / name)

    clean_configs(dst)

    # Verify CT-free, omitted-config, and synced-config invariants
    if (dst / "scripts").exists():
        raise RuntimeError(f"Unexpected scripts directory staged at {dst / 'scripts'}")
    zs_files = list(dst.rglob("*.zs"))
    if zs_files:
        raise RuntimeError(f"Unexpected .zs files staged in {dst}: {[str(p) for p in zs_files]}")
    if (dst / "config/storagedrawers.cfg").exists():
        raise RuntimeError(f"Omitted config was staged: {dst / 'config/storagedrawers.cfg'}")
    for _, rel_dst, required_lines in PACK_CONFIG_SPECS:
        verify_config_lines(dst / rel_dst, required_lines)

    mods_map = {p.name: sha256(p) for p in sorted((dst / "mods").glob("*.jar"))}
    leaked_ct = sorted(RETIRED_CT_JARS & mods_map.keys())
    if leaked_ct:
        raise RuntimeError(f"Retired CraftTweaker JARs leaked into {side}: {leaked_ct}")
    leaked_retired = sorted(RETIRED_MOD_JARS & mods_map.keys())
    if leaked_retired:
        raise RuntimeError(f"Retired mod JARs leaked into {side}: {leaked_retired}")
    return mods_map


def main() -> None:
    verify_gregtech_sync()
    validate_base_pack(BASE)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    candidate_root = OUT.parent / "pack.staging"
    backup_root = OUT.parent / "pack.prev"
    if backup_root.exists():
        raise RuntimeError(
            f"Leftover backup directory exists at {backup_root}; inspect or clean it before staging"
        )
    if candidate_root.exists():
        shutil.rmtree(candidate_root)
    candidate_root.mkdir(parents=True)

    lock = {side: stage_side(side, out_root=candidate_root) for side in ("server", "client")}
    server_only = sorted(set(lock["server"]) - set(lock["client"]))
    if server_only:
        raise RuntimeError(f"Server-only or filename-mismatched JARs detected: {server_only}")
    mismatched_hashes = [
        name for name, h in lock["server"].items() if lock["client"].get(name) != h
    ]
    if mismatched_hashes:
        raise RuntimeError(f"Server/client SHA-256 mismatch for JARs: {mismatched_hashes}")
    for name in ADD_CLIENT_ONLY_JARS:
        if name in lock["server"]:
            raise RuntimeError(f"Client-only JAR leaked into server: {name}")
        if name not in lock["client"]:
            raise RuntimeError(f"Client-only JAR missing from client: {name}")
    for name in (*REPLACE_JARS, *ADD_JARS):
        if name not in lock["server"] or name not in lock["client"]:
            raise RuntimeError(f"Shared staged JAR missing from server/client: {name}")
    for side in ("server", "client"):
        leaked = sorted(RETIRED_MOD_JARS & lock[side].keys())
        if leaked:
            raise RuntimeError(f"Retired mod JARs leaked into {side}: {leaked}")
    verify_required_staged_mods(lock)
    (candidate_root / "runtime-lock.json").write_text(json.dumps(lock, indent=2) + "\n", encoding="utf-8")

    swap_staged_root(candidate_root, OUT, backup_root)

    groovy_files = len([p for p in (OUT / "server/groovy").rglob("*") if p.is_file()])
    zs_files = len(list(OUT.rglob("*.zs")))
    print(f"Staged trimmed Cleanroom full pack at {OUT}")
    print(f"  server mods:  {len(lock['server'])}")
    print(f"  client mods:  {len(lock['client'])}")
    print(f"  groovy files: {groovy_files} (from {PACK_GROOVY})")
    print(f"  .zs files:    {zs_files}")
    for name in (*REPLACE_JARS, *ADD_JARS):
        print(f"  {name:40s} {lock['server'][name][:16]}...")
    for name in ADD_CLIENT_ONLY_JARS:
        print(f"  {name:40s} {lock['client'][name][:16]}... (client-only)")


if __name__ == "__main__":
    main()
