"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.2 (CoverHeatRegulator Hysteresis, Thermal Temperer MV/HV/EV, & StructureLib#1 GuideQT)."""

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
    phase="p32",
    probe_source=HERE / "probe/P32ThermalControlProbe.java",
    default_pack=DEV / "work/tp-p32-l3/pack",
    default_rig=DEV / "work/tp-p32-l3/rig",
    default_results=DEV / "work/tp-p32-l3/verification",
    expected_server_markers=(
        "GTQT_P32_PREFLIGHT_OK ",
        "GTQT_P32_HYSTERESIS_OK ",
        "GTQT_P32_TEMPERER_OK ",
        "GTQT_P32_LOOP_GUARD_OK ",
        "GTQT_P32_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P32_PLANQT_COLD_OK ",
        "GTQT_P32_SCREENSHOT_OK file=01_heat_regulator_hysteresis_mui2.png ",
        "GTQT_P32_SCREENSHOT_OK file=02_thermal_temperer_mv_mui2.png ",
        "GTQT_P32_GUIDEQT_OK ",
        "GTQT_P32_SCREENSHOT_OK file=03_guideqt_p32_regulator.png ",
        "GTQT_P32_PLANQT_RELOAD_OK ",
        "GTQT_PACK_CLIENT_OK phase=p32 user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_heat_regulator_hysteresis_mui2.png",
        "02_thermal_temperer_mv_mui2.png",
        "03_guideqt_p32_regulator.png",
    ),
    server_fatal_markers=("GTQT_P32_SERVER_RIG_FAILED", "GTQT_P32_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P32_SCREENSHOT_FAILED", "GTQT_P32_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P32_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P32_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.heat.IHeatRegulatorCover": ("allowsHeatTarget",),
        "gregtech.api.cover.CoverWithUI": ("openUI",),
        "gregtech.common.covers.CoverHeatRegulator": (
            "getHysteresisK",
            "setHysteresisK",
            "getResumeTempK",
            "getThermalStatus",
            "getLastPassedHu",
            "getMaxAllowedTargetTempK",
            "setMaxAllowedTargetTempK",
            "setMaxFluxHuPerTick",
        ),
        "meowmel.gtqtcore.api.heat.ThermalTempererProfile": ("MV", "HV", "EV"),
        "meowmel.gtqtcore.api.heat.ThermalTempererEngine": ("planDischarge",),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityThermalTemperer": (
            "getProfile",
            "getSetpointTempK",
            "setSetpointTempK",
            "getFluxLimit",
            "setFluxLimit",
            "getOutputFacing",
            "setOutputFacing",
            "getOutputTempK",
            "isLoopDetected",
            "getStatus",
            "getTrendTemperatureK",
            "getTrendStoredHu",
            "getTrendOutputHuPerTick",
        ),
        "meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities": (
            "THERMAL_TEMPERER_MV",
            "THERMAL_TEMPERER_HV",
            "THERMAL_TEMPERER_EV",
        ),
        "meowmel.planqt.PlanQtData": (
            "loading",
            "ready",
            "builtAt",
            "lastError",
            "counts",
            "machines",
            "index",
            "reloadAsync",
        ),
        "meowmel.planqt.recipe.RecipeIndex": ("size", "debugCounts"),
        "meowmel.planqt.machines.MachineCatalog": ("size",),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "func_177972_a",
        "func_82737_E",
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
        "func_77989_b",
        "func_77571_b",
        "field_193380_a",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:CoverHeatRegulator|ThermalTemperer|ThermalSupportingRecipes|HYSTERESIS_HOLD|GuideScreen|PlanQT|PlanQt)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
