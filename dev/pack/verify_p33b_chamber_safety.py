"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.3-B (Isolated Chambers, Wall Derating & A/B/C Safety)."""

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
    phase="p33b",
    probe_source=HERE / "probe/P33bChamberSafetyProbe.java",
    default_pack=DEV / "work/tp-p33b-l3/pack",
    default_rig=DEV / "work/tp-p33b-l3/rig",
    default_results=DEV / "work/tp-p33b-l3/verification",
    expected_server_markers=(
        "GTQT_P33B_PREFLIGHT_OK ",
        "GTQT_P33B_HIP_COOLED_OK ",
        "GTQT_P33B_HIP_OVERDRIVE_OK ",
        "GTQT_P33B_CZ_MV_OK ",
        "GTQT_P33B_CZ_HV_OK ",
        "GTQT_P33B_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P33B_SCREENSHOT_OK file=01_hip_coupled_cooled_mui2.png ",
        "GTQT_P33B_SCREENSHOT_OK file=02_cz_hv_coupled_chamber_mui2.png ",
        "GTQT_P33B_GUIDEQT_OK ",
        "GTQT_P33B_SCREENSHOT_OK file=03_guideqt_p33b_pressure.png ",
        "GTQT_PACK_CLIENT_OK phase=p33b user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_hip_coupled_cooled_mui2.png",
        "02_cz_hv_coupled_chamber_mui2.png",
        "03_guideqt_p33b_pressure.png",
    ),
    server_fatal_markers=("GTQT_P33B_SERVER_RIG_FAILED", "GTQT_P33B_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P33B_SCREENSHOT_FAILED", "GTQT_P33B_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P33B_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P33B_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.pressure.IsolatedChamberKernel": ("pressure", "planEqualization", "planTransfer"),
        "meowmel.gtqtcore.api.pressure.WallPressureEnvelope": ("utilization", "permits", "haveCommonRange"),
        "meowmel.gtqtcore.api.pressure.ChamberSafety": ("tick", "state", "repair", "damageLocked", "stressTicks"),
        "meowmel.gtqtcore.common.nbt.IsolatedChamberCodec": ("write", "read"),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityHotIsostaticPressurizationUnit": (
            "getChamberPressurePa",
            "getChamberGasTempK",
            "getChamberWallTempK",
            "getChamberMaxPressurePa",
            "getChamberSafetyState",
            "getLastAcceptedCoolingHu",
            "isChamberIsolated",
            "isOverdriveAllowed",
            "setOverdriveAllowed",
            "getSafetyStressTicks",
            "isSafetyLocked",
            "repairSafetyLockout",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCZPuller": (
            "getChamberPressurePa",
            "getChamberGasTempK",
            "getChamberWallTempK",
            "getChamberMaxPressurePa",
            "getChamberSafetyGrade",
            "getChamberSafetyState",
            "getLastAcceptedCoolingHu",
            "isChamberIsolated",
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
        r"(?:IsolatedChamber|WallPressureEnvelope|ChamberSafety|ChamberControl|ChamberCooling|HotIsostatic|CZPuller)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
