"""Cleanroom 0.6.13-alpha L3 acceptance runner for Waves 11-12 (GT Steam/Huge/Dual slot dirty + workingEnabled, Core @SideOnly + wear hatches, QH MessageMailView, DrTech 4x BogoSorter + Tower NBT, Pollution last 3 MUI1 -> MUI2)."""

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
    phase="w11_12",
    probe_source=HERE / "probe/Wave11_12ClosureProbe.java",
    default_pack=DEV / "work/tp-w11-12-l3/pack",
    default_rig=DEV / "work/tp-w11-12-l3/rig",
    default_results=DEV / "work/tp-w11-12-l3/verification",
    expected_server_markers=(
        "GTQT_W11_12_PREFLIGHT_OK mui2Machines=10 towerNbt=ok pollutionZeroMui1=true",
        "GTQT_W11_12_SERVER_RIG_OK machines=7",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w11_12 user=" + USER,
        "GTQT_W11_12_SCREENSHOT_OK file=01_drtech_electric_baking_oven_mui2.png ",
        "GTQT_W11_12_SCREENSHOT_OK file=02_drtech_baking_oven_mui2.png ",
        "GTQT_W11_12_SCREENSHOT_OK file=03_drtech_industrial_farm_mui2.png ",
        "GTQT_W11_12_SCREENSHOT_OK file=04_pollution_node_producer_mui2.png ",
        "GTQT_W11_12_SCREENSHOT_OK file=05_pollution_node_washer_mui2.png ",
        "GTQT_W11_12_SCREENSHOT_OK file=06_pollution_life_garden_mui2.png ",
        "GTQT_W11_12_SCREENSHOT_OK file=07_core_grind_ball_hatch_mui2.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_drtech_electric_baking_oven_mui2.png",
        "02_drtech_baking_oven_mui2.png",
        "03_drtech_industrial_farm_mui2.png",
        "04_pollution_node_producer_mui2.png",
        "05_pollution_node_washer_mui2.png",
        "06_pollution_life_garden_mui2.png",
        "07_core_grind_ball_hatch_mui2.png",
    ),
    server_fatal_markers=("GTQT_W11_12_SERVER_RIG_FAILED", "GTQT_W11_12_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W11_12_SCREENSHOT_FAILED", "GTQT_W11_12_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W11_12_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W11_12_PREFLIGHT_FAILED",
    mod_symbols={
        "com.drppp.drtech.common.metaTileEntities.muti.electric.food.FoodMetaTileEntityElectricBakingOven": (),
        "com.drppp.drtech.common.metaTileEntities.muti.electric.food.FoodMetaTileEntityBakingOven": (),
        "com.meowmel.cropQT.machine.MetaTileEntityIndustrialFarm": (),
        "com.drppp.drtech.common.metaTileEntities.muti.electric.store.MetaTileEntityEnergyTransTower": (),
        "meowmel.pollution.common.metatileentity.multiblock.MetaTileEntityNodeProducer": (),
        "meowmel.pollution.common.metatileentity.multiblock.MetaTileEntityNodeWasher": (),
        "meowmel.pollution.common.metatileentity.multiblock.generator.MetaTileEntityMultiDanDeLifeOn": (),
        "meowmel.gtqtcore.common.metatileentities.multi.multiblockpart.MetaTileEntityGrindBallHatch": (),
        "meowmel.quantumhue.network.packet.MessageMailView": (),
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
        r"(?:MetaTileEntityNodeProducer|MetaTileEntityNodeWasher|MetaTileEntityMultiDanDeLifeOn|MetaTileEntityGrindBallHatch|MetaTileEntityEnergyTransTower|FoodMetaTileEntityElectricBakingOven|MetaTileEntityIndustrialFarm|MessageMailView)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
