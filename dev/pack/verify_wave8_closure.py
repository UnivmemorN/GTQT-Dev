"""Cleanroom 0.6.13-alpha L3 acceptance runner for Wave 8 (GT SteamItemBus + HatchFluidTank dirty tracking, DrTech #33 final closure, Pack #83-B3 10 repaired BQ quests)."""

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
    phase="w8",
    probe_source=HERE / "probe/Wave8ClosureProbe.java",
    default_pack=DEV / "work/tp-w8-l3/pack",
    default_rig=DEV / "work/tp-w8-l3/rig",
    default_results=DEV / "work/tp-w8-l3/verification",
    expected_server_markers=(
        "GTQT_W8_PREFLIGHT_OK mui2Machines=3 bqTargetsVerified=10 bqStagedClean=true",
        "GTQT_W8_SERVER_RIG_OK machines=3",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w8 user=" + USER,
        "GTQT_W8_SCREENSHOT_OK file=01_gt_steam_import_bus_mui2.png ",
        "GTQT_W8_SCREENSHOT_OK file=02_gt_steam_import_hatch_mui2.png ",
        "GTQT_W8_SCREENSHOT_OK file=03_core_iron_bath_tap_mui2.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_gt_steam_import_bus_mui2.png",
        "02_gt_steam_import_hatch_mui2.png",
        "03_core_iron_bath_tap_mui2.png",
    ),
    server_fatal_markers=("GTQT_W8_SERVER_RIG_FAILED", "GTQT_W8_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W8_SCREENSHOT_FAILED", "GTQT_W8_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W8_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W8_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.common.metatileentities.steam.multiblockpart.MetaTileEntitySteamItemBus": (),
        "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityFluidHatch": (),
        "gregtech.api.metatileentity.registry.MTEManager": ("getRegistry",),
        "meowmel.gtqtcore.common.metatileentities.multi.multiblockpart.MetaTileEntityIronBathTap": (),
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
        "func_111206_d",
        "func_190926_b",
        "func_77977_a",
        "func_148754_a",
    ),
    feature_token_re=re.compile(
        r"(?:MetaTileEntitySteamItemBus|MetaTileEntityFluidHatch|HatchFluidTank|MetaTileEntityIronBathTap|gtfo_stearin)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
