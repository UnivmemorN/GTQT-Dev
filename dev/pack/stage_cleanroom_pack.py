"""Stage the trimmed Step 3 Cleanroom 0.6.13-alpha + AE2 Supergiant + 12-16 2.0.0 full pack (CT-free)."""

import argparse
from fnmatch import fnmatchcase
import hashlib
import json
from pathlib import Path
import re
import shutil
import sys
import zipfile

HERE = Path(__file__).resolve().parent
DEV = HERE.parents[1]
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))
import audit_guideqt
import audit_pack_lang

BASE = DEV / "work/full-pack-upstream-refresh/pack-supergiant"
PACK_GROOVY = Path(r"D:\GTQT-Pack\overrides\groovy")
PACK_CONFIG_ROOT = Path(r"D:\GTQT-Pack\overrides\config")
PACK_GUIDEQT_DIR = PACK_CONFIG_ROOT / "guideQT"
PACK_POLLUTION_CFG = PACK_CONFIG_ROOT / "pollution.cfg"
PACK_RENDERLIB_CFG = PACK_CONFIG_ROOT / "renderlib.cfg"
PACK_JEIINTEGRATION_CFG = PACK_CONFIG_ROOT / "jeiintegration.cfg"
PACK_MOREFURNACES_CFG = PACK_CONFIG_ROOT / "morefurnaces.cfg"
PACK_GALAXYSPACE_CORE_CONF = PACK_CONFIG_ROOT / "GalaxySpace/core.conf"
PACK_STELLAR_CORE_CFG = PACK_CONFIG_ROOT / "stellar_core.cfg"
PACK_LOLIASM_CFG = PACK_CONFIG_ROOT / "loliasm.cfg"
PACK_VINTAGEFIX_PROPS = PACK_CONFIG_ROOT / "vintagefix.properties"
PACK_RTGC_CFG = PACK_CONFIG_ROOT / "RTGC/rtgc.cfg"
PACK_FUGUE_CFG = PACK_CONFIG_ROOT / "fugue.cfg"
PACK_GREGTECH_CFG = PACK_CONFIG_ROOT / "gregtech/gregtech.cfg"
PACK_AE2_CFG = PACK_CONFIG_ROOT / "ae2.cfg"
PACK_APPLYGRAY_ECO_CFG = PACK_CONFIG_ROOT / "applygray-eco.cfg"
PACK_APPLYGRAY_MM_CFG = PACK_CONFIG_ROOT / "applygray/matter-manipulator.cfg"
PACK_DEFAULT_QUESTS = PACK_CONFIG_ROOT / "betterquesting/DefaultQuests.json"
WORLD_SETTINGS_REL = Path("defaultworldgenerator-port/worldsettings.data")
DEFAULT_QUESTS_REL = Path("betterquesting/DefaultQuests.json")
GREGTECH_BUILD_JAR = DEV / "work/circuit-name-gt/GregTech/build/libs/gregtech-meowmel-1.12.2-2.0.0.jar"
GREGTECH_GTQT19_MIRROR_JAR = DEV / "work/gtqt19/server/mods/gregtech-meowmel-1.12.2-2.0.0.jar"
SATISMC_BUILD_JAR = DEV / "work/satisfactory-mc/build/libs/satismc-1.0.0.jar"
STRUCTURELIB_BUILD_JAR = DEV / "work/src-private/StructureLib/build/libs/structurelib-1.0.0.jar"
AE2_SUPERGIANT_BUILD_JAR = DEV / "work/src-private/Applied-Energistics-2-Supergiant/build/libs/AppliedEnergistics2-Supergiant-0.0.0+e9e5d9bce.jar"
APPLYGRAY_BUILD_JAR = DEV / "work/src-private/ApplyGray/build/libs/applygray-0.0.0+8374d13.jar"
RTGC_BUILD_JAR = DEV / "work/t1c-rtgc/build/libs/rtgc-1.1.0.jar"
OUT = DEV / "work/step3-cleanroom-fullpack/pack"
STAGING_MARKER_FILE = ".gtqt-staged-pack.json"
STAGING_MARKER_KIND = "gtqt-staged-cleanroom-pack"

NO_OVERLAP_PROTECTED_ROOTS = (
    HERE,
    DEV / "dev",
    DEV / "docs",
    BASE,
    PACK_GROOVY,
    PACK_CONFIG_ROOT,
    Path(r"D:\GTQT-Pack"),
    Path(r"D:\GTQT-Core-1.12.2"),
    Path(r"D:\GTQT-DrTech-1.12.2"),
    Path(r"D:\GTQT-Pollution-1.12.2"),
    Path(r"D:\GTQT-Galaxy-1.12.2"),
    Path(r"D:\GTQT-PackCompat-1.12.2"),
)

PACK_CONFIG_SPECS = (
    (
        PACK_RTGC_CFG,
        "config/RTGC/rtgc.cfg",
        ("B:worldTypeNotification=false",),
    ),
    (
        PACK_FUGUE_CFG,
        "config/fugue.cfg",
        ('B:"Enable TickCentral Patch"=false',),
    ),
    (
        PACK_POLLUTION_CFG,
        "config/pollution.cfg",
        ("B:enablePackMagicCompat=true",),
    ),
    (
        PACK_RENDERLIB_CFG,
        "config/renderlib.cfg",
        (
            "B:crashOnError=false",
            "B:enabled=false",
            "S:logStackTrace=DISABLED",
            "B:setContextDebugBit=false",
        ),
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
    (
        PACK_STELLAR_CORE_CFG,
        "config/stellar_core.cfg",
        (
            "B:ParallelModelLoader=false",
            "B:WipeModelCache=false",
            "B:AsyncItemStackCapabilityInit=false",
            "B:NBTTagImprovements=false",
            "B:ResourceLocationCanonicalization=false",
            "B:HudCaching=false",
            "B:AlwaysDeferChunkUpdates=false",
            "B:NoGLError=false",
            "B:StitcherCache=false",
            "B:ParallelTextureLoad=false",
            "B:ParallelTextureMapLoad=false",
        ),
    ),
    (
        PACK_LOLIASM_CFG,
        "config/loliasm.cfg",
        (
            "B:moreModelManagerCleanup=false",
            "B:delayItemStackCapabilityInit=true",
            "B:optimizeNBTTagCompoundBackingMap=true",
            "B:nbtBackingMapStringCanonicalization=true",
            "B:resourceLocationCanonicalization=false",
            "B:replaceSearchTreeWithJEISearching=true",
            "B:onDemandAnimatedTextures=false",
        ),
    ),
    (
        PACK_VINTAGEFIX_PROPS,
        "config/vintagefix.properties",
        (
            "mixin.dynamic_resources=true",
            "mixin.dynamic_resources.background_item_bake=true",
            "mixin.model_optimizations.location_canon=true",
            "mixin.model_optimizations.dedup_baked_quad=true",
            "mixin.textures=true",
        ),
    ),
    (
        PACK_GREGTECH_CFG,
        "config/gregtech/gregtech.cfg",
        (
            "B:showPostUhvContent=false",
        ),
    ),
    (
        PACK_AE2_CFG,
        "config/ae2.cfg",
        (
            "S:powerUnit=EU",
            "S:terminalStyle=TALL",
            "S:channels=DEFAULT",
        ),
    ),
    (
        PACK_APPLYGRAY_ECO_CFG,
        "config/applygray-eco.cfg",
        (
            "B:takeOverAeCraftingCpus=false",
        ),
    ),
    (
        PACK_APPLYGRAY_MM_CFG,
        "config/applygray/matter-manipulator.cfg",
        (
            "B:meEmptying=true",
            "I:mk3BlocksPerPlace=256",
        ),
    ),
)

PACK_CONFIG_SECTION_SPECS = (
    (
        PACK_RTGC_CFG,
        "config/RTGC/rtgc.cfg",
        {"client": ("B:worldTypeNotification=false",)},
    ),
    (
        PACK_RENDERLIB_CFG,
        "config/renderlib.cfg",
        {
            "general.opengldebugoutput": (
                "B:crashOnError=false",
                "B:enabled=false",
                "S:logStackTrace=DISABLED",
                "B:setContextDebugBit=false",
            ),
        },
    ),
    (
        PACK_POLLUTION_CFG,
        "config/pollution.cfg",
        {
            "general.packcompatswitch": (
                "B:enablePackMagicCompat=true",
            ),
            "general.pollutionsystemswitch": (
                "D:exposureSafeFlux=8.0",
                "D:exposureFullFlux=96.0",
                "D:exposureRiseFactor=0.1",
                "D:exposureDecay=2.0",
                "D:singleBlockFluxScrubberMultiplier=1.0",
                "D:fluxScrubberMultiplier=0.002",
                "D:maxFluxPerFlush=0.0",
                "D:riftThreshold=64.0",
                "I:riftSustainTicks=1200",
            ),
            "general.warpeventswitch": (
                "D:fluxThreshold=32.0",
                "D:fluxWarpRate=0.005",
            ),
        },
    ),
    (
        PACK_AE2_CFG,
        "config/ae2.cfg",
        {
            "client": ("S:powerUnit=EU",),
            "terminals": ("S:terminalStyle=TALL",),
            "general": ("S:channels=DEFAULT",),
            "worldgen": ("B:spawnPressesInMeteoritesEnabled=true",),
        },
    ),
    (
        PACK_APPLYGRAY_ECO_CFG,
        "config/applygray-eco.cfg",
        {
            "general": ("B:takeOverAeCraftingCpus=false",),
        },
    ),
    (
        PACK_APPLYGRAY_MM_CFG,
        "config/applygray/matter-manipulator.cfg",
        {
            "building": (
                "B:meEmptying=true",
                "I:mk3BlocksPerPlace=256",
            ),
        },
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
    "satismc-1.0.0.jar",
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
    "drtech-2.0.0.jar": Path(r"D:\GTQT-DrTech-1.12.2\build\libs\drtech-2.0.0.jar"),
    "Pollution-1.9.0.jar": Path(r"D:\GTQT-Pollution-1.12.2\build\libs\Pollution-1.9.0.jar"),
    "quantumhue-1.1.2.jar": DEV / "work/nov-pristine-audit/quantumhue-original/build/libs/quantumhue-1.1.2.jar",
    "gtqtgalaxy-1.9.0.jar": Path(r"D:\GTQT-Galaxy-1.12.2\build\libs\gtqtgalaxy-1.9.0.jar"),
    "satismc-1.0.0.jar": SATISMC_BUILD_JAR,
    "structurelib-1.0.0.jar": STRUCTURELIB_BUILD_JAR,
    "bogosorter-1.6.4.jar": DEV / "work/pack19-manifest/downloads/bogosorter-1.6.4.jar",
}

ADD_JARS = {
    "mwstorage-1.0.0.jar": DEV / "work/storage-mods/artifacts/mwstorage-1.0.0.jar",
    "functionalstoragelegacy-1.1.3-ae2s.jar": DEV / "work/storage-mods/artifacts/functionalstoragelegacy-1.1.3-ae2s.jar",
    "gtqtpackcompat-1.0.0.jar": Path(r"D:\GTQT-PackCompat-1.12.2\build\libs\gtqtpackcompat-1.0.0.jar"),
    "farmers-delight-legacy-1517486-10112902.jar": DEV / "work/step3-cleanroom-fullpack/downloads/farmers-delight-legacy-1517486-10112902.jar",
}

ADD_CLIENT_ONLY_JARS = {
    "jecharacters-1.12.0-3.7.4.jar": DEV / "work/step3-cleanroom-fullpack/downloads/jecharacters-1.12.0-3.7.4.jar",
    "Nothirium-1.12.2-0.4.9-beta.jar": DEV / "work/step3-cleanroom-fullpack/downloads/Nothirium-1.12.2-0.4.9-beta.jar",
    "RenderLib-1.12.2-1.4.5.jar": DEV / "work/step3-cleanroom-fullpack/downloads/RenderLib-1.12.2-1.4.5.jar",
    "naughthirium-3.0.0.jar": DEV / "work/step3-cleanroom-fullpack/downloads/naughthirium-3.0.0.jar",
}

PINNED_DOWNLOAD_SHA256 = {
    "bogosorter-1.6.4.jar": "08286ce5971766c02e7ae522357b5ef4aa35b15bf9ee226053932c34582a8a53",
    "jecharacters-1.12.0-3.7.4.jar": "45953ad7ac999e43755c4c79b39d314a1c57bf7ce07be735cbfaa5491ac04cdf",
    "Nothirium-1.12.2-0.4.9-beta.jar": "a86e5aa4fd09b6fd782da9d797ca9e4ab32de4453cf762e1aa3212dfb9e27d12",
    "RenderLib-1.12.2-1.4.5.jar": "eeca6dc4ef5acf3069e4b8747e4dbfa253323cc44cd90c8ddb6d70587fe0d35f",
    "naughthirium-3.0.0.jar": "519432c7710510b30e33f11555187295b19ecfe0a50c47d43d952c849dee7128",
    "farmers-delight-legacy-1517486-10112902.jar": "a19667bafa92a66cda42e8d5b54ad351df225c1ab1262fa0f3cc3682689ff9cb",
}

RETIRED_MOD_JARS = {
    "drtech-1.8.9.jar",
    "hecharacters-1.12.2-1.4.1.jar",
    "jecharacters-1.12.0-3.7.2.jar",
    "bogosorter-1.6.2.jar",
    "gtqt-cleanroom-quantumhue-timer-1.0.0.jar",
}

REQUIRED_STAGED_MODS = (
    "jei-4.35.1.jar",
    "modularui-3.1.6.jar",
    "groovyscript-1.5.0.jar",
    "MoreFurnaces-Nomifactory-Edition-1.12.2-1.11.0.jar",
    "galaxy-space-addon-for-galacticraft-238770-7005609.jar",
    "galacticraft-legacy-564236-6364107.jar",
    "gregtech-meowmel-1.12.2-2.0.0.jar",
    "gtqtcore-2.0.0.jar",
    "drtech-2.0.0.jar",
    "Pollution-1.9.0.jar",
    "quantumhue-1.1.2.jar",
    "gtqtgalaxy-1.9.0.jar",
    "gtqtpackcompat-1.0.0.jar",
    "satismc-1.0.0.jar",
    "structurelib-1.0.0.jar",
    "bogosorter-1.6.4.jar",
    "farmers-delight-legacy-1517486-10112902.jar",
)

REQUIRED_STAGED_MOD_PATTERNS = (
    "AppliedEnergistics2-Supergiant-*.jar",
    "applygray-*.jar",
    "satismc-*.jar",
)

REQUIRED_CLIENT_ONLY_MODS = (
    "jecharacters-1.12.0-3.7.4.jar",
    "Nothirium-1.12.2-0.4.9-beta.jar",
    "RenderLib-1.12.2-1.4.5.jar",
    "naughthirium-3.0.0.jar",
)

FORBIDDEN_SERVER_MOD_PATTERNS = (
    "nothirium*.jar",
    "renderlib*.jar",
    "naughthirium*.jar",
)

CLIENT_ONLY_RENDERER_SPECS = (
    {
        "filename": "Nothirium-1.12.2-0.4.9-beta.jar",
        "modid": "nothirium",
        "sha256": PINNED_DOWNLOAD_SHA256["Nothirium-1.12.2-0.4.9-beta.jar"],
        "prefixes": ("nothirium",),
        "markers": ("meldexun/nothirium/", "mixins.nothirium.json"),
    },
    {
        "filename": "RenderLib-1.12.2-1.4.5.jar",
        "modid": "renderlib",
        "sha256": PINNED_DOWNLOAD_SHA256["RenderLib-1.12.2-1.4.5.jar"],
        "prefixes": ("renderlib",),
        "markers": ("meldexun/renderlib/", "mixins.renderlib.json"),
    },
    {
        "filename": "naughthirium-3.0.0.jar",
        "modid": "naughthirium",
        "sha256": PINNED_DOWNLOAD_SHA256["naughthirium-3.0.0.jar"],
        "prefixes": ("naughthirium",),
        "markers": ("zone/rong/naughthirium/", "mixins.naughthirium.json"),
    },
)
MCMOD_ID_RE = re.compile(r'"modid"\s*:\s*"([^"]+)"', re.IGNORECASE)
FORBIDDEN_RENDERER_MODIDS = {spec["modid"] for spec in CLIENT_ONLY_RENDERER_SPECS}
FORBIDDEN_RENDERER_SHA256 = {spec["sha256"]: spec["filename"] for spec in CLIENT_ONLY_RENDERER_SPECS}

OMIT_REL_PATHS = {
    "config/AppliedEnergistics2",
    "config/enderio",
    "config/endercore",
    "config/farmers_future_delight/workstations/_example_workstations.zs",
    "config/farmers_future_delight/workstations/_example_workstations_simple.zs",
    "config/ftbquests",
    "config/fancymenu",
    "config/futuremc",
    "config/gregtechfoodoption.cfg",
    "config/InGameInfo.xml",
    "config/InGameInfoXML.cfg",
    "config/quantumhue/igi.json",
    "config/storagedrawers.cfg",
    "config/tconstruct_oredictcache.dat",
    "resources/jei/lang/zh_cn.lang",
    "resources/ftbquests",
    "resources/ftbmoney",
    "resources/treasure2",
}

# groovy/ is staged directly from PACK_GROOVY; scripts/ is retired and never staged.
DATA_DIRS = ("config", "patchouli_books", "resources", "touhou-little-maid-server-pack")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def paths_overlap(first: Path, second: Path) -> bool:
    ra = first.resolve()
    rb = second.resolve()
    return ra == rb or rb in ra.parents or ra in rb.parents


def has_directory_marker(directory: Path, marker_filename: str, expected_kind: str) -> bool:
    marker_path = directory / marker_filename
    if not marker_path.is_file() or marker_path.is_symlink():
        return False
    try:
        payload = json.loads(marker_path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return False
    return isinstance(payload, dict) and payload.get("marker") == expected_kind


def write_directory_marker(directory: Path, marker_filename: str, expected_kind: str) -> None:
    payload = {"marker": expected_kind, "path": str(directory.resolve())}
    (directory / marker_filename).write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")


def validate_non_repo_target(
    target: Path,
    label: str,
    extra_protected: tuple[Path, ...] = (),
    dev_root: Path = DEV,
) -> Path:
    resolved = target.resolve()
    dev_resolved = dev_root.resolve()
    work_resolved = (dev_resolved / "work").resolve()
    if len(resolved.parts) <= 2:
        raise ValueError(f"Refusing {label} near filesystem root: {resolved}")
    if resolved == dev_resolved or resolved in dev_resolved.parents or resolved == work_resolved:
        raise ValueError(f"Refusing {label} equal to or above workspace root/work dir: {resolved}")
    if dev_resolved in resolved.parents and work_resolved not in resolved.parents:
        raise ValueError(f"Refusing {label} inside {dev_resolved} outside {work_resolved}: {resolved}")
    for protected in (*NO_OVERLAP_PROTECTED_ROOTS, *extra_protected):
        prot_resolved = protected.resolve()
        if paths_overlap(resolved, prot_resolved):
            raise ValueError(f"Refusing {label} ({resolved}) overlapping protected path {prot_resolved}")
    for cur in (resolved, *resolved.parents):
        if cur == dev_resolved:
            continue
        if (cur / ".git").exists():
            raise ValueError(f"Refusing {label} ({resolved}) inside git repository/worktree {cur}")
    return resolved


def validate_stage_out_dir(
    out_dir: Path,
    extra_protected: tuple[Path, ...] = (),
    dev_root: Path = DEV,
) -> Path:
    if out_dir.is_symlink():
        raise ValueError(f"Refusing symlink --out directory: {out_dir}")
    resolved = validate_non_repo_target(out_dir, "--out", extra_protected=extra_protected, dev_root=dev_root)
    if resolved.exists():
        if not resolved.is_dir():
            raise ValueError(f"--out exists and is not a directory: {resolved}")
        entries = list(resolved.iterdir())
        if entries and not has_directory_marker(resolved, STAGING_MARKER_FILE, STAGING_MARKER_KIND):
            raise RuntimeError(
                f"Refusing to replace existing non-empty --out directory without {STAGING_MARKER_FILE}: {resolved}"
            )
    candidate_root = resolved.parent / (resolved.name + ".staging")
    if candidate_root.exists():
        if not candidate_root.is_dir() or candidate_root.is_symlink():
            raise ValueError(f"Staging candidate path is not a regular directory: {candidate_root}")
        entries = list(candidate_root.iterdir())
        if entries and not has_directory_marker(candidate_root, STAGING_MARKER_FILE, STAGING_MARKER_KIND):
            raise RuntimeError(
                f"Refusing to clean non-empty candidate staging directory without {STAGING_MARKER_FILE}: {candidate_root}"
            )
    return resolved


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


def parse_forge_config_sections(path: Path) -> dict[str, dict[str, list[str]]]:
    if not path.is_file():
        raise FileNotFoundError(f"Missing required Forge config: {path}")
    stack: list[str] = []
    in_list = False
    sections: dict[str, dict[str, list[str]]] = {}
    for line_no, raw_line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
        stripped = raw_line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        if in_list:
            if stripped == ">":
                in_list = False
            continue
        if stripped.endswith("<"):
            in_list = True
            continue
        if stripped.endswith("{"):
            name = stripped[:-1].strip().strip('"')
            stack.append(name)
            sections.setdefault(".".join(stack), {})
            continue
        if stripped == "}":
            if not stack:
                raise RuntimeError(f"Unbalanced '}}' at {path}:{line_no}")
            stack.pop()
            continue
        if "=" in stripped and stack:
            key, value = stripped.split("=", 1)
            sections.setdefault(".".join(stack), {}).setdefault(key.strip(), []).append(value.strip())
    if stack or in_list:
        raise RuntimeError(f"Unterminated Forge config block in {path}: stack={stack}, in_list={in_list}")
    return sections


def verify_forge_config_sections(path: Path, required_sections: dict[str, tuple[str, ...]]) -> None:
    sections = parse_forge_config_sections(path)
    errors: list[str] = []
    for section_name, expected_entries in required_sections.items():
        actual = sections.get(section_name)
        if actual is None:
            errors.append(f"missing section [{section_name}]")
            continue
        for entry in expected_entries:
            key, expected_val = entry.split("=", 1)
            values = actual.get(key.strip())
            if values != [expected_val.strip()]:
                errors.append(f"[{section_name}] {key.strip()}: expected {expected_val.strip()!r}, got {values!r}")
    if errors:
        raise RuntimeError(f"Forge config section invariant failed for {path}: " + "; ".join(errors))


def audit_satismc_jar(jar_path: Path) -> None:
    if not jar_path.is_file():
        raise FileNotFoundError(f"Missing SatisMC JAR: {jar_path}")
    forbidden_ref = b"gregtech/client/renderer/godforge/util/"
    required_refs = (
        b"gregtech/client/renderer/handler/FaceVisibility",
        b"gregtech/client/renderer/handler/FaceCulledRenderBlocks",
    )
    preview_class = "meowmel/satismc/client/render/BlueprintPreviewRenderer.class"
    stale_classes: list[str] = []
    preview_bytes: bytes | None = None
    with zipfile.ZipFile(jar_path) as archive:
        for name in archive.namelist():
            if not name.endswith(".class"):
                continue
            data = archive.read(name)
            if forbidden_ref in data:
                stale_classes.append(name)
            if name == preview_class:
                preview_bytes = data
    if stale_classes:
        raise RuntimeError(
            f"Stale GT 1.9 godforge.util reference(s) found in {jar_path}: {stale_classes}"
        )
    if preview_bytes is None:
        raise RuntimeError(f"Missing {preview_class} in {jar_path}")
    missing_refs = [ref.decode("ascii") for ref in required_refs if ref not in preview_bytes]
    if missing_refs:
        raise RuntimeError(
            f"{preview_class} in {jar_path} missing expected GT 2.0.0 handler refs: {missing_refs}"
        )


def sync_pack_configs(dst: Path, default_quests: Path | None = None) -> None:
    world_settings = PACK_CONFIG_ROOT / WORLD_SETTINGS_REL
    if not world_settings.is_file():
        raise FileNotFoundError(f"Missing world presets: {world_settings}")
    if world_settings.stat().st_size == 0:
        raise ValueError(f"Empty world presets: {world_settings}")
    presets_dst = dst / "config" / WORLD_SETTINGS_REL
    presets_dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(world_settings, presets_dst)
    quests_src = PACK_DEFAULT_QUESTS if default_quests is None else default_quests
    if not quests_src.is_file():
        raise FileNotFoundError(f"Missing DefaultQuests.json: {quests_src}")
    if quests_src.stat().st_size == 0:
        raise ValueError(f"Empty DefaultQuests.json: {quests_src}")
    quests_dst = dst / "config" / DEFAULT_QUESTS_REL
    quests_dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(quests_src, quests_dst)
    for src_path, rel_dst, required_lines in PACK_CONFIG_SPECS:
        verify_config_lines(src_path, required_lines)
        cfg_dst = dst / rel_dst
        cfg_dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src_path, cfg_dst)
    for src_path, _, required_sections in PACK_CONFIG_SECTION_SPECS:
        verify_forge_config_sections(src_path, required_sections)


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


def inspect_jar_for_client_only_renderers(jar_path: Path, actual_sha: str | None = None) -> list[str]:
    """Return match reasons if a JAR belongs to the client-only Nothirium/RenderLib/Naughthirium stack."""
    reasons: list[str] = []
    low_name = jar_path.name.casefold()
    for pattern in FORBIDDEN_SERVER_MOD_PATTERNS:
        if fnmatchcase(low_name, pattern):
            reasons.append(f"filename matches {pattern!r}")
    digest = actual_sha if actual_sha is not None else sha256(jar_path)
    if digest in FORBIDDEN_RENDERER_SHA256:
        reasons.append(f"sha256 matches {FORBIDDEN_RENDERER_SHA256[digest]}")

    try:
        with zipfile.ZipFile(jar_path) as archive:
            names = archive.namelist()
            if "mcmod.info" in names:
                mcmod_text = archive.read("mcmod.info").decode("utf-8", errors="replace")
                found_ids = sorted({m.group(1).casefold() for m in MCMOD_ID_RE.finditer(mcmod_text)} & FORBIDDEN_RENDERER_MODIDS)
                if found_ids:
                    reasons.append(f"mcmod.info modid={found_ids}")
            if "META-INF/MANIFEST.MF" in names:
                manifest_text = archive.read("META-INF/MANIFEST.MF").decode("utf-8", errors="replace").casefold()
                for modid in sorted(FORBIDDEN_RENDERER_MODIDS):
                    if modid in manifest_text:
                        reasons.append(f"MANIFEST.MF references {modid!r}")
            for spec in CLIENT_ONLY_RENDERER_SPECS:
                for marker in spec["markers"]:
                    if any(n == marker or n.startswith(marker) for n in names):
                        reasons.append(f"embedded marker {marker!r} ({spec['modid']})")
                        break
    except zipfile.BadZipFile:
        reasons.append("unreadable zip archive")
    return reasons


def audit_nothirium_stack_isolation(server_mods_dir: Path, client_mods_dir: Path) -> dict:
    """Independently verify client presence/hashes and server absence (by filename, hash, and JAR metadata)."""
    server_leaks: list[dict] = []
    client_issues: list[str] = []
    client_verified: dict[str, str] = {}

    if not server_mods_dir.is_dir():
        raise FileNotFoundError(f"Missing server mods directory: {server_mods_dir}")
    if not client_mods_dir.is_dir():
        raise FileNotFoundError(f"Missing client mods directory: {client_mods_dir}")

    for jar_path in sorted(server_mods_dir.glob("*.jar")):
        if not jar_path.is_file():
            continue
        reasons = inspect_jar_for_client_only_renderers(jar_path)
        if reasons:
            server_leaks.append({"filename": jar_path.name, "reasons": reasons})

    for spec in CLIENT_ONLY_RENDERER_SPECS:
        fname = spec["filename"]
        jar_path = client_mods_dir / fname
        if not jar_path.is_file():
            client_issues.append(f"missing client-only JAR: {fname}")
            continue
        actual_sha = sha256(jar_path)
        if actual_sha != spec["sha256"]:
            client_issues.append(
                f"SHA-256 mismatch for {fname}: expected {spec['sha256']}, got {actual_sha}"
            )
            continue
        reasons = inspect_jar_for_client_only_renderers(jar_path, actual_sha=actual_sha)
        if not any(spec["modid"] in r for r in reasons):
            client_issues.append(f"{fname} missing expected embedded modid/markers for {spec['modid']}")
            continue
        client_verified[fname] = actual_sha

    return {
        "clientVerified": client_verified,
        "clientIssues": client_issues,
        "serverLeaks": server_leaks,
        "passed": len(client_issues) == 0 and len(server_leaks) == 0,
    }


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
    for pattern in FORBIDDEN_SERVER_MOD_PATTERNS:
        leaked = sorted(name for name in lock["server"] if fnmatchcase(name.casefold(), pattern))
        if leaked:
            raise RuntimeError(f"Forbidden client-only renderer mod matching {pattern!r} leaked into server: {leaked}")
    for srv_name, srv_sha in lock["server"].items():
        if srv_sha in FORBIDDEN_RENDERER_SHA256:
            raise RuntimeError(
                f"Forbidden client-only renderer SHA-256 leaked into server as {srv_name} "
                f"(matches {FORBIDDEN_RENDERER_SHA256[srv_sha]})"
            )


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


def sync_guideqt_client(dst: Path, guideqt_dir: Path) -> dict:
    """Audit and sync GTQT-owned GuideQT namespaces into client/config/guideQT only."""
    report = audit_guideqt.validate_guideqt_dir(guideqt_dir)
    if not report["passed"]:
        raise RuntimeError(
            "GuideQT audit failed before staging: " + json.dumps(report["errors"], ensure_ascii=False)
        )
    dst_guideqt = dst / "config/guideQT"
    for rel_sub in audit_guideqt.ALLOWED_SYNC_SUBDIRS:
        src_sub = guideqt_dir / rel_sub
        dst_sub = dst_guideqt / rel_sub
        if dst_sub.exists():
            shutil.rmtree(dst_sub)
        if not src_sub.is_dir():
            continue
        dst_sub.parent.mkdir(parents=True, exist_ok=True)
        shutil.copytree(src_sub, dst_sub)
    return report


def stage_side(
    side: str,
    out_root: Path = OUT,
    replace_jars: dict[str, Path] | None = None,
    add_jars: dict[str, Path] | None = None,
    guideqt_dir: Path | None = None,
    default_quests: Path | None = None,
    remove_patterns: tuple[str, ...] = (),
) -> dict:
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

    sync_pack_configs(dst, default_quests=default_quests)
    if side == "client" and guideqt_dir is not None:
        sync_guideqt_client(dst, guideqt_dir)

    if side == "server":
        (dst / "server.properties").write_text(
            "level-type=ffd_cac\n"
            'generator-settings={"ffdGenerator":"modern_v1"}\n'
            "allow-flight=true\n"
            "max-tick-time=180000\n",
            encoding="ascii",
            newline="\n",
        )

    if (src / "eula.txt").is_file():
        shutil.copyfile(src / "eula.txt", dst / "eula.txt")

    omitted = set(REMOVE_BOTH) | (REMOVE_SERVER_ONLY if side == "server" else REMOVE_CLIENT_ONLY)
    for jar in sorted((src / "mods").glob("*.jar")):
        if jar.name in omitted or any(fnmatchcase(jar.name, pat) for pat in remove_patterns):
            continue
        dst_name = CANONICAL_MOD_NAMES.get(jar.name, jar.name)
        shutil.copyfile(jar, dst / "mods" / dst_name)

    effective_replace = REPLACE_JARS if replace_jars is None else replace_jars
    effective_add = ADD_JARS if add_jars is None else add_jars
    staged_jars = [*effective_replace.items(), *effective_add.items()]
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
    for rel_omitted in sorted(OMIT_REL_PATHS):
        if (dst / rel_omitted).exists():
            raise RuntimeError(f"Omitted path was staged: {dst / rel_omitted}")
    for _, rel_dst, required_lines in PACK_CONFIG_SPECS:
        verify_config_lines(dst / rel_dst, required_lines)
    for _, rel_dst, required_sections in PACK_CONFIG_SECTION_SPECS:
        verify_forge_config_sections(dst / rel_dst, required_sections)

    mods_map = {p.name: sha256(p) for p in sorted((dst / "mods").glob("*.jar"))}
    leaked_ct = sorted(RETIRED_CT_JARS & mods_map.keys())
    if leaked_ct:
        raise RuntimeError(f"Retired CraftTweaker JARs leaked into {side}: {leaked_ct}")
    leaked_retired = sorted(RETIRED_MOD_JARS & mods_map.keys())
    if leaked_retired:
        raise RuntimeError(f"Retired mod JARs leaked into {side}: {leaked_retired}")
    return mods_map


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=OUT, help="output staged pack directory")
    parser.add_argument("--gregtech-jar", type=Path, help="override gregtech-meowmel-1.12.2-2.0.0.jar path")
    parser.add_argument("--gtqtcore-jar", type=Path, help="override gtqtcore-2.0.0.jar path")
    parser.add_argument("--drtech-jar", type=Path, help="override drtech-2.0.0.jar path")
    parser.add_argument("--pollution-jar", type=Path, help="override Pollution-1.9.0.jar path")
    parser.add_argument("--packcompat-jar", type=Path, help="override gtqtpackcompat-1.0.0.jar path")
    parser.add_argument("--structurelib-jar", type=Path, help="override structurelib-1.0.0.jar path")
    parser.add_argument("--quantumhue-jar", type=Path, help="override quantumhue-1.1.2.jar path")
    parser.add_argument("--gtqtgalaxy-jar", type=Path, help="override gtqtgalaxy-1.9.0.jar path")
    parser.add_argument("--satismc-jar", type=Path, help="override satismc-1.0.0.jar path")
    parser.add_argument("--ae2-supergiant-jar", type=Path, help="override AppliedEnergistics2-Supergiant-*.jar path")
    parser.add_argument("--applygray-jar", type=Path, help="override applygray-*.jar path (staged to both server and client)")
    parser.add_argument("--rtgc-jar", type=Path, help="override rtgc-*.jar path (staged to both server and client)")
    parser.add_argument("--guideqt-dir", type=Path, help="override overrides/config/guideQT directory (client-only)")
    parser.add_argument("--default-quests", type=Path, help="override overrides/config/betterquesting/DefaultQuests.json path")
    return parser.parse_args(argv)


def main(argv=None) -> None:
    args = parse_args(argv)
    out_dir = validate_stage_out_dir(args.out)
    replace_jars = dict(REPLACE_JARS)
    add_jars = dict(ADD_JARS)
    remove_patterns: list[str] = []
    if args.gregtech_jar is not None:
        replace_jars["gregtech-meowmel-1.12.2-2.0.0.jar"] = args.gregtech_jar.resolve(strict=True)
    else:
        verify_gregtech_sync()
    if args.gtqtcore_jar is not None:
        replace_jars["gtqtcore-2.0.0.jar"] = args.gtqtcore_jar.resolve(strict=True)
    if args.drtech_jar is not None:
        replace_jars["drtech-2.0.0.jar"] = args.drtech_jar.resolve(strict=True)
    if args.pollution_jar is not None:
        replace_jars["Pollution-1.9.0.jar"] = args.pollution_jar.resolve(strict=True)
    if args.packcompat_jar is not None:
        add_jars["gtqtpackcompat-1.0.0.jar"] = args.packcompat_jar.resolve(strict=True)
    if args.structurelib_jar is not None:
        replace_jars["structurelib-1.0.0.jar"] = args.structurelib_jar.resolve(strict=True)
    if args.quantumhue_jar is not None:
        replace_jars["quantumhue-1.1.2.jar"] = args.quantumhue_jar.resolve(strict=True)
    if args.gtqtgalaxy_jar is not None:
        replace_jars["gtqtgalaxy-1.9.0.jar"] = args.gtqtgalaxy_jar.resolve(strict=True)
    if args.satismc_jar is not None:
        replace_jars["satismc-1.0.0.jar"] = args.satismc_jar.resolve(strict=True)
    ae2_jar = (args.ae2_supergiant_jar if args.ae2_supergiant_jar is not None else AE2_SUPERGIANT_BUILD_JAR).resolve(
        strict=True
    )
    remove_patterns.append("AppliedEnergistics2-Supergiant-*.jar")
    add_jars[ae2_jar.name] = ae2_jar
    ag_jar = (args.applygray_jar if args.applygray_jar is not None else APPLYGRAY_BUILD_JAR).resolve(strict=True)
    remove_patterns.append("applygray-*.jar")
    add_jars[ag_jar.name] = ag_jar
    rtgc_jar = (args.rtgc_jar if args.rtgc_jar is not None else RTGC_BUILD_JAR).resolve(strict=True)
    remove_patterns.append("rtgc-*.jar")
    add_jars[rtgc_jar.name] = rtgc_jar
    guideqt_dir: Path | None = None
    if args.guideqt_dir is not None:
        guideqt_dir = args.guideqt_dir.resolve(strict=True)
    elif PACK_GUIDEQT_DIR.is_dir():
        guideqt_dir = PACK_GUIDEQT_DIR.resolve(strict=True)
    default_quests = (
        args.default_quests.resolve(strict=True)
        if args.default_quests is not None
        else PACK_DEFAULT_QUESTS.resolve(strict=True)
    )
    guideqt_report = audit_guideqt.validate_guideqt_dir(guideqt_dir) if guideqt_dir is not None else None
    if guideqt_report is not None and not guideqt_report["passed"]:
        raise RuntimeError(
            "GuideQT audit failed: " + json.dumps(guideqt_report["errors"], ensure_ascii=False)
        )

    validate_base_pack(BASE)

    out_dir.parent.mkdir(parents=True, exist_ok=True)
    candidate_root = out_dir.parent / (out_dir.name + ".staging")
    backup_root = out_dir.parent / (out_dir.name + ".prev")
    if backup_root.exists():
        raise RuntimeError(
            f"Leftover backup directory exists at {backup_root}; inspect or clean it before staging"
        )
    if candidate_root.exists():
        shutil.rmtree(candidate_root)
    candidate_root.mkdir(parents=True)
    write_directory_marker(candidate_root, STAGING_MARKER_FILE, STAGING_MARKER_KIND)

    lock = {
        side: stage_side(
            side,
            out_root=candidate_root,
            replace_jars=replace_jars,
            add_jars=add_jars,
            guideqt_dir=guideqt_dir,
            default_quests=default_quests,
            remove_patterns=tuple(remove_patterns),
        )
        for side in ("server", "client")
    }
    expected_quests_sha = sha256(default_quests)
    for side in ("server", "client"):
        staged_quests = candidate_root / side / "config" / DEFAULT_QUESTS_REL
        if sha256(staged_quests) != expected_quests_sha:
            raise RuntimeError(f"DefaultQuests.json SHA-256 mismatch on {side}: {staged_quests}")
    if (candidate_root / "server/config/guideQT/pages/gtqt").exists():
        raise RuntimeError("Client-only GuideQT pages leaked into server/config/guideQT/pages/gtqt")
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
    for name in (*replace_jars, *add_jars):
        if name not in lock["server"] or name not in lock["client"]:
            raise RuntimeError(f"Shared staged JAR missing from server/client: {name}")
    for side in ("server", "client"):
        leaked = sorted(RETIRED_MOD_JARS & lock[side].keys())
        if leaked:
            raise RuntimeError(f"Retired mod JARs leaked into {side}: {leaked}")
    verify_required_staged_mods(lock)
    for side in ("server", "client"):
        audit_satismc_jar(candidate_root / side / "mods" / "satismc-1.0.0.jar")
    nothi_audit = audit_nothirium_stack_isolation(candidate_root / "server/mods", candidate_root / "client/mods")
    if not nothi_audit["passed"]:
        raise RuntimeError(
            "Nothirium/RenderLib/Naughthirium isolation audit failed: "
            + json.dumps(nothi_audit, ensure_ascii=False)
        )
    lang_report = audit_pack_lang.audit_client_dir(candidate_root / "client")
    lang_report["gtqtOwnedIssues"] = audit_pack_lang.find_gtqt_issues(lang_report)
    if lang_report["guardedOverrideIssues"]:
        raise RuntimeError(
            "Merged pack localization audit failed on guarded override keys: "
            + json.dumps(lang_report["guardedOverrideIssues"], ensure_ascii=False)
        )
    if lang_report["gtqtOwnedIssues"]:
        raise RuntimeError(
            "Merged pack localization audit failed on GTQT-owned mod keys: "
            + json.dumps(lang_report["gtqtOwnedIssues"][:20], ensure_ascii=False)
        )
    (candidate_root / "lang-audit.json").write_text(
        json.dumps(lang_report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    if guideqt_report is not None:
        (candidate_root / "guideqt-audit.json").write_text(
            json.dumps(guideqt_report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
        )
    (candidate_root / "runtime-lock.json").write_text(json.dumps(lock, indent=2) + "\n", encoding="utf-8")

    swap_staged_root(candidate_root, out_dir, backup_root)

    groovy_files = len([p for p in (out_dir / "server/groovy").rglob("*") if p.is_file()])
    zs_files = len(list(out_dir.rglob("*.zs")))
    print(f"Staged trimmed Cleanroom full pack at {out_dir}")
    print(f"  server mods:  {len(lock['server'])}")
    print(f"  client mods:  {len(lock['client'])}")
    print(f"  groovy files: {groovy_files} (from {PACK_GROOVY})")
    print(f"  .zs files:    {zs_files}")
    print(
        f"  lang audit:   en={lang_report['enKeyCount']} zh={lang_report['zhKeyCount']} "
        f"guardedIssues={len(lang_report['guardedOverrideIssues'])} "
        f"gtqtOwnedIssues={len(lang_report['gtqtOwnedIssues'])} "
        f"placeholderMismatches={lang_report['placeholderMismatchCount']} "
        f"dupKeyPrefixes={lang_report['dupKeyPrefixCount']}"
    )
    for name in (*replace_jars, *add_jars):
        print(f"  {name:40s} {lock['server'][name][:16]}...")
    for name in ADD_CLIENT_ONLY_JARS:
        print(f"  {name:40s} {lock['client'][name][:16]}... (client-only)")


if __name__ == "__main__":
    main()
