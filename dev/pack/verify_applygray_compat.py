"""Cleanroom 0.6.13-alpha L3 acceptance runner for ApplyGray + AE2 Supergiant e9e5d9bce + PackCompat AE2 split."""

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
    phase="applygray_compat",
    probe_source=HERE / "probe/ApplyGrayCompatProbe.java",
    default_pack=DEV / "work/tp-applygray-l3/pack",
    default_rig=DEV / "work/tp-applygray-l3/rig",
    default_results=DEV / "work/tp-applygray-l3/verification",
    expected_server_markers=(
        "GTQT_APPLYGRAY_COMPAT_PREFLIGHT_OK mods=applygray+ae2 mixins=4/4 mtes=5/5 profile=ok visibilityClass=absent",
        "GTQT_APPLYGRAY_COMPAT_RIG_OK dualHatchCap=true patternProvider=hv",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=applygray_compat user=" + USER,
        "GTQT_APPLYGRAY_COMPAT_CLIENT_PREFLIGHT_OK packCompatSplit=ok visibilityClass=absent "
        "quantumUnits=T1..T9 providers=UHV..OpV ecoT5=vis visibleHeiItems=",
        "GTQT_APPLYGRAY_COMPAT_SCREENSHOT_OK file=01_applygray_me_dual_input_hatch_gui.png ",
        "GTQT_APPLYGRAY_COMPAT_SCREENSHOT_OK file=02_applygray_me_pattern_provider_gui.png ",
        "GTQT_APPLYGRAY_COMPAT_SCREENSHOT_OK file=03_hei_applygray_eco_computer_recipe.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_applygray_me_dual_input_hatch_gui.png",
        "02_applygray_me_pattern_provider_gui.png",
        "03_hei_applygray_eco_computer_recipe.png",
    ),
    server_fatal_markers=(
        "GTQT_APPLYGRAY_COMPAT_PREFLIGHT_FAILED",
        "GTQT_APPLYGRAY_COMPAT_SERVER_RIG_FAILED",
    ),
    client_fatal_markers=(
        "GTQT_APPLYGRAY_COMPAT_SCREENSHOT_FAILED",
        "GTQT_APPLYGRAY_COMPAT_CLIENT_FAILED",
        "GTQT_PACK_CLIENT_FAILED",
    ),
    preflight_ok_marker="GTQT_APPLYGRAY_COMPAT_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_APPLYGRAY_COMPAT_PREFLIGHT_FAILED",
    mod_symbols={
        "applygray.api.mui.sync.ApplyGrayPagedWidgetSyncHandler": ("onPageChange",),
        "applygray.common.ApplyGrayMetaTileEntities": ("ME_PATTERN_PROVIDER", "ECO_COMPUTER", "ECO_MEMORY"),
        "applygray.integration.ae2.recipe.MachineCapabilityProfile": ("capture",),
        "meowmel.gtqtpackcompat.mixins.PackCompatLateMixinLoader": ("shouldMixinConfigQueue",),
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
        "func_82594_a",
        "func_184103_al",
        "func_181057_v",
        "field_70170_p",
        "field_70165_t",
        "field_70163_u",
        "field_70161_v",
        "field_71070_bA",
        "field_71069_bz",
        "func_72877_b",
        "func_176223_P",
        "field_150350_a",
        "func_180501_a",
    ),
    feature_token_re=re.compile(
        r"(?:quantum_storage_unit|me_pattern_provider|ApplyGrayMetaTileEntities|PackCompatLateMixinLoader|"
        r"MixinGregTechGuiScreen|AccessorExecutingCraftingJob|ApplyGrayPagedWidgetSyncHandler|ApplyGrayGuiTextures|AESyncHandler)",
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
