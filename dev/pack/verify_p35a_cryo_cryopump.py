"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.5-A (CryogenicFreezer Mode 2 L3 Closed-Loop Cryo & EV/LuV Cryopump)."""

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
    phase="p35a",
    probe_source=HERE / "probe/P35aCryoAndCryopumpProbe.java",
    default_pack=DEV / "work/tp-p35a-l3/pack",
    default_rig=DEV / "work/tp-p35a-l3/rig",
    default_results=DEV / "work/tp-p35a-l3/verification",
    expected_server_markers=(
        "GTQT_P35A_PREFLIGHT_OK ",
        "GTQT_P35A_L3_LIQUEFY_OK ",
        "GTQT_P35A_L3_DEEP_COOL_OK ",
        "GTQT_P35A_CRYOPUMP_OK ",
        "GTQT_P35A_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P35A_SCREENSHOT_OK file=01_cryogenic_freezer_mode2_l3_mui2.png ",
        "GTQT_P35A_SCREENSHOT_OK file=02_turbomolecular_cryopump_mui2.png ",
        "GTQT_P35A_GUIDEQT_OK ",
        "GTQT_P35A_SCREENSHOT_OK file=03_guideqt_p35a_refrigeration.png ",
        "GTQT_PACK_CLIENT_OK phase=p35a user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_cryogenic_freezer_mode2_l3_mui2.png",
        "02_turbomolecular_cryopump_mui2.png",
        "03_guideqt_p35a_refrigeration.png",
    ),
    server_fatal_markers=("GTQT_P35A_SERVER_RIG_FAILED", "GTQT_P35A_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P35A_SCREENSHOT_FAILED", "GTQT_P35A_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P35A_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P35A_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.heat.L3Cryogen": ("acceptsTier",),
        "meowmel.gtqtcore.api.recipes.L3Operation": ("identify", "liquefies", "precoolLiters", "debtHu"),
        "meowmel.gtqtcore.api.pressure.CryopumpSpec": ("EV", "LUV", "START_PA", "RESTART_PA", "REGEN_TICKS"),
        "meowmel.gtqtcore.api.pressure.CryopumpEngine": ("state", "trappedPaL", "regenerating", "regenTicks", "trapFull"),
        "meowmel.gtqtcore.api.pressure.IsolatedChamberKernel": ("planCapture",),
        "meowmel.gtqtcore.common.pressure.PressureDomainManager": ("captureDomain", "planTrap"),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCryogenicFreezer": (
            "getCasingState",
            "getCoilTier",
            "setRecipeMapIndex",
            "isL3Mode",
            "getL3Status",
            "getCondenserDebtHu",
            "hasL3Pending",
            "getL3ProgressTicks",
            "writeItemStackData",
            "initFromItemStackData",
            "getItemStackLimit",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.pressure.MetaTileEntityTurbomolecularPump": (
            "getCasingBlock",
            "isCryopumpMode",
            "toggleCryopumpMode",
            "getCryopumpState",
            "getTrappedPaL",
            "getTrappedResidualPaL",
            "getTrapCapacityPaL",
            "getRegenProgressTicks",
            "triggerCryopumpRegen",
            "getEffectiveRate",
            "writeItemStackData",
            "initFromItemStackData",
            "getItemStackLimit",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_180495_p",
        "func_176223_P",
        "func_177972_a",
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
        "func_77973_b",
        "func_77960_j",
        "func_74764_b",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:L3Cryogen|L3Operation|L3_CRYOGENIC|Cryopump|TurbomolecularPump|CryogenicFreezer)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
