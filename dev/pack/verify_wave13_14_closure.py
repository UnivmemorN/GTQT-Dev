"""Cleanroom 0.6.13-alpha L3 acceptance runner for Waves 13-14 (GT #43 basic HEI + DigitalInterface + LegacyJeiRecipeLayout, Core CosmicShaderHelper + VoidMinerFilter test, StructureLib pipe NPE + air fluid + mixed rollback)."""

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
    phase="w13_14",
    probe_source=HERE / "probe/Wave13_14ClosureProbe.java",
    default_pack=DEV / "work/tp-w13-14-l3/pack",
    default_rig=DEV / "work/tp-w13-14-l3/rig",
    default_results=DEV / "work/tp-w13-14-l3/verification",
    expected_server_markers=(
        "GTQT_W13_14_PREFLIGHT_OK structureLib=ok digitalInterface=ok voidMinerFilter=ok",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w13_14 user=" + USER,
        "GTQT_W13_14_CLIENT_PREFLIGHT_OK heiCategories=5 ",
        "GTQT_W13_14_SCREENSHOT_OK file=01_hei_gt_mixer_legacy_layout.png ",
        "GTQT_W13_14_SCREENSHOT_OK file=02_hei_gt_ore_byproduct_basic.png ",
        "GTQT_W13_14_SCREENSHOT_OK file=03_hei_pollution_magic_assembler.png ",
        "GTQT_W13_14_SCREENSHOT_OK file=04_hei_core_beam_assembler.png ",
        "GTQT_W13_14_SCREENSHOT_OK file=05_hei_core_target_chamber.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_hei_gt_mixer_legacy_layout.png",
        "02_hei_gt_ore_byproduct_basic.png",
        "03_hei_pollution_magic_assembler.png",
        "04_hei_core_beam_assembler.png",
        "05_hei_core_target_chamber.png",
    ),
    server_fatal_markers=("GTQT_W13_14_PREFLIGHT_FAILED",),
    client_fatal_markers=("GTQT_W13_14_SCREENSHOT_FAILED", "GTQT_W13_14_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W13_14_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W13_14_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.integration.jei.recipe.LegacyJeiRecipeLayout": (),
        "gregtech.client.utils.RenderUtil": ("renderUITexture",),
        "gregtech.common.covers.CoverDigitalInterface": (),
        "meowmel.gtqtcore.client.shader.CosmicShaderHelper": (),
        "meowmel.structurelib.integration.gregtech.GregTechBuildingAdapter": (),
        "meowmel.structurelib.building.FluidBuildingAdapter": (),
        "meowmel.structurelib.inventory.ResourceTransaction": (),
        "meowmel.structurelib.inventory.OutputTransaction": (),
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
    ),
    feature_token_re=re.compile(
        r"(?:LegacyJeiRecipeLayout|renderUITexture|CosmicShaderHelper|GregTechBuildingAdapter|FluidBuildingAdapter|ResourceTransaction|OutputTransaction)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
