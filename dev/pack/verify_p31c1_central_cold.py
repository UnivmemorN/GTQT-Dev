"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.1-C1 (Centralized L2 Refrigeration, Survival Recipes, HeatExchanger Dismantle, & Live Fluid Logistics)."""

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
    phase="p31c1",
    probe_source=HERE / "probe/P31C1CentralColdProbe.java",
    default_pack=DEV / "work/tp-p31c1-l3/pack",
    default_rig=DEV / "work/tp-p31c1-l3/rig",
    default_results=DEV / "work/tp-p31c1-l3/verification",
    expected_server_markers=(
        "GTQT_P31C1_PREFLIGHT_OK ",
        "GTQT_P31C1_MODE0_OK ",
        "GTQT_P31C1_MODE1_T3_OK ",
        "GTQT_P31C1_HX_OK ",
        "GTQT_P31C1_LOGISTICS_OK ",
        "GTQT_P31C1_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P31C1_SCREENSHOT_OK file=01_cryogenic_freezer_mode1_mui2.png ",
        "GTQT_P31C1_SCREENSHOT_OK file=02_condenser_heat_outlet_mui2.png ",
        "GTQT_P31C1_SCREENSHOT_OK file=03_heat_exchanger_mui2.png ",
        "GTQT_PACK_CLIENT_OK phase=p31c1 user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_cryogenic_freezer_mode1_mui2.png",
        "02_condenser_heat_outlet_mui2.png",
        "03_heat_exchanger_mui2.png",
    ),
    server_fatal_markers=("GTQT_P31C1_SERVER_RIG_FAILED", "GTQT_P31C1_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P31C1_SCREENSHOT_FAILED", "GTQT_P31C1_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P31C1_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P31C1_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.heat.HeatDispatchPlan": ("budget", "offer", "solve", "clear"),
        "meowmel.gtqtcore.api.heat.CentralRefrigeration": ("TEMPERATURE_K", "PORT_HU", "unitLimit", "capacityHu"),
        "gregtech.api.metatileentity.multiblock.MultiMapMultiblockController": ("getRecipeMapIndex",),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCryogenicFreezer": (
            "getCasingState",
            "getCoilTier",
            "setRecipeMapIndex",
            "getTrendStoredHu",
            "getTrendCapacityHu",
            "getTrendInputHuPerTick",
            "getTrendOutputHuPerTick",
            "writeItemStackData",
            "initFromItemStackData",
            "getItemStackLimit",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.hatch.MetaTileEntityCondenserHeatOutputHatch": (
            "getTrendStoredHu",
            "getTrendCapacityHu",
            "getTrendOutputHuPerTick",
            "getTrendTemperatureK",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchangerBase": (
            "writeItemStackData",
            "initFromItemStackData",
            "getItemStackLimit",
        ),
        "meowmel.gtqtcore.api.capability.impl.HeatExchangerRecipeLogic": (
            "hasPaidExchange",
            "hasPendingOutputs",
        ),
        "meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities": (
            "CRYOGENIC_FREEZER",
            "CRYOGENIC_FLUID_HATCH",
            "CONDENSER_HEAT_OUTPUT_HATCH",
            "HEAT_EXCHANGER",
            "EXTREME_HEAT_EXCHANGER",
            "MEGA_HEAT_EXCHANGER",
            "HEAT_RADIATOR",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "func_177972_a",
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
        "field_71070_bA",
        "field_71069_bz",
        "func_190926_b",
        "func_190916_E",
        "func_77973_b",
        "func_77960_j",
        "field_190927_a",
        "func_74764_b",
        "func_74772_a",
        "func_77982_d",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:CentralRefrigeration|CryogenicFreezer|CondenserHeatOutputHatch|HeatExchanger|ThermalPlantRecipes|HeatDispatchPlan)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
