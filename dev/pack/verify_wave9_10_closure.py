"""Cleanroom 0.6.13-alpha L3 acceptance runner for Waves 9-10 (GT MultiFluid+DualHatch dirty tracking, Core VDF+#38-E, QH #3+Mail, DrTech FD Legacy + AnnihilationGenerator #1 P1/MUI2, PackCompat #28-A, Pack #84)."""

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
    phase="w9_10",
    probe_source=HERE / "probe/Wave9_10ClosureProbe.java",
    default_pack=DEV / "work/tp-w9-10-l3/pack",
    default_rig=DEV / "work/tp-w9-10-l3/rig",
    default_results=DEV / "work/tp-w9-10-l3/verification",
    expected_server_markers=(
        "GTQT_W9_10_PREFLIGHT_OK farmersdelight=true mui2Machines=5 annToggle=ok orphanConfigsClean=true",
        "GTQT_W9_10_SERVER_RIG_OK machines=5",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w9_10 user=" + USER,
        "GTQT_W9_10_SCREENSHOT_OK file=01_gt_multi_fluid_hatch_mui2.png ",
        "GTQT_W9_10_SCREENSHOT_OK file=02_gt_dual_hatch_mui2.png ",
        "GTQT_W9_10_SCREENSHOT_OK file=03_gt_huge_dual_hatch_mui2.png ",
        "GTQT_W9_10_SCREENSHOT_OK file=04_core_vdf_mui2.png ",
        "GTQT_W9_10_SCREENSHOT_OK file=05_drtech_annihilation_generator_mui2.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_gt_multi_fluid_hatch_mui2.png",
        "02_gt_dual_hatch_mui2.png",
        "03_gt_huge_dual_hatch_mui2.png",
        "04_core_vdf_mui2.png",
        "05_drtech_annihilation_generator_mui2.png",
    ),
    server_fatal_markers=("GTQT_W9_10_SERVER_RIG_FAILED", "GTQT_W9_10_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W9_10_SCREENSHOT_FAILED", "GTQT_W9_10_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W9_10_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W9_10_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.common.metatileentities.multi.multiblockpart.DirtyTrackingFluidTank": (),
        "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMultiFluidHatch": (),
        "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityDualHatch": (),
        "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityHugeDualHatch": (),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityVacuumDryingFurnace": (),
        "com.drppp.drtech.common.metaTileEntities.muti.electric.generator.AnnihilationGenerator": (),
        "meowmel.quantumhue.tooltips.PaginationHandler": (),
        "meowmel.gtqtpackcompat.client.Ae2PatternCircuitFilter": (),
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
        r"(?:DirtyTrackingFluidTank|AnnihilationGenerator|TileEntityGravitationalAnomaly|PaginationHandler|Ae2PatternCircuitFilter)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
