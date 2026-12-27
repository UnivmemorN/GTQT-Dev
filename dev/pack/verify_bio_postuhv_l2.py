"""Cleanroom 0.6.13-alpha L3 acceptance runner for Legacy Biology Removal + Post-UHV Client Visibility + L2 Refrigerant 2 EU/L (12% net saving)."""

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
    phase="bio_postuhv_l2",
    probe_source=HERE / "probe/BioPostUhvL2Probe.java",
    default_pack=DEV / "work/tp-bio-postuhv-l2-l3/pack",
    default_rig=DEV / "work/tp-bio-postuhv-l2-l3/rig",
    default_results=DEV / "work/tp-bio-postuhv-l2-l3/verification",
    expected_server_markers=(
        "GTQT_BIO_POSTUHV_L2_PREFLIGHT_OK bioMaps=0 thermalIds=6348..6352 decoupledRecipes=ok l2EuPerL=2 coldLiters96=48",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=bio_postuhv_l2 user=" + USER,
        "GTQT_BIO_POSTUHV_L2_CLIENT_PREFLIGHT_OK ",
        "GTQT_BIO_POSTUHV_L2_SCREENSHOT_OK file=01_guideqt_refrigeration_12pct.png ",
        "GTQT_BIO_POSTUHV_L2_SCREENSHOT_OK file=02_hei_circuit_chain_uhv_cap.png ",
        "GTQT_BIO_POSTUHV_L2_SCREENSHOT_OK file=03_hei_multiblock_power_substation.png ",
        "GTQT_BIO_POSTUHV_L2_SCREENSHOT_OK file=04_hei_mixer_algae_decoupled.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_guideqt_refrigeration_12pct.png",
        "02_hei_circuit_chain_uhv_cap.png",
        "03_hei_multiblock_power_substation.png",
        "04_hei_mixer_algae_decoupled.png",
    ),
    server_fatal_markers=("GTQT_BIO_POSTUHV_L2_PREFLIGHT_FAILED",),
    client_fatal_markers=(
        "GTQT_BIO_POSTUHV_L2_SCREENSHOT_FAILED",
        "GTQT_BIO_POSTUHV_L2_CLIENT_FAILED",
        "GTQT_PACK_CLIENT_FAILED",
    ),
    preflight_ok_marker="GTQT_BIO_POSTUHV_L2_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_BIO_POSTUHV_L2_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.util.PostUhvVisibility": ("isPostUhvHidden", "isStackHidden"),
        "meowmel.gtqtcore.common.PostUhvCoreVisibility": ("register",),
        "meowmel.gtqtpackcompat.compat.PostUhvCompat": ("registerDrTech", "registerPollution"),
        "meowmel.gtqtcore.api.heat.ExternalThermalExchangeEngine": ("coldLiters",),
    },
    srg_symbols=(
        "func_71410_x",
        "field_71462_r",
        "field_71439_g",
        "field_71441_e",
        "field_71443_c",
        "field_71440_d",
        "func_147110_a",
        "func_186719_a",
        "func_147108_a",
        "func_71400_g",
        "func_71403_a",
        "func_72882_A",
        "func_70005_c_",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
        "func_77973_b",
        "func_77960_j",
        "func_78016_d",
        "func_82594_a",
    ),
    feature_token_re=re.compile(
        r"(?:PostUhvVisibility|PostUhvCoreVisibility|PostUhvCompat|GuiContainerCreativeMixin|ExternalThermalExchangeEngine|BiocellChain|AlgaeChain)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
