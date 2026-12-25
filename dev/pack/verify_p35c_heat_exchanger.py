"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.5-C (1905-1907 HeatExchanger SolarSalt HeatNet Discharge & LN2 Vaporization Pressurization)."""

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
    phase="p35c",
    probe_source=HERE / "probe/P35cHeatExchangerCarrierProbe.java",
    default_pack=DEV / "work/tp-p35c-l3/pack",
    default_rig=DEV / "work/tp-p35c-l3/rig",
    default_results=DEV / "work/tp-p35c-l3/verification",
    expected_server_markers=(
        "GTQT_P35C_PREFLIGHT_OK ",
        "GTQT_P35C_LEGACY_STEAM_OK ",
        "GTQT_P35C_SALT_HEATNET_OK ",
        "GTQT_P35C_LN2_PRESSURIZE_OK ",
        "GTQT_P35C_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P35C_SCREENSHOT_OK file=01_heat_exchanger_mode1_salt_heat_mui2.png ",
        "GTQT_P35C_SCREENSHOT_OK file=02_heat_exchanger_mode2_ln2_pressure_mui2.png ",
        "GTQT_P35C_GUIDEQT_OK ",
        "GTQT_P35C_SCREENSHOT_OK file=03_guideqt_p35c_thermal.png ",
        "GTQT_PACK_CLIENT_OK phase=p35c user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_heat_exchanger_mode1_salt_heat_mui2.png",
        "02_heat_exchanger_mode2_ln2_pressure_mui2.png",
        "03_guideqt_p35c_thermal.png",
    ),
    server_fatal_markers=("GTQT_P35C_SERVER_RIG_FAILED", "GTQT_P35C_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P35C_SCREENSHOT_FAILED", "GTQT_P35C_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P35C_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P35C_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.heat.HeatExchangerCarrierPlan": ("ceiling", "energyTier", "dose"),
        "meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchangerBase": (
            "getCarrierMode",
            "cycleCarrierMode",
            "getTargetPressure",
            "setTargetPressure",
            "getMaxPressure",
            "getEffectiveRate",
            "getLastDeliveredHu",
            "getLastPressurizedPaL",
            "getCarrierWarning",
            "hasPendingCarrierReturn",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchanger": (
            "getCasingState",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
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
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:HeatExchangerCarrier|MetaTileEntityHeatExchanger|SolarSaltHot|SolarSaltCold|RADIATION_CONVECTION)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
