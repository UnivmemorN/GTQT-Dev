"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.5-B (VDF Mode 2 CVD, Isolated Vacuum Chamber, First-Titanium & Survival Recipes)."""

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
    phase="p35b",
    probe_source=HERE / "probe/P35bVdfCvdProbe.java",
    default_pack=DEV / "work/tp-p35b-l3/pack",
    default_rig=DEV / "work/tp-p35b-l3/rig",
    default_results=DEV / "work/tp-p35b-l3/verification",
    expected_server_markers=(
        "GTQT_P35B_PREFLIGHT_OK ",
        "GTQT_P35B_VDF_LEGACY_AND_SR_OK ",
        "GTQT_P35B_VDF_TI_CVD_OK ",
        "GTQT_P35B_VDF_ZR_COOLED_OK ",
        "GTQT_P35B_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P35B_SCREENSHOT_OK file=01_vdf_mode2_ti_cvd_mui2.png ",
        "GTQT_P35B_SCREENSHOT_OK file=02_vdf_mode2_zr_cooled_mui2.png ",
        "GTQT_P35B_GUIDEQT_OK ",
        "GTQT_P35B_SCREENSHOT_OK file=03_guideqt_p35b_pressure.png ",
        "GTQT_PACK_CLIENT_OK phase=p35b user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_vdf_mode2_ti_cvd_mui2.png",
        "02_vdf_mode2_zr_cooled_mui2.png",
        "03_guideqt_p35b_pressure.png",
    ),
    server_fatal_markers=("GTQT_P35B_SERVER_RIG_FAILED", "GTQT_P35B_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P35B_SCREENSHOT_FAILED", "GTQT_P35B_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P35B_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P35B_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.pressure.ChamberSafety": ("tick", "state"),
        "meowmel.gtqtcore.api.pressure.WallPressureEnvelope": ("utilization", "permits"),
        "meowmel.gtqtcore.common.nbt.IsolatedChamberCodec": ("write", "read"),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityVacuumDryingFurnace": (
            "getCasingState",
            "isCvdMode",
            "getCurrentTemperature",
            "getChamberPressurePa",
            "getChamberGasTempK",
            "getChamberWallTempK",
            "getChamberMinPressurePa",
            "getChamberMaxPressurePa",
            "getChamberSafetyGrade",
            "getChamberSafetyState",
            "getLastAcceptedCoolingHu",
            "isChamberIsolated",
            "isChamberRecovering",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityPressureBooster": (
            "setOutputFacing",
            "getPressureContainer",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "func_77571_b",
        "field_150350_a",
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
        "func_77973_b",
        "func_77960_j",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:VacuumDryingFurnace|CVD_UNIT_RECIPES|TitaniumIodide|TitaniumSponge|VDF_WALL|ChamberControl|ChamberCooling)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
