"""Cleanroom 0.6.13-alpha L3 acceptance runner for Wave 5 (GT Bus/Hatch P1 + Coke/AssLine HEI, DrTech #33E + OC + Food Circuits, Core #38-C Combustor, QuantumHue Bootstrap, Pack #84-B)."""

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
    phase="w5",
    probe_source=HERE / "probe/Wave5ClosureProbe.java",
    default_pack=DEV / "work/tp-w5-l3/pack",
    default_rig=DEV / "work/tp-w5-l3/rig",
    default_results=DEV / "work/tp-w5-l3/verification",
    expected_server_markers=(
        "GTQT_W5_PREFLIGHT_OK providers=2 combustorClean=true mui2Machines=5 packVersion=2.0.0pre retiredCfgsAbsent=4",
        "GTQT_W5_SERVER_RIG_OK machines=5",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w5 user=" + USER,
        "GTQT_W5_CLIENT_PREFLIGHT_OK heiCategories=2 packVersion=2.0.0pre ",
        "GTQT_W5_SCREENSHOT_OK file=01_gt_item_bus_mui2.png ",
        "GTQT_W5_SCREENSHOT_OK file=02_gt_fluid_hatch_mui2.png ",
        "GTQT_W5_SCREENSHOT_OK file=03_core_combustor_mui2.png ",
        "GTQT_W5_SCREENSHOT_OK file=04_drtech_baking_oven_mui2.png ",
        "GTQT_W5_SCREENSHOT_OK file=05_drtech_greenhouse_mui2.png ",
        "GTQT_W5_SCREENSHOT_OK file=06_hei_gt_coke_oven.png ",
        "GTQT_W5_SCREENSHOT_OK file=07_hei_gt_assembly_line.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_gt_item_bus_mui2.png",
        "02_gt_fluid_hatch_mui2.png",
        "03_core_combustor_mui2.png",
        "04_drtech_baking_oven_mui2.png",
        "05_drtech_greenhouse_mui2.png",
        "06_hei_gt_coke_oven.png",
        "07_hei_gt_assembly_line.png",
    ),
    server_fatal_markers=("GTQT_W5_SERVER_RIG_FAILED", "GTQT_W5_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W5_SCREENSHOT_FAILED", "GTQT_W5_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W5_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W5_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.recipes.ui.impl.CokeOvenUI": ("createJeiLayout",),
        "gregtech.api.recipes.ui.impl.AssemblyLineUI": ("createJeiLayout",),
        "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityItemBus": (),
        "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityFluidHatch": (),
        "meowmel.gtqtcore.common.metatileentities.steam.combustor.Combustor": (),
        "meowmel.quantumhue.notice.PackVersion": ("current",),
        "com.drppp.drtech.common.metaTileEntities.muti.electric.food.FoodMetaTileEntityElectricBakingOven": (),
        "com.drppp.drtech.common.metaTileEntities.muti.electric.food.FoodMetaTileEntityGreenhouse": (),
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
        r"(?:CokeOvenUI|AssemblyLineUI|MetaTileEntityItemBus|MetaTileEntityFluidHatch|FoodMetaTileEntityElectricBakingOven|FoodMetaTileEntityGreenhouse|MetaTileEntityPlayerBeacon|OpenComputersDroneDriver|OpenComputersMachineEnvironment|1\.0\.0\.json|Combustor)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
