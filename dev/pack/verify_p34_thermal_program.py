"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.4 (HIP ThermalProgram, Prepaid Cold & ingotHot Hot-Charge)."""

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
    phase="p34",
    probe_source=HERE / "probe/P34ThermalProgramProbe.java",
    default_pack=DEV / "work/tp-p34-l3/pack",
    default_rig=DEV / "work/tp-p34-l3/rig",
    default_results=DEV / "work/tp-p34-l3/verification",
    expected_server_markers=(
        "GTQT_P34_PREFLIGHT_OK ",
        "GTQT_P34_HIP_HOT_COMPLETE_OK ",
        "GTQT_P34_HIP_DELIVERING_OK ",
        "GTQT_P34_HIP_REWORK_DISMANTLE_OK ",
        "GTQT_P34_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P34_SCREENSHOT_OK file=01_hip_thermal_program_hot_charge_mui2.png ",
        "GTQT_P34_SCREENSHOT_OK file=02_hip_thermal_program_rework_mui2.png ",
        "GTQT_P34_GUIDEQT_OK ",
        "GTQT_P34_SCREENSHOT_OK file=03_guideqt_p34_thermal_program.png ",
        "GTQT_PACK_CLIENT_OK phase=p34 user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_hip_thermal_program_hot_charge_mui2.png",
        "02_hip_thermal_program_rework_mui2.png",
        "03_guideqt_p34_thermal_program.png",
    ),
    server_fatal_markers=("GTQT_P34_SERVER_RIG_FAILED", "GTQT_P34_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P34_SCREENSHOT_FAILED", "GTQT_P34_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P34_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P34_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.heat.ThermalProgram": ("resolve",),
        "meowmel.gtqtcore.api.heat.ThermalProgramEngine": ("phase", "stage", "temperatureK", "coldHu", "reworks", "hotCharged"),
        "meowmel.gtqtcore.api.recipes.properties.ThermalProgramProperty": ("getInstance", "input", "gear"),
        "meowmel.gtqtcore.common.nbt.ThermalProgramCodec": ("write", "read"),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityHotIsostaticPressurizationUnit": (
            "isThermalProgramMode",
            "getThermalProgramPhase",
            "getThermalProgramStage",
            "getWorkpieceTempK",
            "getPrepaidColdHu",
            "getReworkCount",
            "getThermalHoldTicks",
            "hasPendingProgramOutputs",
            "getThermalProgramId",
            "isThermalProgramHotCharged",
            "getChamberPressurePa",
            "writeItemStackData",
            "initFromItemStackData",
            "getItemStackLimit",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityThermalStorage": (
            "prechargeThroughHatch",
            "prechargeQuenchReservoir",
            "getStoredHeatHu",
            "isColdBuffer",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_180495_p",
        "func_176223_P",
        "func_177972_a",
        "func_177958_n",
        "func_177956_o",
        "func_177952_p",
        "func_82737_E",
        "field_150350_a",
        "field_150348_b",
        "field_190927_a",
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
        "func_77976_d",
        "func_77946_l",
        "func_190920_e",
        "func_190926_b",
        "func_190916_E",
        "func_77982_d",
        "func_74768_a",
        "func_74780_a",
        "func_74778_a",
        "func_74772_a",
        "func_74757_a",
        "func_74782_a",
        "func_74775_l",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:ThermalProgram|HipProgram|HIP_HEAT_TREATMENT|prechargeThroughHatch|HotIsostatic)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
