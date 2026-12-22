"""Cleanroom 0.6.13-alpha L3 acceptance runner for Copper Block Unification + Copper Thermal Core (2B).

Uses shared `l3_probe_runner.py` + `probe/ProbeCommon.java` to verify:
1. Dedicated-server post-loadComplete preflight (`GTQT_COPPER_UNIFY_PREFLIGHT_OK`):
   - Source-level OreDict filtering leaves GT Copper Block (`gregtech:meta_block_compressed_1:9`) as canonical `blockCopper`
     while stripping FFD 8 full copper blocks, GC `:9/:10/:11`, and Forestry `resource_storage:0..3`, and preserving
     `blockCopperCut` and GC `blockSilicon` (`:13`);
   - Banned GC/FFD crafting & uncrafting recipes are `DummyRecipe`, GC `:12/:13` remain active, and 1:1 decorative
     `gtqtpackcompat:farmers_future_delight/copper_block` matches GT Copper Block without self-matching FFD Copper Block;
   - All 24 FFD cut-copper blocks/stairs/slabs have ZERO TiC smeltery melting recipes even after `FFDRawOreCompat`
     `FMLLoadCompleteEvent`, while GT Copper Block melts at 1296 mB;
   - `gtqtcore:steam_casing:7` (`COPPER_THERMAL_CORE`) keeps `SEALED_WATER_CELL` at `:6` and has shaped + LV Assembler recipes.
2. Live server rig (`GTQT_COPPER_UNIFY_SERVER_RIG_OK`):
   - 5x5x5 `MetaTileEntityThermalStorage` forms Tier-3 `COPPER` (`421200 HU`, `1073 K`) with 27 `COPPER_THERMAL_CORE`
     blocks and rejects legacy raw GT Copper Block.
3. Live 1280x720 hidden-desktop client (`GTQT_COPPER_UNIFY_HEI_OK` + 2 FBO PNG screenshots):
   - HEI hides GC `:9/:10/:11` while keeping GT Copper Block, FFD Copper Block, `COPPER_THERMAL_CORE`, and GC `:12/:13` visible;
   - Localized display name loads cleanly and both world showcase + formed MUI2 GUI render without missing textures.
"""

from __future__ import annotations

from pathlib import Path
import re
import sys

HERE = Path(__file__).resolve().parent
DEV = HERE.parents[1]
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

from client import USER
import l3_probe_runner as runner

CONFIG = runner.L3ProbeConfig(
    phase="copperunify",
    probe_source=HERE / "probe/CopperUnificationThermalCoreProbe.java",
    default_pack=DEV / "work/copper-unify-l3/pack",
    default_rig=DEV / "work/copper-unify-l3/rig",
    default_results=DEV / "work/copper-unify-l3/verification",
    expected_server_markers=(
        "GTQT_COPPER_UNIFY_PREFLIGHT_OK ",
        "GTQT_COPPER_UNIFY_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_COPPER_UNIFY_HEI_OK ",
        "GTQT_COPPER_UNIFY_SCREENSHOT_OK file=01_copper_thermal_core_showcase_world.png ",
        "GTQT_COPPER_UNIFY_SCREENSHOT_OK file=02_thermal_storage_copper_core_mui2.png ",
        "GTQT_PACK_CLIENT_OK phase=copperunify user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_copper_thermal_core_showcase_world.png",
        "02_thermal_storage_copper_core_mui2.png",
    ),
    server_fatal_markers=("GTQT_COPPER_UNIFY_SERVER_RIG_FAILED", "GTQT_COPPER_UNIFY_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_COPPER_UNIFY_SCREENSHOT_FAILED", "GTQT_COPPER_UNIFY_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_COPPER_UNIFY_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_COPPER_UNIFY_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.metatileentity.multiblock.MultiblockControllerBase": (
            "checkStructurePattern",
            "isStructureFormed",
        ),
        "meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType": ("COPPER_THERMAL_CORE", "SEALED_WATER_CELL"),
        "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityThermalStorage": (
            "getActiveMedium",
            "getMaxTemperatureK",
            "getMaxHeatCapacityHu",
        ),
        "meowmel.gtqtpackcompat.compat.oredict.DuplicateBlockOreDictFilter": ("shouldFilter",),
        "meowmel.gtqtpackcompat.compat.ffd.FarmersFutureDelightCompat": ("registerCrafting",),
    },
    srg_symbols=(
        "func_175625_s",
        "func_177972_a",
        "func_176223_P",
        "func_180501_a",
        "func_77571_b",
        "func_77569_a",
        "func_70299_a",
        "func_77973_b",
        "func_77960_j",
        "func_82833_r",
        "func_70080_a",
        "func_70634_a",
        "func_71410_x",
        "field_71462_r",
        "field_71443_c",
        "field_71440_d",
        "func_147110_a",
        "func_186719_a",
        "field_71439_g",
        "field_71441_e",
    ),
    feature_token_re=re.compile(
        r"(?:copper_thermal_core|DuplicateBlockOreDictFilter|FarmersFutureDelightCompat|GCBlocksMixin|"
        r"FFDRegistryEventsMixin|BlockRegistryCoreMixin)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
