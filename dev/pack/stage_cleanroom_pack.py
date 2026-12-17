"""Stage the trimmed Step 3 Cleanroom 0.6.13-alpha + AE2 Supergiant + 12-16 2.0.0 full pack (CT-free)."""

import hashlib
import json
from pathlib import Path
import shutil

DEV = Path(__file__).resolve().parents[2]
BASE = DEV / "work/full-pack-upstream-refresh/pack-supergiant"
PACK_GROOVY = Path(r"D:\GTQT-Pack\overrides\groovy")
PACK_POLLUTION_CFG = Path(r"D:\GTQT-Pack\overrides\config\pollution.cfg")
OUT = DEV / "work/step3-cleanroom-fullpack/pack"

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
}

REMOVE_SERVER_ONLY = {
    # Client-only HUD/audio/render mods and their client-only library dependency
    "Durability101-forge-1.12-0.0.5.jar",
    "soundphysics-1.1.17.jar",
    "ctm-267602-2915363.jar",
    "OreLib-1.12.2-3.6.0.1.jar",
}

REMOVE_CLIENT_ONLY = {
    # Note: jecharacters MUST stay paired with hecharacters (TransformerHei extends jecharacters)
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
    "gregtech-meowmel-1.12.2-2.0.0.jar": DEV / "work/gtqt19/server/mods/gregtech-meowmel-1.12.2-2.0.0.jar",
    "gtqtcore-2.0.0.jar": Path(r"D:\GTQT-Core-1.12.2\build\libs\gtqtcore-2.0.0.jar"),
    "drtech-1.8.9.jar": Path(r"D:\GTQT-DrTech-1.12.2\build\libs\drtech-1.8.9.jar"),
    "Pollution-1.9.0.jar": Path(r"D:\GTQT-Pollution-1.12.2\build\libs\Pollution-1.9.0.jar"),
    "quantumhue-1.1.2.jar": DEV / "work/nov-pristine-audit/quantumhue-original/build/libs/quantumhue-1.1.2.jar",
    "gtqtgalaxy-1.9.0.jar": DEV / "work/gtqt19/server/mods/gtqtgalaxy-1.9.0.jar",
}

ADD_JARS = {
    "mwstorage-1.0.0.jar": DEV / "work/storage-mods/artifacts/mwstorage-1.0.0.jar",
    "functionalstoragelegacy-1.1.3-ae2s.jar": DEV / "work/storage-mods/artifacts/functionalstoragelegacy-1.1.3-ae2s.jar",
    "gtqtpackcompat-1.0.0.jar": Path(r"D:\GTQT-PackCompat-1.12.2\build\libs\gtqtpackcompat-1.0.0.jar"),
}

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


def stage_side(side: str) -> dict:
    src = BASE / side
    dst = OUT / side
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

    if not PACK_POLLUTION_CFG.is_file():
        raise FileNotFoundError(f"Missing Pollution config source: {PACK_POLLUTION_CFG}")
    pol_cfg_text = PACK_POLLUTION_CFG.read_text(encoding="utf-8")
    if not any(line.strip() == "B:enablePackMagicCompat=true" for line in pol_cfg_text.splitlines()):
        raise RuntimeError(
            f"Expected B:enablePackMagicCompat=true in {PACK_POLLUTION_CFG} for GTQT full pack"
        )
    pol_cfg_dst = dst / "config/pollution.cfg"
    pol_cfg_dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(PACK_POLLUTION_CFG, pol_cfg_dst)

    if (src / "eula.txt").is_file():
        shutil.copyfile(src / "eula.txt", dst / "eula.txt")

    omitted = set(REMOVE_BOTH) | (REMOVE_SERVER_ONLY if side == "server" else REMOVE_CLIENT_ONLY)
    for jar in sorted((src / "mods").glob("*.jar")):
        if jar.name in omitted:
            continue
        dst_name = CANONICAL_MOD_NAMES.get(jar.name, jar.name)
        shutil.copyfile(jar, dst / "mods" / dst_name)

    for name, jar_path in (*REPLACE_JARS.items(), *ADD_JARS.items()):
        if not jar_path.is_file():
            raise FileNotFoundError(f"Missing staged JAR: {jar_path}")
        shutil.copyfile(jar_path, dst / "mods" / name)

    clean_configs(dst)

    # Verify CT-free and omitted-config invariants
    if (dst / "scripts").exists():
        raise RuntimeError(f"Unexpected scripts directory staged at {dst / 'scripts'}")
    zs_files = list(dst.rglob("*.zs"))
    if zs_files:
        raise RuntimeError(f"Unexpected .zs files staged in {dst}: {[str(p) for p in zs_files]}")
    if (dst / "config/storagedrawers.cfg").exists():
        raise RuntimeError(f"Omitted config was staged: {dst / 'config/storagedrawers.cfg'}")

    mods_map = {p.name: sha256(p) for p in sorted((dst / "mods").glob("*.jar"))}
    leaked_ct = sorted(RETIRED_CT_JARS & mods_map.keys())
    if leaked_ct:
        raise RuntimeError(f"Retired CraftTweaker JARs leaked into {side}: {leaked_ct}")
    return mods_map


def main() -> None:
    if OUT.exists():
        shutil.rmtree(OUT)
    OUT.mkdir(parents=True)
    lock = {side: stage_side(side) for side in ("server", "client")}
    server_only = sorted(set(lock["server"]) - set(lock["client"]))
    if server_only:
        raise RuntimeError(f"Server-only or filename-mismatched JARs detected: {server_only}")
    mismatched_hashes = [
        name for name, h in lock["server"].items() if lock["client"].get(name) != h
    ]
    if mismatched_hashes:
        raise RuntimeError(f"Server/client SHA-256 mismatch for JARs: {mismatched_hashes}")
    for side in ("server", "client"):
        if "gtqt-cleanroom-quantumhue-timer-1.0.0.jar" in lock[side]:
            raise RuntimeError(f"Retired QuantumHue timer shim leaked into {side}")
    (OUT / "runtime-lock.json").write_text(json.dumps(lock, indent=2) + "\n", encoding="utf-8")
    groovy_files = len([p for p in (OUT / "server/groovy").rglob("*") if p.is_file()])
    zs_files = len(list(OUT.rglob("*.zs")))
    print(f"Staged trimmed Cleanroom full pack at {OUT}")
    print(f"  server mods:  {len(lock['server'])}")
    print(f"  client mods:  {len(lock['client'])}")
    print(f"  groovy files: {groovy_files} (from {PACK_GROOVY})")
    print(f"  .zs files:    {zs_files}")
    for name in (*REPLACE_JARS, *ADD_JARS):
        print(f"  {name:40s} {lock['server'][name][:16]}...")


if __name__ == "__main__":
    main()
