"""Cleanroom 0.6.13-alpha L3 acceptance runner for Phase 4 Thermal Relay + P1 Wave (P4.0/P4.1/P4.2, Core #27/#37-A, QH-12A, DrTech #32, Pack #83)."""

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
    phase="p4wave",
    probe_source=HERE / "probe/P4ThermalRelayAndWaveProbe.java",
    default_pack=DEV / "work/tp-p4-l3/pack",
    default_rig=DEV / "work/tp-p4-l3/rig",
    default_results=DEV / "work/tp-p4-l3/verification",
    expected_server_markers=(
        "GTQT_P4WAVE_PREFLIGHT_OK ",
        "GTQT_P4WAVE_CHANNEL7_OK ",
        "GTQT_P4WAVE_SETTLING_OK ",
        "GTQT_P4WAVE_PERSISTENCE_OK ",
        "GTQT_P4WAVE_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P4WAVE_CLIENT_PREFLIGHT_OK qhSplashMixins=4/4 vacuumCasingSide=nonnull",
        "GTQT_PACK_CLIENT_OK phase=p4wave user=" + USER,
        "GTQT_P4WAVE_SCREENSHOT_OK file=01_thermal_relay_source_mui2.png ",
        "GTQT_P4WAVE_SCREENSHOT_OK file=02_thermal_relay_receiver_mui2.png ",
        "GTQT_P4WAVE_SCREENSHOT_OK file=03_thermal_relay_settling_mui2.png ",
        "GTQT_P4WAVE_SCREENSHOT_OK file=04_thermal_relay_world_3d.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_thermal_relay_source_mui2.png",
        "02_thermal_relay_receiver_mui2.png",
        "03_thermal_relay_settling_mui2.png",
        "04_thermal_relay_world_3d.png",
    ),
    server_fatal_markers=("GTQT_P4WAVE_SERVER_RIG_FAILED", "GTQT_P4WAVE_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P4WAVE_SCREENSHOT_FAILED", "GTQT_P4WAVE_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P4WAVE_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P4WAVE_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.common.wireless.WirelessSavedDataStore": ("load", "saveAtomic", "backupPath"),
        "gregtech.common.wireless.WirelessSavedDataStore$LoadOutcome": (
            "getStatus",
            "getData",
            "getPrimaryError",
            "getBackupError",
        ),
        "meowmel.gtqtcore.api.heat.ThermalRelayEngine": ("rateLimit",),
        "meowmel.gtqtcore.common.event.ThermalRelayEvents": ("getService",),
        "meowmel.gtqtcore.common.heat.ThermalRelayService": ("save",),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityThermalRelay": (
            "configure",
            "relayView",
            "relayGeneration",
            "reclaiming",
            "getTier",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.ThermalRelayGUI$Action": (),
        "meowmel.gtqtcore.api.recipes.properties.GTQTRecipeProperties": ("register",),
        "meowmel.gtqtcore.client.textures.GTQTTextures": ("VACUUM_CASING_SIDE",),
        "meowmel.quantumhue.modernsplash.MSMixinConfigPlugin": ("shouldApplyMixin",),
        "com.drppp.drtech.common.event.FoodLegacyMappings": (),
        "com.drppp.drtech.common.metaTileEntities.DrTechMetaTileEntities": (
            "LARGE_BEE_HIVE",
            "INDUSTRIAL_APIARY",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "field_150350_a",
        "func_72877_b",
        "func_72860_G",
        "func_75758_b",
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
        "field_71070_bA",
        "field_71069_bz",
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
        r"(?:ThermalRelay|GTQTRecipeProperties|FoodLegacyMappings|FoodLeafModel|drtech:food_leaves|vacuum_casing_side|SideTopOverlayRenderer|MSMixinConfigPlugin)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
