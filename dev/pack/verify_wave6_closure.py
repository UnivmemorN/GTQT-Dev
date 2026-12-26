"""Cleanroom 0.6.13-alpha L3 acceptance runner for Wave 6 (GT #43-D DistillationTower/FormingPress HEI, DrTech #33F IndustrialApiary MUI2, Core #37-C ItemCircuitComponentTest, Pack #83-B2 BQ mappings)."""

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
    phase="w6",
    probe_source=HERE / "probe/Wave6ClosureProbe.java",
    default_pack=DEV / "work/tp-w6-l3/pack",
    default_rig=DEV / "work/tp-w6-l3/rig",
    default_results=DEV / "work/tp-w6-l3/verification",
    expected_server_markers=(
        "GTQT_W6_PREFLIGHT_OK providers=2 mui2Machines=3 bqVerified=4",
        "GTQT_W6_SERVER_RIG_OK machines=3",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w6 user=" + USER,
        "GTQT_W6_CLIENT_PREFLIGHT_OK heiCategories=2 ",
        "GTQT_W6_SCREENSHOT_OK file=01_drtech_industrial_apiary_mui2.png ",
        "GTQT_W6_SCREENSHOT_OK file=02_gt_forming_press_mui2.png ",
        "GTQT_W6_SCREENSHOT_OK file=03_gt_distillation_tower_mui2.png ",
        "GTQT_W6_SCREENSHOT_OK file=04_hei_gt_distillation_tower.png ",
        "GTQT_W6_SCREENSHOT_OK file=05_hei_gt_forming_press.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_drtech_industrial_apiary_mui2.png",
        "02_gt_forming_press_mui2.png",
        "03_gt_distillation_tower_mui2.png",
        "04_hei_gt_distillation_tower.png",
        "05_hei_gt_forming_press.png",
    ),
    server_fatal_markers=("GTQT_W6_SERVER_RIG_FAILED", "GTQT_W6_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W6_SCREENSHOT_FAILED", "GTQT_W6_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W6_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W6_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.recipes.ui.impl.DistillationTowerUI": ("createJeiLayout",),
        "gregtech.api.recipes.ui.impl.FormingPressUI": ("createJeiLayout",),
        "com.drppp.drtech.common.metaTileEntities.single.MetaTileEntityIndustrialApiary": (),
        "com.drppp.drtech.network.UpdateTileEntityPacketHandler": (),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "field_150350_a",
        "field_71069_bz",
        "field_71070_bA",
        "func_72877_b",
        "func_71410_x",
        "field_71462_r",
        "field_71443_c",
        "field_71440_d",
        "func_147110_a",
        "func_186719_a",
        "field_71439_g",
        "field_71441_e",
        "func_147108_a",
        "func_71400_g",
        "func_71403_a",
        "func_72882_A",
        "func_184103_al",
        "func_181057_v",
        "field_70170_p",
        "field_70173_aa",
        "field_70165_t",
        "field_70163_u",
        "field_70161_v",
        "func_70005_c_",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:DistillationTowerUI|FormingPressUI|MetaTileEntityIndustrialApiary|UpdateTileEntityPacketHandler|ItemCircuitComponent)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
