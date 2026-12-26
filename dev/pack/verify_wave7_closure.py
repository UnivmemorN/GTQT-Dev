"""Cleanroom 0.6.13-alpha L3 acceptance runner for Wave 7 (GT #43-E progressSegment + ResearchStation/CrackerUnit HEI, DrTech #33G Kitchen + Recipe Card MUI1 5->0, Core #38-D GTQTModelManager structured logging)."""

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
    phase="w7",
    probe_source=HERE / "probe/Wave7ClosureProbe.java",
    default_pack=DEV / "work/tp-w7-l3/pack",
    default_rig=DEV / "work/tp-w7-l3/rig",
    default_results=DEV / "work/tp-w7-l3/verification",
    expected_server_markers=(
        "GTQT_W7_PREFLIGHT_OK providers=3 mui2Machines=3 modelManagerFresh=true cardFactoryReady=true",
        "GTQT_W7_SERVER_RIG_OK machines=3",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w7 user=" + USER,
        "GTQT_W7_CLIENT_PREFLIGHT_OK heiCategories=3 ",
        "GTQT_W7_SCREENSHOT_OK file=01_drtech_kitchen_mui2.png ",
        "GTQT_W7_SCREENSHOT_OK file=02_gt_research_station_mui2.png ",
        "GTQT_W7_SCREENSHOT_OK file=03_gt_cracking_unit_mui2.png ",
        "GTQT_W7_SCREENSHOT_OK file=04_drtech_kitchen_card_mui2.png ",
        "GTQT_W7_SCREENSHOT_OK file=05_hei_gt_research_station.png ",
        "GTQT_W7_SCREENSHOT_OK file=06_hei_gt_cracking_unit.png ",
        "GTQT_W7_SCREENSHOT_OK file=07_hei_core_heat_cracker.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_drtech_kitchen_mui2.png",
        "02_gt_research_station_mui2.png",
        "03_gt_cracking_unit_mui2.png",
        "04_drtech_kitchen_card_mui2.png",
        "05_hei_gt_research_station.png",
        "06_hei_gt_cracking_unit.png",
        "07_hei_core_heat_cracker.png",
    ),
    server_fatal_markers=("GTQT_W7_SERVER_RIG_FAILED", "GTQT_W7_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W7_SCREENSHOT_FAILED", "GTQT_W7_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W7_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W7_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.recipes.ui.impl.ResearchStationUI": ("createJeiLayout",),
        "gregtech.api.recipes.ui.impl.CrackerUnitUI": ("createJeiLayout",),
        "com.drppp.drtech.common.metaTileEntities.muti.electric.food.kitchen.FoodMetaTileEntityKitchen": (),
        "com.drppp.drtech.common.items.behaviors.KitchenCardGuiFactory": ("open",),
        "meowmel.gtqtcore.api.capability.GTQTModelManager": ("isUnifiedModelReady",),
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
        "func_184611_a",
    ),
    feature_token_re=re.compile(
        r"(?:ResearchStationUI|CrackerUnitUI|FoodMetaTileEntityKitchen|FoodKitchenRecipeBehaviour|KitchenCardGuiFactory|KitchenCardScreen|GTQTModelManager|CosmicShaderHelper|ShaderUtils)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
