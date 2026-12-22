"""Cleanroom 0.6.13-alpha L3 acceptance runner for Thermal & Pressure Phase 2D-2.

Uses shared `l3_probe_runner.py` + `probe/ProbeCommon.java` to verify:
1. Dedicated-server preflight (`GTQT_PHASE2D2_PREFLIGHT_OK`) confirming zero client-linkage leaks in shared
   machine/proxy classes and valid registrations for pressure/thermal machines;
2. Live LV Electric Vacuum Chamber + LV Vacuum Pump server rig producing real pressure drop samples;
3. Client-only `/thermalsim` (`ThermalSimScreen.open()`) A/B simulator with `vacuum_buffer`, `thermal_storage`,
   and `valve_isolation` presets, live parameter mutation, and shared-kernel oracle validation;
4. Upgraded 30-second client-side `ProcessTrendBuffer` + `PressureTrendWidget` inside `gtqtcore_pressure_details`
   (trace toggles, pause/resume, live sampling) plus `sim_open` opening local `thermal_sim` sub-panel without
   closing the machine container;
5. Three native 1280x720 FBO `.png` MUI2 screenshots with zero Groovy/recipe/asset/lang hygiene errors.
"""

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
    phase="phase2d2",
    probe_source=HERE / "probe/Phase2D2ThermalSimProbe.java",
    default_pack=DEV / "work/tp-phase2d2-l3/pack",
    default_rig=DEV / "work/tp-phase2d2-l3/rig",
    default_results=DEV / "work/tp-phase2d2-l3/verification",
    expected_server_markers=(
        "GTQT_PHASE2D2_PREFLIGHT_OK ",
        "GTQT_PHASE2D2_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_PHASE2D2_SIM_STANDALONE_OK ",
        "GTQT_PHASE2D2_SIM_INTERACTION_OK ",
        "GTQT_PHASE2D2_TREND_AND_SUBPANEL_OK ",
        "GTQT_PHASE2D2_SCREENSHOT_OK file=01_thermal_sim_vacuum_ab_mui2.png ",
        "GTQT_PHASE2D2_SCREENSHOT_OK file=02_thermal_sim_thermal_storage_ab_mui2.png ",
        "GTQT_PHASE2D2_SCREENSHOT_OK file=03_pressure_trend_and_subpanel_mui2.png ",
        "GTQT_PACK_CLIENT_OK phase=phase2d2 user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_thermal_sim_vacuum_ab_mui2.png",
        "02_thermal_sim_thermal_storage_ab_mui2.png",
        "03_pressure_trend_and_subpanel_mui2.png",
    ),
    server_fatal_markers=("GTQT_PHASE2D2_SERVER_RIG_FAILED", "GTQT_PHASE2D2_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_PHASE2D2_SCREENSHOT_FAILED", "GTQT_PHASE2D2_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_PHASE2D2_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_PHASE2D2_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.thermal.ThermalSimulator": (),
        "meowmel.gtqtcore.api.thermal.ThermalPresets": (),
        "meowmel.gtqtcore.api.pressure.ProcessTrendBuffer": ("recordTick", "size"),
        "meowmel.gtqtcore.client.gui.thermal.ThermalSimScreen": ("open:()V",),
        "meowmel.gtqtcore.client.gui.thermal.ThermalSimPanel": (
            "getPresetId",
            "getResultA",
            "getResultB",
            "getEstimatedPaybackSeconds",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.PressureTrendWidget": (
            "getHistory",
            "isPaused",
            "getHoveredIndex",
            "isTraceVisible",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_177972_a",
        "func_71410_x",
        "field_71462_r",
        "field_71443_c",
        "field_71440_d",
        "func_147110_a",
        "func_186719_a",
        "field_71439_g",
        "field_71441_e",
    ),
    feature_token_re=re.compile(r"(?:thermal_sim|thermalsim|ProcessTrendBuffer|PressureTrendWidget)", re.IGNORECASE),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
