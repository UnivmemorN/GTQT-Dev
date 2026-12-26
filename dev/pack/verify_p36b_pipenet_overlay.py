"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.6-B (Heat Telemetry, QuantumHue API & 4-Layer 3D PipeNet Overlay)."""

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
    phase="p36b",
    probe_source=HERE / "probe/P36bPipeNetOverlayProbe.java",
    default_pack=DEV / "work/tp-p36b-l3/pack",
    default_rig=DEV / "work/tp-p36b-l3/rig",
    default_results=DEV / "work/tp-p36b-l3/verification",
    expected_server_markers=(
        "GTQT_P36B_PREFLIGHT_OK ",
        "GTQT_P36B_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P36B_SCREENSHOT_OK file=01_pipenet_heat_flow_3d_hud.png ",
        "GTQT_P36B_HEAT_TELEMETRY_OK ",
        "GTQT_P36B_SCREENSHOT_OK file=02_pipenet_temperature_3d.png ",
        "GTQT_P36B_SCREENSHOT_OK file=03_pipenet_bottleneck_3d.png ",
        "GTQT_P36B_SCREENSHOT_OK file=04_pipenet_pressure_3d_hud.png ",
        "GTQT_P36B_PRESSURE_TELEMETRY_OK ",
        "GTQT_P36B_SCREENSHOT_OK file=05_quantumhue_pipenet_monitor_page.png ",
        "GTQT_P36B_QUANTUMHUE_PAGE_OK ",
        "GTQT_PACK_CLIENT_OK phase=p36b user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_pipenet_heat_flow_3d_hud.png",
        "02_pipenet_temperature_3d.png",
        "03_pipenet_bottleneck_3d.png",
        "04_pipenet_pressure_3d_hud.png",
        "05_quantumhue_pipenet_monitor_page.png",
    ),
    server_fatal_markers=("GTQT_P36B_SERVER_RIG_FAILED", "GTQT_P36B_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P36B_SCREENSHOT_FAILED", "GTQT_P36B_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P36B_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P36B_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.common.pipelike.heat.tile.TileEntityHeatConductor": ("getHeatTelemetry",),
        "gregtech.common.pipelike.heat.net.HeatNetHandler$Telemetry": (
            "getTransferredHu",
            "getInMask",
            "getOutMask",
            "getUnmetDemandMask",
            "isThrottled",
            "isOverheated",
        ),
        "meowmel.quantumhue.api.QuantumHuePageApi": (
            "registerClientPage",
            "unregisterClientPage",
            "openClientPage",
            "registerHudProvider",
            "unregisterHudProvider",
        ),
        "meowmel.quantumhue.page.ExtensionPageScreen": (),
        "meowmel.gtqtcore.api.pipenet.PipeNetSnapshot": (),
        "meowmel.gtqtcore.api.pipenet.PipeNetPlanner": (),
        "meowmel.gtqtcore.api.pipenet.PipeNetDeltaCodec": ("encode", "decode"),
        "meowmel.gtqtcore.common.pipenet.PipeNetSubscriptions": (),
        "meowmel.gtqtcore.common.pipenet.PipeNetSampler": (),
        "meowmel.gtqtcore.common.pipenet.PressureExchangeTracker": (),
        "meowmel.gtqtcore.client.pipenet.PipeNetClient": (
            "snapshot",
            "layers",
            "hud",
            "select",
            "toggleHud",
            "openPage",
            "off",
        ),
        "meowmel.gtqtcore.client.pipenet.PipeNetMonitor": ("register", "open"),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "field_150350_a",
        "func_72877_b",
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
        "func_70005_c_",
        "func_70634_a",
        "func_70107_b",
        "func_70047_e",
        "field_70159_w",
        "field_70181_x",
        "field_70179_y",
        "field_70177_z",
        "field_70126_B",
        "field_70125_A",
        "field_70127_C",
        "field_70759_as",
        "field_70758_at",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:PipeNetClient|PipeNetOverlayRenderer|PipeNetMonitor|PipeNetSubscriptions|PressureExchangeTracker|ExtensionPageScreen|ClientPageRegistry|getHeatTelemetry|pipenet)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
