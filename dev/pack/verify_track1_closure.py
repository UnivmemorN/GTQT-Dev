"""Cleanroom 0.6.13-alpha L3 acceptance runner for Track 1 (GTQTGalaxy#4, GregTech#43, QuantumHue#1, RTGC Pack#76)."""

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
    phase="track1_closure",
    probe_source=HERE / "probe/Track1ClosureProbe.java",
    default_pack=DEV / "work/t1-closure-l3/pack",
    default_rig=DEV / "work/t1-closure-l3/rig",
    default_results=DEV / "work/t1-closure-l3/verification",
    expected_server_markers=(
        "GTQT_T1_GALAXY_WORLDGEN_OK veins=12 fluids=12 namedDims=12 virtualIsolated=12",
        "GTQT_T1_GT_MUI2_OK nativeLayouts=13 wirelessMui2=3 fluidColor=ok",
        "GTQT_T1_RTGC_SAPLING_OK version=1.1.0 siltyValid=true overgrownRejected=true glassRoofRollback=ok",
        "GTQT_T1_PREFLIGHT_OK allChecks=passed",
    ),
    expected_client_markers=(
        "GTQT_T1_QUANTUMHUE_OK delayTicks=20 debounce=ok",
        "GTQT_PACK_CLIENT_OK phase=track1_closure user=" + USER,
        "GTQT_T1_SCREENSHOT_OK file=01_t1_gt_wireless_energy_hatch_mui2.png ",
        "GTQT_T1_SCREENSHOT_OK file=02_t1_gt_fusion_native_hei_layout.png ",
        "GTQT_T1_SCREENSHOT_OK file=03_t1_galaxy_t7_t9_ore_vein_hei.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_t1_gt_wireless_energy_hatch_mui2.png",
        "02_t1_gt_fusion_native_hei_layout.png",
        "03_t1_galaxy_t7_t9_ore_vein_hei.png",
    ),
    server_fatal_markers=(
        "GTQT_T1_PREFLIGHT_FAILED",
        "GTQT_T1_SERVER_RIG_FAILED",
    ),
    client_fatal_markers=(
        "GTQT_T1_CLIENT_FAILED",
        "GTQT_PACK_CLIENT_FAILED",
    ),
    preflight_ok_marker="GTQT_T1_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_T1_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.worldgen.config.WorldGenRegistry": (
            "getOreDeposits", "getBedrockVeinDeposits", "getNamedDimensions",
        ),
        "gregtech.api.worldgen.config.OreDepositDefinition": ("getDepositName",),
        "gregtech.api.worldgen.config.BedrockFluidDepositDefinition": ("getDepositName", "getWeight"),
        "gregtech.api.worldgen.bedrockOres.VeinRegistry": ("get",),
        "gregtech.api.worldgen.bedrockOres.VeinType": ("isAllowedInDimension",),
        "gregtech.api.recipes.ui.JeiRecipeLayout": ("resolve",),
        "gregtech.api.util.ColorUtil": ("getFluidColor",),
        "rtg.api.world.gen.feature.tree.rtg.TreeRTG": ("isGroundValid",),
        "rtg.api.world.gen.feature.tree.rtg.RTGSaplingManager": ("manage",),
        "meowmel.quantumhue.biomeInfo.BiomeInfoState": ("tick", "displayedBiome"),
        "meowmel.quantumhue.QuantumHueConfig$BiomeInfo": ("CHANGE_DELAY_TICKS",),
    },
    srg_symbols=(
        "func_71410_x",
        "field_71462_r",
        "field_71439_g",
        "field_71441_e",
        "field_71443_c",
        "field_71440_d",
        "func_147110_a",
        "func_186719_a",
        "func_147108_a",
        "func_71400_g",
        "func_71403_a",
        "func_72882_A",
        "func_70005_c_",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
        "func_71218_a",
        "func_184103_al",
        "func_181057_v",
        "field_70170_p",
        "field_70165_t",
        "field_70163_u",
        "field_70161_v",
        "func_176223_P",
        "func_177226_a",
        "func_180495_p",
        "func_180501_a",
        "field_150350_a",
        "field_150345_g",
        "field_150359_w",
    ),
    feature_token_re=re.compile(
        r"(?:PlanetWorldgen|JeiRecipeLayout|WirelessChannelPanel|BiomeInfoState|RTGSaplingManager|SaplingGenerationPolicy)",
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
