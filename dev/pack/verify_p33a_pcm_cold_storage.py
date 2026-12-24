"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.3-A (PCM Latent Heat & Sub-Ambient Cold Buffer)."""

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
    phase="p33a",
    probe_source=HERE / "probe/P33aPcmColdStorageProbe.java",
    default_pack=DEV / "work/tp-p33a-l3/pack",
    default_rig=DEV / "work/tp-p33a-l3/rig",
    default_results=DEV / "work/tp-p33a-l3/verification",
    expected_server_markers=(
        "GTQT_P33A_PREFLIGHT_OK ",
        "GTQT_P33A_PCM_OK ",
        "GTQT_P33A_COLD_OK ",
        "GTQT_P33A_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P33A_SCREENSHOT_OK file=01_thermal_storage_al_si_pcm_mui2.png ",
        "GTQT_P33A_SCREENSHOT_OK file=02_thermal_storage_cold_buffer_mui2.png ",
        "GTQT_P33A_GUIDEQT_OK ",
        "GTQT_P33A_SCREENSHOT_OK file=03_guideqt_p33a_thermal.png ",
        "GTQT_PACK_CLIENT_OK phase=p33a user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_thermal_storage_al_si_pcm_mui2.png",
        "02_thermal_storage_cold_buffer_mui2.png",
        "03_guideqt_p33a_thermal.png",
    ),
    server_fatal_markers=("GTQT_P33A_SERVER_RIG_FAILED", "GTQT_P33A_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P33A_SCREENSHOT_FAILED", "GTQT_P33A_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P33A_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P33A_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.heat.SensibleHeatLedger": ("spec", "storedHu", "compensationHu", "temperatureK"),
        "gregtech.api.metatileentity.multiblock.MultiblockControllerBase": ("resolveToolingPreviewRuntime",),
        "meowmel.gtqtcore.api.heat.ThermalStorageEngine": (
            "isPhaseChange",
            "isColdBuffer",
            "meltFraction",
            "latentRemainingHu",
            "pendingHotReturnLiters",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityThermalStorage": (
            "getActiveMedium",
            "getBoundMedium",
            "isPhaseChange",
            "isColdBuffer",
            "meltFraction",
            "latentRemainingHu",
            "pendingHotReturnLiters",
            "absorbExternalHeat",
            "getStoredHeatHu",
            "getTemperatureK",
            "getOperatingState",
            "setControlMode",
            "getLastDischargedHu",
        ),
        "meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType": (
            "NITRATE_PCM",
            "AL_SI_PCM",
            "CU_SI_PCM",
            "COLD_STORAGE_CORE",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "func_177972_a",
        "func_82737_E",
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
        "func_77973_b",
        "func_77960_j",
        "func_190926_b",
        "func_74768_a",
        "func_74780_a",
        "func_74778_a",
        "func_74772_a",
        "func_74782_a",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:ThermalStorage|StorageHeatHandler|NITRATE_PCM|AL_SI_PCM|CU_SI_PCM|COLD_STORAGE_CORE|ThermalStorageNetwork)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
