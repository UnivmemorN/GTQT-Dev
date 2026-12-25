"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.6-A (GuideQT Simulation Block & Offline Labs 1/3)."""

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
    phase="p36a",
    probe_source=HERE / "probe/P36aGuideSimulationAndLabsProbe.java",
    default_pack=DEV / "work/tp-p36a-l3/pack",
    default_rig=DEV / "work/tp-p36a-l3/rig",
    default_results=DEV / "work/tp-p36a-l3/verification",
    expected_server_markers=(
        "GTQT_P36A_PREFLIGHT_OK ",
    ),
    expected_client_markers=(
        "GTQT_P36A_GUIDEQT_VALIDATE_OK ",
        "GTQT_P36A_SCREENSHOT_OK file=01_guideqt_pressure_process_window.png ",
        "GTQT_P36A_SCREENSHOT_OK file=02_guideqt_troubleshooting_failure_lab.png ",
        "GTQT_P36A_SCREENSHOT_OK file=03_thermalsim_failure_lab_mui2.png ",
        "GTQT_P36A_GUIDE_OPEN_BRIDGE_OK ",
        "GTQT_P36A_SCREENSHOT_OK file=04_thermalsim_process_window_tp_mui2.png ",
        "GTQT_P36A_SCREENSHOT_OK file=05_thermalsim_trajectory_tt_mui2.png ",
        "GTQT_P36A_THERMALSIM_TABS_OK ",
        "GTQT_PACK_CLIENT_OK phase=p36a user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_guideqt_pressure_process_window.png",
        "02_guideqt_troubleshooting_failure_lab.png",
        "03_thermalsim_failure_lab_mui2.png",
        "04_thermalsim_process_window_tp_mui2.png",
        "05_thermalsim_trajectory_tt_mui2.png",
    ),
    server_fatal_markers=("GTQT_P36A_PREFLIGHT_FAILED",),
    client_fatal_markers=("GTQT_P36A_SCREENSHOT_FAILED", "GTQT_P36A_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P36A_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P36A_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.guideqt.sim.SimulationBlockRegistry": ("register", "unregister", "isRegistered"),
        "meowmel.guideqt.block.SimulationBlock": ("sceneId",),
        "meowmel.gtqtcore.api.thermal.ProcessWindowLab": ("window", "trajectory"),
        "meowmel.gtqtcore.api.thermal.FailureReproLab": ("evaluate",),
        "meowmel.gtqtcore.api.thermal.ThermalSimRequest": ("parse",),
        "meowmel.gtqtcore.client.command.CommandThermalSim": ("requestOpen", "consumePendingOpen"),
        "meowmel.gtqtcore.client.gui.thermal.ThermalSimPanel": ("getExperimentId", "getPresetId", "getResultA", "getResultB"),
        "meowmel.gtqtcore.client.gui.thermal.ThermalSceneRegistrar": ("register",),
    },
    srg_symbols=(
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
        "func_70005_c_",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:SimulationBlock|ProcessWindowLab|FailureReproLab|ThermalSceneRegistrar|ThermalSimRequest|thermal_sim)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
