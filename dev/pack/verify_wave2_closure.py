"""Cleanroom 0.6.13-alpha L3 acceptance runner for Wave 2 (P4-B GuideQT + 848 ? button, rubber/pine leaves waterlogged=0, PackCompat #28-A AE2 Supergiant IntCircuit, Pollution #96A, DrTech #33A/B + OC, QH #13A)."""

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
    phase="w2",
    probe_source=HERE / "probe/Wave2ClosureProbe.java",
    default_pack=DEV / "work/tp-w2-l3/pack",
    default_rig=DEV / "work/tp-w2-l3/rig",
    default_results=DEV / "work/tp-w2-l3/verification",
    expected_server_markers=(
        "GTQT_W2_PREFLIGHT_OK ",
        "GTQT_W2_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_W2_CLIENT_PREFLIGHT_OK ae2MixinLoaded=true ",
        "GTQT_PACK_CLIENT_OK phase=w2 user=" + USER,
        "GTQT_W2_SCREENSHOT_OK file=01_thermal_relay_848_guide_button_mui2.png ",
        "GTQT_W2_GUIDEQT_OK warnings=0 page=gtqt/refrigeration",
        "GTQT_W2_SCREENSHOT_OK file=02_guideqt_phase4_relay.png ",
        "GTQT_W2_SCREENSHOT_OK file=03_leaves_world_3d.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_thermal_relay_848_guide_button_mui2.png",
        "02_guideqt_phase4_relay.png",
        "03_leaves_world_3d.png",
    ),
    server_fatal_markers=("GTQT_W2_SERVER_RIG_FAILED", "GTQT_W2_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W2_SCREENSHOT_FAILED", "GTQT_W2_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W2_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W2_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.common.blocks.wood.RubberLeavesModel": ("variant",),
        "meowmel.gtqtcore.client.model.PineLeavesModel": (),
        "meowmel.gtqtpackcompat.client.Ae2PatternCircuitFilter": ("forProcessing",),
        "com.drppp.drtech.common.tile.TileEntityStoragePail": (),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "field_150350_a",
        "func_72877_b",
        "func_177958_n",
        "func_177956_o",
        "func_177952_p",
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
        r"(?:rubber_leaves|pine_leaves|food_leaves|OpenComputersCompat|PatternEncodingRecipeTransferHandler|Ae2PatternCircuitFilter|thebetweenlands|TileEntityUIFactory|GuideQuickHelpPanel)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
